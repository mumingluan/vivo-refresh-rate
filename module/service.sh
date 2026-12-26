#!/system/bin/sh
MODDIR=${0%/*}
[ -s /data/adb/vivo-refresh-rate/apps.json ] || exit 0
# Boot-completed owns the bounded startup reconciliation. service.sh is kept as
# an explicit entry for root implementations that invoke only late_start.
exec /system/bin/sh "$MODDIR/boot-completed.sh"
