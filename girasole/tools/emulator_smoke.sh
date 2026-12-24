#!/usr/bin/env bash
# CI test: run the debug APK on an emulator against the simulated logger and weather service.
# Usage: girasole/tools/emulator_smoke.sh <debug.apk> <output dir>
set -euo pipefail
APK="$1"
OUT="$2"
mkdir -p "$OUT"
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
PKG=com.energeticefficiency.girasole.debug
WEATHER=http://10.0.2.2:8124
ACT="$PKG/com.energeticefficiency.girasole.MainActivity"

python3 -I "$ROOT/android/tools/fake_inverter_server.py" solarman --host 0.0.0.0 --port 8899 --heartbeat > "$OUT/logger.log" 2>&1 &
P1=$!
python3 -I "$ROOT/girasole/tools/fake_weather.py" --port 8124 > "$OUT/weather.log" 2>&1 &
P2=$!
trap 'kill $P1 $P2 2>/dev/null || true; adb logcat -d > "$OUT/logcat.txt" || true' EXIT
sleep 2

dump() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 && adb pull /sdcard/ui.xml "$OUT/ui.xml" >/dev/null 2>&1; }
shot() { sleep 1; adb exec-out screencap -p > "$OUT/$1.png"; }
# wait_for <text>...: every text must be on the screen at the same time
wait_for() {
  local t ok
  for _ in $(seq 1 25); do
    if dump; then
      ok=1
      for t in "$@"; do grep -qF "$t" "$OUT/ui.xml" || ok=0; done
      if [ "$ok" = 1 ]; then echo "OK: $*"; return 0; fi
    fi
    sleep 2
  done
  echo "FAILED, not on screen: $*"
  grep -o 'text="[^"]*"' "$OUT/ui.xml" | grep -v 'text=""' | head -80 || true
  shot fallito
  return 1
}
tap() {
  dump
  local b
  b=$(grep -o "text=\"$1\"[^>]*bounds=\"[^\"]*\"" "$OUT/ui.xml" | head -1 | grep -o 'bounds="[^"]*"' | grep -o '[0-9]\+' | tr '\n' ' ')
  [ -n "$b" ] || { echo "not found: $1"; return 1; }
  set -- $b
  adb shell input tap $((($1 + $3) / 2)) $((($2 + $4) / 2))
}
start() {
  adb shell am force-stop "$PKG"
  adb shell am start -W -n "$ACT" --es weather "$WEATHER" "$@"
}

adb install -r "$APK"
adb shell settings put system screen_off_timeout 600000 || true
adb shell input keyevent KEYCODE_WAKEUP || true

# First start: registration screen
start
wait_for "Registra il tuo impianto" "Numero di serie del logger"
shot registrazione

# Logger on the home network (10.0.2.2 is the host machine)
start --es host 10.0.2.2 --es serial 2712345678
wait_for "In casa ·" "Sole 2,45 kW" "Casa 1,53 kW" "13°"
shot impianto-logger

# Home address not reachable: the app switches to the remote address by itself
start --es host 10.0.2.2 --es serial 2712345678 --es remote_host 10.0.2.2 --es remote_port 8899
wait_for "In casa ·" "2,45 kW"
start --es host 192.0.2.1 --es serial 2712345678 --es remote_host 10.0.2.2 --es remote_port 8899
wait_for "Da remoto ·" "2,45 kW"
shot impianto-da-remoto

# Simulated data, every tab
start --es demo 1
wait_for "Demo · dati simulati" "Produzione"
shot impianto-demo
size=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1)
adb shell input swipe $((${size%x*} / 2)) $((${size#*x} * 3 / 4)) $((${size%x*} / 2)) $((${size#*x} / 5)) 600
sleep 1
tap "Batteria"
wait_for "Caricata" "Scaricata"
shot impianto-demo-batteria
tap "Grafici"
wait_for "Produzione e consumo" "Medie di 5 minuti"
shot grafici-giorno
tap "Mese"
wait_for "Produzione e consumo (kWh)"
shot grafici-mese
tap "Meteo"
wait_for "Produzione prevista oggi" "Quasi sereno"
shot meteo
tap "Inverter"
wait_for "FRT-6M-SLP" "Fotovoltaico"
shot inverter
tap "Allarmi"
wait_for "elenco mostra la situazione"
shot allarmi

# Night scene
WEATHER=http://10.0.2.2:8124/night start --es demo 1
wait_for "Demo · dati simulati" "13°"
shot impianto-notte

if adb logcat -d | grep -q "FATAL EXCEPTION"; then echo "The app crashed"; exit 1; fi
