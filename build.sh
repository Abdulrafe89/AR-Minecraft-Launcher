#!/data/data/com.termux/files/usr/bin/sh
set -eu
cd "$(dirname "$0")"
if [ -z "${ANDROID_SDK_ROOT:-}" ] && [ -z "${ANDROID_HOME:-}" ]; then
  echo "Android SDK not found. Set ANDROID_SDK_ROOT to a full Android SDK." >&2
  exit 2
fi
./gradlew --no-daemon :app:assembleDebug
cp app/build/outputs/apk/debug/app-debug.apk AR_Minecraft_Launcher.apk
if [ -d "$HOME/storage/downloads" ]; then
  cp AR_Minecraft_Launcher.apk "$HOME/storage/downloads/AR_Minecraft_Launcher.apk"
fi
printf "APK: %s/AR_Minecraft_Launcher.apk\n" "$PWD"
