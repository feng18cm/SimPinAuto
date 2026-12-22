package com.ai.simpinauto;

import java.lang.reflect.Method;

/**
 * android.os.SystemProperties 不在公开 SDK 中，这里用反射访问。
 */
final class SystemPropertiesCompat {

    private static Method getProp;

    static {
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            getProp = sp.getMethod("get", String.class, String.class);
        } catch (Throwable ignored) {
        }
    }

    private SystemPropertiesCompat() {
    }

    static String get(String key, String def) {
        if (getProp == null) {
            return def;
        }
        try {
            Object v = getProp.invoke(null, key, def);
            return v == null ? def : v.toString();
        } catch (Throwable t) {
            return def;
        }
    }
}
