# IFrame 1.1.0

**[Download IFrame-v1.1.0.apk](https://github.com/Hoangminhfcb/IFrame/raw/refs/tags/iframe-v1.1.0/downloads/IFrame-v1.1.0.apk)**

- Android 5.1 / API 22 or later; one APK for supported device architectures.
- Application ID: `nuts.deez.photoframeslideshow`.
- Version name: `1.1.0`; version code: `2`.
- Release build, without `android:debuggable`; signature schemes v1/v2/v3 verified.
- SHA-256: `dcc3832e6470415b3746e9ac7a0beba00af4b84c66aaec7acca8dd3a7c09a46d`.

## Install or update

1. Download the APK on the Android device and allow installation from that browser/file manager if requested.
2. Install over the existing IFrame app. Avoid uninstalling first: uninstalling deletes saved settings and private offline media.
3. Double-tap the frame to open Settings. Choose local media or configure your Immich server and API key on that device.
4. On a device with a light sensor, automatic night clock uses that sensor by default. Without one, optionally enable **Night clock → Use the front camera to estimate ambient brightness** and grant camera permission. Adjust its brightness threshold and stabilization delay for the room. Camera data is neither stored nor uploaded.
5. Android 5.1–7.x can use the existing notification gesture overlay. Android 8+ needs explicit Device Owner provisioning before managed kiosk can be enabled; installing an APK alone cannot grant this privilege. Follow the [managed kiosk setup](../README.md#managed-kiosk-on-android-8) only on a dedicated device you own/administer. Double-tap → Settings → **Exit kiosk** unlocks system navigation.

From a computer, select the intended device explicitly:

```powershell
adb devices -l
adb -s DEVICE_SERIAL install -r IFrame-v1.1.0.apk
```

The same APK was installed as an update on Huawei M2-A01L (Android 5.1.1) and Samsung SM-T385 (Android 9). Samsung's Device Owner provisioning and camera choice are device settings; they are not copied automatically to other tablets.

## Changes included

- Direct Immich access with fixed 4 GB offline media cache, download ahead, automatic recovery and optional offline-only playback.
- Calendar anniversaries, mixed/memory-first playback and a years-ago badge, including offline use.
- Selectable photo information; only capture date, capture device and named people enabled by default.
- Device decoding preflight and silent skipping of unavailable/unsupported media.
- Stable 2/3/4-photo pages during downloads; the full page interval starts after decoding.
- Foreground front-camera brightness estimation for tablets that expose no light sensor, including dark/bright hysteresis and camera cleanup.
- Managed kiosk for provisioned Android 8+ frames, with a visible exit control and retained power/restart menu on Android 9+.

## Signing and future updates

For compatibility with the devices already running this project's debug builds, this release APK is signed with the **existing local Android Debug certificate**. The application build itself is a non-debuggable release build. The keystore is not included in the repository or APK download. Future updates must retain this same private signing key to update these installations without uninstalling. A separately signed production/store build will not directly update these installations.

Signing certificate SHA-256: `228d3ae29c6a9b3231d3987f4c59bc62e4b5aa0fb9ed4fd31f47d2367921d8e2`.

Verify the file before distributing it further:

```powershell
Get-FileHash .\IFrame-v1.1.0.apk -Algorithm SHA256
```
