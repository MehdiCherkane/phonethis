# PhoneThis UI Polish and Download Progress Design

## Intent

Make downloads legible and pleasant to use on the phone: show live percentage, downloaded/total size, speed and ETA; speed up fragmented downloads; open saved media with the default player; and organize the app into Videos, Audio and Settings sections inspired by Snaptube's tabbed downloader layout.

## Goals

- Live progress card with percentage, size, speed and ETA while a job runs; indeterminate bar when total size is unknown.
- Faster YouTube downloads using yt-dlp `--concurrent-fragments 8`.
- Tapping a completed video/audio card opens the saved MediaStore URI in the default media player.
- Three bottom-navigation sections: **Videos** (MP4 jobs), **Audio** (MP3 jobs), **Settings** (placeholder plus storage/about info for future settings).
- Polished Material 3 light/dark visual system with a Snaptube-inspired warm amber accent and clear download cards.

## Non-goals

- Playlists, search, in-app browser/player, pause/resume, download deletion, retry UI, persistent history, or real settings toggles.
- Extension changes; protocol changes; new network permissions.

## Constraints

- Android minSdk 29, Compose Material 3, no new runtime permissions.
- Keep receiver switch and pairing code available from the Videos and Audio tabs.
- Existing HTTP protocol and extension payloads stay unchanged.
- Saved files remain in `Movies/PhoneThis` (MP4) and `Music/PhoneThis` (MP3).

## Approach

- **Structured progress:** yt-dlp `--progress-template` emits a sentinel line with raw `downloaded_bytes`, `total_bytes`/`total_bytes_estimate`, `speed` and `eta`; a pure Kotlin `ProgressTracker` parses it (with legacy line fallback) and combines multi-stream totals across `[download] Destination:` lines so percentage does not reset between video and audio streams. A file-size polling alternative was rejected because it cannot report speed or total reliably.
- **Speed:** pass `--concurrent-fragments 8` to yt-dlp. An aria2c dependency was rejected as unnecessary for a single-user app.
- **Open saved media:** `FileSaver.save` returns `SavedFile(uri, name)`; the job stores both. Tapping a completed card starts `Intent.ACTION_VIEW` with the MediaStore URI, MIME type and read-permission flag; missing player shows a Toast. Querying by filename on tap was rejected because MediaStore may rename duplicates.
- **Navigation and UI:** single `Scaffold` with bottom `NavigationBar` (Videos, Audio, Settings). Videos/Audio each show the receiver/pairing card and their format's job cards with a Snaptube-like compact layout: bold title, large percentage, rounded progress bar, metadata row, and a play/open affordance on completed items. Settings shows a "coming soon" card plus save locations and version info.

## Review Focus

- Progress lines with missing fields (`NA`/zero total/zero speed) must not crash or regress the bar; percentage stays clamped 0–100.
- Multi-stream MP4 downloads must advance smoothly across streams rather than jumping 100% → 0%.
- A stopped/receiver-off job must not leave stale progress visible as running.
- Completed job without a stored URI (legacy/failed save) must not crash when tapped; missing player must show a friendly Toast.
- Unknown/large byte values and long error messages must stay readable and not overflow cards.

## Verification

- JVM unit tests for tracker/parser/formatters/options/store/coordinator.
- Instrumented `MediaStoreSaverTest` updated for `SavedFile` URI/name.
- Emulator: real download shows live progress, finishes, appears in the correct section, and tapping opens a player/handler; screenshots of Videos, Audio and Settings tabs.
