# AR Minecraft Launcher

This is an original standalone Android project written in Kotlin. It does not use PojavLauncher source or engine code. The optional ARM64 Java runtime is downloaded on demand from the separately licensed OpenJDK Android build documented in THIRD_PARTY_NOTICES.md.

## What works in this milestone

- Native dark AR dashboard
- Official Minecraft Java version catalog from Mojang metadata
- Version metadata download and SHA-1 verification
- Separate Kotlin modules for the app, launcher core, authentication, version manager, downloads, and runtime checks
- Real hash-verified atomic download utility
- On-demand, SHA-256-pinned Android ARM64 OpenJDK 21 installer with safe archive extraction
- JNI bootstrap for running a Java main class in that Android OpenJDK runtime
- Multi-screen dark dashboard with version catalog, account, settings, and SAF-based local library import
- Device GPU/EGL/OpenGL ES capability check using an Android graphics surface (diagnostic only; not a Minecraft frame renderer)
- Local offline player profiles with validated names, deterministic offline UUIDs, profile selection/deletion, and a separate Microsoft account mode
- Authenticated vanilla version download of official client/library/assets with per-file SHA-1 verification
- Microsoft device-code OAuth, Xbox/XSTS exchange, Minecraft ownership/profile verification, and Android Keystore AES-GCM token storage (requires the maintainer's registered public client ID; live authentication is not yet verified)

## Still in development

The app installs and validates an Android ARM64 OpenJDK 21 image on request, downloads verified vanilla game files after ownership sign-in, and builds its own JNI VM bootstrap. An Android-compatible LWJGL/graphics/input bridge and end-to-end game launch are still incomplete; Play stays disabled until those pieces are implemented and verified on a device. Local profiles represent offline identities only; they cannot authenticate online-mode servers or prove ownership. No game files ship in the APK.

Microsoft sign-in requires an app-owned public client registration. No client ID or secret is included in source.

## Build

Requirements: JDK 21+, Android SDK platform 36, Android build tools 36.0.0, Android NDK 28.2.13676358, and CMake 3.22.1. In Termux, set `ANDROID_SDK_ROOT` to a full Android SDK; the Termux NDK sysroot alone is insufficient.

```sh
./setup.sh
./gradlew :app:assembleDebug
```

Or run **Standalone Android Build** in GitHub Actions and download the APK artifact.

## License

Original source: MIT. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for the separately downloaded Android OpenJDK and Java library notices. This unofficial project is not affiliated with Mojang or Microsoft. Minecraft: Java Edition ownership is required to authenticate and download game assets.
