#!/usr/bin/env bash
# Laedt Gradle 7.5.1 + Android SDK 33 nach $TOOLCHAIN (Standard: ~/toolchain). Braucht curl, unzip; JDK 17 wird auf Linux bei Bedarf mitgeladen.
set -e
HERE="$(cd "$(dirname "$0")" && pwd)"
T=${TOOLCHAIN:-$HOME/toolchain}
mkdir -p $T && cd $T

# JDK 17: alte JDKs (z.B. 11.0.0 von 2018) scheitern am TLS-Handshake mit Maven Central -> auf Linux automatisch holen
JV=$(javac -version 2>&1 | grep -oE '[0-9]+' | head -1 || echo 0)
if [ "${JV:-0}" -lt 17 ] && [ ! -d jdk17 ] && [ "$(uname -s)" = "Linux" ]; then
  ARCH=$(uname -m); [ "$ARCH" = "x86_64" ] && ARCH=x64; [ "$ARCH" = "arm64" ] && ARCH=aarch64
  echo ">> JDK 17 (Temurin, $ARCH) – vorhandenes javac ist Version ${JV:-?}"
  curl -sSL -o jdk.tgz "https://api.adoptium.net/v3/binary/latest/17/ga/linux/$ARCH/jdk/hotspot/normal/eclipse"
  mkdir -p jdk17 && tar xzf jdk.tgz -C jdk17 --strip-components=1 && rm jdk.tgz
fi
[ -d jdk17 ] && export JAVA_HOME=$T/jdk17 && export PATH=$JAVA_HOME/bin:$PATH

if [ ! -d gradle-7.5.1 ]; then
  echo ">> Gradle 7.5.1"
  curl -sSL -o gradle.zip https://services.gradle.org/distributions/gradle-7.5.1-bin.zip
  unzip -q gradle.zip && rm gradle.zip
fi

if [ ! -d sdk/cmdline-tools/latest ]; then
  echo ">> Android cmdline-tools 9.0"
  mkdir -p sdk/cmdline-tools
  curl -sSL -o clt.zip https://dl.google.com/android/repository/commandlinetools-linux-9477386_latest.zip
  unzip -q clt.zip -d sdk/cmdline-tools && mv sdk/cmdline-tools/cmdline-tools sdk/cmdline-tools/latest && rm clt.zip
fi

export ANDROID_SDK_ROOT=$T/sdk
if [ ! -d $T/sdk/platforms/android-33 ] || [ ! -d $T/sdk/build-tools/33.0.2 ]; then
  yes | $T/sdk/cmdline-tools/latest/bin/sdkmanager --sdk_root=$T/sdk --licenses > /dev/null || true
  $T/sdk/cmdline-tools/latest/bin/sdkmanager --sdk_root=$T/sdk "platforms;android-33" "build-tools;33.0.2" "platform-tools"
fi
echo "sdk.dir=$T/sdk" > "$HERE/local.properties"
echo ">> TOOLCHAIN FERTIG"
