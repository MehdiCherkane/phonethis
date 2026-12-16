# PhoneThis UI Polish Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add live download progress (percentage, size, speed, ETA), faster fragmented downloads, tap-to-open saved media, and Videos/Audio/Settings tabs with a polished Snaptube-inspired UI.

**Architecture:** yt-dlp emits a structured `PT_PROGRESS|...` progress line via `--progress-template`; a pure `ProgressTracker` parses and combines streams, feeding a `DownloadProgress` model through `JobStore`. `FileSaver` returns a `SavedFile(uri, name)`. `HomeScreen` becomes a three-tab Material 3 scaffold.

**Tech Stack:** Kotlin, Jetpack Compose Material 3, youtubedl-android 0.18.1, kotlinx.coroutines, JUnit 4.

**Spec:** `docs/superpowers/specs/2026-12-16-phonethis-ui-polish-design.md`

## Global Constraints

- minSdk 29, Compose Material 3, no new runtime permissions.
- Protocol, extension, and storage folders (`Music/PhoneThis`, `Movies/PhoneThis`) unchanged.
- `--newline` kept; progress template prefix `PT_PROGRESS|`.
- All tests run from `android/`: `./gradlew :app:testDebugUnitTest` and, with emulator, `:app:connectedDebugAndroidTest`.

## Review Focus

- `NA`/missing progress fields, zero totals, and clamping.
- Multi-stream MP4 progress not resetting between `Destination:` lines.
- Completed job with missing URI or no player must not crash.
- Long filenames/errors must wrap, not overflow.
- Receiver toggle/pairing stays reachable on Videos and Audio tabs; switching tabs preserves receiver state.

---

### Task 1: Progress model, template, tracker and formatters

**Files:**
- Modify: `android/app/src/main/java/dev/phonethis/jobs/DownloadModels.kt`
- Create: `android/app/src/main/java/dev/phonethis/jobs/ProgressTracker.kt`
- Create: `android/app/src/main/java/dev/phonethis/jobs/Formatting.kt`
- Modify: `android/app/src/main/java/dev/phonethis/jobs/YtDlpOptions.kt`
- Create: `android/app/src/test/java/dev/phonethis/jobs/ProgressTrackerTest.kt`
- Create: `android/app/src/test/java/dev/phonethis/jobs/FormattingTest.kt`
- Modify: `android/app/src/test/java/dev/phonethis/jobs/YtDlpOptionsTest.kt`

**Interfaces:**
- Produces: `data class DownloadProgress(percent: Int?, downloadedBytes: Long?, totalBytes: Long?, speedBytesPerSec: Long?, etaSeconds: Long?)`; `ProgressTracker.onLine(line: String): DownloadProgress?`; `Formatting.bytes(Long?): String`, `Formatting.speed(Long?): String`, `Formatting.eta(Long?): String`; `YtDlpOptions.build` includes `--concurrent-fragments 8` and `--progress-template download:PT_PROGRESS|%(progress.downloaded_bytes)s|%(progress.total_bytes)s|%(progress.total_bytes_estimate)s|%(progress.speed)s|%(progress.eta)s`.

- [ ] Write failing `ProgressTrackerTest`: template line parses bytes/estimate/speed/eta and percent; `NA` fields tolerated; legacy `[download] 12.5%` fallback; non-progress returns null; second `[download] Destination:` combines completed stream bytes so percent continues past 50 instead of resetting; percent clamped 0–100.
- [ ] Write failing `FormattingTest`: bytes (B/KB/MB/GB), speed (`MB/s`), eta (`5s left`, `1m 05s left`, `1h 2m left`), null → empty string.
- [ ] Update `YtDlpOptionsTest` common args with `--concurrent-fragments 8 --progress-template <template>`; run tests to confirm RED.
- [ ] Implement model, tracker, formatters, options; run `./gradlew :app:testDebugUnitTest` → PASS.
- [ ] Commit `feat(android): parse structured download progress and add concurrent fragments`.

### Task 2: Job store, coordinator, MediaStore URI and engine wiring

**Files:**
- Modify: `android/app/src/main/java/dev/phonethis/jobs/DownloadModels.kt` (`DownloadJob` progress type, `SavedFile`, `mediaUri`)
- Modify: `android/app/src/main/java/dev/phonethis/jobs/DownloadEngine.kt`, `YtDlpEngine.kt`, `FileSaver.kt`, `MediaStoreSaver.kt`, `DownloadCoordinator.kt`, `JobStore.kt`
- Modify: `android/app/src/test/java/dev/phonethis/jobs/{JobStoreTest,DownloadCoordinatorTest}.kt`
- Modify: `android/app/src/androidTest/java/dev/phonethis/jobs/MediaStoreSaverTest.kt`

**Interfaces:**
- `DownloadEngine.download(..., onProgress: (DownloadProgress) -> Unit)`; `FileSaver.save(...): SavedFile`; `JobStore.setProgress(id, DownloadProgress)`; `JobStore.markDone(id, SavedFile)`; `DownloadJob.mediaUri: String?`.

- [ ] Update unit/instrumented tests for new signatures and assert coordinator passes progress through, stores saved URI/name, and `MediaStoreSaver` returns matching content URI + name; confirm RED.
- [ ] Implement `YtDlpEngine` using `ProgressTracker` on callback lines, `MediaStoreSaver` returning `SavedFile`, `DownloadCoordinator`/`JobStore` storing progress and saved file.
- [ ] Run JVM tests and emulator `:app:connectedDebugAndroidTest` → PASS; commit `feat(android): track rich progress and store saved media URI`.

### Task 3: Videos / Audio / Settings UI and player launch

**Files:**
- Modify: `android/app/src/main/java/dev/phonethis/ui/Theme.kt`, `android/app/src/main/java/dev/phonethis/ui/HomeScreen.kt`
- Create (optional if split): `android/app/src/main/java/dev/phonethis/ui/DownloadCard.kt`, `ReceiverCard.kt`, `SettingsSection.kt`
- Modify: `android/app/build.gradle.kts` / `gradle/libs.versions.toml` only if Material icons needed.

**Interfaces:**
- Consumes `DownloadJob`, `DownloadProgress`, `Formatting`, `ReceiverState`, `ReceiverService`.
- Produces: bottom nav with Videos/Audio/Settings; running card with percentage/size/speed/ETA; completed card click starting `ACTION_VIEW` with `Uri.parse(mediaUri)`, MIME from job format/name, `FLAG_GRANT_READ_URI_PERMISSION`, catching `ActivityNotFoundException` with Toast.

- [ ] Apply UI skill guidance for a cohesive Snaptube-inspired Material 3 palette/typography; keep light/dark support.
- [ ] Implement tabs, receiver/pairing card shared on Videos and Audio, filtered job lists, empty states, Settings placeholder with storage paths/version.
- [ ] Build `./gradlew :app:assembleDebug` and run all JVM tests; commit `feat(android): add Videos/Audio/Settings tabs with progress cards and tap-to-open`.

### Task 4: Verification and docs

- [ ] Emulator end-to-end: real MP3 and MP4 job shows progressing bar/speed; completed cards open default handler; tab switch keeps state; screenshots check layout.
- [ ] Update README app section/verification notes; commit `docs: document UI polish and progress display`.
- [ ] Run full tests, build APK, push.
