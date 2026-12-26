#!/system/bin/sh
MODDIR=${0%/*}
DATA=/data/adb/vivo-refresh-rate
if [ -f "$MODDIR/disable" ] || [ -f "$MODDIR/remove" ]; then exit 0; fi
[ -s "$DATA/apps.json" ] || exit 0
if [ "$VRR_BOOT_LOCKED" != 1 ]; then
  exec /data/adb/ksu/bin/busybox flock -n "$DATA/startup.lock" env VRR_BOOT_LOCKED=1 /system/bin/sh "$0"
fi
date > "$DATA/last-apply.log"
/system/bin/sh "$MODDIR/refreshctl.sh" boot-apply >> "$DATA/last-apply.log" 2>&1
status=$?
date >> "$DATA/last-apply.log"
exit "$status"
