# AR Minecraft Launcher

This is a new standalone Android project written in Kotlin. It has its own source tree and does not use another launcher's implementation, app, runtime, assets, or build files.

## What works in this milestone

- Native dark AR dashboard
- Official Minecraft Java version catalog from Mojang metadata
- Version metadata download and SHA-1 verification
- Separate Kotlin modules for the app, launcher core, authentication, version manager, downloads, and runtime checks
- Real hash-verified atomic download utility
- Microsoft device-code OAuth, Xbox/XSTS exchange, Minecraft ownership/profile verification, and Android Keystore AES-GCM token storage (requires the maintainer's registered public client ID; live authentication is not yet verified)

## Still in development

The Java runtime installation, renderer, and actual game process are not implemented. The Play control is disabled. This project does not claim to launch Minecraft yet, and contains no game files.

Microsoft sign-in requires an app-owned public client registration. No client ID or secret is included in source.

## Build

Requirements: JDK 21+, Android SDK platform 36, and Android build tools 36.0.0. In Termux, set `ANDROID_SDK_ROOT` to a full Android SDK; the Termux NDK sysroot alone is insufficient.

```sh
./setup.sh
./gradlew :app:assembleDebug
```

Or run **Standalone Android Build** in GitHub Actions and download the APK artifact.

## License

Original source: MIT. This unofficial project is not affiliated with Mojang or Microsoft. Minecraft: Java Edition ownership is required to authenticate and download game assets.
