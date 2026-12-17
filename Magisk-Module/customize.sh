#!/system/bin/sh
# Sourced by the Magisk/KernelSU module installer.

if ! command -v ui_print >/dev/null 2>&1; then
  ui_print() { echo "$1"; }
fi

ui_print " "
ui_print "=================================================="
ui_print "          Lunaris Dolby dax Selector"
ui_print "          Maintained by PandeyJi-9"
ui_print "--------------------------------------------------"
ui_print " GitHub    : PandeyJi-9"
ui_print " Telegram  : @pandey_ji_8"
ui_print " Support   : https://t.me/Extremeplus_Support"
ui_print " Credit    : Lunaris AOSP (original project)"
ui_print "=================================================="
ui_print " "
ui_print "- Installing optional dax-default.xml selector"
ui_print "- Stock dax blobs and audio_effects.xml are untouched"
ui_print "- A valid SHA-256 check is required before mounting"
ui_print " "
ui_print "--------------------------------------------------"
ui_print " Installation complete."
ui_print " The support link will open once after the next reboot."
ui_print " To cancel it, delete:"
ui_print " /data/adb/lunaris-dolby/telegram-open-pending"
ui_print "=================================================="
ui_print " "

# Ask service.sh to open the support link once, after Android has booted.
mkdir -p /data/adb/lunaris-dolby
rm -f /data/adb/lunaris-dolby/telegram-open-pending
: > /data/adb/lunaris-dolby/telegram-open-pending
