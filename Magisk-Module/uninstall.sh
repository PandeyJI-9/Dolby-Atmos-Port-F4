#!/system/bin/sh
# Restore the stock vendor file when the module is uninstalled.
TARGET=/vendor/etc/dolby/dax-default.xml
[ -d /data/adb/lunaris-dolby ] || exit 0
if grep -qF " $TARGET " /proc/mounts 2>/dev/null; then
    umount "$TARGET" 2>/dev/null
fi
rm -rf /data/adb/lunaris-dolby 2>/dev/null
