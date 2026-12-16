# PhoneThis Design

**Date:** 2026-12-16
**Status:** Draft for your approval. Nothing has been built yet.

## Intent and why

Today, saving a video found on YouTube on the computer for later on the phone takes a chain of manual steps: open the phone, open YouTube history, copy the link, paste into Snaptube, pick format/quality. The goal is one action on the computer: right-click a video link or page, choose an output, and have the phone download it in the background with no further taps.

The computer only sends a small request. The phone does all downloading, using its own connection, and saves the result where normal phone apps can find it.

## Goals

- In Chrome on the computer: right-click a link or page → **Send to phone** → pick one of four outputs → done.
- The phone downloads without further interaction and saves:
  - MP3 → `Music/PhoneThis`, visible to normal music players.
  - MP4 video → `Movies/PhoneThis`, visible to normal gallery/player apps.
- Works with both devices on the same home Wi-Fi, with no server or account to run.
- Clear failure messages on both sides; the phone never shows "Ready" unless it is actually listening.
- A personal, sideloaded debug APK. No Play Store or Chrome Web Store release.

## Non-goals (v1)

- iPhone/iOS.
- Working from outside the home network (no relay, cloud, or push notifications).
- Playlists, channels, whole-channel downloads, live streams, or scheduled downloads.
- Logging into sites (cookies), age-restricted/private/members-only videos, paid content, DRM-protected content.
- Subtitles, thumbnail/metadata embedding, format conversion other than MP3 extraction, or choosing arbitrary resolutions.
- QR-code pairing, mDNS/automatic discovery, automatic re-pairing after the phone IP changes, or a settings/history database.
- Regenerating the pairing token from the UI.
- Publishing the extension or app to any store.

## Constraints and risks

- **YouTube terms:** Downloading YouTube content violates YouTube's Terms unless the content is yours or licensed. This is a personal tool only.
- **Licences:** `youtubedl-android` and its FFmpeg artifact are GPL-3.0. yt-dlp is Unlicense. If the APK is ever distributed, GPL source obligations apply. It will not be published.
- **Engine freshness:** Sites change and yt-dlp must be updated. The app refreshes yt-dlp from GitHub each time the receiver starts, and still starts with the bundled/previous version if GitHub is unreachable.
- **LAN only:** Phone and computer must be on the same Wi-Fi. Guest Wi-Fi/client isolation blocks it. A phone IP change requires pasting a fresh pairing code from the phone.
- **Transport security:** Traffic is plain HTTP on the local network with a 128-bit random token in a header. Anyone who can sniff the Wi-Fi or knows the token and address could enqueue downloads. Acceptable for a trusted home Wi-Fi, not for public networks.
- **Android version:** minSdk 29 (Android 10). This is an assumption about the phone and is called out for confirmation.
- **No real-device verification yet:** The final end-to-end check must run on a real Android phone on the same Wi-Fi as the computer. An emulator can cover unit tests and MediaStore saving, not the LAN-from-PC step.

## Approaches considered

1. **Fork/trigger the friend's open-source downloader.** Dropped: no source code is available any more.
2. **Trigger an existing open-source app (Seal/YTDLnis) via intents/share sheet.** Dropped: still needs taps in the other app, and neither exposes a headless "enqueue this URL with this format" contract we control.
3. **Chrome extension + our own Android app, direct over same Wi-Fi (chosen).** The PC only sends a small JSON job to an HTTP listener in our app. No cloud, no PC helper, smallest moving surface. The phone app embeds yt-dlp so it can download from any site yt-dlp supports.
4. **Same app but with a cloud relay/push.** Deferred. Works away from home, but adds hosting, accounts/push setup, and a bigger failure surface. The protocol keeps delivery isolated so a relay can replace LAN later without touching the downloader.

**Downloader engine choice inside the phone app:** `youtubedl-android` 0.18.1 (library + ffmpeg artifacts) instead of NewPipeExtractor (YouTube-only, no general sites) or writing our own extractor. It bundles Python, yt-dlp, FFmpeg, and QuickJS, supports updating yt-dlp at runtime, and is the same proven base used by Seal.

## Architecture

```
Chrome (PC)                              Phone (Android 10+)
┌───────────────────────────┐            ┌──────────────────────────────────────┐
│ PhoneThis extension      │            │ MainActivity (Compose UI)            │
│  context menu + options   │            │  toggle, pairing code, job list      │
│  lib/pairing + lib/client │            └───────────────┬──────────────────────┘
└─────────────┬─────────────┘                            │ observes / starts / stops
              │ POST /enqueue over home Wi-Fi            ▼
              │ http://<phone-ip>:8765/enqueue   ┌──────────────────────────────┐
              └─────────────────────────────────►│ ReceiverService (foreground)  │
                  X-Auth-Token + small JSON      │  LanServer (NanoHTTPD)        │
                                                 │  RequestRouter (pure logic)   │
                                                 │  DownloadCoordinator (queue)  │
                                                 │   ├─ YtDlpEngine (yt-dlp+ffmpeg)
                                                 │   └─ MediaStoreSaver          │
                                                 └──────────────────────────────┘
```

Repo layout (new git repo at `~/Projects/phonethis`):

```
phonethis/
├── README.md
├── docs/protocol.md          # contract both sides implement
├── android/                  # Gradle project, single :app module
└── extension/                # unpacked Chrome MV3 extension, no bundler
```

## Decisions (my calls, easy to change before coding)

| Topic | Decision |
|---|---|
| Working name | PhoneThis; Android `applicationId`/namespace `dev.phonethis` |
| Phone target | Android 10+ (minSdk 29), compile/target SDK 36, Kotlin + Jetpack Compose |
| Menu items | `Audio (MP3)`, `Video (Best)`, `Video (1080p)`, `Video (720p)` under one `Send to phone` submenu |
| Formats | MP3 audio (`bestaudio/best`, extracted at V0) and MP4 video, merged to MP4 when separate streams are used |
| Resolution | Height caps ≤1080 or ≤720 for the two fixed options; `Best` picks best MP4-compatible streams |
| Pairing | One paste-able code shown by phone: `<ipv4>:8765#<32 lowercase hex token>` |
| Auth | Header `X-Auth-Token: <token>` on every request; constant-time compare |
| Transport | Plain HTTP on the phone's Wi-Fi IPv4 only, port 8765 |
| Queue | Sequential downloads, max 20 queued/running jobs, no retries |
| Engine updates | Attempt yt-dlp stable update on every receiver start; ignore update failure; init failure stops the receiver with an error |
| Screen-off downloads | Foreground service + partial wake lock only while jobs are active |
| Job history | In memory for the current app process; cleared when the process dies |
| Extension tooling | Plain ES modules, no bundler, Node built-in test runner, optional host permission requested for the exact phone origin |

## Protocol (`docs/protocol.md`)

- Port: `8765`. Pairing text: `"<ipv4>:8765#<32 lowercase hex>"`. Token is 16 random bytes hex-encoded.
- Every request carries `X-Auth-Token`. Auth is checked before routing, body reading, or JSON parsing; an unauthenticated request gets `401` without its body being read.
- `GET /ping` → `200 {"ok":true}` when token is valid. Used by "Save & test" in extension options.
- `POST /enqueue`, `Content-Type: application/json`, body ≤ 8192 bytes:
  ```json
  {"url":"https://www.youtube.com/watch?v=abc123","format":"mp4","quality":"1080"}
  ```
  Valid `(format, quality)` pairs: `("mp3","best")`, `("mp4","best")`, `("mp4","1080")`, `("mp4","720")`.
  Accepted → `200 {"ok":true}` (job queued, not finished).
- Error body is always `{"ok":false,"error":"<code>"}`:
  - `400 invalid_request` — malformed JSON, missing/wrong-typed fields, invalid pair, URL not `http(s)`, URL > 2048 chars, URL containing whitespace/control chars, missing/invalid Content-Length, unreadable body.
  - `413 invalid_request` — declared or actual body > 8192 bytes.
  - `401 unauthorized` — missing/wrong token.
  - `404 not_found` — unknown path. `405 method_not_allowed` — wrong method on a known path.
  - `429 queue_full` — 20 jobs already queued/running.
- URLs are passed to yt-dlp as a separate argument, never through a shell. A URL must parse as an absolute `http`/`https` URI with a non-empty host and no leading dash.
- Extension maps results to these internal error keys: `unreachable`, `unauthorized`, `invalid_request`, `queue_full`, `server_error`; success only on HTTP 200 with JSON `{"ok":true}`.

## Phone app behavior

### UI (single Compose screen)

- App title **PhoneThis**.
- Card with a **Ready to receive** switch and status:
  - Off: "Turn on to accept downloads from your computer on this Wi-Fi."
  - Starting: spinner + "Starting downloader…".
  - Ready: "On your computer: right-click a video link and choose Send to phone." Shows pairing code in monospace with a **Copy** button and "Paste this into the PhoneThis extension options. Both devices must be on the same Wi-Fi."
  - Error: error message and "Fix the issue, then turn the switch on again."
- **Downloads** section: empty text "Nothing yet.", otherwise a list showing output label, status, progress bar/percent while running, file name when done, error message when failed.
- Turning the switch on asks for notification permission on Android 13+ (allowed or denied, the receiver still starts), then starts the foreground service. Turning it off stops the service.
- No manual URL entry, no clear-history button, no settings screen, no token regeneration.

### Receiver lifecycle (`ReceiverService`)

- Started with `ACTION_START` via `startForegroundService`. Immediately calls `startForeground` with a "Starting receiver…" notification (special-use FGS type) so Android does not kill it.
- Startup order: state `Starting` → find active Wi-Fi IPv4 (if none: error "Connect to Wi-Fi, then turn on Ready to receive again." and stop) → initialize engine and attempt yt-dlp stable update → start HTTP server bound to that Wi-Fi IP on port 8765 → state `Ready(ip, 8765)` + notification "Ready to receive · ip:8765".
- Duplicate start intents while started are ignored. Only started from the foreground activity.
- Startup failures (engine init, bind/port in use, no Wi-Fi) set state `Error(message)`, clean up any partial resources, remove the foreground notification, and stop.
- Toggling off calls `stopService`: stops the HTTP server, cancels the download worker, kills any running yt-dlp process, deletes its temp directory, marks active jobs failed with "Receiver stopped", releases the wake lock, removes the notification, and sets state `Stopped` (an existing Error state is preserved).
- No network callback in v1: if Wi-Fi drops or the phone's IP changes, the user toggles the switch off/on and re-copies the pairing code.

### Download pipeline

1. Router validates and calls `DownloadCoordinator.tryEnqueue(request)`. Queue cap 20 active (queued/running); false → HTTP 429.
2. `JobStore` assigns an id and adds a `QUEUED` job; the coordinator worker takes jobs one at a time.
3. Worker creates `cacheDir/downloads/job-<id>/`, marks job `RUNNING`, and calls the engine:
   - Common yt-dlp args: `--no-playlist --no-mtime --newline -o "<workDir>/%(title).120B [%(id)s].%(ext)s"`.
   - MP3: `-f bestaudio/best -x --audio-format mp3 --audio-quality 0`.
   - MP4 Best: `-f "bestvideo[ext=mp4]+bestaudio[ext=m4a]/best[ext=mp4]/best" --merge-output-format mp4`.
   - MP4 1080p: `-f "bestvideo[height<=1080][ext=mp4]+bestaudio[ext=m4a]/best[height<=1080][ext=mp4]/best[height<=1080]/best" --merge-output-format mp4`.
   - MP4 720p: same with `height<=720`.
4. Engine runs via `youtubedl-android` (`YoutubeDL.execute` with process id `job-<id>`), reporting progress percent via callback. On success it picks the single real output file in the job directory, ignoring `.part`, `.ytdl`, `.temp`, `.json`, `.description` files.
5. `MediaStoreSaver` copies that file into MediaStore (never publishes the temp path):
   - MP3 → `MediaStore.Audio.Media` external primary, `RELATIVE_PATH = Music/PhoneThis`.
   - Video → `MediaStore.Video.Media` external primary, `RELATIVE_PATH = Movies/PhoneThis`.
   - Inserts with `IS_PENDING=1`, copies bytes, then sets `IS_PENDING=0`; MIME is derived from the final extension (`mp3`, `mp4`, `webm`, `mkv`, `m4a`, `opus`, `ogg`, `flac`, `wav`) with audio/video fallback. On copy failure the pending MediaStore row is deleted.
6. Success → job `DONE` with file name. Failure → `FAILED` with the last non-blank line of the error, truncated to 200 chars. Temp job directory is deleted in all cases.
7. Cancellation (service stopped): coordinator cancels the worker; engine destroys the yt-dlp process by id; temp dir is removed; active jobs end `FAILED` "Receiver stopped".
8. A partial wake lock is held only while at least one job is `QUEUED`/`RUNNING`.

### Engine (`YtDlpEngine`)

- `prepare()`: `YoutubeDL.init(context)` then `FFmpeg.init(context)`; then try `updateYoutubeDL(context, UpdateChannel.STABLE)`, logging and ignoring any non-cancellation failure so the receiver still starts.
- `download()`: builds args via `YtDlpOptions`, executes cancellably, returns the picked file. yt-dlp runs in library-managed Python; no shell is involved.

### Security and validation

- Token generated once with `SecureRandom` (16 bytes → 32 hex) and stored in private SharedPreferences; no rotation UI in v1.
- HTTP server binds only to the current Wi-Fi IPv4 address, not `0.0.0.0`; requests arriving on other interfaces are not accepted.
- Auth checked before routing or reading the body. Body size capped before reading. Field types and combinations strictly validated. URL must be `http`/`https`; leading-dash values rejected. No shell interpolation.
- No storage permissions requested; MediaStore handles writes on API 29+.

## Extension behavior

### Manifest and context menu

- MV3, permissions `contextMenus`, `storage`, `notifications`; `optional_host_permissions: ["http://*/*"]`; background service worker as ES module; options page; action click opens options.
- On `runtime.onInstalled`, call `contextMenus.removeAll()` then create:
  - parent `phonethis` titled **Send to phone** (not clickable itself; the children are the actions), contexts `["page","link","video","audio"]`.
  - children with ids `phonethis-mp3`, `phonethis-mp4-best`, `phonethis-mp4-1080`, `phonethis-mp4-720`, titles `Audio (MP3)`, `Video (Best)`, `Video (1080p)`, `Video (720p)`.
- On child click: choose URL by first valid `http(s)` candidate among `info.linkUrl`, `info.pageUrl`, `tab.url` (never `info.srcUrl`, which is a blob/media URL on YouTube). No valid URL → notification with invalid-link copy, no request.
- Missing/invalid stored pairing → notification "Not paired yet. Click the PhoneThis icon and paste the code from your phone." and open options page.
- Otherwise `POST /enqueue` with 5 second timeout. Notification on completion:
  - Success: "Sent to phone: <label>".
  - Errors: exact copy in `messages.js` (unauthorized, invalid_request, queue_full, unreachable, server_error).
- No badge, popup, or content script.

### Options page

- One input for the pairing code, a **Save & test** button, status line, and short pairing instructions.
- On submit: parse code synchronously → immediately call `chrome.permissions.request({origins:[originPattern]})` inside the click gesture → if granted, remove permission for the previous origin if different, store normalized pairing text in `chrome.storage.local` → `GET /ping` → show "Connected…" or a mapped failure message.
- Invalid code or denied permission: inline message, nothing saved.
- Reload of options prefills the stored pairing code.

### Modules

- `src/lib/pairing.js`: `parsePairing(text) -> {host, port, token, baseUrl, originPattern} | null`.
- `src/lib/client.js`: `MENU_JOBS`, `jobFromMenuId(id)`, `sendJob(pairing, {url,format,quality}, opts)`, `pingPhone(pairing, opts)`.
- `src/lib/target.js`: `targetUrl(info, tab) -> string | null`.
- `src/lib/messages.js`: `ERROR_TEXT` and result-to-message helpers.
- `src/background.js`, `src/options.html`, `src/options.js`: thin Chrome wiring, verified manually.

## Verification

- **Android unit tests (JVM):** pairing generation/format/token match; router auth/routing/validation/limits/queue full; LanServer over localhost with real HTTP requests (auth, 200/401/413, body cap); yt-dlp arg builder; output file picker; JobStore queue cap and transitions; coordinator ordering/progress/cleanup/failure/shutdown; SaverRules paths and MIME mapping.
- **Android instrumented test (emulator or phone):** `MediaStoreSaver` writes an audio row with `RELATIVE_PATH=Music/PhoneThis` and a video row with `RELATIVE_PATH=Movies/PhoneThis`, queryable after the pending flag clears, and deletes its rows afterward.
- **Extension unit tests (Node 24 `node --test`):** pairing parser; job-from-menu-id; sendJob/pingPhone URL, method, headers, body, 5s abort, and every status mapping; target URL selection including blob/non-http fallback; message copy.
- **Manual end-to-end on a real phone + Chrome:** load unpacked extension, pair with the phone, send one MP3 and one video, verify both appear in the expected folders and play; verify offline/wrong-token/queue-full/stop-mid-download behavior and notifications.
- **Build checks:** `./gradlew :app:assembleDebug` and `./gradlew :app:testDebugUnitTest`; extension loaded at `chrome://extensions` without manifest/service-worker errors.

## Assumptions to confirm before implementation

1. The phone is Android 10 or newer, arm64.
2. Working name **PhoneThis** and package `dev.phonethis` are fine.
3. Four menu choices (MP3, Best, 1080p, 720p) are enough; no M4A or other resolutions.
4. LAN-only (same Wi-Fi) is enough for v1; no cloud relay.
5. A persistent "Ready to receive" notification while the receiver is on is acceptable.
