#!/usr/bin/env bash
# Runs on the CI emulator. For each screen and home mode: open home upright, turn it sideways, try to move
# an icon while sideways, turn it upright again, then open it cold while sideways. Saves a screenshot at
# every step and checks that the saved upright layout (home_items) is exactly the same afterwards.
set -u
PKG=com.monodot.launcher
APK=app/build/outputs/apk/release/app-release.apk
TIRAI_APK=tools/emulator/tirai-standin/build/outputs/apk/debug/tirai-standin-debug.apk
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

shot() { echo "  shot $1 at $(adb shell date +%T | tr -d '\r')"; adb exec-out screencap -p > "$OUT/$1.png"; }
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
  python3 tools/emulator/layout.py prefs "$OUT/activities.txt" "$@" > "$OUT/seed.xml"
  adb push "$OUT/seed.xml" /data/local/tmp/monodot.xml >/dev/null
  adb shell "D=/data/data/$PKG; U=\$(stat -c %u \$D); mkdir -p \$D/shared_prefs; cp /data/local/tmp/monodot.xml \$D/shared_prefs/monodot.xml; chown -R \$U:\$U \$D/shared_prefs; chmod 771 \$D/shared_prefs; chmod 660 \$D/shared_prefs/monodot.xml; restorecon -R \$D/shared_prefs"
}
same() {
  echo "  $1: $(items "$1" | cut -c1-160)"
  echo "  $2: $(items "$2" | cut -c1-160)"
  if [ "$(items "$1")" = "$(items "$2")" ]; then echo "SAME   $3"; else echo "DIFF   $3"; diff <(items "$1" | tr ',' '\n') <(items "$2" | tr ',' '\n') | head -20; FAIL=1; fi
}

# Where the camera notch or hole is, and whether anything Monodot draws that can be tapped sits under it.
# uiautomator lists Monodot's tappable things (apps, widgets, buttons) with their bounds.
notch() {
  adb shell dumpsys window displays | tr -d '\r' > "$OUT/$1-window.txt"
  if adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; then
    adb shell cat /sdcard/ui.xml > "$OUT/$1-ui.xml"
    local r; r=$(python3 tools/emulator/layout.py notch "$OUT/$1-window.txt" "$OUT/$1-ui.xml")
    echo "NOTCH  $1: $r"
    case "$r" in *OVERLAP*) FAIL=1;; esac
  else
    echo "NOTCH  $1: could not read the screen's elements"
  fi
}
cutout() {
  for o in tall hole corner double waterfall; do adb shell cmd overlay disable --user 0 com.android.internal.display.cutout.emulation.$o >/dev/null 2>&1; done
  [ "$1" != none ] && adb shell cmd overlay enable --user 0 com.android.internal.display.cutout.emulation.$1
  sleep 4
}

# Opens the app drawer with a swipe up, trying a few swipe shapes until the drawer's search shows.
# $1 is the screen width and $2 its height as it is turned now.
drawer_open() {
  local w=$1 h=$2
  is_open() { adb shell uiautomator dump /sdcard/d.xml >/dev/null 2>&1 && adb shell cat /sdcard/d.xml | grep -q 'class="android.widget.EditText" package="com.monodot.launcher"'; }
  # Builds from 3.1.14 on open it on request; older ones need a swipe.
  adb shell am start -a android.intent.action.MAIN -c android.intent.category.HOME --ez com.monodot.launcher.OPEN_DRAWER true >/dev/null 2>&1
  sleep 3
  if is_open; then echo "  drawer open (asked)"; return 0; fi
  for spec in "60 15 250" "70 20 400" "85 25 180" "50 10 600"; do
    set -- $spec
    adb shell input swipe $((w / 2)) $((h * $1 / 100)) $((w / 2)) $((h * $2 / 100)) $3
    sleep 3
    if adb shell uiautomator dump /sdcard/d.xml >/dev/null 2>&1 && adb shell cat /sdcard/d.xml | grep -q 'class="android.widget.EditText" package="com.monodot.launcher"'; then
      echo "  drawer open (swipe $spec)"; return 0
    fi
  done
  echo "DRAWER did not open"; FAIL=1; return 1
}

FAIL=0
run_case() {
  local name=$1 size=$2 dens=$3 mode=$4 cut=${5:-none}
  echo "=== $name ($size @$dens, $mode, cutout $cut) $(adb shell date +%T | tr -d '\r')"
  adb logcat -c -b crash 2>/dev/null
  if [ "$size" = reset ]; then adb shell wm size reset; adb shell wm density reset; else adb shell wm size "$size"; adb shell wm density "$dens"; fi
  cutout "$cut"
  rot 0
  seed "$mode"
  home
  sleep 6
  dump "$name-0-seeded"
  shot "$name-1-upright"
  dump "$name-1-upright"
  notch "$name-1-upright"
  rot 1
  shot "$name-2-sideways"
  dump "$name-2-sideways"
  notch "$name-2-sideways"
  rot 0
  shot "$name-3-upright-again"
  dump "$name-3-upright-again"
  # The other way round: the notch ends up on the other side.
  rot 3
  shot "$name-3b-sideways-other-way"
  dump "$name-3b-sideways-other-way"
  notch "$name-3b-sideways-other-way"
  # Screen size in its upright shape (W across, H down), from the override or the physical size.
  read -r W0 H0 < <(adb shell wm size | tr -d '\r' | awk -F'[ x:]+' '/Override|Physical/{w=$3; h=$4} END{print w, h}')
  # The app drawer, sideways.
  drawer_open "$H0" "$W0"
  shot "$name-3c-drawer-sideways-other-way"
  notch "$name-3c-drawer-sideways-other-way"
  adb shell input keyevent KEYCODE_BACK; sleep 2
  rot 0
  drawer_open "$W0" "$H0"
  shot "$name-3d-drawer-upright"
  notch "$name-3d-drawer-upright"
  adb shell input keyevent KEYCODE_BACK; sleep 2
  dump "$name-3e-upright-after-turns"
  # Turn again, then hold an icon and drag it while sideways. Nothing may change.
  rot 1
  W=$W0; H=$H0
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
  if grep -q "$PKG" "$OUT/$name-crashes.txt"; then
    echo "CRASH  $name"; FAIL=1
    # The release build is shrunk by R8: turn the stack back into real names and lines.
    RT=$(ls "$ANDROID_HOME"/cmdline-tools/*/bin/retrace 2>/dev/null | head -1)
    MAP=app/build/outputs/mapping/release/mapping.txt
    if [ -n "$RT" ] && [ -f "$MAP" ]; then "$RT" "$MAP" "$OUT/$name-crashes.txt" > "$OUT/$name-crashes-retraced.txt" 2>&1; F="$OUT/$name-crashes-retraced.txt"; else F="$OUT/$name-crashes.txt"; fi
    grep -m1 -A40 "FATAL EXCEPTION" "$F" | grep -E "Exception|com\.monodot" | head -15
  else echo "NO CRASH $name"; fi
  same "$name-1-upright" "$name-2-sideways" "$name: upright -> sideways"
  same "$name-1-upright" "$name-3-upright-again" "$name: back upright"
  same "$name-1-upright" "$name-3b-sideways-other-way" "$name: sideways the other way"
  same "$name-1-upright" "$name-3e-upright-after-turns" "$name: upright after both turns and the drawer"
  same "$name-1-upright" "$name-4-sideways-after-drag" "$name: drag while sideways"
  same "$name-1-upright" "$name-4b-sideways-after-back" "$name: back key while sideways"
  same "$name-1-upright" "$name-5-upright-after-drag" "$name: upright after the drag"
  same "$name-1-upright" "$name-7-upright-after-cold" "$name: cold start sideways, then upright"
}

run_case notch-tall-drawer reset 0 drawer tall
run_case notch-hole-homeonly reset 0 homeonly hole
run_case phone-drawer   1177x2576 450 drawer
run_case phone-homeonly 1177x2576 450 homeonly
run_case tablet-drawer  1600x2560 320 drawer
run_case tablet-homeonly 1600x2560 320 homeonly
adb shell wm size reset; adb shell wm density reset; cutout none

# ---- Swipe down on home: the phone's own panel without Tirai, and Tirai asked when it is there.
shade_open() { adb shell dumpsys window | tr -d '\r' | grep -E "mCurrentFocus|mFocusedWindow" | grep -q "NotificationShade"; }
swipe_down() {
  read -r SW SH < <(adb shell wm size | tr -d '\r' | awk -F'[ x:]+' '/Override|Physical/{w=$3; h=$4} END{print w, h}')
  adb shell input swipe $((SW / 2)) $((SH * 45 / 100)) $((SW / 2)) $((SH * 80 / 100)) 200; sleep 3
}
pull_case() {
  local name=$1 action=$2
  echo "=== $name (swipe down: $action) $(adb shell date +%T | tr -d '\r')"
  adb logcat -c 2>/dev/null; adb logcat -c -b crash 2>/dev/null
  rot 0
  seed drawer "swipe_down=$action" "swipe_down_home=$action"
  home
  swipe_down
  shot "$name"
  if shade_open; then echo "PANEL  $name: the phone's panel opened"; else echo "PANEL  $name: NO PANEL"; FAIL=1; fi
  adb shell cmd statusbar collapse; sleep 2
  if adb logcat -d -s TiraiStandIn:I | grep -q "OPEN_PANEL received"; then echo "TIRAI  $name: stand-in was asked"; else echo "TIRAI  $name: stand-in not asked"; fi
  adb logcat -d -b crash > "$OUT/$name-crashes.txt" 2>/dev/null
  if grep -q "$PKG" "$OUT/$name-crashes.txt"; then echo "CRASH  $name"; FAIL=1; else echo "NO CRASH $name"; fi
}
adb uninstall id.tirai >/dev/null 2>&1
pull_case pull-notifications-no-tirai NOTIFICATIONS
pull_case pull-quicksettings-no-tirai QUICK_SETTINGS
if [ -f "$TIRAI_APK" ]; then
  adb install -r "$TIRAI_APK" >/dev/null && adb shell am start -W -n id.tirai/.Start >/dev/null
  pull_case pull-notifications-with-standin NOTIFICATIONS
  pull_case pull-quicksettings-with-standin QUICK_SETTINGS
  adb uninstall id.tirai >/dev/null 2>&1
else
  echo "TIRAI  stand-in app was not built"
fi
echo "RESULT: $([ $FAIL = 0 ] && echo ALL SAME || echo SOME DIFFERENT)" | tee "$OUT/result.txt"
exit 0
