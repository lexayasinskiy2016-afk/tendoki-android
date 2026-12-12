#!/usr/bin/env python3
"""TENDOKI helper for Orange Pi (NARLOW).

What it does:
  * serves the TENDOKI page from ~/tendoki/www on http://localhost:8080
  * always listens to the microphone with Vosk (offline, Russian) and waits
    for the wake word "колонка" / "тендоки"
  * sends what it heard to the page (Server-Sent Events on /events)
  * speaks the page's answers with RHVoice (or espeak-ng) on POST /say

Only the Python standard library plus the `vosk` package is used.
Run with --test to try it without a microphone (POST /test-utt sends a phrase).
"""
import argparse
import json
import os
import queue
import re
import shutil
import subprocess
import threading
import time
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer

HOME = os.path.expanduser("~/tendoki")
WWW = os.path.join(HOME, "www")
MODEL = os.path.join(HOME, "model")

# Vosk does not know the word "тендоки", so it hears it as "тень доки", "тендо ки" and so on.
WAKE = re.compile(r"(?:^|\s)(?:эй\s+)?(колонк\w*|т[еэ]нь?\s?д[оа]\s?к\w*|т[еэ]ндо\w*|тинд[оа]\w*)\s*(.*)$")

clients = []            # one queue per open page
clients_lock = threading.Lock()
speaking = threading.Event()
tts_proc = None
tts_lock = threading.Lock()
log_lock = threading.Lock()


def log(*a):
    with log_lock:
        print(time.strftime("%H:%M:%S"), *a, flush=True)


def push(event):
    data = json.dumps(event, ensure_ascii=False)
    with clients_lock:
        for q in list(clients):
            try:
                q.put_nowait(data)
            except queue.Full:
                pass


def handle_utterance(text):
    text = " ".join(text.lower().split())
    if not text:
        return
    m = WAKE.search(text)
    ev = {"type": "final", "text": text, "wake": bool(m), "cmd": (m.group(2).strip() if m else "")}
    log("heard:", text, "(wake)" if m else "")
    push(ev)


# ---------- voice ----------
def tts_command(text, rate):
    if shutil.which("RHVoice-test"):
        return ["RHVoice-test", "-p", "anna"], text
    if shutil.which("espeak-ng"):
        speed = str(int(150 * max(0.6, min(1.6, rate))))
        return ["espeak-ng", "-v", "ru", "-s", speed, text], None
    if shutil.which("spd-say"):
        return ["spd-say", "-w", "-l", "ru", text], None
    return None, None


def speak(text, rate=1.0, test=False):
    global tts_proc
    text = text.strip()
    if not text:
        return
    speaking.set()
    try:
        if test:
            log("say:", text)
            time.sleep(min(4.0, 0.03 * len(text)))
            return
        cmd, stdin_text = tts_command(text, rate)
        if not cmd:
            log("no voice program installed (RHVoice or espeak-ng)")
            return
        with tts_lock:
            tts_proc = subprocess.Popen(cmd, stdin=subprocess.PIPE if stdin_text else None,
                                        stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            proc = tts_proc
        if stdin_text:
            try:
                proc.communicate(stdin_text.encode("utf-8"), timeout=60)
            except subprocess.TimeoutExpired:
                proc.kill()
        else:
            try:
                proc.wait(timeout=60)
            except subprocess.TimeoutExpired:
                proc.kill()
    finally:
        time.sleep(0.3)        # do not hear our own last word
        speaking.clear()


def stop_speaking():
    with tts_lock:
        if tts_proc and tts_proc.poll() is None:
            tts_proc.kill()


# ---------- microphone ----------
def listen_loop():
    try:
        from vosk import KaldiRecognizer, Model, SetLogLevel
    except ImportError:
        log("vosk is not installed: run install.sh again")
        return
    if not os.path.isdir(MODEL):
        log("no speech model in", MODEL, ": run install.sh again")
        return
    SetLogLevel(-1)
    model = Model(MODEL)
    while True:
        rec = KaldiRecognizer(model, 16000)
        proc = subprocess.Popen(["arecord", "-q", "-f", "S16_LE", "-r", "16000", "-c", "1", "-t", "raw"],
                                stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)
        log("microphone on")
        last_partial = ""
        was_speaking = False
        try:
            while True:
                data = proc.stdout.read(4000)
                if not data:
                    break
                if speaking.is_set():
                    was_speaking = True
                    continue
                if was_speaking:          # forget what was heard while TENDOKI talked
                    rec.Reset()
                    was_speaking = False
                    last_partial = ""
                if rec.AcceptWaveform(data):
                    text = json.loads(rec.Result()).get("text", "")
                    last_partial = ""
                    handle_utterance(text)
                else:
                    part = json.loads(rec.PartialResult()).get("partial", "")
                    if part and part != last_partial:
                        last_partial = part
                        push({"type": "partial", "text": part})
        finally:
            proc.kill()
        log("microphone stopped, restarting in 2 s")
        time.sleep(2)



# ---------- battery (optional INA219 sensor on I2C, address 0x40) ----------
# One Li-ion cell: 4.2 V full, about 3.3 V empty (under load).
CELL = [(4.15, 100), (4.05, 90), (3.95, 80), (3.87, 70), (3.80, 60), (3.75, 50),
        (3.71, 40), (3.67, 30), (3.62, 20), (3.55, 10), (3.45, 5), (3.30, 0)]


def volts_to_pct(v):
    if v >= CELL[0][0]:
        return 100
    for (v1, p1), (v2, p2) in zip(CELL, CELL[1:]):
        if v >= v2:
            return int(round(p2 + (p1 - p2) * (v - v2) / (v1 - v2)))
    return 0


def battery_loop(bus_no, addr=0x40):
    try:
        from smbus2 import SMBus
    except ImportError:
        log("smbus2 is not installed: battery check is off")
        return
    try:
        bus = SMBus(bus_no)
    except OSError as e:
        log("battery sensor not reachable:", e)
        return

    def word(reg):
        raw = bus.read_word_data(addr, reg)
        return ((raw & 0xFF) << 8) | (raw >> 8)      # INA219 sends the high byte first

    hist = []
    trend = []
    last = None
    while True:
        try:
            volts = (word(0x02) >> 3) * 0.004            # bus voltage register, 4 mV per step
            shunt = word(0x01)
            if shunt & 0x8000:
                shunt -= 1 << 16
            shunt_mv = shunt * 0.01                       # shunt voltage register, 10 uV per step
        except OSError as e:
            log("battery read failed:", e)
            time.sleep(30)
            continue
        hist.append(volts)
        hist = hist[-6:]
        v = sum(hist) / len(hist)
        # Current flows into the battery while charging; wire the sensor so that
        # charging gives a negative shunt voltage (swap VIN+ and VIN- if it is the other way).
        # If the sensor only measures voltage (no wire cut, shunt reads about 0),
        # charging is noticed by the voltage going up over the last few minutes.
        trend.append(volts)
        trend[:] = trend[-15:]
        rising = len(trend) >= 10 and (sum(trend[-3:]) / 3 - sum(trend[:3]) / 3) > 0.03
        charging = shunt_mv < -0.5 or rising or volts > 4.17
        state = {"type": "battery", "pct": volts_to_pct(v), "volts": round(v, 2), "charging": charging}
        if last is None or state["pct"] != last["pct"] or state["charging"] != last["charging"]:
            log("battery:", state)
            last = state
        push(state)
        time.sleep(20)


# ---------- web server ----------
class Handler(SimpleHTTPRequestHandler):
    test_mode = False

    def __init__(self, *a, **kw):
        super().__init__(*a, directory=WWW, **kw)

    def log_message(self, *a):
        pass

    def end_headers(self):
        self.send_header("Cache-Control", "no-store")
        super().end_headers()

    def _body(self):
        n = int(self.headers.get("Content-Length") or 0)
        if n > 100_000:
            return {}
        try:
            return json.loads(self.rfile.read(n) or b"{}")
        except ValueError:
            return {}

    def _ok(self, obj=None):
        raw = json.dumps(obj or {"ok": True}).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(raw)))
        self.end_headers()
        self.wfile.write(raw)

    def do_GET(self):
        if self.path.startswith("/events"):
            q = queue.Queue(maxsize=100)
            with clients_lock:
                clients.append(q)
            self.send_response(200)
            self.send_header("Content-Type", "text/event-stream")
            self.end_headers()
            try:
                while True:
                    try:
                        msg = q.get(timeout=15)
                        self.wfile.write(("data: " + msg + "\n\n").encode("utf-8"))
                    except queue.Empty:
                        self.wfile.write(b": ping\n\n")
                    self.wfile.flush()
            except (BrokenPipeError, ConnectionResetError, OSError):
                pass
            finally:
                with clients_lock:
                    if q in clients:
                        clients.remove(q)
            return
        if self.path in ("/", ""):
            self.path = "/index.html"
        return super().do_GET()

    def do_POST(self):
        if self.client_address[0] not in ("127.0.0.1", "::1"):
            self.send_error(403)
            return
        if self.path == "/say":
            b = self._body()
            speak(str(b.get("text", ""))[:2000], float(b.get("rate") or 1), self.test_mode)
            return self._ok()
        if self.path == "/stop-say":
            stop_speaking()
            return self._ok()
        if self.path == "/test-battery" and self.test_mode:
            b = self._body()
            push({"type": "battery", "pct": int(b.get("pct", 50)), "charging": bool(b.get("charging"))})
            return self._ok()
        if self.path == "/test-utt" and self.test_mode:
            handle_utterance(str(self._body().get("text", "")))
            return self._ok()
        self.send_error(404)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--port", type=int, default=8080)
    ap.add_argument("--test", action="store_true", help="no microphone, no voice; POST /test-utt")
    ap.add_argument("--battery-bus", type=int, default=None,
                    help="I2C bus number of an INA219 battery sensor (leave out if there is no battery)")
    args = ap.parse_args()
    Handler.test_mode = args.test
    if not args.test:
        threading.Thread(target=listen_loop, daemon=True).start()
    if args.battery_bus is not None:
        threading.Thread(target=battery_loop, args=(args.battery_bus,), daemon=True).start()
    srv = ThreadingHTTPServer(("127.0.0.1", args.port), Handler)
    srv.daemon_threads = True
    log("TENDOKI helper on http://localhost:%d" % args.port)
    srv.serve_forever()


if __name__ == "__main__":
    main()
