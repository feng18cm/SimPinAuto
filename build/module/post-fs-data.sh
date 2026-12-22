#!/system/bin/sh
# KernelSU post-fs-data：开机最早阶段把 SIM PIN 自动解锁模块安装成系统应用
MODDIR=${0%/*}
LOG="$MODDIR/install.log"
APK="$MODDIR/system/priv-app/SimPinAuto/SimPinAuto.apk"
PKG="com.ai.simpinauto"

# 等包管理服务就绪（最多 60 秒）
i=0
while [ "$(getprop sys.boot_completed)" != "1" ] && [ $i -lt 60 ]; do
    sleep 1
    i=$((i + 1))
done
# 再等 3 秒确保 PackageManager 可接受安装
sleep 3

echo "--- $(date) boot_completed=$(getprop sys.boot_completed) ---" >> "$LOG"

if [ ! -f "$APK" ]; then
    echo "APK missing: $APK" >> "$LOG"
    exit 0
fi

if pm list packages 2>/dev/null | grep -q "^package:$PKG$"; then
    echo "already installed: $PKG" >> "$LOG"
else
    echo "installing $APK" >> "$LOG"
    pm install -r -d -g "$APK" >> "$LOG" 2>&1
    echo "install exit=$?" >> "$LOG"
fi

# 写入默认 pin 配置（若不存在）
CFG="$MODDIR/pin.conf"
if [ ! -f "$CFG" ]; then
    echo "# 写入 PIN=1234 后执行: su -c 'sh /data/adb/modules/simpin_auto/pin_set.sh 1234'" > "$CFG"
    echo "PIN=" >> "$CFG"
    echo "ENABLED=1" >> "$CFG"
fi

echo "done" >> "$LOG"
