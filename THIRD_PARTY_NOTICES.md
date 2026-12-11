# Third-party runtime and libraries

The AR Minecraft Launcher source and interface are an original standalone project. It does not include PojavLauncher source or binaries.

## Android OpenJDK runtime (downloaded on demand)

The app can download OpenJDK 21.0.12+8 for Android ARM64 from the `nlauncher-jre-android` release `jre21-21.0.12.8-nl1`: https://github.com/Unxkki/nlauncher-jre-android/releases/tag/jre21-21.0.12.8-nl1

The runtime is not bundled in the APK. Its release is built from upstream OpenJDK 21u with the patches/build recipe published by that project. The release identifies GPLv2 with the Classpath Exception, with HotSpot GPLv2; the runtime image contains its own `legal/` notices. Corresponding source bundle: `jre21-android-sources.tar` attached to that release. The installer pins and verifies the ARM64 archive SHA-256 before extracting it.

## Java dependencies

- Apache Commons Compress 1.27.1: Apache License 2.0.
- XZ for Java 1.10: public domain / 0BSD; see the upstream project license.

No Minecraft client, assets, or other copyrighted game files are included or downloaded without an explicit user action.
