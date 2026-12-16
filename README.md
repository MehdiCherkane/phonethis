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
5. Tap **Copy**, then paste the code into the PhoneThis extension options on your computer.
6. Turn the switch off to stop the receiver. No new jobs are accepted while it is off.

While a download runs, the app shows progress, and finished files are saved to:

- **MP3** → `Music/PhoneThis` (visible in music players)
- **MP4** → `Movies/PhoneThis` (visible in gallery/player apps)

Jobs are listed in memory for the current app process. There is no history database, retry, playlist support, or login/cookie support.

## Pairing the extension (one-time)

1. Load the unpacked extension from `extension/` in Chrome/Brave (`chrome://extensions` or `brave://extensions`, enable Developer mode, **Load unpacked**). See the extension section below for details.
2. Open the extension options, paste the pairing code copied from the phone, and click **Save & test**.
3. Grant the extension access to the exact phone origin when prompted and confirm it shows connected.

If the phone's IP changes (new Wi-Fi lease, reconnection), copy the new pairing code from the phone and paste it again.

## Home screen and context menu

In Chrome/Brave, right-click a video link or page and choose **Send to phone**, then one of:

- **Audio (MP3)**
- **Video (Best)**
- **Video (1080p)**
- **Video (720p)**

You get a browser notification with the result. The phone queues downloads one at a time (up to 20 queued/running jobs).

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
```

The full contract (valid pairs, limits, error codes) is in [docs/protocol.md](docs/protocol.md).

## Troubleshooting

- **Extension can't reach the phone (`unreachable`)**: make sure both devices are on the same Wi-Fi, not a guest network or one with client isolation; VPNs on either device can also block LAN traffic. Check the receiver switch is on and try the curl ping above.
- **Phone IP changed**: open the PhoneThis app and copy the new pairing code into the extension options again.
- **Port 8765 already in use**: the app shows "Port 8765 is already in use. Close whatever is using it and try again." Stop the other app and turn the switch on again.
- **No Wi-Fi**: the app shows "Connect to Wi-Fi, then turn on Ready to receive again." Connect to Wi-Fi and turn the switch on again.
- **GitHub unreachable on start**: the app tries to update yt-dlp from GitHub each time the receiver starts. If GitHub is unreachable, it logs the failure and continues with the bundled version, so the receiver still starts. If engine initialization itself fails, the receiver stops and shows the error.
- **A download fails**: the job row shows `Failed: <last yt-dlp error line>`. Sites change often; updating yt-dlp (by restarting the receiver with GitHub reachable) usually fixes extraction failures. Channel/playlist URLs are not supported.
- **Phone screen off**: a partial wake lock is held while jobs are active, so downloads continue with the screen off.

## Limitations

- Same home Wi-Fi only; no cloud relay, remote access, or push.
- Android 10+ only; no iOS app.
- Plain HTTP on the LAN with a 128-bit token header — use only on a trusted home network.
- No playlists, channels, live streams, cookies/login, age-restricted/private/members-only/paid/DRM content, subtitles, or arbitrary resolutions.
- No QR pairing, mDNS discovery, automatic re-pairing after IP changes, token rotation UI, or persistent history.
- No retries.

## Licence and YouTube terms

- `youtubedl-android` and its FFmpeg artifact are GPL-3.0; yt-dlp is Unlicense. This APK is a personal, sideloaded build and is not published to any app store or the Chrome Web Store. If you ever distribute the APK, GPL source obligations apply.
- Downloading YouTube content violates YouTube's Terms unless the content is yours or licensed. Use PhoneThis only for content you own or are allowed to download.

## Verification status

The JVM unit tests, the instrumented MediaStore saver test (emulator API 36), the LAN protocol over the receiver, and real MP3/MP4 downloads were verified on the Android emulator. Verification on a physical phone on the same Wi-Fi as the computer, and manual browser verification of the extension, still need to be done by the user.
