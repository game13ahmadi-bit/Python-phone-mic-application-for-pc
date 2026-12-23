# TahaMic 🎙️

Turn an Android phone into a wireless microphone for a Windows PC over your phone's hotspot.

## Project layout

- `TahaMic/app`: Android application (Kotlin)
- `TahaMic/windows`: Python audio receiver for Windows
- `TahaMic/tools`: build-time icon preparation
- `.github/workflows/build-tahamic-android.yml`: GitHub Actions APK build

## Key features

- Local hotspot/Wi-Fi connection or USB connection through ADB reverse; no internet required during use
- No pairing key, token, password, or locally installed certificate
- Automatic PC discovery over UDP, with manual IP entry as fallback
- PCM mono audio, 48 kHz, 16-bit, streamed over TCP
- VB-CABLE output support for use as a Windows microphone input

## Build the Android APK

Open the **Actions** tab and run **Build TahaMic Android APK**, or push changes under `TahaMic/`. Download the `TahaMic-Android-debug` artifact from the completed workflow run.

The workflow uses Java 17, Android SDK 35, and Gradle 8.9.

## Windows receiver

Install Python 3.10+ and VB-CABLE, then run:

```bat
TahaMic\windows\start_windows.bat
```

The launcher creates a virtual environment and installs the receiver's Python dependencies. For USB mode, enable USB debugging, authorize the phone, and run TahaMic/windows/start_usb.bat; it creates an ADB reverse tunnel on TCP port 8875.

## Important network note

This app is designed for a trusted private hotspot. The local audio connection intentionally has no authentication or encryption: devices already on the same network may be able to reach the receiver. Do not expose the receiver ports to public networks.

See [the Persian setup guide](TahaMic/README_FA.md) for detailed instructions.
