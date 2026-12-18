#!/bin/sh
# Saves the app's ring drawings to docs/images/rings as transparent PNGs.
# Needs one running emulator or connected phone, or ANDROID_SERIAL set to choose one.
set -e
export MSYS_NO_PATHCONV=1
cd "$(dirname "$0")/.."
adb=$(command -v adb || echo "${ANDROID_HOME:-$LOCALAPPDATA/Android/Sdk}/platform-tools/adb")
app=io.github.seanlmccullough.localwearable.debug
out=docs/images/rings

(cd android && ./gradlew :app:assembleDebug --console=plain -q)
"$adb" install -r android/app/build/outputs/apk/debug/app-debug.apk >/dev/null
"$adb" shell run-as "$app" rm -rf files/rings
"$adb" shell am start -W -n "$app/io.github.seanlmccullough.localwearable.ExportRingImages" >/dev/null

mkdir -p "$out"
names=$("$adb" shell run-as "$app" ls files/rings | tr -d '\r')
[ "$(echo "$names" | wc -l)" = 18 ] || { echo "Expected 18 images, got: $names" >&2; exit 1; }
for name in $names; do
    "$adb" exec-out run-as "$app" cat "files/rings/$name" >"$out/$name"
done
echo "$names"
