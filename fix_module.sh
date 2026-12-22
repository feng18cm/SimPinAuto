#!/system/bin/sh
# 临时：把 modules_update 的内容搬到 modules/simpin_auto 并去掉 update 标志
# adb shell su -c sh /sdcard/Download/fix_module.sh
set -e
SRC=/data/adb/modules_update/simpin_auto
DST=/data/adb/modules/simpin_auto
if [ ! -d "$SRC" ]; then
    echo "no staged module: $SRC"
    exit 1
fi
rm -rf "$DST"
mkdir -p "$DST"
cp -a "$SRC"/. "$DST"/
rm -f "$DST/update"
chown -R 0:0 "$DST"
chmod 755 "$DST"/post-fs-data.sh "$DST"/service.sh "$DST"/uninstall.sh "$DST"/pin_set.sh
chmod 644 "$DST"/module.prop
chmod 755 "$DST"/system "$DST"/system/priv-app "$DST"/system/priv-app/SimPinAuto
chmod 644 "$DST"/system/priv-app/SimPinAuto/SimPinAuto.apk
rm -rf "$SRC"
echo "fixed: $(ls $DST)"
