package com.ai.simpinauto;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * LSPosed / Vector 模块入口。作用域：com.android.systemui
 *
 * 开机进入 SIM PIN 解锁界面时，在 KeyguardSimPinViewController#onResume 之后
 * 读取 /data/adb/modules/simpin_auto/pin.conf 或 persist.sys.simpin.pin，
 * 自动填入并提交。
 */
public final class SimPinAuto implements IXposedHookLoadPackage {

    private static final String TAG = "SimPinAuto";
    private static final String TARGET_PKG = "com.android.systemui";

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        try {
            if (!TARGET_PKG.equals(lpparam.processName)) {
                return;
            }
            if (!PinConfig.isEnabled()) {
                ViewFiller.log("disabled: " + PinConfig.PROP_ENABLE + "=0");
                return;
            }
            ViewFiller.log("attached process=" + lpparam.processName);
            SimPinHook.install(lpparam);
        } catch (Throwable t) {
            ViewFiller.log("handleLoadPackage error: " + t);
        }
    }

    static void log(String msg) {
        try {
            XposedBridge.log(TAG + ": " + msg);
        } catch (Throwable ignored) {
        }
    }
}
