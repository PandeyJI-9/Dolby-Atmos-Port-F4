#!/system/bin/sh
# One-time support link after the first boot following module installation.
(
  FLAG=/data/adb/lunaris-dolby/telegram-open-pending
  [ -f "$FLAG" ] || exit 0

  i=0
  while [ "$(getprop sys.boot_completed)" != "1" ] && [ "$i" -lt 90 ]; do
    sleep 2
    i=$((i + 1))
  done
  sleep 5

  # Consume the flag before opening so this never repeats on later boots.
  rm -f "$FLAG"

  if command -v am >/dev/null 2>&1; then
    am start -a android.intent.action.VIEW \
      -d "https://t.me/Extremeplus_Support" >/dev/null 2>&1 &
  fi
) &
