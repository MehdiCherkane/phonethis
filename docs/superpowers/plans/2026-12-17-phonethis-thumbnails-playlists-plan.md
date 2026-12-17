# Thumbnails and Full Playlists Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Embed thumbnails in downloaded media, show them on PhoneThis cards, and download a full YouTube playlist as one incrementally saved job.

**Architecture:** Extension sends an optional `playlist: true` flag; the Android coordinator resolves entries with yt-dlp `--flat-playlist`, loops through them using the existing single-video engine, saves each through MediaStore, and caches yt-dlp's thumbnail JPG for Compose cards. yt-dlp embeds thumbnails in the final MP3/MP4 files.

**Tech Stack:** Kotlin/Compose Android app, youtubedl-android 0.18.1, yt-dlp, Chrome MV3 extension (plain ES modules), JUnit, Node node:test.

**Spec:** `docs/superpowers/specs/2026-12-17-phonethis-thumbnails-playlists-design.md`

## Global Constraints

- No new dependencies.
- Keep normal single-video behavior unchanged.
- Optional boolean `playlist` request field, default false; reject wrong types with `400 invalid_request`.
- Existing formats/qualities and progress fields stay unchanged.
- Never pass URLs through a shell.

## Review Focus

- Playlist item failure (one bad video) must not stop remaining items or lose already saved files.
- A playlist where every item fails must end FAILED with the last error, not DONE.
- Thumbnail-less or corrupt thumbnails must fall back to the format badge without failing downloads.
- Titles/URLs containing `|` or JSON escapes must parse correctly in playlist output.
- Cancellation/receiver stop during a playlist must not save partial files or leak work directories.

---

### Task 1: Protocol and extension playlist option

**Files:**
- Modify: `extension/src/lib/client.js`, `extension/src/background.js`, `extension/test/client.test.js`
- Modify: `android/app/src/main/java/dev/phonethis/net/RequestRouter.kt`, `android/app/src/main/java/dev/phonethis/jobs/DownloadModels.kt`
- Test: `android/app/src/test/java/dev/phonethis/net/RequestRouterTest.kt`
- Docs: `docs/protocol.md`

**Interfaces:**
- Produces: `DownloadRequest(..., playlist: Boolean = false)`; `POST /enqueue` optional boolean `"playlist"`.
- Produces: `MENU_JOBS` entries `phonethis-playlist-mp3`, `phonethis-playlist-mp4-best`, `phonethis-playlist-mp4-1080`, `phonethis-playlist-mp4-720` with `playlist: true` and labels `Full playlist · …`.
- Produces: `sendJob` includes `playlist: true` only for playlist jobs.

- [ ] **Step 1: Write failing Android router tests** for `playlist:true`, default false, and non-boolean rejection.
- [ ] **Step 2: Write failing extension tests** for eight menu IDs and optional playlist payload.
- [ ] **Step 3: Implement request field, router parsing, shared `isHttpUrl` validation, extension menus/background/sendJob.**
- [ ] **Step 4: Run `./gradlew :app:testDebugUnitTest` and `npm test` in extension; update `docs/protocol.md`.**

### Task 2: Thumbnail options, picker, and parser

**Files:**
- Modify: `android/app/src/main/java/dev/phonethis/jobs/YtDlpOptions.kt`, `OutputFilePicker.kt`
- Create: `android/app/src/main/java/dev/phonethis/jobs/PlaylistListingParser.kt`
- Test: `YtDlpOptionsTest.kt`, `OutputFilePickerTest.kt`, `PlaylistListingParserTest.kt`

**Interfaces:**
- Produces: thumbnail flags in `YtDlpOptions.build` (`--write-thumbnail --convert-thumbnails jpg --embed-thumbnail`).
- Produces: `YtDlpOptions.resolvePlaylistArgs()` using `--flat-playlist`, `playlist:PT_LIST|%(title)j|%(playlist_count)s`, and `PT_ENTRY|%(url)j|%(webpage_url)j|%(title)j`.
- Produces: `OutputFilePicker.pickThumbnail(workDir: File): File?`; `pick` ignores image suffixes.
- Produces: `PlaylistListingParser.parse(lines: List<String>): PlaylistListing?`, constants `LIST_PREFIX`/`ENTRY_PREFIX`, and types in `DownloadModels.kt`.

- [ ] **Step 1: Write failing tests** for thumbnail flags, resolver args, thumbnail picking/ignoring, and parser cases (JSON escapes, `|` in title, fallback URL, missing list title, empty/invalid entries).
- [ ] **Step 2: Implement options, picker, types, and parser.**
- [ ] **Step 3: Run unit tests.**

### Task 3: Playlist resolution in engine

**Files:**
- Modify: `android/app/src/main/java/dev/phonethis/jobs/DownloadEngine.kt`, `YtDlpEngine.kt`

**Interfaces:**
- Produces: `DownloadEngine.resolvePlaylist(url: String): PlaylistListing`.
- `YtDlpEngine` runs yt-dlp via a shared cancellation-aware `runYtDlp` helper, parses output with `PlaylistListingParser`, and throws the last yt-dlp line when empty/unreadable.

- [ ] **Step 1: Add `resolvePlaylist` to engine interface and implementation; update fakes in tests.**
- [ ] **Step 2: Compile and run existing unit tests.**

### Task 4: Coordinator playlist loop and thumbnail cache

**Files:**
- Modify: `android/app/src/main/java/dev/phonethis/jobs/DownloadCoordinator.kt`, `JobStore.kt`
- Test: `DownloadCoordinatorTest.kt`, `JobStoreTest.kt`

**Interfaces:**
- Produces: `JobStore` fields/methods for playlist lifecycle (`startPlaylist`, `startPlaylistItem`, `playlistItemSaved`, `playlistItemFailed`, `finishPlaylist`, `markDone` optional `thumbnailPath`).
- Produces: coordinator constructor optional `thumbnailDir: File = File(workRoot, "thumbnails")`; single jobs cache thumbnail; playlist jobs resolve, loop entries with `playlist = false`, compute floor-based overall percent, save each item, continue on failure, delete work dirs, clean old item thumbnail.

- [ ] **Step 1: Write failing coordinator/store tests** for thumbnail copy, playlist progress/ordering, continue-on-failure, all-fail, resolve error, and store lifecycle.
- [ ] **Step 2: Implement coordinator and store changes.**
- [ ] **Step 3: Run unit tests.**

### Task 5: Cards UI and docs

**Files:**
- Modify: `android/app/src/main/java/dev/phonethis/ui/HomeScreen.kt`
- Docs: `README.md`

- [ ] **Step 1: Render cached thumbnail on cards with format-badge fallback; add playlist queued/running/done/failed copy and non-clickable playlist done cards.**
- [ ] **Step 2: Update README (playlist menu, thumbnails, curl example, limitations, verification).**
- [ ] **Step 3: Build APK and run all JVM, extension, instrumented checks.**
- [ ] **Step 4: Emulator end-to-end:** single MP3/MP4 with real thumbnail (inspect pulled files with ffprobe), 3-item playlist MP3 saved/failed summary and cards screenshots, verify card thumbnails.
- [ ] **Step 5: Commit and push; report APK SHA-256 and install/test steps.**
