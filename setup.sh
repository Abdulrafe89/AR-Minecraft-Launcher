#!/data/data/com.termux/files/usr/bin/sh
set -eu
pkg update -y
pkg install -y openjdk-21 gradle git gh
printf "\nJava and Gradle are installed.\n"
printf "Android SDK is not supplied by this script. Set ANDROID_SDK_ROOT to a full SDK with platform 36 and build-tools 36.0.0.\n"
printf "To compile the Android app, run: ./gradlew :app:assembleDebug\n"
