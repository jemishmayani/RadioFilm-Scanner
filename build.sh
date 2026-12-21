#!/usr/bin/env bash
# Builds RadioFilm Scanner without Gradle.
#
#   ./build.sh                 signed universal APK      -> dist/RadioFilm-Scanner-v<version>.apk
#   ./build.sh --play          signed Google Play bundle -> dist/RadioFilm-Scanner-v<version>.aab
#   add --unsigned             build only, sign later with ./build.sh --sign-only [--play]
#   ./build.sh --sign-only     sign what an --unsigned build left in build/
#
# Signing settings come from signing.env (not in git) or the environment. The Play bundle has no
# donation link (Play does not allow links to outside payments); the build checks that it is gone.
# Needs: a JDK (17 or 21) and Android build-tools; the Play bundle also needs BUNDLETOOL (bundletool-all.jar).
set -euo pipefail
cd "$(dirname "$0")"

PLAY=false; SIGN=true; BUILD=true
for a in "$@"; do
  case "$a" in
    --play) PLAY=true ;;
    --unsigned) SIGN=false ;;
    --sign-only) BUILD=false ;;
    *) echo "unknown option: $a" >&2; exit 2 ;;
  esac
done

fail() { echo "error: $*" >&2; exit 1; }
VERSION="$(sed -n 's/.*android:versionName="\([^"]*\)".*/\1/p' AndroidManifest.xml | head -1)"
CODE="$(sed -n 's/.*android:versionCode="\([^"]*\)".*/\1/p' AndroidManifest.xml | head -1)"
MIN_SDK="$(sed -n 's/.*android:minSdkVersion="\([0-9]*\)".*/\1/p' AndroidManifest.xml | head -1)"
TARGET_SDK="$(sed -n 's/.*android:targetSdkVersion="\([0-9]*\)".*/\1/p' AndroidManifest.xml | head -1)"
OUT=build
APK="dist/RadioFilm-Scanner-v$VERSION.apk"
AAB="dist/RadioFilm-Scanner-v$VERSION.aab"

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}"
# newest build-tools; the platform matching targetSdkVersion, so a preview platform on the
# machine is never picked by accident (falls back to the newest one, with a warning)
BUILD_TOOLS="${BUILD_TOOLS:-$(ls -d "$SDK"/build-tools/* 2>/dev/null | sort -V | tail -1 || true)}"
if [ -z "${ANDROID_JAR:-}" ]; then
  if [ -f "$SDK/platforms/android-$TARGET_SDK/android.jar" ]; then ANDROID_JAR="$SDK/platforms/android-$TARGET_SDK/android.jar"
  else
    ANDROID_JAR="$(ls "$SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1 || true)"
    [ -n "$ANDROID_JAR" ] && echo "warning: platform android-$TARGET_SDK is not installed; using $ANDROID_JAR" >&2
  fi
fi
tool() {
  if [ -n "$BUILD_TOOLS" ] && [ -x "$BUILD_TOOLS/$1" ]; then echo "$BUILD_TOOLS/$1"; else command -v "$1" || true; fi
}

sign_apk() {
  local APKSIGNER; APKSIGNER="$(tool apksigner)"
  [ -n "$APKSIGNER" ] || fail "apksigner not found (Android build-tools)."
  "$APKSIGNER" sign --ks "$KEYSTORE" --ks-key-alias "$KEY_ALIAS" \
    --ks-pass "pass:$KEYSTORE_PASSWORD" --key-pass "pass:${KEY_PASSWORD:-$KEYSTORE_PASSWORD}" \
    --out "$APK" "$OUT/aligned.apk"
  "$APKSIGNER" verify "$APK"
  echo "Done: $APK ($(du -h "$APK" | cut -f1))"
}
sign_aab() {
  command -v jarsigner >/dev/null || fail "jarsigner not found (part of the JDK)."
  cp "$OUT/play/unsigned.aab" "$AAB"
  jarsigner -keystore "$KEYSTORE" -storepass "$KEYSTORE_PASSWORD" -keypass "${KEY_PASSWORD:-$KEYSTORE_PASSWORD}" \
    -sigalg SHA256withRSA -digestalg SHA-256 "$AAB" "$KEY_ALIAS" >/dev/null
  jarsigner -verify "$AAB" >/dev/null || fail "the bundle signature does not verify"
  echo "Done: $AAB ($(du -h "$AAB" | cut -f1))"
}
load_key() {
  [ -f signing.env ] && . ./signing.env
  [ -n "${KEYSTORE:-}" ] || fail "no signing key. Copy signing.env.example to signing.env and fill it in."
  [ -f "$KEYSTORE" ] || fail "key file not found: $KEYSTORE"
}

if $BUILD; then
  [ -f "$ANDROID_JAR" ] || fail "android.jar not found. Install SDK platform android-$TARGET_SDK or set ANDROID_JAR."
  D8="$(tool d8)"
  [ -n "$D8" ] || fail "d8 not found (Android build-tools 28+)."
  command -v javac >/dev/null || fail "javac not found. Install a JDK (17 or 21)."
  echo "Building RadioFilm Scanner $VERSION (versionCode $CODE)$($PLAY && echo ' for Google Play')"
  echo "  platform: $ANDROID_JAR"
  echo "  build-tools: $BUILD_TOOLS"

  SRC=src
  if $PLAY; then
    # same sources, with the Play copy of BuildFlags (no donation link)
    rm -rf "$OUT/play"; mkdir -p "$OUT/play/src"; cp -r src/. "$OUT/play/src/"
    cat > "$OUT/play/src/com/filmscan/app/BuildFlags.java" <<'JAVA'
package com.filmscan.app;
final class BuildFlags {
    private BuildFlags() { }
    static final String DONATE_URL = null;
    static final String DONATE_LABEL = null;
}
JAVA
    SRC="$OUT/play/src"
  fi

  compile() {   # $1 = folder with R.java
    rm -rf "$OUT/obj" "$OUT/dex"; mkdir -p "$OUT/obj" "$OUT/dex"
    find "$SRC" "$1" -name '*.java' > "$OUT/sources.txt"
    javac -nowarn -Xlint:-options -encoding UTF-8 -source 8 -target 8 \
      -bootclasspath "$ANDROID_JAR" -d "$OUT/obj" @"$OUT/sources.txt"
    if $PLAY && grep -rlq "buymeacoffee" "$OUT/obj"; then fail "the Play build still contains the donation link"; fi
    (cd "$OUT/obj" && jar cf ../classes.jar .)
    "$D8" --release --min-api "$MIN_SDK" --lib "$ANDROID_JAR" --output "$OUT/dex" "$OUT/classes.jar"
  }

  if ! $PLAY; then
    AAPT="$(tool aapt)"; ZIPALIGN="$(tool zipalign)"
    [ -n "$AAPT" ] || fail "aapt not found. Install Android build-tools or set BUILD_TOOLS."
    [ -n "$ZIPALIGN" ] || fail "zipalign not found (Android build-tools)."
    rm -rf "$OUT/gen" "$OUT/unaligned.apk" "$OUT/aligned.apk"; mkdir -p "$OUT/gen" dist
    "$AAPT" package -f -m -J "$OUT/gen" -M AndroidManifest.xml -S res -I "$ANDROID_JAR"
    compile "$OUT/gen"
    # RENAME_PACKAGE (test builds only) installs the APK next to the real app instead of over it
    "$AAPT" package -f ${RENAME_PACKAGE:+--rename-manifest-package "$RENAME_PACKAGE"} -M AndroidManifest.xml -S res \
      -I "$ANDROID_JAR" -F "$OUT/unaligned.apk" -0 arsc
    (cd "$OUT/dex" && "$AAPT" add ../unaligned.apk classes.dex > /dev/null)
    "$ZIPALIGN" -f -p 4 "$OUT/unaligned.apk" "$OUT/aligned.apk"
  else
    AAPT2="$(tool aapt2)"
    [ -n "$AAPT2" ] || fail "aapt2 not found (Android build-tools)."
    : "${BUNDLETOOL:?set BUNDLETOOL to bundletool-all.jar}"
    P="$OUT/play"; mkdir -p "$P/gen" "$P/mod/manifest" "$P/x" dist
    "$AAPT2" compile --dir res -o "$P/res.zip"
    "$AAPT2" link --proto-format -o "$P/base.apk" -I "$ANDROID_JAR" --manifest AndroidManifest.xml \
      --java "$P/gen" "$P/res.zip" --auto-add-overlay
    compile "$P/gen"
    mkdir -p "$P/mod/dex"; cp "$OUT/dex/"*.dex "$P/mod/dex/"
    (cd "$P/x" && unzip -q ../base.apk && mv AndroidManifest.xml ../mod/manifest/ && mv resources.pb res ../mod/)
    (cd "$P/mod" && zip -qr ../base.zip manifest dex res resources.pb)
    rm -f "$P/unsigned.aab"
    java -jar "$BUNDLETOOL" build-bundle --modules="$P/base.zip" --output="$P/unsigned.aab"
    java -jar "$BUNDLETOOL" validate --bundle="$P/unsigned.aab" >/dev/null
  fi
fi

if $SIGN; then
  load_key
  mkdir -p dist
  if $PLAY; then [ -f "$OUT/play/unsigned.aab" ] || fail "nothing to sign: run ./build.sh --play --unsigned first"; sign_aab
  else [ -f "$OUT/aligned.apk" ] || fail "nothing to sign: run ./build.sh --unsigned first"; sign_apk; fi
else
  echo "Built unsigned. Sign with: ./build.sh --sign-only$($PLAY && echo ' --play')"
fi
