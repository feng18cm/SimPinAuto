package com.ai.simpinauto;

import android.view.View;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * Hook SIM 卡 PIN 界面。
 *
 * 本 ROM（Android 17 / PixelOS）反编译结论：
 *   com.android.keyguard.KeyguardSimPinViewController
 *     public final void onResume(int)        <- 无无参重载
 *     public final void onViewAttached()
 *     public final void resetState()
 *     public final void verifyPasswordAndUnlock()
 *     mView = KeyguardSimPinView
 *   KeyguardSimPinView extends KeyguardPinBasedInputView（mButtons/mOkButton/mPasswordEntry）
 */
final class SimPinHook {

    private static final String SIM_PIN_VCTRL = "com.android.keyguard.KeyguardSimPinViewController";
    private static final String PIN_BASED_VCTRL = "com.android.keyguard.KeyguardPinBasedInputViewController";

    private SimPinHook() {
    }

    static void install(XC_LoadPackage.LoadPackageParam lpparam) {
        logLoaderInfo(lpparam);
        lastParam = lpparam;
        Class<?> ctrl = findClassAny(SIM_PIN_VCTRL, lpparam);
        if (ctrl == null) {
            ctrl = findClassAny(PIN_BASED_VCTRL, lpparam);
        }
        if (ctrl == null) {
            ViewFiller.log("find both controller classes failed, retry in 5s");
            retryLater(lpparam, 0);
            return;
        }
        hookAll(ctrl, lpparam);
    }

    /** Android 17 SystemUI 的 keyguard 类不在 lpparam.classLoader（DexPathList 为空），
     *  按 APK 路径自建 PathClassLoader 兜底。 */
    private static ClassLoader newLoaderForApp(XC_LoadPackage.LoadPackageParam lpparam) {
        String codePath = null;
        String libDir = null;
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Object thread = at.getMethod("currentActivityThread").invoke(null);
            Object app = at.getMethod("getSystemContext").invoke(thread);
            if (app != null) {
                android.content.Context ctx = (android.content.Context) app;
                android.content.pm.ApplicationInfo ai = ctx.getApplicationInfo();
                codePath = ai.sourceDir;
                libDir = ai.nativeLibraryDir;
            }
        } catch (Throwable t) {
            ViewFiller.log("newLoaderForApp: context lookup failed: " + t);
        }
        if (codePath == null) {
            try {
                codePath = "/system_ext/priv-app/SystemUI/SystemUI.apk";
                libDir = "/system_ext/priv-app/SystemUI/lib/arm64";
            } catch (Throwable ignored) {
            }
        }
        try {
            ClassLoader l = new dalvik.system.PathClassLoader(codePath, libDir,
                    ClassLoader.getSystemClassLoader());
            ViewFiller.log("newLoaderForApp: " + codePath + " -> " + l);
            return l;
        } catch (Throwable t) {
            ViewFiller.log("newLoaderForApp failed: " + t);
            return null;
        }
    }

    private static void logLoaderInfo(XC_LoadPackage.LoadPackageParam lpparam) {
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Object app = at.getMethod("currentApplication").invoke(null);
            if (app == null) {
                ViewFiller.log("currentApplication null");
            } else {
                ClassLoader cl = ((android.content.Context) app).getClassLoader();
                ViewFiller.log("app classLoader=" + cl + " parent=" + (cl == null ? null : cl.getParent()));
                try {
                    Class.forName("com.android.systemui.application.impl.SystemUIApplicationImpl", false, cl);
                    ViewFiller.log("probe SystemUIApplicationImpl OK");
                } catch (Throwable t) {
                    ViewFiller.log("probe SystemUIApplicationImpl fail: " + t);
                }
            }
        } catch (Throwable t) {
            ViewFiller.log("logLoaderInfo fail: " + t);
        }
    }

    private static void retryLater(final XC_LoadPackage.LoadPackageParam lpparam, final int n) {
        if (n > 5) {
            return;
        }
        try {
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
                @Override
                public void run() {
                    Class<?> ctrl = findClassAny(SIM_PIN_VCTRL, lpparam);
                    if (ctrl == null) {
                        ctrl = findClassAny(PIN_BASED_VCTRL, lpparam);
                    }
                    if (ctrl != null) {
                        ViewFiller.log("retry " + n + " found class");
                        hookAll(ctrl, lpparam);
                    } else {
                        ViewFiller.log("retry " + n + " still not found");
                        retryLater(lpparam, n + 1);
                    }
                }
            }, 5000L);
        } catch (Throwable t) {
            ViewFiller.log("retryLater failed: " + t);
        }
    }

    private static void hookAll(Class<?> ctrl, XC_LoadPackage.LoadPackageParam lpparam) {
        hookOnResume(ctrl);
        hookOnViewAttached(ctrl);
        hookResetState(ctrl);
        hookResetPasswordText(lpparam);
    }

    private static XC_LoadPackage.LoadPackageParam lastParam;
    private static ClassLoader forcedLoader;

    /** Android 17 的 keyguard 类可能不在 lpparam.classLoader，多试几个 loader。 */
    private static Class<?> findClassAny(String name, XC_LoadPackage.LoadPackageParam lpparam) {
        if (forcedLoader == null && lpparam != null) {
            ClassLoader l = newLoaderForApp(lpparam);
            if (l != null) {
                forcedLoader = l;
                ViewFiller.log("forcedLoader=" + l);
            }
        }
        ClassLoader[] loaders = new ClassLoader[]{
            lpparam == null ? null : lpparam.classLoader,
            forcedLoader,
            ClassLoader.getSystemClassLoader(),
            Thread.currentThread().getContextClassLoader()
        };
        for (int i = 0; i < loaders.length; i++) {
            ClassLoader cl = loaders[i];
            if (cl == null) {
                continue;
            }
            try {
                Class<?> c = XposedHelpers.findClass(name, cl);
                ViewFiller.log("findClass ok via loader[" + i + "] " + cl);
                return c;
            } catch (Throwable t) {
                ViewFiller.log("findClass via loader[" + i + "] " + cl + " failed: " + t);
            }
        }
        return null;
    }

    /** 校验结果回来时系统调用 resetPasswordText(boolean, boolean)。
     * 第二个参数为 true 表示 PIN 错误，此时永久停止本次自动输入。
     */
    private static void hookResetPasswordText(XC_LoadPackage.LoadPackageParam lpparam) {
        Class<?> view = findClassAny("com.android.keyguard.KeyguardPinBasedInputView", lpparam);
        if (view == null) {
            ViewFiller.log("hookResetPasswordText: class not found");
            return;
        }
        try {
            XposedHelpers.findAndHookMethod(view, "resetPasswordText",
                    boolean.class, boolean.class, new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            boolean isError = (Boolean) param.args[1];
                            if (isError) {
                                ViewFiller.onVerifyFailed();
                                ViewFiller.log("resetPasswordText error=true -> stop");
                            }
                        }
                    });
            ViewFiller.log("hooked KeyguardPinBasedInputView#resetPasswordText(ZZ)V");
        } catch (Throwable t) {
            ViewFiller.log("hook resetPasswordText failed: " + t);
        }
    }

    private static void hookOnResume(Class<?> cls) {
        try {
            XposedHelpers.findAndHookMethod(cls, "onResume", int.class, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    handleShow(param.thisObject, "onResume");
                }
            });
            ViewFiller.log("hooked " + cls.getName() + "#onResume(I)V");
        } catch (Throwable t) {
            ViewFiller.log("hook " + cls.getName() + "#onResume(I) failed: " + t);
        }
    }

    private static void hookOnViewAttached(Class<?> cls) {
        try {
            XposedHelpers.findAndHookMethod(cls, "onViewAttached", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    handleShow(param.thisObject, "onViewAttached");
                }
            });
            ViewFiller.log("hooked " + cls.getName() + "#onViewAttached()V");
        } catch (Throwable t) {
            ViewFiller.log("hook " + cls.getName() + "#onViewAttached failed: " + t);
        }
    }

    private static void hookResetState(Class<?> cls) {
        try {
            XposedHelpers.findAndHookMethod(cls, "resetState", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    handleShow(param.thisObject, "resetState");
                }
            });
            ViewFiller.log("hooked " + cls.getName() + "#resetState()V");
        } catch (Throwable t) {
            ViewFiller.log("hook " + cls.getName() + "#resetState failed: " + t);
        }
    }

    private static void handleShow(Object ctrl, String from) {
        try {
            Object mView = XposedHelpers.getObjectField(ctrl, "mView");
            if (!(mView instanceof View)) {
                ViewFiller.log(from + ": mView not found");
                return;
            }
            View v = (View) mView;
            View entry = ViewFinder.findPasswordEntry(v);
            if (entry != null) {
                ViewFiller.maskPasswordEntry(entry);
            }
            ViewFiller.fillAndSubmit(ctrl, v);
        } catch (Throwable t) {
            ViewFiller.log(from + " handleShow failed: " + t);
        }
    }
}
