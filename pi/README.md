# TENDOKI на Orange Pi 🦊

Настоящая колонка: Orange Pi Zero 3 + экран + колонки + микрофон.

## Что нужно заранее
1. На ноуте запиши систему **Armbian с рабочим столом** (для Orange Pi Zero 3) на microSD программой **balenaEtcher**.
2. Вставь карту в плату, подключи экран, клавиатуру, мышку, колонки и микрофон, включи.
3. Подключи Wi-Fi.

## Установка (одна команда за другой, в Терминале)
```
sudo apt install -y git
git clone https://github.com/lexayasinskiy2016-afk/tendoki-android.git
bash tendoki-android/pi/install.sh
sudo reboot
```
Через 30–40 секунд после включения появится лиса. Скажи: **«колонка, привет!»**

## Как это работает
- `tendoki_helper.py` — слушает микрофон без интернета (Vosk) и ждёт «колонка» или «тендоки», говорит голосом (RHVoice), отдаёт страницу TENDOKI.
- `start_tendoki.sh` — запускает помощника и браузер на весь экран.
- Страница TENDOKI та же, что на компе (`pc/TENDOKI_PC.html`).

## Обновить
```
bash tendoki-android/pi/update.sh
sudo reboot
```

## Если что-то не работает
Посмотри журнал: `cat ~/tendoki/helper.log` и пришли фото экрана.
