#!/system/bin/sh
# 设置 SIM PIN：
#   单卡：sh pin_set.sh 1234
#   双卡：sh pin_set.sh <卡1 PIN> <卡2 PIN>
# 写入 Settings.Global（SystemUI 可直接读取）+ 模块 pin.conf + 系统属性
MODDIR=${0%/*}
CFG="$MODDIR/pin.conf"
P0="$1"
P1="$2"

valid() {
    case "$1" in
        ""|*[!0-9]*) return 1 ;;
    esac
    [ ${#1} -ge 4 ] && [ ${#1} -le 8 ]
}

if ! valid "$P0"; then
    echo "用法: sh pin_set.sh <卡1 PIN 4~8位> [卡2 PIN]"
    exit 1
fi
if [ -n "$P1" ] && ! valid "$P1"; then
    echo "卡2 PIN 必须是 4~8 位纯数字"
    exit 1
fi

# 1) Settings.Global：SystemUI 读取的主通道
settings put global simpin_auto_pin_slot_0 "$P0"
settings put global simpin_auto_pin_slot_1 "$P1"
settings put global simpin_auto_pin "$P0"
settings put global simpin_auto_enabled 1

# 2) 模块目录 pin.conf 兜底
umask 077
if [ -n "$P1" ]; then
    printf 'PIN_SLOT_0=%s\nPIN_SLOT_1=%s\nPIN=%s\nENABLED=1\n' "$P0" "$P1" "$P0" > "$CFG"
else
    printf 'PIN_SLOT_0=%s\nPIN=%s\nENABLED=1\n' "$P0" "$P0" > "$CFG"
fi
chown root:root "$CFG" 2>/dev/null
chmod 600 "$CFG"

# 3) 系统属性兜底
setprop persist.sys.simpin.pin "$P0"
setprop persist.sys.simpin.enabled 1

echo "OK: 卡1 PIN 长度 ${#P0}, 卡2 $([ -n "$P1" ] && echo "长度 ${#P1}" || echo 未设置)"
echo "已写入 Settings.Global: simpin_auto_pin_slot_0/1, simpin_auto_pin"
