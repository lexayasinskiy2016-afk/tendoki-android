#!/bin/bash
# Обновляет TENDOKI до новой версии с GitHub.
set -e
DIR="$(cd "$(dirname "$0")" && pwd)"
T="$HOME/tendoki"
git -C "$DIR/.." pull
cp "$DIR/tendoki_helper.py" "$DIR/start_tendoki.sh" "$T/"
chmod +x "$T/start_tendoki.sh"
python3 "$DIR/make_page.py" "$DIR/../pc/TENDOKI_PC.html" "$DIR/pi_bridge.html" "$T/www/index.html"
echo "Обновлено! Перезагрузи плату:  sudo reboot"
