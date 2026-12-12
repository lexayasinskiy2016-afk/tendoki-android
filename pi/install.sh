#!/bin/bash
# Установка TENDOKI на Orange Pi (Armbian или Debian с рабочим столом).
# Запуск:  bash install.sh   (без sudo; пароль система спросит сама)
set -e

if [ "$(id -u)" = "0" ]; then
  echo "Запусти без sudo:  bash install.sh"
  exit 1
fi

DIR="$(cd "$(dirname "$0")" && pwd)"
T="$HOME/tendoki"

echo "== 1/6 Обновляю список программ"
sudo apt-get update

echo "== 2/6 Ставлю программы"
sudo apt-get install -y python3 python3-venv python3-pip alsa-utils curl unzip unclutter x11-xserver-utils
sudo apt-get install -y chromium || sudo apt-get install -y chromium-browser

echo "== 3/6 Ставлю голос"
if sudo apt-get install -y rhvoice rhvoice-russian; then
  echo "Голос RHVoice установлен"
elif sudo apt-get install -y rhvoice; then
  echo "Голос RHVoice установлен"
else
  echo "RHVoice не нашёлся, ставлю голос попроще: espeak-ng"
  sudo apt-get install -y espeak-ng
fi

echo "== 4/6 Копирую TENDOKI"
mkdir -p "$T/www"
cp "$DIR/tendoki_helper.py" "$DIR/start_tendoki.sh" "$T/"
chmod +x "$T/start_tendoki.sh"
python3 "$DIR/make_page.py" "$DIR/../pc/TENDOKI_PC.html" "$DIR/pi_bridge.html" "$T/www/index.html"

echo "== 5/6 Ставлю распознавание речи (Vosk)"
[ -d "$T/venv" ] || python3 -m venv "$T/venv"
"$T/venv/bin/pip" install --upgrade pip
"$T/venv/bin/pip" install vosk smbus2
if [ ! -d "$T/model" ]; then
  curl -L -o /tmp/vosk-ru.zip https://alphacephei.com/vosk/models/vosk-model-small-ru-0.22.zip
  unzip -q /tmp/vosk-ru.zip -d "$T"
  mv "$T/vosk-model-small-ru-0.22" "$T/model"
  rm -f /tmp/vosk-ru.zip
fi

echo "== 6/6 Включаю автозапуск"
mkdir -p "$HOME/.config/autostart"
cat > "$HOME/.config/autostart/tendoki.desktop" <<EOF
[Desktop Entry]
Type=Application
Name=TENDOKI
Exec=$T/start_tendoki.sh
X-GNOME-Autostart-enabled=true
EOF

echo
echo "Готово! Перезагрузи плату командой:  sudo reboot"
echo "Через 30–40 секунд после включения появится лиса. Скажи: «колонка, привет!»"
