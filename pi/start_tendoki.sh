#!/bin/bash
# Запускает TENDOKI: помощника (микрофон и голос) и браузер на весь экран.
T="$HOME/tendoki"
cd "$T" || exit 1

# экран не гаснет
xset s off 2>/dev/null; xset -dpms 2>/dev/null; xset s noblank 2>/dev/null

pkill -f tendoki_helper.py 2>/dev/null
BATT=""
[ -f "$T/battery_bus" ] && BATT="--battery-bus $(cat "$T/battery_bus")"
"$T/venv/bin/python" "$T/tendoki_helper.py" $BATT >> "$T/helper.log" 2>&1 &

for i in $(seq 1 40); do
  curl -s -o /dev/null http://localhost:8080/ && break
  sleep 1
done

command -v unclutter >/dev/null && unclutter -idle 1 &

BROWSER=$(command -v chromium || command -v chromium-browser)
if [ -z "$BROWSER" ]; then
  echo "Chromium не найден: запусти install.sh ещё раз" >> "$T/helper.log"
  exit 1
fi

exec "$BROWSER" --kiosk --noerrdialogs --disable-infobars --no-first-run \
  --disable-session-crashed-bubble --check-for-update-interval=31536000 \
  --autoplay-policy=no-user-gesture-required \
  "http://localhost:8080/index.html?pi=1"
