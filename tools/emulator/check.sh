#!/usr/bin/env bash
# Runs on the CI emulator. For each screen and home mode: open home upright, turn it sideways, try to move
# an icon while sideways, turn it upright again, then open it cold while sideways. Saves a screenshot at
# every step and checks that the saved upright layout (home_items) is exactly the same afterwards.
set -u
PKG=com.monodot.launcher
APK=app/build/outputs/apk/release/app-release.apk
OUT=emu-out
mkdir -p "$OUT"
adb wait-for-device
adb root >/dev/null 2>&1; sleep 4; adb wait-for-device
adb install -r "$APK" || exit 1
adb shell cmd package set-home-activity "$PKG/.MainActivity"
# The emulator's own launcher would otherwise get in the way (and stop responding).
adb shell pm disable-user --user 0 com.google.android.apps.nexuslauncher >/dev/null 2>&1
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 0
adb shell cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER \
  | tr -d '\r' | grep -E '^ *[a-zA-Z0-9_.]+/[a-zA-Z0-9_.$]+ *$' | sed 's/^ *//; s/ *$//' | grep -v "^$PKG/" > "$OUT/activities.txt"
echo "Launcher activities: $(wc -l < "$OUT/activities.txt")"

shot() { adb exec-out screencap -p > "$OUT/$1.png"; }
dump() { adb shell "cat /data/data/$PKG/shared_prefs/monodot.xml" > "$OUT/$1.xml"; }
items() { python3 tools/emulator/layout.py items "$OUT/$1.xml"; }
rot() {
  adb shell wm user-rotation lock "$1" >/dev/null 2>&1 || adb shell settings put system user_rotation "$1"
  sleep 6
  echo "  rotation now: $(adb shell dumpsys window displays | tr -d '\r' | grep -o 'mCurrentRotation=[^ ]*' | head -1)"
}
home() { adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.HOME >/dev/null; sleep 7; }
seed() {
  adb shell am force-stop "$PKG"
  python3 tools/emulator/layout.py prefs "$OUT/activities.txt" "$1" > "$OUT/seed.xml"
  adb push "$OUT/seed.xml" /data/local/tmp/monodot.xml >/dev/null
  adb shell "D=/data/data/$PKG; U=\$(stat -c %u \$D); mkdir -p \$D/shared_prefs; cp /data/local/tmp/monodot.xml \$D/shared_prefs/monodot.xml; chown -R \$U:\$U \$D/shared_prefs; chmod 771 \$D/shared_prefs; chmod 660 \$D/shared_prefs/monodot.xml; restorecon -R \$D/shared_prefs"
}
same() {
  echo "  $1: $(items "$1" | cut -c1-160)"
  echo "  $2: $(items "$2" | cut -c1-160)"
  if [ "$(items "$1")" = "$(items "$2")" ]; then echo "SAME   $3"; else echo "DIFF   $3"; diff <(items "$1" | tr ',' '\n') <(items "$2" | tr ',' '\n') | head -20; FAIL=1; fi
}

FAIL=0
run_case() {
  local name=$1 size=$2 dens=$3 mode=$4
  echo "=== $name ($size @$dens, $mode)"
  adb logcat -c -b crash 2>/dev/null
  adb shell wm size "$size"; adb shell wm density "$dens"
  rot 0
  seed "$mode"
  home
  sleep 6
  dump "$name-0-seeded"
  shot "$name-1-upright"
  dump "$name-1-upright"
  rot 1
  shot "$name-2-sideways"
  dump "$name-2-sideways"
  rot 0
  shot "$name-3-upright-again"
  dump "$name-3-upright-again"
  # Turn again, then hold an icon and drag it while sideways. Nothing may change.
  rot 1
  read -r W H < <(adb shell wm size | tr -d '\r' | awk -F'[ x]' '/Override/{print $3, $4}')
  adb shell input swipe $((H * 30 / 100)) $((W * 60 / 100)) $((H * 55 / 100)) $((W * 40 / 100)) 2500 &
  sleep 2; shot "$name-4a-sideways-while-dragging"; wait
  sleep 3
  shot "$name-4-sideways-after-drag"
  dump "$name-4-sideways-after-drag"
  adb shell input keyevent KEYCODE_BACK; sleep 2
  dump "$name-4b-sideways-after-back"
  rot 0
  shot "$name-5-upright-after-drag"
  dump "$name-5-upright-after-drag"
  # Cold start while sideways.
  adb shell am force-stop "$PKG"
  rot 1
  home
  shot "$name-6-sideways-cold"
  rot 0
  dump "$name-7-upright-after-cold"
  shot "$name-7-upright-after-cold"
  adb logcat -d -b crash > "$OUT/$name-crashes.txt" 2>/dev/null
  if grep -q "$PKG" "$OUT/$name-crashes.txt"; then echo "CRASH  $name"; grep -m1 -A12 "FATAL EXCEPTION" "$OUT/$name-crashes.txt"; FAIL=1; else echo "NO CRASH $name"; fi
  same "$name-1-upright" "$name-2-sideways" "$name: upright -> sideways"
  same "$name-1-upright" "$name-3-upright-again" "$name: back upright"
  same "$name-1-upright" "$name-4-sideways-after-drag" "$name: drag while sideways"
  same "$name-1-upright" "$name-4b-sideways-after-back" "$name: back key while sideways"
  same "$name-1-upright" "$name-5-upright-after-drag" "$name: upright after the drag"
  same "$name-1-upright" "$name-7-upright-after-cold" "$name: cold start sideways, then upright"
}

run_case phone-drawer   1177x2576 450 drawer
run_case phone-homeonly 1177x2576 450 homeonly
run_case tablet-drawer  1600x2560 320 drawer
run_case tablet-homeonly 1600x2560 320 homeonly
adb shell wm size reset; adb shell wm density reset
echo "RESULT: $([ $FAIL = 0 ] && echo ALL SAME || echo SOME DIFFERENT)" | tee "$OUT/result.txt"
exit 0
