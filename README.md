# TahaMic 🎙️

Turn an Android phone into a microphone for a Windows PC over local Wi-Fi/hotspot, USB debugging, or Bluetooth Classic.

## Project layout

- \`TahaMic/app\`: Android application (Kotlin)
- \`TahaMic/windows\`: Python audio receiver for Windows
- \`TahaMic/tools\`: build-time icon preparation
- \`.github/workflows/build-tahamic-android.yml\`: GitHub Actions APK build

## Key features

- Three connection modes: local Wi-Fi/hotspot, USB through ADB reverse, and Bluetooth Classic RFCOMM
- No app-specific key, token, password, or locally installed certificate
- Automatic PC discovery over UDP for Wi-Fi, with manual IP entry as fallback
- PCM mono audio, 48 kHz, 16-bit, streamed to the Windows receiver
- VB-CABLE output support for use as a Windows microphone input
- Bluetooth mode uses the standard Serial Port Profile service and the operating system's paired-device security

## Build the Android APK

Open the **Actions** tab and run **Build TahaMic Android APK**, or push changes under \`TahaMic/\`. Download the \`TahaMic-Android-debug\` artifact from the completed workflow run.

The workflow uses Java 17, Android SDK 35, and Gradle 8.9.

## Windows receiver

Install Python 3.10+ and VB-CABLE, turn on the PC's Bluetooth adapter, then run:

\`\`\`bat
TahaMic\\windows\\start_windows.bat
\`\`\`

The launcher creates a virtual environment and installs the receiver's Python dependencies, including the Windows RFCOMM components. Pair the phone with the PC in Windows Bluetooth Settings before selecting the PC from TahaMic's Bluetooth connection button.

For USB mode, enable USB debugging, authorize the phone, and run \`TahaMic/windows/start_usb.bat\`; it creates an ADB reverse tunnel on TCP port 8875.

## Important network note

Wi-Fi and USB use a local connection without app-level authentication. Bluetooth Classic uses the operating system's paired-device authentication and link encryption. The Wi-Fi receiver is designed for a trusted private hotspot; do not expose its ports to public networks.

See [the Persian setup guide](TahaMic/README_FA.md) for detailed instructions.
