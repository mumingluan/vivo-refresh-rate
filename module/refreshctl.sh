#!/system/bin/sh
MODDIR=${0%/*}
DATA=/data/adb/vivo-refresh-rate
umask 077
mkdir -p "$DATA" || exit 1
# Serialize WebUI, action and boot invocations; lock releases on process death.
BB=/data/adb/ksu/bin/busybox
if [ "$VRR_LOCKED" != 1 ]; then
  exec "$BB" flock -n "$DATA/lock" env VRR_LOCKED=1 /system/bin/sh "$0" "$@"
fi
z=$(pidof zygote64 | cut -d ' ' -f 1)
[ -n "$z" ] || { echo 'Android 运行时尚未就绪' >&2; exit 1; }
# Late-loaded root may retain the bootstrap APEX namespace. Adopt the live one.
for kv in $(tr '\000' '\n' < "/proc/$z/environ"); do
  case "$kv" in ANDROID_*=*|BOOTCLASSPATH=*|DEX2OATBOOTCLASSPATH=*) export "$kv";; esac
done
export CLASSPATH="$MODDIR/refreshctl.jar:/system/framework/vivo-services.jar"
PROP=persist.rms.allow_dump
RESET=/data/adb/ksu/bin/resetprop
case "$1" in
  apply|restore|boot-apply)
    old=$(getprop "$PROP"); exists=0
    getprop | grep -q '^\[persist.rms.allow_dump\]:' && exists=1
    cleanup() {
      # Keep an allocated, disabled entry until reboot. Deleting it strands the
      # prop_info allocation; subsequent invocations would create more holes.
      if [ "$exists" = 1 ]; then "$RESET" -n "$PROP" "$old"; else "$RESET" -n "$PROP" false; fi
    }
    trap cleanup EXIT
    trap 'exit 130' INT
    trap 'exit 143' TERM HUP
    "$RESET" -n "$PROP" true || exit 1
    ;;
esac
nsenter -t "$z" -m -- /system/bin/app_process /system/bin com.axuan.refreshrate.RefreshCtl "$@"
exit $?
