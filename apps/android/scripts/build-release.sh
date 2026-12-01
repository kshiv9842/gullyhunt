#!/bin/bash
# Builds the Play Store bundle (AAB) and a release APK, signed with the upload key.
# The upload key lives outside the repo (~/.gullyhunt/upload-key.jks, mode 600) and its password
# only in the macOS Keychain (service "gullyhunt-upload-key"). Nothing secret is written to disk.
#   apps/android/scripts/build-release.sh            # AAB + APK
# Override paths with KEYSTORE_PATH / JAVA_HOME / ANDROID_HOME if yours differ.
set -euo pipefail
cd "$(dirname "$0")/.."
export JAVA_HOME="${JAVA_HOME:-$HOME/Library/Android/jdk21/Contents/Home}"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
export KEYSTORE_PATH="${KEYSTORE_PATH:-$HOME/.gullyhunt/upload-key.jks}"
[ -f "$KEYSTORE_PATH" ] || { echo "Upload key not found: $KEYSTORE_PATH" >&2; exit 1; }
PW="$(security find-generic-password -a gullyhunt -s gullyhunt-upload-key -w)"
STORE_PASSWORD="$PW" KEY_PASSWORD="$PW" ./gradlew :app:bundleRelease :app:assembleRelease -q
unset PW
echo "AAB: $(pwd)/app/build/outputs/bundle/release/app-release.aab"
echo "APK: $(pwd)/app/build/outputs/apk/release/app-release.apk"
