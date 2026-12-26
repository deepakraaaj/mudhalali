#!/bin/bash
# Publishes the version in app/build.gradle.kts, so phones that have the app are offered it.
# Before: raise versionCode and versionName, write app/src/main/assets/whats-new.json, run the tests, commit and push.
# Always from the same computer: Android refuses an update signed with another key.
# Usage: ./release.sh notes.md
set -euo pipefail
cd "$(dirname "$0")"
version=$(sed -n 's/.*versionName = "\(.*\)"/\1/p' app/build.gradle.kts)
[ -z "$(git status --porcelain)" ] || { echo "Commit first"; exit 1; }
git fetch -q origin && [ "$(git rev-parse HEAD)" = "$(git rev-parse origin/main)" ] || { echo "Push first"; exit 1; }
grep -q "\"version\": \"$version\"" app/src/main/assets/whats-new.json || { echo "whats-new.json is not for $version"; exit 1; }
./gradlew --offline :app:assembleReleaseLocal
out=$(mktemp -d)
# The app asks for these names: see Updates.kt.
cp app/build/outputs/apk/releaseLocal/app-arm64-v8a-releaseLocal.apk "$out/mudhalali.apk"
cp app/build/outputs/apk/releaseLocal/app-armeabi-v7a-releaseLocal.apk "$out/mudhalali-older-phones.apk"
cp app/src/main/assets/whats-new.json "$out/"
gh release create "v$version" "$out"/* --target "$(git rev-parse HEAD)" --title "Mudhalali $version" --notes-file "$1"
