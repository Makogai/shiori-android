#!/bin/zsh
# Builds both release builds, each as an arm64 and an armeabi-v7a APK (R8, signed with the debug key as before),
# into build-out/; see RELEASING-SHIORI.md.
set -e
cd "${0:A:h}/.."
export JAVA_HOME=$(/usr/libexec/java_home -v 21) ANDROID_HOME=$HOME/Library/Android/sdk
mkdir -p build-out
log=build-out/build-shiori.log
out=app/build/outputs/apk/release

build() {
  ./gradlew -q -Pshiori.social=$1 :app:assembleRelease > $log 2>&1 || { echo "$2 FAILED"; tail -20 $log; exit 1; }
  cp $out/app-arm64-v8a-release.apk build-out/$2-arm64.apk
  cp $out/app-armeabi-v7a-release.apk build-out/$2-armeabi-v7a.apk
  echo "$2 ok"
}

build true Shiori-Friends
build false Shiori
./gradlew --stop >/dev/null 2>&1
