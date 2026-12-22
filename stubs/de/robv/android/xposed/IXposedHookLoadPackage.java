package de.robv.android.xposed;

import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * 编译期桩：运行时由 LSPosed 注入的真实 Xposed API 提供实现。
 * 该文件只参与 javac 编译，不会被 d8 打进 APK。
 */
public interface IXposedHookLoadPackage {
    void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) throws Throwable;
}
