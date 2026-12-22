package com.ai.simpinauto;

import android.view.View;
import android.view.ViewParent;
import android.view.ViewGroup;

import java.lang.reflect.Field;

/**
 * 在 View 树里找密码输入控件和 OK 按钮。
 * 不依赖具体资源 ID，避免 ROM 改版后 ID 变化。
 */
final class ViewFinder {

    private ViewFinder() {
    }

    /**
     * 查找密码输入控件。
     * 在 KeyguardPinBasedInputView 里它叫 mPasswordEntry，类型是
     * com.android.keyguard.PasswordTextView（继承 FrameLayout，非 EditText）。
     */
    static View findPasswordEntry(View root) {
        if (root == null) {
            return null;
        }
        // 1) 按字段名 mPasswordEntry
        View byField = findFieldInClassHierarchy(root, "mPasswordEntry");
        if (byField != null) {
            return byField;
        }
        // 2) 按类名 com.android.keyguard.PasswordTextView 递归
        View found = findPasswordTextView(root);
        if (found != null) {
            return found;
        }
        // 3) 兜底：第一个数字 EditText
        return findNumericEditText(root);
    }

    private static View findFieldInClassHierarchy(View root, String fieldName) {
        Class<?> c = root.getClass();
        while (c != null && c != Object.class) {
            try {
                Field f = c.getDeclaredField(fieldName);
                f.setAccessible(true);
                Object v = f.get(root);
                if (v instanceof View) {
                    return (View) v;
                }
            } catch (Throwable ignored) {
            }
            c = c.getSuperclass();
        }
        return null;
    }

    private static View findPasswordTextView(View view) {
        if ("com.android.keyguard.PasswordTextView".equals(view.getClass().getName())) {
            return view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) view;
            for (int i = 0; i < g.getChildCount(); i++) {
                View r = findPasswordTextView(g.getChildAt(i));
                if (r != null) {
                    return r;
                }
            }
        }
        return null;
    }

    private static View findNumericEditText(View view) {
        if (view instanceof android.widget.EditText) {
            int type = ((android.widget.EditText) view).getInputType();
            if ((type & android.text.InputType.TYPE_CLASS_NUMBER) != 0) {
                return view;
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) view;
            for (int i = 0; i < g.getChildCount(); i++) {
                View r = findNumericEditText(g.getChildAt(i));
                if (r != null) {
                    return r;
                }
            }
        }
        return null;
    }

    /**
     * 从 KeyguardPinBasedInputView 上取 mOkButton（NumPadButton），
     * 用户点击后就会走 verifyPasswordAndUnlock。
     */
    static View findOkButtonDirect(Object viewObject) {
        if (viewObject == null) {
            return null;
        }
        try {
            Object v = de.robv.android.xposed.XposedHelpers
                    .getObjectField(viewObject, "mOkButton");
            if (v instanceof View) {
                return (View) v;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** 兜底：在视图树里找带 OK 文案或 id 的按钮。 */
    static View findOkButton(View root) {
        if (root == null) {
            return null;
        }
        String cls = root.getClass().getName();
        String name = idName(root);
        if (name != null && (name.contains("ok") || name.contains("Ok") || name.contains("OK"))) {
            if (root instanceof View) {
                return root;
            }
        }
        if (cls.contains("NumPadButton") || cls.contains("ImageButton")) {
            String n2 = idName(root);
            if (n2 != null && n2.contains("ok")) {
                return root;
            }
        }
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) {
                View r = findOkButton(g.getChildAt(i));
                if (r != null) {
                    return r;
                }
            }
        }
        return null;
    }

    static String idName(View v) {
        try {
            int id = v.getId();
            if (id == View.NO_ID) {
                return "";
            }
            return v.getResources().getResourceEntryName(id);
        } catch (Throwable t) {
            return "";
        }
    }

    static View rootOf(View view) {
        View v = view;
        while (v != null) {
            ViewParent p = v.getParent();
            if (!(p instanceof View)) {
                return v;
            }
            v = (View) p;
        }
        return view;
    }
}
