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
trap 'kill $FAKE 2>/dev/null || true' EXIT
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
adb exec-out screencap -p > "$OUT/dashboard.png"

# Second screen: all data
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || true
adb logcat -d > "$OUT/logcat.txt" || true

if [ "$ok" != 1 ]; then
  echo "Dashboard did not show the fake inverter data"
  grep -o 'text="[^"]*"' "$OUT/ui.xml" | head -80 || true
  exit 1
fi
echo "Dashboard OK"
grep -o 'text="[^"]*"' "$OUT/ui.xml" | grep -v 'text=""' | head -60
