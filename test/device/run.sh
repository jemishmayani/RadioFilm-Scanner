#!/usr/bin/env bash
# Tests opening HEIC photos on a connected phone or emulator (adb), Android 7 or newer.
#   test/device/run.sh            decoder test only; installs nothing
#   test/device/run.sh app.apk    also installs this test APK (com.filmscan.app.test) and shares photos into it
# Needs build/classes.jar and ANDROID_JAR from a build (./build.sh --unsigned). Extra photos can be put in EXTRA_HEIC.
set -euo pipefail
cd "$(dirname "$0")/../.."
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}"
BT="${BUILD_TOOLS:-$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)}"
JAR="${ANDROID_JAR:-$(ls "$SDK"/platforms/android-*/android.jar | sort -V | tail -1)}"
ADB="$(command -v adb || echo "$SDK/platform-tools/adb")"
OUT=build/device; rm -rf "$OUT"; mkdir -p "$OUT/obj"
D=/data/local/tmp/radiofilm-heic
fail() { echo "FAIL $*"; exit 1; }

javac -nowarn -Xlint:-options -encoding UTF-8 -source 8 -target 8 -bootclasspath "$JAR" -cp build/classes.jar \
  -d "$OUT/obj" test/device/com/filmscan/app/HeicDeviceTest.java
(cd "$OUT/obj" && jar cf ../test.jar .)
"$BT/d8" --release --min-api 24 --lib "$JAR" --output "$OUT" build/classes.jar "$OUT/test.jar"

"$ADB" shell "rm -rf $D; mkdir -p $D"
"$ADB" push "$OUT/classes.dex" $D/test.dex >/dev/null
for f in test/heic/*.heic ${EXTRA_HEIC:+"$EXTRA_HEIC"/*.heic}; do "$ADB" push "$f" $D/ >/dev/null; done
"$ADB" shell "CLASSPATH=$D/test.dex app_process $D com.filmscan.app.HeicDeviceTest $D; echo exit=\$?" | tee "$OUT/log.txt"
grep -q '^exit=0' "$OUT/log.txt" || { "$ADB" logcat -d | grep -i "FilmScan\|hevc\|MediaCodec\|ACodec" | tail -40; fail "decoder test"; }
"$ADB" shell rm -rf $D

[ $# -gt 0 ] || exit 0
PKG=com.filmscan.app.test
"$ADB" uninstall $PKG >/dev/null 2>&1 || true
"$ADB" install -r "$1" >/dev/null || fail "install"
for p in CAMERA READ_EXTERNAL_STORAGE WRITE_EXTERNAL_STORAGE; do "$ADB" shell pm grant $PKG android.permission.$p 2>/dev/null || true; done
screen() {   # all text on the screen now
  "$ADB" shell "uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; cat /sdcard/ui.xml" 2>/dev/null | grep -o 'text="[^"]\+"\|content-desc="[^"]\+"' | sed 's/^[^"]*"//; s/"$//' || true
}
share() {   # $1 photo, $2 pattern to wait for: on the screen, or the name of the open screen
  "$ADB" shell am force-stop $PKG
  "$ADB" push "$1" /sdcard/Download/share.heic >/dev/null
  "$ADB" logcat -c || true
  "$ADB" shell am start -a android.intent.action.SEND -t image/heic --grant-read-uri-permission \
    --eu android.intent.extra.STREAM file:///sdcard/Download/share.heic -n $PKG/com.filmscan.app.CameraActivity >/dev/null
  for _ in $(seq 30); do
    sleep 2
    top="$("$ADB" shell dumpsys activity activities | grep -m1 'mResumedActivity\|mFocusedActivity\|topResumedActivity' || true)"
    text="$(screen)"
    if printf '%s\n%s' "$top" "$text" | grep -q "$2"; then echo "PASS $(basename "$1"): $2"; return; fi
  done
  echo "$top"; echo "$text"; "$ADB" logcat -d | grep "FilmScan\|AndroidRuntime" | tail -30
  fail "$(basename "$1"): did not see $2"
}
API="$("$ADB" shell getprop ro.build.version.sdk | tr -d '\r')"
share test/heic/phone-12mp.heic EditActivity
if [ "$API" -lt 28 ]; then
  "$ADB" logcat -d | grep "HEIC 4032 x 3024 opened with" || fail "the app did not decode the photo itself"
  share test/heic/ten-bit.heic "Most Compatible"
fi
echo "Device tests passed."
