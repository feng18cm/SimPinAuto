package de.robv.android.xposed;

/**
 * 编译期桩，签名与 de.robv.android.xposed.XC_MethodHook 保持一致。
 */
public abstract class XC_MethodHook {

    public static final int PRIORITY_DEFAULT = 50;

    public XC_MethodHook() {
    }

    public XC_MethodHook(int priority) {
    }

    protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
    }

    protected void afterHookedMethod(MethodHookParam param) throws Throwable {
    }

    public static final class MethodHookParam {
        public Object thisObject;
        public Object[] args;

        public Object getResult() {
            return null;
        }

        public void setResult(Object result) {
        }

        public Throwable getThrowable() {
            return null;
        }

        public void setThrowable(Throwable throwable) {
        }

        public boolean hasThrowable() {
            return false;
        }
    }

    public class Unhook {
        public void unhook() {
        }
    }
}
