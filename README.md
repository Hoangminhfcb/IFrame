# IFrame

<p align="center"><img src="docs/iframe-logo.svg" width="128" alt="IFrame logo"></p>

**IFrame** turns an Android device into a digital photo frame, with local or direct Immich photo/video playback, offline caching, flexible layouts, and a night clock/calendar. No Google account is required.

## Download IFrame 1.1.0

**[Download the APK](https://github.com/Hoangminhfcb/IFrame/raw/refs/tags/iframe-v1.1.0/downloads/IFrame-v1.1.0.apk)** · [Installation, compatibility and release notes](downloads/README.md) · [SHA-256](downloads/SHA256SUMS.txt)

One APK supports Android 5.1 (API 22) and later, including the Huawei M2-A01L and Samsung SM-T385. Install it over the existing IFrame app to keep settings and offline media. Configure Immich/API keys on each device. Camera-based night detection is opt-in and needs camera permission; managed kiosk needs separate Device Owner provisioning on each Android 8+ device.

## Languages

English is the default app language, including on Vietnamese devices. Double-tap the frame, then choose **Language → English / Tiếng Việt**. The selection is saved, settings refresh immediately, and the frame updates when you return.

Tiếng Anh là ngôn ngữ mặc định. Chạm đúp khung ảnh để mở cài đặt, chọn **Language / Ngôn ngữ → Tiếng Việt**. Lựa chọn được lưu tự động; lịch, đồng hồ và thông báo cũng dùng ngôn ngữ đã chọn.

## Build and install

1. Install Android Studio, Android SDK 32, and JDK 17. Set `JAVA_HOME` to your JDK and configure `local.properties` with your SDK path (Android Studio can generate this file).
2. Open this project in Android Studio and sync Gradle, or run:

   ```powershell
   .\gradlew.bat assembleDebug
   ```

   On macOS/Linux: `./gradlew assembleDebug`.
3. Install `app/build/outputs/apk/debug/app-debug.apk` on Android 5.1 (API 22) or later. Grant media access, add photos/videos to shared storage, and double-tap to customize the frame.

For unit tests: `./gradlew testDebugUnitTest`. For device tests with an emulator/device connected: `./gradlew connectedDebugAndroidTest`.

## Publishing this repository

Upload the source, Gradle wrapper, this README, and `docs/iframe-logo.svg`. Keep machine-specific `local.properties`, signing keys, passwords, and ordinary build outputs out of Git. The versioned, verified APK in `downloads/` is intentionally tracked for direct download from the `iframe-v1.1.0` tag. Never upload its keystore. See `downloads/README.md` for the signing identity needed to preserve upgrades from existing installations.

The app display name is IFrame. The existing application ID (`nuts.deez.photoframeslideshow`) is retained so this build can update existing installations. The logo is provided as an editable SVG and Android vector/adaptive launcher icons.

A Google-Free slideshow app intended for digital photo frames running on Android.

For local playback, use your preferred file transfer/sync tool, such as SyncThing, to share the Pictures directory with the photo frame. Alternatively, select the direct Immich source described below to download media into the app's private offline cache.

By default the app reads all accessible public photos and videos from the device media library, including internal storage and removable cards. Settings can limit the source to /Pictures/ and its subfolders.  The app will generate a config.json file in the same folder which can be used to adjust the behaviour of the frame.  The config file will be reloaded each time the image changes, and the app will pull in any new images once all of the currently chosen images have been displayed.

---

## In-App Controls

### Swipe Left and Right
- Swipe left for the next photo; swipe right for the previous photo. Navigation wraps around the current album.

### Single Tap
- Tap the left half for the previous photo, or the right half for the next photo.

### Long Press
- Pauses or resumes the slideshow without a pause icon.

### Double Tap
- Opens a dedicated settings screen. Changes save automatically and apply when returning to the frame.

### Swipe Up and Down
- Modifies the rotation data in the image and redisplays it.  Swiping down does a clockwise rotation and swiping up does counter-clockwise.

### Physically rotating the device
- Will maintain the current image list and re-display the current image in the new orientation

---

## Config.json Options

### imageTime
- The amount of time each image is displayed for
- In seconds

### shuffle
- Should the images be displayed shuffled or alphabetically 
- true or false

### showFileNames
- Legacy option, ignored. Photo paths are never displayed.
- true or false

### activeHourStart
- The hour of the day when the frame should wake up and start showing images.  No support for minutes at the moment, as that level of granularity seems unnecessary.
- Integer, 0 to 23

### activeHourEnd
- The hour of the day when the frame should go to sleep and stop showing images.  No support for minutes at the moment, as that level of granularity seems unnecessary.
- Integer, 0 to 23

### ntpServer
- The NTP server that the frame will use to sync the time (if forceClockSync is enabled)
- String (an NTP server URL)

### forceClockSync
- Sync the system time with the specified NTP server.  Requires root.
- true or false

### ntpSyncInterval
- How frequently the clock should be synced with NTP
- In seconds

### fileTypes
- Legacy option, ignored by the library scanner. MediaStore supplies images/videos regardless of filename extension; legacy scanning recognizes common image and video extensions.
- List of strings (Filetypes, including the leading .)

### subdirectories
- A list of subdirectories within the /Pictures/ folder that can be enabled or disabled via config (Perhaps for seasonal images, etc)
- Each subdirectory entry includes two fields
  - **folder**
    - The folder name (without a leading or trailing slash)
    - String
  - **enabled**
    - Whether or not the folder should be included when loading new images
    - true or false


## Photo frame rendering

Requires Android 5.1 (API 22) or later. Build this project with JDK 17.
Photos retain their aspect ratio, with a dimmed, blurred copy filling the unused space.
An application-wide memory-bounded cache retains decoded photos and rendered collage pages across rotation and settings visits. Decode, EXIF correction, blur and collage composition run on a worker thread. Cache keys include file modification time, display size and rendering options.

## Frame overlays and ambient sleep

The upper-left overlay shows only **capture date, camera/capture device and named people** by default, when available. Open **Settings → Photo information fields** to choose capture date, camera/device, people, image dimensions, file size, description, location or video duration separately. Choices apply to local photos, Immich media, collages and videos; missing or disabled values are omitted. If every selected value is absent, no empty information panel is shown. The master **Show photo information** switch hides the entire panel. The lower-right clock shows current local time and date. A thin bottom bar counts toward the next photo.

With a light sensor, automatic sleep enters after 5 seconds at 2 lux or below and wakes after 5 seconds at 8 lux or above. Light thresholds and stabilization delay can be changed in Settings. Night mode requests low window brightness (3% by default), shows a fullscreen clock/calendar, stops slideshow/preloading/NTP scheduling and releases the partial wake lock. The night clock refreshes once per minute. The light listener remains active to detect morning. Actual minimum backlight is device-dependent. Waking restores brightness and the user pause state, starting a fresh photo interval.

### Camera-based darkness detection

Some tablets, including the tested SM-T385 firmware, do not expose Android `TYPE_LIGHT`. They cannot use a lux threshold to detect darkness. An optional **Night clock → Use the front camera to estimate ambient brightness** setting provides an alternative, disabled by default and requiring camera permission. Enabling it also enables automatic night clock. The camera source overrides the light sensor while selected; the unused lux control is disabled.

This uses the smallest supported YUV output of the **front camera only**, at the lowest available preview frame-rate range. After a short exposure warm-up, it samples a sparse grid from the luminance plane about once every two seconds, accounting for exposure/ISO gain when the camera supplies it. It does not create photos, encode video, use a microphone, detect faces, save frames or upload camera data. Camera use stops when the frame is paused/backgrounded or its settings screen opens. It remains active while the visible night clock is displayed so the frame can detect light returning.

The camera threshold is a relative brightness score, **not lux**: default 8/100, adjustable in Settings. A larger threshold enters night clock in a brighter room. A separate brighter wake threshold and the existing stabilization delay prevent flicker. Settings shows the last brightness score or an availability/permission hint. Camera direction, obstruction and automatic exposure affect the estimate; aim the lens toward the room and adjust sensitivity if needed. This consumes more power than a hardware light sensor. Camera failures cancel a pending mode transition and retry while the app is visible, without showing error messages over the slideshow.

`CameraBrightnessTest` checks luma sampling, padded buffers and exposure normalization. `CameraNightTest` checks real front-camera samples/closure and dark/bright debounce, night-clock entry, wake and preservation of manual pause. The optional configuration test runs only with an explicit `enableCameraDark=true` instrumentation argument on the requested device.

## Layouts, transitions and performance

Settings provides 1, 2, 3 or 4 photos per page. Two-photo layouts adapt to portrait/landscape; three photos use one large and two small cells; four use a 2 × 2 grid. Pages wrap; the final page uses the remaining photos without duplicating them. Swipes/taps move whole pages. Rotation gestures apply only to single-photo mode.

Transitions: none, fade, horizontal slide, subtle zoom, or random. Duration is configurable. Animation keeps two page references without allocating a screenshot for each transition and stops when sleeping/backgrounded.

Cache defaults to the maximum preset, targeting 70% of the process Java heap (not all physical RAM), with 35% and 55% alternatives. The budget also respects available system memory and leaves at least 64 MB of heap headroom where possible. Memory-pressure callbacks shrink the cache. Preloading scales to the budget and album size, up to 24 source-photo slots. Settings displays cache usage and lets users clear it.

Additional controls: shuffle/alphabetical order, fit/crop, blurred/black background, clock/photo-information/progress visibility, ambient sleep threshold and delay. A saved Settings preference takes precedence over the matching legacy config.json value.


### Random photo count and lightweight blur

Choose Random under photos per page to vary between 1 and 4 photos. Each page has a 60% chance of selecting one photo; the other 40% is shared evenly among 2, 3 and 4 photos. Album boundaries may increase the single-photo share, especially in small albums. A page plan is retained for the album cycle, navigation and rotation, so going back restores the same page layout; the last page uses the remaining photos. Preloading uses this same plan.

Blur backgrounds use the original lightweight three-pass blur on a 160-pixel thumbnail, with a dimmed center-crop backdrop. Background and foreground transition together without vignette, rounded clipping or shadow passes.


## Whole-device library and video

The library scanner queries MediaStore and, on Android 5.1-9, also scans readable shared storage recursively for unindexed files. Legacy scanning includes readable hidden/.nomedia folders but skips other apps' private Android/data and Android/obb directories. Encrypted and cloud-only media are not accessible. Scanning runs on a separate worker and suspends when sleeping/backgrounded. Settings includes a manual rescan and permission shortcut.

Images use Android platform codecs with optional EXIF metadata. Typical Android 5.1 formats: JPEG, PNG, WebP, BMP and GIF (first frame). HEIC/HEIF, AVIF, TIFF and RAW depend on device/OS decoder support and may be skipped. Content URIs support scoped storage on newer Android. READ_EXTERNAL_STORAGE remains for target SDK 32; granular image/video permissions are declared for a future target-SDK upgrade.

Videos play on their own page using TextureView/MediaPlayer, preserving gestures, clocks and dark overlays. They are muted by default (change in Settings), advance on completion and pause on long press or ambient sleep. Playback position is restored when possible. The progress bar tracks video duration. Video frames do not occupy the photo bitmap cache. Codec support depends on the device.

Before entering a playlist, local files and existing Immich cache files pass a device preflight in the background. Images must decode a sampled bitmap; videos need compatible audio/video decoders and a decodable video frame. New Immich downloads pass the same check before being published to the cache. File extensions alone do not establish support. Results are stored by file version and device build to avoid repeatedly opening known unsupported files. Changed files are rechecked; **Rescan library** also forces another check.

Preflight cannot guarantee every frame of a damaged video or prevent a file disappearing later. If decoding or playback still fails, IFrame logs the failure, keeps the previous photo visible and skips to the next usable item without an unsupported-file message, broken-image card or one-second error slide. A failed member of a collage is removed while its other photos remain available. Skipping preserves the paused state.

Large library lists are retained in memory across rotation instead of being placed in the saved-state Bundle.


## Operating hours

The frame runs 24 hours by default; legacy config.json active-hour values no longer silently stop navigation at night. Enable Operating hours explicitly in Settings to apply the start/end hours. Manual photo navigation remains available outside the schedule, while automatic playback pauses. Ambient-light sleep remains independent of the schedule.


## Night calendar and notification gestures

Ambient darkness now opens a fullscreen, black-background clock and monthly calendar, with today highlighted. Default window brightness is 3% (adjustable in Settings). Photos, video, scans and NTP remain suspended; only the clock/calendar refresh once per minute. The display stays awake. Double-tap the night calendar to open Settings; brighter ambient light restores normal playback and the earlier pause state.

On Android 5.1-7.x, a foreground-only transparent top-edge overlay can intercept notification pull-down gestures. It requires SYSTEM_ALERT_WINDOW permission and is controlled in Settings. The overlay is removed on pause/destroy and never intentionally covers other apps. Android 8+ uses managed kiosk instead; immersive fullscreen alone is not a notification lock.

### Managed kiosk on Android 8+

IFrame includes a minimal device-policy controller for dedicated photo frames. After explicitly provisioning IFrame as **Device Owner**, **Settings → Frame mode → Block notification pull-down** uses Android lock task mode. Notifications, Home and Recents are blocked while kiosk is active. Android 9+ keeps the power/restart dialog available. The slideshow, night calendar and both settings screens remain usable. The app never substitutes ordinary screen pinning when Device Owner is missing.

Device Owner is persistent device management, not an ordinary overlay permission. Provision it only on the intended dedicated device, with its owner's authorization. It may be refused if the device already has a Device Owner, accounts, users or incompatible provisioning state. This app does not remove accounts, reset the device or request wipe/password policies.

After installing the APK, an authorized setup from a trusted computer uses the intended device's ADB serial:

```powershell
adb -s DEVICE_SERIAL shell dpm set-device-owner nuts.deez.photoframeslideshow/.FrameDeviceAdminReceiver
```

Then open IFrame and enable notification blocking. To exit, double-tap the slideshow (or night calendar), open Settings and turn off notification blocking or tap **Exit kiosk**. IFrame stops lock task from the activity that started it before clearing its allowlist, keeping Settings usable while restoring normal system navigation. The photo permission button also exits kiosk before opening Android settings. **Remove IFrame device management** offers a separate confirmation to release Device Owner without erasing photos/settings; enabling managed kiosk afterward requires provisioning again. Android's owner-release API is deprecated and device-dependent, so ordinary **Exit kiosk** is the normal way to unlock navigation.

Reference: [Android managed lock task](https://developer.android.com/work/dpc/dedicated-devices/lock-task-mode). `FrameKioskTest` checks that unmanaged Android 8+ devices never fall back to screen pinning, and checks enable/exit behavior when explicitly run on a provisioned test frame.

## Immich as an additional slideshow source

Double-tap the frame and choose **Photos / videos → Slideshow source**:

- **Entire device library**: the existing local media source.
- **Pictures folder**: the existing Pictures source.
- **Immich server (direct)**: media fetched directly from your Immich server, with durable offline cache.

### Setup

1. On your Immich server, create an API key for the account whose media you want to display. The adapter expects `asset.read` and `asset.view`, plus the corresponding read permissions for album/person/tag selectors.
2. Double-tap the frame, open **Photos / videos → Configure Immich / offline cache**, and enter your server URL (for example, `https://photos.example.com`) and API key. A trailing `/api` is accepted. Use HTTPS to protect the key and media in transit; HTTP is also supported for local servers.
3. Test the connection. Optionally select albums, excluded albums, people, tags, favorites, a date range (`yyyy-MM-dd`), or a minimum rating (0 disables the rating filter; 1–5 sets the minimum). Pickers fill in IDs; manual entries accept comma-separated UUIDs.
4. Set the catalog refresh interval, then choose **Save** or **Save and download ahead on return**. The offline media cache is fixed at 4 GB (4096 MB), with no quota control.
5. In **Slideshow source**, select **Immich server (direct)** and return to the frame. Keep the frame open and connected while media downloads. To prepare for offline use, allow the desired media to download before disconnecting.

The adapter uses the Immich metadata search API with filters and cursor pagination; older server APIs may be incompatible. The connection test checks the server version and a search request, but does not verify every picker or media download permission. The key is encrypted with AndroidKeyStore and excluded from Android backup; enter your own key in the app.

### Playback and offline cache

Choosing a source replaces the active playlist; it never combines local photos with Immich. The selected source is saved. Opening Immich configuration does not select it automatically. The same MainActivity, gestures, 1–4/random photo layouts, transitions, video playback, overlays, night clock, ambient sleep and RAM cache settings are used for all sources. The application ID remains `nuts.deez.photoframeslideshow`, so installation updates the existing IFrame app and preserves its settings.

Immich media and catalog are stored in private persistent app storage. Catalog updates are staged and only replace the previous catalog when every API page succeeds. Incomplete downloads do not become playable media. When an asset changes on the server, its previous downloaded version remains playable until the replacement is ready. On connection failure the source uses its existing cache, without falling back to local photos. Previously downloaded photos remain available after app/device restarts.

### Memories

In **Configure Immich / offline cache → Memories**, choose:

- **Normal slideshow**: play all selected media normally.
- **Mix memories with normal photos**: begin with a memory and insert another after every configured number of normal photos (default 5). Memories repeat if needed to maintain this interval; all normal photos and all available memories remain reachable in each cycle.
- **Memories first**: show only matching cached memories; if none are cached, keep playing normal cached media. The fallback is recorded in settings and logs.

Matching photos and videos display an independent **On this day · N years ago** label, even when photo information is hidden. The optional recent anniversary window includes today and up to the previous 30 calendar days. Calendar calculations use the capture date recorded by Immich and the device calendar/timezone; they refresh while the frame is awake, including when playback is paused. February 29 matches a real February 29, rather than being moved to March 1 in non-leap years.

Memories are calculated from the selected library catalog, so the same album, people, tag, favorite and date filters still apply. Matching memories download before ordinary media. The feature also works offline for files already cached; it cannot show a memory that has never downloaded. Switching memory modes or offline mode reuses the same cache. The old **On this day** switch migrates to **Memories first**.

These are capture-date anniversaries, not Immich server birthday memories or person-age calculations. No `memory.read` permission is required.

### Connection and offline mode

Automatic offline fallback is always enabled for the Immich source. While the frame is awake, a separate check runs approximately once per minute, including during long photos, videos and manually paused playback. A failed request keeps cached media playing. On the next successful retry, the app refreshes the catalog and resumes downloads without waiting for the ordinary catalog refresh interval. Catalog/download updates are queued for the next automatic or manual page change: they never regroup a collage or restart its countdown while it is displayed, including when paused. Every photo page gets the full configured interval after decoding completes. Network work stops when the frame is backgrounded or in ambient night mode.

Enable **Offline only** to play downloaded media without contacting Immich. Disable it to resume automatic connection checks and downloading. Downloads and connection checks run silently while the slideshow plays: download counts, cache and connection status never appear over the photos. Open **Configure Immich / offline cache** to see cached file count, disk usage, last complete catalog sync and the latest background activity with its timestamp. Diagnostic messages also use the Android log tag `IFrameImmich`.

To prepare for travel or a planned server shutdown, disable **Offline only**, choose **Save and download ahead on return**, and leave the frame awake and connected until the desired content is cached. Then enable **Offline only** if you want to prevent server requests. If downloading is interrupted by an outage or app suspension, the requested download-ahead fill resumes on a later successful scan. The cache quota still limits what can be kept.

The media cache is fixed at 4 GB (4096 MB) across source configurations, including existing installations with an older custom quota. Cache trimming includes previous source configurations. Downloads reserve 128 MB of free device storage. Normal scans attempt up to 32 new files and resume around the catalog on later scans. Unavailable or invalid media is skipped for one hour so a bad asset does not block the rest of the library. The catalog refresh interval defaults to 30 minutes and can be set from 5 to 1440 minutes. **Save and download ahead on return** requests a larger offline fill and stops at the 4 GB limit. Only already downloaded files can play offline; a library larger than the cache cannot be fully available offline. Photos use server preview images rather than originals. Individual downloads are capped at 32 MB for previews and 150 MB for videos; Android codec support still applies. Clearing app data or uninstalling removes the private cache and saved connection settings.

### Names of people in photos

Metadata search requests include `withPeople: true`. When Immich returns named people in `people[].name`, the photo information shows a separate **People: Alice, Bob** line (**Trong ảnh: …** in Vietnamese). Blank names are omitted and duplicate names are combined. This displays the names assigned in Immich; the frame does not identify unnamed faces itself. Names are cached with each photo and work offline. A complete catalog refresh updates cached names without downloading unchanged photos again. Enable the existing **Show photo information** setting to display this line. See the official [search schema](https://raw.githubusercontent.com/immich-app/immich/main/server/src/dtos/search.dto.ts) and [asset response schema](https://raw.githubusercontent.com/immich-app/immich/main/server/src/dtos/asset-response.dto.ts).

If the frame shows no Immich media, test the connection, check the selected filters and **Include videos**, and leave the frame online to populate its cache. HTTP 401 indicates an API key problem; HTTP 403 indicates missing key permissions. After changing the server, key or filters, the app uses a separate cache scope, so previously downloaded media may not be available for the new selection.

No ImmichFrame/Immich Kiosk service is required. This adds an Immich media source, not a second app or a replacement slideshow interface. Weather, external event calendars, multiple simultaneous Immich accounts and remote management are not added by this adapter.

### Features considered from ImmichFrame and Immich Kiosk

The upstream documentation reviewed on December 5, 2026 describes [ImmichFrame configuration](https://raw.githubusercontent.com/immichFrame/ImmichFrame/main/docs/docs/getting-started/configuration.md), [Kiosk memories](https://docs.immichkiosk.app/configuration/memories/), [Kiosk offline mode](https://docs.immichkiosk.app/configuration/offline-mode/), and [Kiosk display options](https://docs.immichkiosk.app/config-example/).

| Feature or idea | IFrame implementation |
| --- | --- |
| Memories, recent anniversaries and memory frequency | Local anniversary calculation, three playback modes, configurable recent-day window and spacing, years-ago badge |
| Offline media | Persistent cache on the Android device itself; works even if both the network and Immich are unavailable. Kiosk's documented offline mode stores files on its Kiosk server and still needs a connection to that server. |
| Download ahead and reconnect | Fixed 4 GB offline fill, automatic retry, explicit offline-only switch; connection/cache status in settings and logs |
| Photo metadata | Cached capture date, description, location, camera and named people supplied by the metadata search response |
| Layouts, clock, transitions, sleep | Existing native IFrame layouts, effects, video playback, clock and ambient night calendar |
| Birthday memories, person age, live photos, QR links, weather, external calendars, multiple accounts and remote controls | Possible future additions; not implemented in this update |

Device regression tests: `ImmichIntegrationTest` checks the three source choices, clearing old playlists when switching while keeping layout settings, authenticated direct download, and reopening the cached source after the fixture server becomes unreachable.

`ImmichMemoriesTest` covers calendar boundaries, leap days, invalid dates, memory spacing and empty-memory fallback. `ImmichOfflineTest` uses an authenticated loopback fixture to check forced offline mode without requests, server outage/recovery, read timeouts, atomic catalog refresh, safe asset replacement, unavailable assets, invalid-image/video rejection, and silent handling of a late decode failure during paused offline playback. `MediaPresentationTest` checks default and selectable information fields, RAM-cache refresh when choices change, collage failure isolation, local media preflight and persisted verdict invalidation, and a supported AVC/AAC video fixture.

`CollageTimingTest` injects multiple download batches during 2-, 3- and 4-photo pages, checks the complete display interval and paused/manual navigation, and deliberately delays decoding longer than the selected interval to verify that the countdown starts after rendering.

The synthetic 1-second test asset `app/src/androidTest/assets/supported-avc.mp4` was generated using FFmpeg (a solid-color frame and silent audio), without third-party media:

```powershell
ffmpeg -f lavfi -i "color=c=0x32695b:s=160x120:r=2:d=1" -f lavfi -i "anullsrc=r=44100:cl=mono" -t 1 -c:v libx264 -profile:v baseline -level:v 3.0 -pix_fmt yuv420p -c:a aac -b:a 32k -movflags +faststart -shortest app/src/androidTest/assets/supported-avc.mp4
```

Run these tests with an Android emulator or device connected:

```powershell
.\gradlew.bat connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.class=nuts.deez.photoframeslideshow.ImmichIntegrationTest"
.\gradlew.bat connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.class=nuts.deez.photoframeslideshow.ImmichOfflineTest"
```
