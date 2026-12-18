# PhoneThis

Right-click a video link on your computer, pick an output, and your Android phone downloads it over home Wi-Fi and saves it for offline watching or listening. The computer only sends the link; the phone does all the downloading.

Personal, sideloaded tool. Same Wi-Fi only — no cloud, no accounts, no relay.

## Repo layout

```
phonethis/
├── README.md
├── docs/
│   ├── protocol.md                 # LAN contract shared by phone and extension
│   └── superpowers/specs/          # design spec
├── android/                        # Android app (Kotlin + Jetpack Compose, minSdk 29)
└── extension/                      # Unpacked Chrome/Brave MV3 extension (plain ES modules)
```

## Prerequisites

- **JDK 17 or 21** for Gradle. The Android build uses JDK 21 here.
- **Android SDK** with platform 36 and build-tools; `android/local.properties` must point `sdk.dir` at your SDK (Android Studio writes this for you).
- **Android device or emulator** running Android 10 (API 29) or newer.
- **Node 20+** for extension unit tests (`node --test`).
- **Chrome or Brave** for the extension.

## Build and install the Android app

```bash
cd android
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Unit tests:

```bash
cd android
./gradlew :app:testDebugUnitTest
```

Instrumented MediaStore test (emulator or connected phone):

```bash
cd android
./gradlew :app:connectedDebugAndroidTest
```

## Using the phone app

1. Connect the phone to your home Wi-Fi.
2. Open **PhoneThis** and turn on **Ready to receive**.
3. Allow notifications on Android 13+ (the receiver still starts if you deny).
4. Wait until the card shows the pairing code:
   `<ipv4>:8765#<32 lowercase hex token>`
5. Tap **Copy pairing code**, then paste the code into the PhoneThis extension options on your computer.
6. Turn the switch off to stop the receiver. No new jobs are accepted while it is off.

The app has three bottom tabs:

- **Videos** — MP4 jobs, saved to `Movies/PhoneThis` and visible in gallery/player apps.
- **Audio** — MP3 jobs, saved to `Music/PhoneThis` and visible in music players.
- **Settings** — save locations, app version, and a placeholder for future preferences.

The receiver switch and pairing code stay available on both the Videos and Audio tabs. Downloaded MP3/MP4 files carry the video thumbnail as embedded cover art, and finished cards show the thumbnail next to the title. While a download runs, its card shows what the phone is doing while waiting — `Checking video…`, `Preparing download…`, `Downloading…`, `Converting to MP3…` or `Finishing video…`, `Embedding cover…`, and `Saving to phone…` — with a live progress bar, downloaded/total size, speed, and ETA during the transfer. Once bytes stop flowing, the step label replaces stale 100% details. YouTube jobs use yt-dlp's JS-free `visionos` client fast path first and automatically retry once with the default client if extraction fails before progress starts. Fragmented HLS downloads report progress by completed fragments, so the bar follows the transfer instead of jumping to 100% on an early size estimate. Fragmented downloads use up to 8 concurrent connections where the source supports it. Tap a finished single-video card to open it in the phone's default media player; if no player is installed or the saved location is unavailable, a toast explains what happened.

Full-playlist jobs appear as one card in the tab matching their format. The card shows the playlist title, `2 of 5 · Video (Best)`-style item progress, the current item title, and overall percentage. Each finished item is saved immediately to `Movies/PhoneThis` or `Music/PhoneThis` and its thumbnail updates the card. A failed item does not stop the remaining items; when the loop ends the card shows `N saved` (and `M failed` if any). If every item fails, the card shows **Download failed** with the last error.

Jobs are listed in memory for the current app process. There is no history database, retry, or login/cookie support. Tapping a single-video card opens the saved file; it does not add playback controls inside PhoneThis, and finished playlist cards are not tappable.

## Load and pair the extension (Brave or Chrome)

Brave is Chromium-based and runs Chrome MV3 extensions. Brave 1.99 (Chromium 157) was used for browser verification; Chrome works the same way.

1. Open `brave://extensions` (or `chrome://extensions`) and enable **Developer mode**.
2. Click **Load unpacked** and select the `extension/` folder in this repo.
3. Click the **PhoneThis** toolbar icon; the options page opens in a tab.
4. On the phone, turn on **Ready to receive**, tap **Copy**, and paste the code into the options page.
5. Click **Save & test**. When the browser asks to allow access to `http://<phone-ip>:8765/*`, allow it.
6. The status line should read: `Connected. Right-click a link on any page → Send to phone.`

The browser needs access to that exact origin only. If the phone's IP changes (new Wi-Fi lease, reconnection), copy the new pairing code from the phone, paste it, and **Save & test** again; the old origin permission is removed after the new one is granted.

Extension unit tests (Node 20+, run from `extension/`):

```bash
cd extension
node --test
```

## Sending a link

In Brave/Chrome, right-click a video link or page and choose **Send to phone**, then one of:

- **Audio (MP3)**
- **Video (Best)**
- **Video (1080p)**
- **Video (720p)**
- **Full playlist · Audio (MP3)**
- **Full playlist · Video (Best)**
- **Full playlist · Video (1080p)**
- **Full playlist · Video (720p)**

The full-playlist items download every video in the playlist sequentially with the chosen format/quality; the normal items send only the single video. The right-clicked link is used when it is an `http(s)` URL; otherwise the page URL is used. Media stream URLs (`blob:`/`srcUrl`) are never sent. The phone queues downloads one at a time (up to 20 queued/running jobs) and the browser shows a notification with the result:

- Success: `Sent to phone: <label>`
- Unreachable: `Phone not reachable. Check you're on the same Wi-Fi and 'Ready to receive' is on.`
- Wrong token: `Wrong pairing code. Copy a fresh one from the phone app.`
- Bad link: `That link doesn't look like something the phone can download.`
- Queue full: `Phone queue is full. Try again when a download finishes.`
- Server error: `Phone couldn't accept the request. Open the app to check it.`
- Not paired: `Not paired yet. Click the PhoneThis icon and paste the code from your phone.` (also opens the options page)

## Debugging the phone receiver with curl

With the receiver on, run these from your computer on the same Wi-Fi (replace `IP` and `TOKEN` with the values from the phone's pairing code):

```bash
IP=192.168.1.42
TOKEN=0123456789abcdef0123456789abcdef

# Ping — expect {"ok":true}
curl -s -H "X-Auth-Token: $TOKEN" "http://$IP:8765/ping"

# Wrong token — expect 401
curl -s -o /dev/null -w '%{http_code}\n' -H "X-Auth-Token: wrong" "http://$IP:8765/ping"

# Enqueue an MP3 — expect {"ok":true}
curl -s -X POST "http://$IP:8765/enqueue" -H "X-Auth-Token: $TOKEN" -H "Content-Type: application/json" \
  -d '{"url":"https://www.youtube.com/watch?v=dQw4w9WgXcQ","format":"mp3","quality":"best"}'

# Enqueue a 720p MP4 — expect {"ok":true}
curl -s -X POST "http://$IP:8765/enqueue" -H "X-Auth-Token: $TOKEN" -H "Content-Type: application/json" \
  -d '{"url":"https://www.youtube.com/watch?v=dQw4w9WgXcQ","format":"mp4","quality":"720"}'

# Enqueue a full playlist as MP3 — expect {"ok":true}
curl -s -X POST "http://$IP:8765/enqueue" -H "X-Auth-Token: $TOKEN" -H "Content-Type: application/json" \
  -d '{"url":"https://www.youtube.com/playlist?list=PL...","format":"mp3","quality":"best","playlist":true}'
```

The full contract (valid pairs, limits, error codes) is in [docs/protocol.md](docs/protocol.md).

## Troubleshooting

- **Extension can't reach the phone (`unreachable`)**: make sure both devices are on the same Wi-Fi, not a guest network or one with client isolation; VPNs on either device can also block LAN traffic. Check the receiver switch is on and try the curl ping above.
- **Phone IP changed**: open the PhoneThis app and copy the new pairing code into the extension options again.
- **Wrong pairing code**: the options page shows `Wrong pairing code. Copy a fresh one from the phone app.` Re-copy the code from the phone's Ready state and click **Save & test**.
- **Browser can't get access to the phone address**: if you click Block/Deny on the permission prompt, nothing is saved; click **Save & test** again and allow it. If the browser blocked it permanently for that origin, remove and re-add the extension's site access from the extension details page.
- **Port 8765 already in use**: the app shows "Port 8765 is already in use. Close whatever is using it and try again." Stop the other app and turn the switch on again.
- **No Wi-Fi**: the app shows "Connect to Wi-Fi, then turn on Ready to receive again." Connect to Wi-Fi and turn the switch on again.
- **GitHub unreachable on start**: the app tries to update yt-dlp from GitHub each time the receiver starts. If GitHub is unreachable, it logs the failure and continues with the bundled version, so the receiver still starts. If engine initialization itself fails, the receiver stops and shows the error.
- **A download fails**: the card shows **Download failed** with the last yt-dlp error line underneath. Sites change often; updating yt-dlp (by restarting the receiver with GitHub reachable) usually fixes extraction failures. Channel URLs are not supported; use the **Full playlist** menu item for playlists.
- **Tapping a finished card does nothing or shows a toast**: install or enable a gallery/video or music player for that file type, or open the file from your Files app in `Movies/PhoneThis` / `Music/PhoneThis`. Files are removed only if you delete them yourself.
- **The card sits on `Starting download…` or a phase label**: yt-dlp is still starting or resolving the link; the card then switches to `Checking video…`, `Preparing download…`, live byte progress once data flows, and post-download steps such as `Converting to MP3…` / `Finishing video…`, `Embedding cover…`, and `Saving to phone…`. HLS downloads advance as fragments complete.
- **YouTube extraction is slow or fails**: jobs request the JS-free `visionos` player client first, skipping yt-dlp's per-job QuickJS challenge. If extraction fails before any progress starts, the app clears the work directory and retries once with yt-dlp's default client automatically; failures after progress starts and cancellations are not retried.
- **Phone screen off**: a partial wake lock is held while jobs are active, so downloads continue with the screen off.
- **Browser says unreachable**: check the computer's firewall or VPN; a VPN or firewall can block access to local network addresses like `http://192.168.x.x:8765` even when both devices are on the same Wi-Fi. Also confirm the phone's receiver switch is still on (the phone IP may have changed).

## Limitations

- Same home Wi-Fi only; no cloud relay, remote access, or push.
- Android 10+ only; no iOS app.
- Plain HTTP on the LAN with a 128-bit token header — use only on a trusted home network.
- No channels, live streams, cookies/login, age-restricted/private/members-only/paid/DRM content, subtitles, or arbitrary resolutions.
- Playlist downloads are sequential and all-or-nothing per item: there is no playlist picking UI, reordering, resume, or retry of failed items, and a playlist that fails entirely is not retried.
- Card thumbnails are cached in the app cache directory and are not saved as separate image files; cleared app cache removes card thumbnails while downloads keep their embedded art.
- No QR pairing, mDNS discovery, automatic re-pairing after IP changes, token rotation UI, or persistent history.
- No retries.

## Licence and YouTube terms

- `youtubedl-android` and its FFmpeg artifact are GPL-3.0; yt-dlp is Unlicense. This APK is a personal, sideloaded build and is not published to any app store or the Chrome Web Store. If you ever distribute the APK, GPL source obligations apply.
- Downloading YouTube content violates YouTube's Terms unless the content is yours or licensed. Use PhoneThis only for content you own or are allowed to download.

## Verification status

Verified:

- JVM unit tests and the instrumented MediaStore saver test (emulator API 36).
- Phone app on the Android emulator (API 36): receiver states, real HTTP protocol responses (via an on-device shell client because the emulator's Wi-Fi IP is NAT-isolated from the host), real MP3/MP4 downloads saved to `Music/PhoneThis` and `Movies/PhoneThis`, receiver-off and mid-download cancellation, screen-off download, Wi-Fi-off error, and a failed channel URL followed by a successful job.
- UI polish pass (emulator API 36): live cards showed percentage, size, speed and ETA for both MP4 and MP3 jobs against a throttled local HTTP source; finished cards opened the Gallery movie player and Music audio preview; Videos/Audio/Settings tabs, receiver state across tab switches, and light/dark screenshots were checked.
- Thumbnails and playlists (emulator API 36): real single MP4 and a 3-item playlist saved to `Music/PhoneThis`; card thumbnails rendered from cache (format badge fallback when absent); downloaded MP4/MP3 files carried an embedded MJPEG `attached_pic` cover art stream (checked with `ffprobe`); playlist card showed `1 of 3 · Audio (MP3)`, current item title, overall percentage, then `3 saved` and `Saved to Music/PhoneThis` with the final item thumbnail; each item appeared in `Music/PhoneThis` as it finished; finished playlist cards are not clickable.
- Download speed and live phases (emulator API 36, yt-dlp 2026.12.12): the same MP3 V0 job dropped from 31.7 s with the default client (first progress at 24.8 s after the QuickJS challenge) to ~13.5 s with `player_client=visionos` (extraction ready at ~4.0 s), with identical format selections. App E2E jobs saved in ~12.7 s (MP3), ~15.9 s (720p, 1280×720 AV1/AAC + embedded MJPEG cover), and ~14.4 s (1080p, 1920×1080 + embedded cover) from yt-dlp start to saved file, with unchanged files/covers. Live cards showed `Checking video…`, `Preparing download…`, byte details, `Converting to MP3…` / `Finishing video…`, `Embedding cover…`, and `Saving to phone…`; a 3-item MP3 playlist kept `1 of 3` / `2 of 3` / `3 of 3 · Audio (MP3)`, cleared stale progress and stage on each item change, and ended at `3 saved` with its thumbnail.
- Extension: all Node unit tests; extension loaded unpacked in Brave 1.99 headless (no manifest/service-worker errors); options page pairing, persistence, wrong-token error, permission pre-grant, and `GET /ping` against a local protocol server; background click handler (dispatched through the extension event) posting to that server with the right URL/format/quality, creating notifications, rejecting non-`http(s)` targets, falling back from a non-link to the page URL, and handling an unreachable phone.

Still needs one manual pass by you:

- Physical Android phone on the same home Wi-Fi as the computer, with the real `curl`/browser flow, including card thumbnails, live download phase labels, and a real full-playlist download; emulator timings are a proxy, so real-phone timing for the JS-free path still needs measuring.
- Real-phone check that tap-to-play opens your preferred player and that live speed/ETA look right on your Wi-Fi (the emulator check used a local server and the emulator's built-in Gallery/Music handlers).
- Interactive Brave/Chrome: clicking the actual right-click context menu items (including the four **Full playlist** items), accepting the permission prompt in the browser UI, and seeing OS notifications. Android emulator Wi-Fi (`10.0.2.16`) is not reachable from the host machine, so phone↔computer communication over the LAN is covered by unit tests plus on-device protocol checks, not by a host-to-phone request.
