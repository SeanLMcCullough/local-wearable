#!/bin/sh
# Builds a signed APK on this machine and publishes it as a GitHub release.
# First set appVersion in android/app/build.gradle.kts and the integration's version, commit and push.
set -e
cd "$(dirname "$0")/.."

version=$(sed -n 's/^val appVersion = "\(.*\)"$/\1/p' android/app/build.gradle.kts)
tag="v$version"
[ -n "$version" ] || { echo "Can't read appVersion" >&2; exit 1; }
grep -q "\"version\": \"$version\"" custom_components/local_wearable/manifest.json ||
    { echo "Set the same version in the integration's manifest.json" >&2; exit 1; }
[ -z "$(git status --porcelain)" ] || { echo "Commit your changes first" >&2; exit 1; }
git fetch -q origin main --tags
[ "$(git rev-parse HEAD)" = "$(git rev-parse origin/main)" ] || { echo "Push main first" >&2; exit 1; }
if git rev-parse -q --verify "refs/tags/$tag" >/dev/null; then
    echo "$tag is already released; raise appVersion" >&2
    exit 1
fi

scripts/check.sh
(cd android && ./gradlew :app:assembleRelease --console=plain -q)

built=android/app/build/outputs/apk/release
[ -f "$built/app-release.apk" ] || { echo "No signed APK; ~/.android/local-wearable/signing.properties needs storeFile, storePassword and keyAlias" >&2; exit 1; }
apk="$built/local-wearable-$version.apk"
cp "$built/app-release.apk" "$apk"

integration="$built/home-assistant-integration.zip"
git archive --format=zip -o "$integration" HEAD custom_components/local_wearable

previous=$(git describe --tags --abbrev=0 2>/dev/null || true)
git log --format='- %s' ${previous:+"$previous.."}HEAD >"$built/notes.md"
gh release create "$tag" "$apk" "$integration" --target "$(git rev-parse HEAD)" --title "$tag" --notes-file "$built/notes.md"
