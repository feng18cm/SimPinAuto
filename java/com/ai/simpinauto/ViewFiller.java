package com.ai.simpinauto;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Android 17 SystemUI SIM PIN 自动填充与提交。
 *
 * 已反编译核对本机 SystemUI：
 *   KeyguardSimPinViewController extends KeyguardPinBasedInputViewController
 *     onResume(int)
 *     verifyPasswordAndUnlock() 读取 mPasswordEntry.mText，长度 4~8 后
 *       调 TelephonyManager.createForSubscriptionId(mSubId).supplyIccLockPin(pin)
 *   KeyguardPinBasedInputView（KeyguardSimPinView 的父类）：
 *     NumPadKey[] mButtons（长度 10，下标 0~9）
 *     NumPadButton mOkButton
 *     PasswordTextView mPasswordEntry（public String mText）
 *   PasswordTextView 在 Android 17 上已无 append()/onKeyDown()，正确路径是
 *   点击 NumPadKey：mButtons[digit].performClick()，点击后 R8 内联的 onClick
 *   会往 mPasswordEntry 写入字符并更新 mText。
 *
 * 防 PUK 锁卡：
 *   - 每个 boot_id 下每个 subId 只允许自动提交一次（记录在 SystemUI 的
 *     设备保护存储 files/simpin_attempted 中，SystemUI 进程重启不丢）；
 *   - 提交前检查 mRemainingAttempts == 0 时直接放弃；
 *   - PIN 必须是 4~8 位纯数字，且只在 mPasswordEntry.mText 为空时填充。
 */
final class ViewFiller {

    private static final String TAG = "SimPinAuto";
    private static final String MARK_FILE = "simpin_attempted";

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** 本次进程内一旦见过 PIN 错误，就不再自动输入（任何卡都停，避免连环锁卡）。 */
    private static volatile boolean verifyFailed = false;

    /** 本次进程内每张卡各自只提交一次，双卡必须独立放行。 */
    private static final Set<Integer> SUBMITTED_SUBS =
            Collections.synchronizedSet(new HashSet<Integer>());

    private ViewFiller() {
    }

    static void onVerifyFailed() {
        verifyFailed = true;
    }

    static void fillAndSubmit(final Object controller, final View rootView) {
        if (controller == null || rootView == null) {
            return;
        }
        final int subId = readIntField(controller, "mSubId");
        if (verifyFailed || SUBMITTED_SUBS.contains(subId)) {
            log("stop auto input: verifyFailed=" + verifyFailed
                    + " subId=" + subId + " submitted=" + SUBMITTED_SUBS.contains(subId));
            return;
        }
        final int remaining = readIntField(controller, "mRemainingAttempts");
        final int slot = slotOf(subId);

        log("schedule: subId=" + subId + " slot=" + slot + " remaining=" + remaining);

        if (subId < 0) {
            log("invalid subId=" + subId + ", skip");
            return;
        }
        if (remaining >= 0 && remaining <= 1) {
            log("remaining attempts = " + remaining + ", refuse to submit (avoid lock)");
            return;
        }

        final Context ctx = rootView.getContext();
        final String pin = PinConfig.getPin(ctx, subId, slot);
        if (pin == null || pin.length() < 4 || pin.length() > 8) {
            log("pin empty/malformed for subId=" + subId + " slot=" + slot
                    + ", skip (len=" + (pin == null ? -1 : pin.length()) + ")");
            return;
        }

        MAIN.postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    doFillAndSubmit(controller, rootView, subId, pin);
                } catch (Throwable t) {
                    log("fill/submit failed: " + t);
                }
            }
        }, 800L);
    }

    private static void doFillAndSubmit(Object controller, View rootView, int subId, String pin) {
        if (verifyFailed || SUBMITTED_SUBS.contains(subId)) {
            log("stop auto input (delayed): verifyFailed=" + verifyFailed
                    + " subId=" + subId + " submitted=" + SUBMITTED_SUBS.contains(subId));
            return;
        }
        if (isAttempted(rootView.getContext(), subId)) {
            log("already attempted this boot for subId=" + subId + ", skip");
            return;
        }
        if (!isViewShown(rootView)) {
            log("view not shown, skip");
            return;
        }

        View entry = ViewFinder.findPasswordEntry(rootView);
        if (entry == null) {
            log("password entry not found");
            return;
        }
        maskPasswordEntry(entry);
        String existing = readText(entry);
        if (existing != null && existing.length() > 0) {
            log("password entry not empty (len=" + existing.length() + "), skip");
            return;
        }

        // 填充：点击 NumPadKey，走真实输入路径
        View[] buttons = readButtons(rootView);
        if (buttons != null && buttons.length == 10) {
            for (int i = 0; i < pin.length(); i++) {
                char ch = pin.charAt(i);
                if (ch < '0' || ch > '9') {
                    log("non-digit pin, abort");
                    return;
                }
                View btn = buttons[ch - '0'];
                if (btn == null) {
                    log("digit button null: " + (ch - '0') + ", abort");
                    return;
                }
                btn.performClick();
            }
        } else {
            log("mButtons not available, abort");
            return;
        }

        String after = readText(entry);
        if (after == null || after.length() != pin.length()) {
            log("filled text mismatch: expected=" + pin.length()
                    + " actual=" + (after == null ? -1 : after.length()) + ", abort");
            return;
        }

        // 先落盘标记，再提交：保证同一次启动同一张卡最多提交一次
        markAttempted(rootView.getContext(), subId);
        SUBMITTED_SUBS.add(subId);

        boolean ok = false;
        try {
            Method m = controller.getClass().getMethod("verifyPasswordAndUnlock");
            m.setAccessible(true);
            m.invoke(controller);
            ok = true;
            log("invoked verifyPasswordAndUnlock() subId=" + subId + " pinLen=" + pin.length());
        } catch (Throwable t) {
            log("verifyPasswordAndUnlock failed: " + t);
        }
        if (!ok) {
            View okBtn = findOkButton(rootView);
            if (okBtn != null) {
                okBtn.performClick();
                log("clicked mOkButton fallback subId=" + subId);
            } else {
                log("submit: no path available");
            }
        }
    }

    private static boolean isViewShown(View rootView) {
        try {
            if (!rootView.isAttachedToWindow()) {
                return false;
            }
            return rootView.getVisibility() == View.VISIBLE;
        } catch (Throwable ignored) {
            return true;
        }
    }

    private static String readText(View entry) {
        try {
            Field f = findField(entry.getClass(), "mText");
            if (f == null) {
                return null;
            }
            f.setAccessible(true);
            Object v = f.get(entry);
            return v == null ? null : v.toString();
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 让 PIN 输入框只显示圆点，不显示明文数字。只改显示层，不动 mText 内容，
     *  提交时仍读取真实的 mText，不会把圆点当密码提交。 */
    static void maskPasswordEntry(View entry) {
        if (entry == null) {
            return;
        }
        // 1) PasswordTextView 用 mShowPassword 控制明文/圆点，直接关掉明文
        Field f = findField(entry.getClass(), "mShowPassword");
        if (f != null) {
            try {
                f.setAccessible(true);
                if (f.getType() == boolean.class) {
                    f.setBoolean(entry, false);
                    log("mask: mShowPassword=false (field)");
                    return;
                }
            } catch (Throwable t) {
                log("mask: mShowPassword field failed: " + t);
            }
        }
        // 2) 旧版可能有 setShowPassword(boolean)
        try {
            Method m = entry.getClass().getMethod("setShowPassword", boolean.class);
            m.invoke(entry, Boolean.FALSE);
            log("mask: setShowPassword(false) (method)");
            return;
        } catch (Throwable ignored) {
        }
        // 3) 兜底：标准 TextView 用密码转换遮罩
        if (entry instanceof android.widget.TextView) {
            ((android.widget.TextView) entry).setTransformationMethod(
                    android.text.method.PasswordTransformationMethod.getInstance());
            log("mask: PasswordTransformationMethod (TextView)");
        }
    }

    private static View[] readButtons(View rootView) {
        try {
            Field f = findField(rootView.getClass(), "mButtons");
            if (f == null) {
                return null;
            }
            f.setAccessible(true);
            Object v = f.get(rootView);
            if (v instanceof Object[]) {
                Object[] arr = (Object[]) v;
                View[] out = new View[arr.length];
                for (int i = 0; i < arr.length; i++) {
                    out[i] = arr[i] instanceof View ? (View) arr[i] : null;
                }
                return out;
            }
            if (v instanceof View[]) {
                return (View[]) v;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static View findOkButton(View rootView) {
        try {
            Field f = findField(rootView.getClass(), "mOkButton");
            if (f == null) {
                return null;
            }
            f.setAccessible(true);
            Object v = f.get(rootView);
            return v instanceof View ? (View) v : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static int readIntField(Object obj, String name) {
        try {
            Field f = findField(obj.getClass(), name);
            if (f == null) {
                return -1;
            }
            f.setAccessible(true);
            return f.getInt(obj);
        } catch (Throwable ignored) {
            return -1;
        }
    }

    private static Field findField(Class<?> cls, String name) {
        Class<?> c = cls;
        while (c != null && c != Object.class) {
            try {
                return c.getDeclaredField(name);
            } catch (Throwable ignored) {
            }
            c = c.getSuperclass();
        }
        return null;
    }

    private static int slotOf(int subId) {
        if (subId < 0) {
            return -1;
        }
        try {
            Class<?> subMgrCls = Class.forName("android.telephony.SubscriptionManager");
            Method getSlot = subMgrCls.getMethod("getSlotIndex", int.class);
            Object r = getSlot.invoke(null, subId);
            if (r instanceof Integer) {
                int slot = (Integer) r;
                if (slot >= 0) {
                    return slot;
                }
            }
        } catch (Throwable ignored) {
        }
        return -1;
    }

    // ---------------- 防重试标记（设备保护存储，避免 CE 存储未解锁时不可写） ----------------

    private static String bootId() {
        try {
            FileInputStream in = new FileInputStream("/proc/sys/kernel/random/boot_id");
            try {
                byte[] buf = new byte[64];
                int n = in.read(buf);
                if (n > 0) {
                    return new String(buf, 0, n, "UTF-8").trim();
                }
            } finally {
                in.close();
            }
        } catch (Throwable ignored) {
        }
        return "unknown";
    }

    private static File markFile(Context ctx) {
        try {
            Context de = ctx;
            try {
                de = ctx.createDeviceProtectedStorageContext();
            } catch (Throwable ignored) {
            }
            File dir = de.getFilesDir();
            if (dir == null) {
                return null;
            }
            if (!dir.exists()) {
                dir.mkdirs();
            }
            return new File(dir, MARK_FILE);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean isAttempted(Context ctx, int subId) {
        String content = readMark(ctx);
        if (content == null) {
            return false;
        }
        String bid = bootId();
        String[] parts = content.split("\n");
        for (String line : parts) {
            line = line.trim();
            if (line.isEmpty()) {
                continue;
            }
            int sp = line.lastIndexOf('|');
            if (sp <= 0) {
                continue;
            }
            String lineBoot = line.substring(0, sp);
            String lineSub = line.substring(sp + 1);
            if (bid.equals(lineBoot) && String.valueOf(subId).equals(lineSub)) {
                return true;
            }
        }
        return false;
    }

    private static void markAttempted(Context ctx, int subId) {
        File f = markFile(ctx);
        if (f == null) {
            return;
        }
        String bid = bootId();
        String line = bid + "|" + subId;
        StringBuilder sb = new StringBuilder();
        String old = readMark(ctx);
        if (old != null) {
            for (String l : old.split("\n")) {
                l = l.trim();
                if (l.isEmpty()) {
                    continue;
                }
                int sp = l.lastIndexOf('|');
                if (sp > 0 && bid.equals(l.substring(0, sp))) {
                    sb.append(l).append('\n');
                }
            }
        }
        sb.append(line).append('\n');
        try {
            FileOutputStream out = new FileOutputStream(f, false);
            try {
                out.write(sb.toString().getBytes("UTF-8"));
                out.getFD().sync();
            } finally {
                out.close();
            }
            log("marked attempted: " + line);
        } catch (Throwable t) {
            log("mark attempted failed: " + t);
        }
    }

    private static String readMark(Context ctx) {
        File f = markFile(ctx);
        if (f == null || !f.exists()) {
            return null;
        }
        try {
            FileInputStream in = new FileInputStream(f);
            try {
                byte[] buf = new byte[1024];
                int n = in.read(buf);
                if (n <= 0) {
                    return null;
                }
                return new String(buf, 0, n, "UTF-8");
            } finally {
                in.close();
            }
        } catch (Throwable ignored) {
            return null;
        }
    }

    static void log(String msg) {
        try {
            android.util.Log.d(TAG, msg);
        } catch (Throwable ignored) {
        }
        try {
            de.robv.android.xposed.XposedBridge.log(TAG + ": " + msg);
        } catch (Throwable ignored) {
        }
    }
}
