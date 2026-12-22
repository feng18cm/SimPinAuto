#!/system/bin/sh
# KernelSU late_start service：确保 Xposed 模块 APK 已安装
MODDIR=${0%/*}
LOG="$MODDIR/service.log"
APK="$MODDIR/system/priv-app/SimPinAuto/SimPinAuto.apk"

i=0
while [ "$(getprop sys.boot_completed)" != "1" ] && [ $i -lt 120 ]; do
    sleep 2
    i=$((i + 1))
done
sleep 5

echo "--- $(date) boot_completed=$(getprop sys.boot_completed)" >> "$LOG"

if [ ! -f "$APK" ]; then
    echo "apk missing: $APK" >> "$LOG"
    exit 0
fi

if pm list packages 2>/dev/null | grep -q '^package:com.ai.simpinauto$'; then
    echo "package present (system overlay)" >> "$LOG"
else
    echo "installing from $APK" >> "$LOG"
    pm install -r -d "$APK" >> "$LOG" 2>&1
    echo "install exit=$?" >> "$LOG"
fi

echo "done" >> "$LOG"
