#!/usr/bin/env bash
# Go Tube am PC starten oder Vorlagen pruefen (braucht JDK 11+, besser 17; curl).
# Kompiliert mit --release 8 und Androids org.json -> findet dieselben Fehler wie der APK-Build.
#
#   ./run.sh                              Proxy starten -> Browser: http://127.0.0.1:8080/tube
#   ./run.sh ../../starter                Proxy + zusaetzlicher Vorlagen-Ordner (gleiche id ueberschreibt)
#   ./run.sh --check eporner              Selbsttest einer Vorlage (Exit-Code 0 = OK)
#   ./run.sh --check all                  alle eingebauten Vorlagen testen
#   ./run.sh --check meinportal ../../starter   eigene Vorlage testen
set -e
cd "$(dirname "$0")"
APP=../app/src/main
M=https://repo1.maven.org/maven2
rm -rf out; mkdir -p lib out
rm -f lib/json-2*.jar
for p in com/squareup/okhttp3/okhttp/4.12.0/okhttp-4.12.0.jar \
         com/squareup/okhttp3/okhttp-urlconnection/4.12.0/okhttp-urlconnection-4.12.0.jar \
         com/squareup/okio/okio-jvm/3.6.0/okio-jvm-3.6.0.jar \
         org/jetbrains/kotlin/kotlin-stdlib/1.8.21/kotlin-stdlib-1.8.21.jar \
         org/jsoup/jsoup/1.14.3/jsoup-1.14.3.jar \
         com/vaadin/external/google/android-json/0.0.20131108.vaadin1/android-json-0.0.20131108.vaadin1.jar; do
  [ -f "lib/$(basename $p)" ] || curl -sSL -o "lib/$(basename $p)" "$M/$p"
done
J=$APP/java/de/gobrowser/lite
javac --release 8 -nowarn -encoding UTF-8 -cp "lib/*" -d out DesktopMain.java \
  $J/ProxyLog.java $J/VideoExtractor.java $J/PageRewriter.java $J/Pages.java $J/ProxyServer.java \
  $J/SiteTemplate.java $J/SiteRegistry.java $J/TubeEngine.java $J/TubePages.java $J/Prefs.java $J/Lang.java $J/Bookmarks.java \
  $J/Network.java $J/CaBundle.java 2>&1 | grep -v "^Note:" || true

PEM=$APP/assets/cacert.pem
SITES=$APP/assets/sites
if [ "$1" = "--check" ]; then
  [ -n "$2" ] || { echo "Aufruf: ./run.sh --check <id|all> [ordner]"; exit 2; }
  ID=$2; shift 2
  exec java -cp "out:lib/*" de.gobrowser.lite.DesktopMain "$PEM" --check "$ID" "$SITES" "$@"
fi
exec java -cp "out:lib/*" de.gobrowser.lite.DesktopMain "$PEM" "$SITES" "$@"
