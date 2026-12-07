#!/usr/bin/env bash
# CI smoke test: run the debug APK on an emulator against the Python fake inverter and check the dashboard.
# Usage: android/tools/emulator_smoke.sh <debug.apk> <output dir>
set -euo pipefail
APK="$1"
OUT="$2"
mkdir -p "$OUT"
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"

python3 -I "$ROOT/android/tools/fake_inverter_server.py" solarman --host 0.0.0.0 --port 8899 --heartbeat > "$OUT/fake_inverter.log" 2>&1 &
FAKE=$!
python3 -I "$ROOT/android/tools/fake_home_assistant.py" --port 8123 > "$OUT/fake_home_assistant.log" 2>&1 &
FAKEHA=$!
trap 'kill $FAKE $FAKEHA 2>/dev/null || true' EXIT
sleep 2

adb install -r "$APK"
adb shell settings put system screen_off_timeout 600000 || true
adb shell input keyevent KEYCODE_WAKEUP || true
# 10.0.2.2 is the host machine seen from the emulator
adb shell am start -W -n com.energeticefficiency.fortis.debug/com.energeticefficiency.fortis.MainActivity \
  --es host 10.0.2.2 --es port 8899 --es serial 2712345678 --es kind SOLARMAN

ok=0
for i in $(seq 1 30); do
  sleep 3
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || continue
  adb pull /sdcard/ui.xml "$OUT/ui.xml" >/dev/null 2>&1 || continue
  if grep -q "AF6K-SLP" "$OUT/ui.xml" && grep -q "2,45 kW" "$OUT/ui.xml"; then ok=1; break; fi
done
sleep 2
adb exec-out screencap -p > "$OUT/casa-inverter-simulato.png"

if [ "$ok" != 1 ]; then
  adb logcat -d > "$OUT/logcat.txt" || true
  echo "Home screen did not show the fake inverter data"
  grep -o 'text="[^"]*"' "$OUT/ui.xml" | head -80 || true
  exit 1
fi
echo "Fake inverter OK"
grep -o 'text="[^"]*"' "$OUT/ui.xml" | grep -v 'text=""' | head -60

# Demo mode
adb shell am force-stop com.energeticefficiency.fortis.debug
adb shell am start -W -n com.energeticefficiency.fortis.debug/com.energeticefficiency.fortis.MainActivity --es demo 1
ok=0
for i in $(seq 1 20); do
  sleep 3
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || continue
  adb pull /sdcard/ui.xml "$OUT/ui-demo.xml" >/dev/null 2>&1 || continue
  if grep -q "FRT-6M-SLP" "$OUT/ui-demo.xml" && grep -q "Modalità demo" "$OUT/ui-demo.xml"; then ok=1; break; fi
done
sleep 2
adb exec-out screencap -p > "$OUT/casa-demo.png"
# scroll to the summary cards
size=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1)
sw=${size%x*}; sh=${size#*x}
adb shell input swipe $((sw / 2)) $((sh * 3 / 4)) $((sw / 2)) $((sh / 5)) 600 || true
sleep 1
adb exec-out screencap -p > "$OUT/casa-demo-schede.png"
# flow tab
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 && adb pull /sdcard/ui.xml "$OUT/ui-tabs.xml" >/dev/null 2>&1 || true
bounds=$(grep -o 'text="Flusso"[^>]*bounds="[^"]*"' "$OUT/ui-tabs.xml" | grep -o 'bounds="[^"]*"' | grep -o '[0-9]\+' | tr '\n' ' ' || true)
if [ -n "$bounds" ]; then
  set -- $bounds
  adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 ))
  sleep 2
  adb exec-out screencap -p > "$OUT/flusso-demo.png"
fi
adb logcat -d > "$OUT/logcat.txt" || true
if [ "$ok" != 1 ]; then
  echo "Demo mode did not show data"
  grep -o 'text="[^"]*"' "$OUT/ui-demo.xml" | head -80 || true
  exit 1
fi
echo "Demo OK"
grep -o 'text="[^"]*"' "$OUT/ui-demo.xml" | grep -v 'text=""' | head -60

# Home Assistant mode (fake HA REST API on the host)
adb shell am force-stop com.energeticefficiency.fortis.debug
adb shell am start -W -n com.energeticefficiency.fortis.debug/com.energeticefficiency.fortis.MainActivity \
  --es ha_url http://10.0.2.2:8123 --es ha_token test-token-1234567890abcdef
ok=0
for i in $(seq 1 20); do
  sleep 3
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || continue
  adb pull /sdcard/ui.xml "$OUT/ui-ha.xml" >/dev/null 2>&1 || continue
  if grep -q "Via Home Assistant" "$OUT/ui-ha.xml" && grep -q "3,12 kW" "$OUT/ui-ha.xml"; then ok=1; break; fi
done
sleep 1
adb exec-out screencap -p > "$OUT/casa-home-assistant.png"
adb logcat -d > "$OUT/logcat.txt" || true
if [ "$ok" != 1 ]; then
  echo "Home Assistant mode did not show data"
  grep -o 'text="[^"]*"' "$OUT/ui-ha.xml" | head -80 || true
  exit 1
fi
echo "Home Assistant OK"
grep -o 'text="[^"]*"' "$OUT/ui-ha.xml" | grep -v 'text=""' | head -40
