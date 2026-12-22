# SimPinAuto

LSPosed / Vector 模块：开机自动输入 SIM 卡 PIN 解锁（支持双卡），保留 SIM 卡锁。

## 测试环境

> **仅在以下环境测试通过：小米 14 Pro（shennong / 23116PN5BC），PixelOS Android 17（SDK 37），KernelSU root，Vector v2.2（LSPosed）。**
> 其他机型 / ROM / Android 版本未测试，能否工作需要自行验证。

- 双卡分别保存 PIN（`pin_slot_0` / `pin_slot_1`），可按 slot 或 subId 区分
- 输错一次立即停止全局自动输入，不会反复重试导致锁卡
- `remaining<=1` 时拒绝提交
- 输入过程只显示圆点（`mShowPassword=false`），不暴露明文 PIN
- 使用 device-protected 存储记录 `boot_id|subId`，防止同一次开机重复尝试

## 安装

1. 安装 `SimPinAuto.apk`（Release 里可直接下载）
2. 授予权限（root 下执行）：

```powershell
adb shell su -c "pm grant com.ai.simpinauto android.permission.WRITE_SECURE_SETTINGS"
adb shell su -c "pm grant com.ai.simpinauto android.permission.READ_PHONE_STATE"
adb shell su -c "pm grant com.ai.simpinauto android.permission.READ_PHONE_NUMBERS"
```

3. 打开 App，在卡 1 / 卡 2 卡片里填写各自 PIN 并保存
4. 在 LSPosed / Vector 中启用模块，作用域勾选「系统界面」（SystemUI）
5. 重启手机验证

## 构建

需要 JDK 17、Android SDK（build-tools / android.jar）：

```powershell
$env:JAVA_HOME='C:\toolchain\jdk\jdk-17.0.11+9'
cd SimPinAuto
.\build.ps1
```

输出 `SimPinAuto.apk` 与 `SimPinAuto-KSU.zip`。

## 说明

- 只保留 APK 一种形态（LSPosed/Vector 模块）；历史 KSU 模块已移除，`SimPinAuto-KSU.zip` 为旧打包产物
- 仓库里的 `preview_*.png` 是 UI / 图标预览截图
