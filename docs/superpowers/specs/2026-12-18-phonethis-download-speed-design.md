# PhoneThis Download Speed Design

## Intent

Stop PhoneThis downloads from sitting on `Starting download…` for most of the job. On a real phone, a 1.80 MB song took 1 min 38 s; the last ~3 s showed the actual transfer jumping from 20% to 100%. The card should show honest phase text during any waiting, and YouTube extraction should avoid per-download JavaScript challenge work that the phone does not need.

## What We Measured

Test setup: Android 16 (API 36) x86_64 emulator, app's bundled `youtubedl-android 0.18.1` Python/yt-dlp `2026.12.12`, Video `dQw4w9WgXcQ` (3.43 MB opus audio), full MP3 V0 path with thumbnail conversion/embed. Timings were captured by streaming yt-dlp output line timestamps through the embedded Python binary with the same flags the library injects.

| Run | First progress line | Extraction / format list ready | Full job |
|---|---|---|---|
| Current app flags (library injects QuickJS, `--no-cache-dir`) | 24.8 s | 23.5 s | 31.7 s |
| Plus `--extractor-args youtube:player_client=visionos` | 6.5 s | 4.0 s | ~13.5 s |
| Current flags + `--cache-dir` (second cold/warm attempt) | ~21.1 s | ~20.6 s | n/a (`-F` probe) |

Breakdown of the current 31.7 s MP3 job on the emulator:

- Python / yt-dlp startup: ~0.9–1.7 s.
- YouTube webpage + player config/API requests: ~7.7 s.
- QuickJS solving YouTube JS challenges: ~9.4 s → 22.4 s (~13 s). This repeats on every job.
- Format listing + m3u8: ~1.1 s.
- Thumbnail download/convert before media transfer: ~1.7 s.
- Actual audio transfer: 3.2 s (~1.1 MB/s from YouTube CDN on the emulator).
- MP3 V0 re-encode: ~3.4 s; cover embed: ~0.4 s.

With `player_client=visionos`, the QuickJS challenge disappears, the same format IDs are selected for every preset, and extraction finishes in ~4.0 s. Example selections stayed identical with and without the flag: MP3 `251` webm, 720p `398+140`, 1080p `399+140`, Best `401+140`. Disk cache did not remove the JS challenge on the second run; it only cached signature functions.

The browser extension, LAN protocol, and file saving are not in this path. Playlist resolution (`--flat-playlist`) took ~3.9 s and does not need the player client; each playlist item downloads through the same single-video engine, so playlist jobs gain the same per-item improvement. The emulator numbers are a proxy: a slower phone CPU likely made the per-job JS challenge dominate even more (consistent with the reported ~95 s wait), but exact phone phase timings have not been captured.

## Root Cause

`youtubedl-android 0.18.1` unconditionally appends `--js-runtimes quickjs:<libqjs.so>` and defaults to `--no-cache-dir`. Seeing a JS runtime, yt-dlp's YouTube extractor uses its default `tv_samsung,visionos` clients, requests the `tv_samsung` player response, and solves YouTube's JS challenge before it emits any download progress. The UI therefore shows `Starting download…` for the whole extraction phase and only updates during the final media transfer.

Comparing with apps like SnapTube: they resolve YouTube streams in native code with a direct API session, not a Python process plus JS challenge per download. A tuned yt-dlp can get close for this app without replacing the engine.

## Goals

- Use yt-dlp's JS-free YouTube client path by default for every format and playlist item.
- Keep a safe fallback to the default yt-dlp client path if the JS-free path fails before media progress starts.
- Keep selected formats/qualities, output files, thumbnails, protocol, and dependencies unchanged.
- Show plain-language phases on running cards so remaining waits (and any future bottleneck) are visible.
- Preserve cancellation, playlist continuation, and saving behavior.

## Non-goals

- No native YouTube resolver, custom Python worker, or library fork.
- No thumbnail pipeline redesign in this plan.
- No MP3 quality/bitrate changes, parallel playlist downloads, or protocol changes.
- No new dependencies or settings UI.

## Decisions

1. **Primary extraction path:** add `--extractor-args youtube:player_client=visionos` to `YtDlpOptions.build`. This is yt-dlp's documented JS-less fallback client (`_DEFAULT_JSLESS_CLIENTS`). Because the Android library appends its `--js-runtimes quickjs:...` argument after our arguments, we cannot disable QuickJS from the request; explicitly requesting `visionos` keeps the extractor from using the `tv_samsung` JS-challenge client. A single `visionos,tv_samsung` argument still triggers QuickJS, so the fallback must be a separate attempt.
2. **Fallback:** if the primary attempt throws and emitted no `DownloadProgress` line, clear the job work directory and retry once with the default client args. Never retry after progress has started (download/ffmpeg failures are not extraction-client problems) and never retry cancellation. Propagate the fallback error if the retry fails.
3. **Phase text:** map yt-dlp status lines to `DownloadStage` values and store the current stage on the running job. While bytes are available, show existing size/speed/ETA; otherwise show the stage label. During post-download stages (`CONVERTING`, `MERGING`, `EMBEDDING`, `SAVING`) show the stage label instead of stale 100% byte details. Clear stage on done/failed.
4. **Playlist behavior:** playlist item downloads pass the same stage callback and use the same engine retry; playlist item percent/save/title semantics stay unchanged.

## Roadmap After This Plan

Do these only if the phone still feels slow after measuring the first two tasks:

1. **Thumbnail off the critical path:** fetch a JPEG cover directly in Kotlin (no new dependency) for the card, remove `--write-thumbnail --convert-thumbnails jpg --embed-thumbnail` from the main yt-dlp call, and embed locally after download (MP4 currently uses bundled mutagen; MP3 uses ffmpeg; invoking bundled ffmpeg from Kotlin is the main risk). Emulator upside: ~1.7 s earlier transfer start, likely more on a slow phone. Needs E2E verification of embedded art.
2. **Playlist startup reduction:** batch playlist extraction/downloads or run a persistent Python worker to avoid one Python start per item (~0.9–1.5 s per item on emulator, more on phone). Bigger change with per-item progress/save complexity.
3. **Native InnerTube resolver:** resolve YouTube formats directly in Kotlin and download with native HTTP + bundled ffmpeg, keeping yt-dlp as fallback. Closest to SnapTube, but needs ongoing maintenance when YouTube changes API/client constants.

## Risks and Limits

- `visionos` is yt-dlp's JS-less fallback, not a guarantee forever. yt-dlp updates itself on receiver start; if the client is removed or fails, the fallback retry keeps jobs working via QuickJS at the old speed. Unusual videos (age-restricted, live, login-only) may still need cookies/other clients and can fail even on fallback; existing behavior already lacks cookies.
- Emulator timings do not capture the physical phone's CPU/network. The expected phone improvement is large because the removed JS challenge is CPU-bound, but exact post-fix duration must be measured on the phone.
- Post-download MP3 encoding and cover embedding still take CPU time on the phone; this plan only removes the pre-download JS challenge and makes that remaining time visible.
- No disk cache is added; it did not remove the challenge and library defaults disable it.
