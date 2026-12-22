package com.ai.simpinauto;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;

/**
 * 双卡 PIN 配置读取。
 *
 * 读取通道按优先级：
 *   1) Settings.Global（SystemUI 可直接通过 ContentResolver 读取）：
 *        simpin_auto_pin            单卡兜底
 *        simpin_auto_pin_slot_0/1   按卡槽
 *        simpin_auto_pin_sub_<subId> 按 subId
 *        simpin_auto_enabled        0 关闭，默认开启
 *   2) 系统属性 persist.sys.simpin.pin
 *   3) /data/adb/modules/simpin_auto/pin.conf（仅 root 脚本可读，SystemUI 读不到，作为本机脚本兜底）
 */
final class PinConfig {

    static final String PROP_PIN = "persist.sys.simpin.pin";
    static final String PROP_ENABLE = "persist.sys.simpin.enabled";
    static final String MODULE_DIR = "/data/adb/modules/simpin_auto";
    static final String MODULE_FILE = MODULE_DIR + "/pin.conf";
    static final String PREFS = "simpinauto";
    static final String KEY_PIN = "pin";
    static final String KEY_PIN_FMT = "pin_sub_%d";
    static final String KEY_PIN_SLOT_FMT = "pin_slot_%d";

    static final String G_PIN = "simpin_auto_pin";
    static final String G_PIN_SLOT_FMT = "simpin_auto_pin_slot_%d";
    static final String G_PIN_SUB_FMT = "simpin_auto_pin_sub_%d";
    static final String G_ENABLE = "simpin_auto_enabled";

    private PinConfig() {
    }

    static Context systemContext() {
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Object thread = at.getMethod("currentActivityThread").invoke(null);
            return (Context) at.getMethod("getSystemContext").invoke(thread);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 读取自动输入开关，默认开启，仅当显式为 0 时关闭。 */
    static boolean isEnabled() {
        Context ctx = systemContext();
        if (ctx != null) {
            String v = readGlobal(ctx, G_ENABLE);
            if ("0".equals(v)) {
                return false;
            }
        }
        String v = SystemPropertiesCompat.get(PROP_ENABLE, "1");
        return !"0".equals(v);
    }

    /**
     * 取某张卡的 PIN。
     *
     * @param subId 卡槽 subId；<0 表示未知
     * @param slot  卡槽索引 0/1；<0 表示未知
     */
    static String getPin(Context context, int subId, int slot) {
        Context ctx = context != null ? context : systemContext();

        // 1) subId 精确匹配
        if (subId >= 0) {
            if (ctx != null) {
                String pin = readGlobal(ctx, String.format(G_PIN_SUB_FMT, subId));
                if (isPin(pin)) {
                    return pin;
                }
            }
            String pin = readModuleFileFor("PIN_SUB_" + subId);
            if (isPin(pin)) {
                return pin;
            }
            pin = readAppPrefsFor(String.format(KEY_PIN_FMT, subId));
            if (isPin(pin)) {
                return pin;
            }
        }

        // 2) 卡槽精确匹配。已知卡槽但没设置 → 直接返回空，绝不回退到别的卡的 PIN
        if (slot >= 0) {
            if (ctx != null) {
                String pin = readGlobal(ctx, String.format(G_PIN_SLOT_FMT, slot));
                if (isPin(pin)) {
                    return pin;
                }
            }
            String pin = readModuleFileFor("PIN_SLOT_" + slot);
            if (isPin(pin)) {
                return pin;
            }
            pin = readAppPrefsFor(String.format(KEY_PIN_SLOT_FMT, slot));
            if (isPin(pin)) {
                return pin;
            }
            return "";
        }

        // 3) subId 和 slot 都未知，才用单卡兜底
        if (ctx != null) {
            String pin = readGlobal(ctx, G_PIN);
            if (isPin(pin)) {
                return pin;
            }
        }
        String pin = SystemPropertiesCompat.get(PROP_PIN, "");
        if (isPin(pin)) {
            return pin;
        }
        pin = readModuleFile(subId, slot);
        if (isPin(pin)) {
            return pin;
        }
        pin = readAppPrefs(subId, slot);
        if (isPin(pin)) {
            return pin;
        }
        return "";
    }

    private static String readModuleFileFor(String key) {
        try {
            java.io.File f = new java.io.File(MODULE_FILE);
            if (!f.exists() || !f.canRead()) {
                return null;
            }
            java.io.BufferedReader br = new java.io.BufferedReader(
                    new java.io.InputStreamReader(new java.io.FileInputStream(f), "UTF-8"));
            try {
                String line;
                while ((line = br.readLine()) != null) {
                    line = line.trim();
                    if (line.startsWith("#") || line.isEmpty()) {
                        continue;
                    }
                    int eq = line.indexOf('=');
                    if (eq <= 0) {
                        continue;
                    }
                    String k = line.substring(0, eq).trim();
                    String v = line.substring(eq + 1).trim();
                    if (k.equalsIgnoreCase(key) && isPin(v)) {
                        return v;
                    }
                }
            } finally {
                br.close();
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static String readAppPrefsFor(String key) {
        SharedPreferences sp = openAppPrefs();
        if (sp == null) {
            return null;
        }
        try {
            String pin = sp.getString(key, "");
            return isPin(pin) ? pin : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String readGlobal(Context ctx, String key) {
        try {
            ContentResolver cr = ctx.getContentResolver();
            String v = Settings.Global.getString(cr, key);
            return v == null ? null : v.trim();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean isPin(String pin) {
        return pin != null && pin.matches("[0-9]{4,8}");
    }

    /** 读模块 APK 自己的 SharedPreferences（仅应用自身进程可用，SystemUI 读不到，保留兜底）。 */
    static String readAppPrefs(int subId, int slot) {
        SharedPreferences sp = openAppPrefs();
        if (sp == null) {
            return null;
        }
        try {
            if (subId > 0) {
                String pin = sp.getString(String.format(KEY_PIN_FMT, subId), "");
                if (isPin(pin)) {
                    return pin;
                }
            }
            if (slot >= 0) {
                String pin = sp.getString(String.format(KEY_PIN_SLOT_FMT, slot), "");
                if (isPin(pin)) {
                    return pin;
                }
            }
            String pin = sp.getString(KEY_PIN, "");
            if (isPin(pin)) {
                return pin;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static SharedPreferences openAppPrefs() {
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Object thread = at.getMethod("currentActivityThread").invoke(null);
            Context sysCtx = (Context) at.getMethod("getSystemContext").invoke(thread);
            Context appCtx = sysCtx.createPackageContext("com.ai.simpinauto",
                    Context.CONTEXT_IGNORE_SECURITY);
            return appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        } catch (Throwable ignored) {
        }
        return null;
    }

    /**
     * 读模块目录 pin.conf。支持：
     *   PIN=1234            （单卡兜底）
     *   PIN_SUB_1=1234      （按 subId）
     *   PIN_SLOT_0=1234     （按插槽）
     */
    static String readModuleFile(int subId, int slot) {
        try {
            java.io.File f = new java.io.File(MODULE_FILE);
            if (!f.exists() || !f.canRead()) {
                return null;
            }
            String subKey = "PIN_SUB_" + subId;
            String slotKey = "PIN_SLOT_" + slot;
            String single = null;
            java.io.BufferedReader br = new java.io.BufferedReader(
                    new java.io.InputStreamReader(new java.io.FileInputStream(f), "UTF-8"));
            try {
                String line;
                while ((line = br.readLine()) != null) {
                    line = line.trim();
                    if (line.startsWith("#") || line.isEmpty()) {
                        continue;
                    }
                    int eq = line.indexOf('=');
                    if (eq <= 0) {
                        continue;
                    }
                    String k = line.substring(0, eq).trim();
                    String v = line.substring(eq + 1).trim();
                    if (!isPin(v)) {
                        continue;
                    }
                    if (k.equalsIgnoreCase(subKey)) {
                        return v;
                    }
                    if (k.equalsIgnoreCase(slotKey)) {
                        return v;
                    }
                    if ("PIN".equalsIgnoreCase(k)) {
                        single = v;
                    }
                }
            } finally {
                br.close();
            }
            return single;
        } catch (Throwable ignored) {
        }
        return null;
    }
}
