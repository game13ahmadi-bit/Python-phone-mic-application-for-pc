# Build information

The Android debug APK is built by GitHub Actions.

Workflow: `.github/workflows/build-tahamic-android.yml`

Build stack:
- JDK 17
- Android SDK platform 35
- Android Gradle Plugin 8.7.3
- Kotlin Android plugin 2.0.21
- Gradle 8.9

The generated launcher icon is restored from `icon/tahamic_icon_foreground.png.b64` by `tools/prepare_icon.py` before Gradle assembles the APK.
