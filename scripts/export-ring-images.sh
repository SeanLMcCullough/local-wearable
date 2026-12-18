#!/bin/sh
# Saves the app's ring drawings as transparent PNGs: docs/images/rings, the app's launcher icon
# and the Home Assistant logo.
# Needs one running emulator or connected phone, or ANDROID_SERIAL set to choose one.
set -e
export MSYS_NO_PATHCONV=1
cd "$(dirname "$0")/.."
adb=$(command -v adb || echo "${ANDROID_HOME:-$LOCALAPPDATA/Android/Sdk}/platform-tools/adb")
app=io.github.seanlmccullough.localwearable.debug

(cd android && ./gradlew :app:assembleDebug --console=plain -q)
"$adb" install -r android/app/build/outputs/apk/debug/app-debug.apk >/dev/null
"$adb" shell run-as "$app" rm -rf files/export
"$adb" shell am start -W -n "$app/io.github.seanlmccullough.localwearable.ExportRingImages" >/dev/null

tries=0
until "$adb" shell run-as "$app" ls files/export/done >/dev/null 2>&1; do
    tries=$((tries + 1))
    [ "$tries" -lt 120 ] || { echo "The app didn't finish exporting" >&2; exit 1; }
    sleep 0.5
done

pull() {
    mkdir -p "$(dirname "$2")"
    "$adb" exec-out run-as "$app" cat "files/export/$1" >"$2"
}

names=$("$adb" shell run-as "$app" ls files/export/rings | tr -d '\r')
[ "$(echo "$names" | wc -l)" = 18 ] || { echo "Expected 18 images, got: $names" >&2; exit 1; }
for name in $names; do
    pull "rings/$name" "docs/images/rings/$name"
done
pull logo/launcher.png android/app/src/main/res/drawable-nodpi/ic_launcher_ring.png
pull logo/icon.png custom_components/local_wearable/brand/icon.png
pull logo/icon@2x.png custom_components/local_wearable/brand/icon@2x.png
echo "Exported 18 rings and 3 logos"
