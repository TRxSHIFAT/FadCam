<div align="center">

<img src="docs/banner.svg" alt="FadCam Pro" width="100%">

# `>_` FadCam Pro

**A private, ad-free Android recorder for camera, screen and microphone, with optional root protection for long recordings.**

![License](https://img.shields.io/badge/license-GPL--3.0-red)
![Android](https://img.shields.io/badge/Android-7.0%2B-black?logo=android)
![Root](https://img.shields.io/badge/root-optional-red)
![Fork of](https://img.shields.io/badge/fork%20of-FadCam-black)

</div>

> [!NOTE]
> FadCam Pro is an independent fork of [FadCam](https://github.com/anonfaded/FadCam) by anonfaded. It is not affiliated with or endorsed by the original project, and "Pro" is only this fork's name, not an official or paid edition. The app name is now FadCam Pro; the icon and in-app artwork are still the original FadCam ones while the rebrand is in progress.

## `>_` Highlights

| Mode | What you get |
|---|---|
| **FadCam** | Background video recording |
| **FadRec** | Screen recording, with mic, device audio or both |
| **FadMic** | Background audio recording, new in this fork |

Everything works without root. Root only adds protection against Android killing a long recording.

## `>_` Added in this fork

### FadMic
- M4A recording in three quality levels: Voice, Standard and High (up to 320 kbps stereo)
- Live level meter and waveform
- Noise cut, auto-stop (15/30/60 min), microphone picker (Android 9+) and discard
- Recordings stay inside the app, under **Records → Audio**, until you save them out
- Stops and saves automatically when video or screen recording starts

### Root & reliability
- Doze whitelist, background app-ops, active standby bucket and lower kill priority while recording
- Resume after the system kills a recording, with a loop guard
- Optional **Guardian** module for Magisk / KernelSU
- Diagnostics: self-test, filtered log collector and log buffer enlarge
- Faster camera reconnect when another app releases the camera

### Tools
- **Thermal Guardian:** warns, and can stop recording, when the battery gets too hot
- **Profiles:** save and load recording setups
- **Custom stream quality:** bitrate, FPS and resolution
- **Device + mic audio** in screen recording (Android 10+)
- Settings search

### Security & privacy
- Remote access passwords hashed with salted PBKDF2, 8 characters minimum
- Login lockout after repeated failures
- **App Disguise:** the launcher icon becomes a working calculator; a PIN followed by `=` opens the app

> App Disguise is concealment, not encryption. The real name stays visible in Android's app settings, and recording notifications and camera/mic indicators are never hidden.

## `>_` Changed

- New package ID `com.trxshifat.fadcam`, so it installs beside the original
- Wider, high-contrast switches
- Redesigned calculator screen and icon
- Automatic update check is off by default

## `>_` Removed or hidden

- Weekly Pro reminder, promo cards and the Pro button on the home header
- Social, issue-report, review, tutorial and auto-update rows
- FadDrive upload entry and cloud account button
- "Coming Soon" placeholders

## `>_` Build

Push to the `test` branch to run **Build FadCam Debug APK** in GitHub Actions. Add these repository secrets first: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.

For a local build, clone the patched Media3 to the path used by `settings.gradle.kts`, set up signing in `local.properties`, then:

```bash
git clone --depth 1 https://github.com/anonfaded/media3-patched.git /tmp/media3-patched
./gradlew assembleDefaultDebug
```

## `>_` Responsible use

Record only where you are allowed to. Get consent where the law requires it. You are responsible for how you use this app.

## `>_` Credits & license

Built on [FadCam](https://github.com/anonfaded/FadCam) by [anonfaded](https://github.com/anonfaded) and its contributors. Modified by [TRxSHIFAT](https://github.com/TRxSHIFAT) in 2026.

Released under the [GNU GPL v3.0](LICENSE). If you distribute builds, you must also provide the source under the same license.
