#!/usr/bin/env bash
# Go Tube APK bauen – ein Befehl.
#
#   ./build.sh            Toolchain holen (falls noetig), APK bauen, nach ../GoTube.apk kopieren
#   ./build.sh --clean    danach Toolchain + Gradle-Caches + Build-Ordner loeschen (~2 GB frei)
#
# Voraussetzungen: Linux/macOS/WSL, JDK 17 (auf Linux wird es bei Bedarf automatisch geladen), curl, unzip, ~3 GB frei.
set -e
cd "$(dirname "$0")"
export TOOLCHAIN=${TOOLCHAIN:-$HOME/toolchain}
export ANDROID_SDK_ROOT=$TOOLCHAIN/sdk

command -v javac >/dev/null || [ -d "$TOOLCHAIN/jdk17" ] || { echo "FEHLER: JDK fehlt (javac). Installiere OpenJDK 17."; exit 1; }
./setup_toolchain.sh          # idempotent: laedt nur, was fehlt
# von setup_toolchain.sh geholtes JDK 17 verwenden (falls vorhanden)
[ -d "$TOOLCHAIN/jdk17" ] && export JAVA_HOME=$TOOLCHAIN/jdk17 && export PATH=$JAVA_HOME/bin:$PATH
echo ">> Java: $(java -version 2>&1 | head -1)"
echo "sdk.dir=$ANDROID_SDK_ROOT" > local.properties

# Android-Fallen, die der PC-Test nicht sieht: Color.parseColor kennt nur #RRGGBB / #AARRGGBB (kein #rgb)
BAD=$(grep -rnE 'parseColor\("#([0-9a-fA-F]{3}|[0-9a-fA-F]{4}|[0-9a-fA-F]{5}|[0-9a-fA-F]{7})"\)' app/src/main/java || true)
[ -z "$BAD" ] || { echo "FEHLER: ungueltige Farbe fuer Android (nur #RRGGBB):"; echo "$BAD"; exit 1; }

echo ">> Baue APK ..."
"$TOOLCHAIN/gradle-7.5.1/bin/gradle" --no-daemon -q -Dorg.gradle.jvmargs=-Xmx1200m assembleDebug
APK=app/build/outputs/apk/debug/app-debug.apk
cp "$APK" ../GoTube.apk

BT=$(ls -d "$ANDROID_SDK_ROOT"/build-tools/* | tail -1)
"$BT/aapt2" dump badging ../GoTube.apk | grep -E "^package" || true
"$BT/apksigner" verify ../GoTube.apk && echo ">> Signatur OK"
sha256sum ../GoTube.apk 2>/dev/null || shasum -a 256 ../GoTube.apk
echo ">> FERTIG: $(cd ..; pwd)/GoTube.apk   ->   adb install -r GoTube.apk"

if [ "$1" = "--clean" ]; then
  echo ">> Raeume auf (Toolchain, Caches, Build-Ordner)"
  rm -rf "$TOOLCHAIN" "$HOME/.gradle" "$HOME/.android" app/build build .gradle local.properties
fi
