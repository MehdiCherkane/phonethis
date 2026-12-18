# PhoneThis Download Speed Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Remove YouTube's per-download QuickJS challenge from PhoneThis downloads using yt-dlp's JS-free client with a safe fallback, and show honest download phases on job cards.

**Architecture:** `YtDlpOptions.build` adds `--extractor-args youtube:player_client=visionos` for primary downloads. A small `YtDlpJobRunner` owns the two-attempt download flow: primary JS-free attempt, then one fallback without the extractor arg only if it fails before any media progress and work files are cleared. A pure `DownloadStage` line mapper feeds a new stage callback through coordinator/store to the running card; no protocol or dependency changes.

**Tech Stack:** Kotlin, Jetpack Compose, youtubedl-android 0.18.1 (yt-dlp 2026.12.12), JUnit 4, kotlinx-coroutines-test.

**Spec:** `docs/superpowers/specs/2026-12-18-phonethis-download-speed-design.md`

## Global Constraints

- No new dependencies, fonts, settings, protocol changes, or output format/quality changes.
- Preserve `Audio (MP3)` V0, `Video (Best)`, `Video (1080p)`, `Video (720p)`, playlist item behavior, and LAN-only receiver.
- URL remains a separate yt-dlp argv element; never pass URLs through a shell.
- Do not commit untracked `PhoneThis_logo.png` or `PhoneThis logo concepts-project.zip`.
- Emulator `adb` path: `/home/elmahdi/Android/Sdk/platform-tools/adb`; test device `emulator-5554` when running E2E.

## Review Focus

- Primary `visionos` extraction fails before any progress: job must clear partial files and succeed through one default-client fallback.
- Primary fails after media progress starts: must propagate the error without retrying or duplicating work.
- Receiver stop/cancellation during primary: must rethrow immediately, never start fallback.
- Playlist item extraction failure: that item uses fallback independently; already saved items and remaining items keep working.
- Stale progress during playlist extraction/postprocessing: a new item or converting/merging/embedding/saving stage must not show the previous byte details or old stage text.

---

### Task 1: JS-free YouTube client with safe fallback

**Files:**
- Modify: `android/app/src/main/java/dev/phonethis/jobs/YtDlpOptions.kt`
- Create: `android/app/src/main/java/dev/phonethis/jobs/YtDlpJobRunner.kt`
- Modify: `android/app/src/main/java/dev/phonethis/jobs/YtDlpEngine.kt`
- Modify: `android/app/src/test/java/dev/phonethis/jobs/YtDlpOptionsTest.kt`
- Create: `android/app/src/test/java/dev/phonethis/jobs/YtDlpJobRunnerTest.kt`

**Interfaces:**
- Consumes: `DownloadRequest`, `ProgressTracker.onLine(String): DownloadProgress?`, `OutputFilePicker.pick(File): File?`.
- Produces: `YtDlpOptions.build(request: DownloadRequest, workDir: File, jsFreeYoutube: Boolean = true): List<String>`; when true inserts `"--extractor-args", "youtube:player_client=visionos"` immediately after `"--concurrent-fragments", "8"` and before `"--progress-template"`; when false omits only those two args.
- Produces: `internal class YtDlpJobRunner(private val run: suspend (args: List<String>, processId: String, onLine: (String) -> Unit) -> Unit, private val pickOutput: (File) -> File? = OutputFilePicker::pick, private val clearWorkDir: (File) -> Unit = ::clearDirectory)` with `suspend fun download(request: DownloadRequest, workDir: File, onProgress: (DownloadProgress) -> Unit): File`. `clearDirectory(dir: File)` deletes each child recursively and leaves `dir` present.
- Produces in `YtDlpEngine.download`: runner created with `run = { args, processId, onLine -> runYtDlp(YoutubeDLRequest(request.url).apply { addCommands(args) }, processId, onLine) }`; process id stays `workDir.name`.

- [x] **Step 1: Write failing options tests**

In `YtDlpOptionsTest`, add `"--extractor-args", "youtube:player_client=visionos"` to `common()` after `"--concurrent-fragments", "8"` and before `"--progress-template"`. Add:

```kotlin
@Test fun fallbackOmitsJsFreeClientArg() {
    val args = YtDlpOptions.build(
        DownloadRequest("https://x.test/a", OutputFormat.MP3, VideoQuality.BEST),
        workDir,
        jsFreeYoutube = false,
    )
    assertEquals(common().filterNot { it == "--extractor-args" || it == "youtube:player_client=visionos" } +
        listOf("-f", "bestaudio/best", "-x", "--audio-format", "mp3", "--audio-quality", "0"), args)
}
```

- [x] **Step 2: Write failing runner tests**

Create `YtDlpJobRunnerTest` with `runTest` cases (use a temp `workDir = Files.createTempDirectory("runner").toFile()` and clean it in `finally`):

```kotlin
@Test fun primarySuccessRunsOnceWithVisionosClient()
// fake run records args and emits "PT_PROGRESS|400|1000|NA|NA|NA|200|3"; pickOutput returns File(workDir, "out.mp3")
// assert args contains "--extractor-args" then "youtube:player_client=visionos", run count == 1,
// onProgress gets DownloadProgress(percent = 40, downloadedBytes = 400, totalBytes = 1000, speedBytesPerSec = 200, etaSeconds = 3)

@Test fun extractionFailureBeforeProgressClearsWorkDirAndRetriesWithoutVisionosArg()
// primary run writes File(workDir, "partial.part"), throws IllegalStateException("ERROR: unsupported")
// fallback run asserts partial.part is gone and args !contains "youtube:player_client=visionos"; emits progress; returns file
// assert call count == 2 and returned file comes from pickOutput

@Test fun failureAfterProgressDoesNotRetry()
// primary run emits progress then throws IllegalStateException("network stopped")
// assert call count == 1 and same exception propagates

@Test fun cancellationDoesNotRetry()
// primary run throws kotlinx.coroutines.CancellationException("stopped")
// assert call count == 1 and CancellationException is rethrown

@Test fun fallbackFailurePropagatesFallbackError()
// primary throws before progress; fallback throws IllegalStateException("ERROR: fallback failed")
// assert thrown message is "ERROR: fallback failed" and call count == 2
```

- [x] **Step 3: Run tests to verify they fail**

Run: `cd android && ./gradlew :app:testDebugUnitTest --tests 'dev.phonethis.jobs.YtDlpOptionsTest' --tests 'dev.phonethis.jobs.YtDlpJobRunnerTest'`
Expected: FAIL — missing `jsFreeYoutube` parameter and `YtDlpJobRunner` class.

- [x] **Step 4: Implement options, runner, and engine wiring**

`YtDlpJobRunner.download` logic:
- Primary attempt calls `run(YtDlpOptions.build(request, workDir, jsFreeYoutube = true), workDir.name, ...)` with a fresh `ProgressTracker`; any non-null tracker result sets `sawProgress = true` and calls `onProgress`; after process returns, return `pickOutput(workDir) ?: throw IllegalStateException("yt-dlp produced no output file")`.
- Catch `CancellationException` and rethrow. For other exceptions, if `sawProgress` is true rethrow. Otherwise call `clearWorkDir(workDir)` and run the same attempt once with `jsFreeYoutube = false` (fresh tracker); let its exception propagate if it fails.
- `YtDlpEngine.download` delegates through `YtDlpJobRunner` and deletes no duplicate error-handling logic.

- [x] **Step 5: Run unit tests**

Run: `cd android && ./gradlew :app:testDebugUnitTest`
Expected: all JVM tests PASS.

- [x] **Step 6: Emulator E2E for speed/format preservation**

Build/install: `cd android && ./gradlew :app:assembleDebug && adb -s emulator-5554 install -r app/build/outputs/apk/debug/app-debug.apk`. Start the receiver (allow the notification prompt if fresh), read the current pairing code/token from the app's Ready card or shared prefs, enqueue via the existing on-device LAN `/enqueue` script, and verify:
- MP3 `https://www.youtube.com/watch?v=dQw4w9WgXcQ`: save finishes around ~13–15 s wall time from enqueue instead of ~32 s, file is in `/sdcard/Music/PhoneThis`, card shows thumbnail; `ffprobe`/metadata shows attached cover.
- Video 720p (and one Best/1080p run as time allows): saved MP4 has expected resolution/format selection and embedded thumbnail; no QuickJS line appears in extraction. If timing regresses, add temporary logcat line tracing for yt-dlp output to check for `[jsc:quickjs]`, then revert the logging before commit.
- 3-item full playlist: all 3 files save incrementally; card ends `3 saved`; each item uses the same fast path.

- [x] **Step 7: Commit**

```bash
git add android/app/src/main/java/dev/phonethis/jobs/YtDlpOptions.kt \
  android/app/src/main/java/dev/phonethis/jobs/YtDlpJobRunner.kt \
  android/app/src/main/java/dev/phonethis/jobs/YtDlpEngine.kt \
  android/app/src/test/java/dev/phonethis/jobs/YtDlpOptionsTest.kt \
  android/app/src/test/java/dev/phonethis/jobs/YtDlpJobRunnerTest.kt
git commit -m "perf(android): skip YouTube JS challenge with JS-free client"
```

---

### Task 2: Live download phase labels on cards

**Files:**
- Create: `android/app/src/main/java/dev/phonethis/jobs/DownloadStage.kt`
- Modify: `android/app/src/main/java/dev/phonethis/jobs/DownloadModels.kt`, `DownloadEngine.kt`, `YtDlpJobRunner.kt`, `YtDlpEngine.kt`, `JobStore.kt`, `DownloadCoordinator.kt`, `Formatting.kt`, `android/app/src/main/java/dev/phonethis/ui/HomeScreen.kt`
- Modify: `android/app/src/test/java/dev/phonethis/jobs/JobStoreTest.kt`, `DownloadCoordinatorTest.kt`, `FormattingTest.kt`
- Create: `android/app/src/test/java/dev/phonethis/jobs/DownloadStageTest.kt`
- Docs: `README.md`

**Interfaces:**
- Produces: `enum class DownloadStage(val label: String)` values `RESOLVING("Checking video…")`, `PREPARING("Preparing download…")`, `DOWNLOADING("Downloading…")`, `CONVERTING("Converting to MP3…")`, `MERGING("Finishing video…")`, `EMBEDDING("Embedding cover…")`, `SAVING("Saving to phone…")`, plus `DownloadStage.fromLine(line: String): DownloadStage?`.
- Produces: `DownloadJob.stage: DownloadStage? = null`; `JobStore.setStage(id: Long, stage: DownloadStage)` (only updates RUNNING jobs).
- Produces: `DownloadEngine.download(request: DownloadRequest, workDir: File, onProgress: (DownloadProgress) -> Unit, onStage: (DownloadStage) -> Unit = {}): File`; same extra `onStage` parameter on `YtDlpJobRunner.download` and `YtDlpEngine.download`.
- Produces: `Formatting.runningDetail(progress: DownloadProgress?, stage: DownloadStage?): String`.
- Consumes: Task 1's `YtDlpJobRunner` attempts; fresh `lastStage` per attempt so fallback can re-emit stages.

- [x] **Step 1: Write failing stage/format/store/coordinator tests**

`DownloadStageTest`:
```kotlin
assertEquals(DownloadStage.RESOLVING, DownloadStage.fromLine("[youtube] Extracting URL: https://youtu.be/x"))
assertEquals(DownloadStage.RESOLVING, DownloadStage.fromLine("[youtube] [jsc:quickjs] Solving JS challenges using quickjs"))
assertEquals(DownloadStage.PREPARING, DownloadStage.fromLine("[info] Downloading video thumbnail 41 ..."))
assertEquals(DownloadStage.PREPARING, DownloadStage.fromLine("[ThumbnailsConvertor] Converting thumbnail \"a.webp\" to jpg"))
assertEquals(DownloadStage.DOWNLOADING, DownloadStage.fromLine("[download] Destination: /tmp/a.webm"))
assertEquals(DownloadStage.DOWNLOADING, DownloadStage.fromLine("PT_PROGRESS|1024|4096|NA|NA|NA|100|3"))
assertEquals(DownloadStage.CONVERTING, DownloadStage.fromLine("[ExtractAudio] Destination: /tmp/a.mp3"))
assertEquals(DownloadStage.MERGING, DownloadStage.fromLine("[Merger] Merging formats into \"/tmp/a.mp4\""))
assertEquals(DownloadStage.MERGING, DownloadStage.fromLine("[FixupM3u8] Fixing malformed AAC bitstream"))
assertEquals(DownloadStage.EMBEDDING, DownloadStage.fromLine("[EmbedThumbnail] ffmpeg: Adding thumbnail to \"/tmp/a.mp3\""))
assertNull(DownloadStage.fromLine("some unrelated warning"))
```

`FormattingTest`:
```kotlin
val full = DownloadProgress(percent = 100, downloadedBytes = 1024, totalBytes = 1024, speedBytesPerSec = 512, etaSeconds = 0)
assertEquals("Checking video…", Formatting.runningDetail(full, DownloadStage.RESOLVING))
assertEquals("Converting to MP3…", Formatting.runningDetail(full, DownloadStage.CONVERTING))
assertEquals("1.0 KB / 1.0 KB · 512 B/s · 0s left", Formatting.runningDetail(full, DownloadStage.DOWNLOADING))
assertEquals("Downloading…", Formatting.runningDetail(null, DownloadStage.DOWNLOADING))
assertEquals("Starting download…", Formatting.runningDetail(null, null))
```

`JobStoreTest`: add `stageUpdatesOnlyRunningJobsAndClearsOnCompletion`:
- enqueue + markRunning + `setStage(job.id, DownloadStage.CONVERTING)` → stage equals `CONVERTING`;
- `markDone(...)` → stage null; another queued/done job's `setStage` call leaves stage null.
- playlist: `startPlaylistItem(job.id, 2, "Two")` clears previous `progress` and `stage`; `setStage(SAVING)` works; `finishPlaylist` clears stage.

`DownloadCoordinatorTest`: update `FakeEngine.download` to accept `onStage` and add `var stages: List<DownloadStage> = emptyList()` emitted after progress; add optional `onSave: () -> Unit = {}` callback to `FakeSaver` invoked inside `save`. Add `stageFlowsWhileRunningAndSavingThenClearsOnDone`:
- gated FakeEngine with `stages = listOf(DownloadStage.RESOLVING, DownloadStage.CONVERTING)` and FakeSaver `onSave = { assertEquals(DownloadStage.SAVING, store.jobs.value.single().stage) }`;
- after `advanceUntilIdle()` before completing gate, assert running job `stage == DownloadStage.CONVERTING`; complete gate, `advanceUntilIdle()`, assert done job `stage == null`.

- [x] **Step 2: Run tests to verify they fail**

Run: `cd android && ./gradlew :app:testDebugUnitTest --tests 'dev.phonethis.jobs.DownloadStageTest' --tests 'dev.phonethis.jobs.FormattingTest' --tests 'dev.phonethis.jobs.JobStoreTest'`
Expected: FAIL — missing `DownloadStage`, `runningDetail`, and new signatures.

- [x] **Step 3: Implement stage parsing and wiring**

- `DownloadStage.fromLine` order: `[ExtractAudio]` → `CONVERTING`; `[Merger]` or `[Fixup` → `MERGING`; `[EmbedThumbnail]` → `EMBEDDING`; trimmed line starts with `PT_PROGRESS` or `[download] Destination:` → `DOWNLOADING`; contains `Downloading 1 format`, `Downloading video thumbnail`, `Writing video thumbnail`, or starts with `[ThumbnailsConvertor]` → `PREPARING`; contains `Extracting URL`, `Downloading webpage`, `Downloading player`, `player API JSON`, `client config`, `Downloading m3u8`, or `Solving JS challenges` → `RESOLVING`; otherwise null.
- `Formatting.runningDetail`: if `stage != null && stage != DownloadStage.DOWNLOADING` return `stage.label`; otherwise return `progressDetails(progress).ifEmpty { stage?.label ?: "Starting download…" }`.
- `YtDlpJobRunner` per attempt tracks `lastStage`; on each line, if `DownloadStage.fromLine(line)` is non-null and changed, call `onStage`; keep progress and stage callbacks independent. Reset tracker/lastStage on fallback attempt.
- `DownloadEngine`/`YtDlpEngine` pass `onStage` through.
- `DownloadCoordinator`: pass `onStage = { store.setStage(job.id, it) }` for single and playlist item downloads; call `store.setStage(job.id, DownloadStage.SAVING)` immediately before each `saver.save`.
- `JobStore`: initialize/reset `stage = null` in `markRunning`, `startPlaylist`, `startPlaylistItem` (also reset `progress = null` in `startPlaylistItem`), `markDone`, `markFailed`, `finishPlaylist`, `failActive`; add `setStage` that ignores non-RUNNING jobs.
- `HomeScreen.RunningJob`: replace `Formatting.progressDetails(progress).ifEmpty { "Starting download…" }` with `Formatting.runningDetail(progress, job.stage)`.

- [x] **Step 4: Run unit tests**

Run: `cd android && ./gradlew :app:testDebugUnitTest`
Expected: all JVM tests PASS, including all existing tests updated for `onStage`.

- [x] **Step 5: Emulator E2E and README**

- Build/install, enqueue MP3 and 720p jobs, and capture running card text (via `uiautomator dump` or screenshots) showing `Checking video…`/`Preparing download…` → byte details → `Converting to MP3…` / `Finishing video…` → `Embedding cover…` → `Saving to phone…` → done card with thumbnail. Confirm no frozen `Starting download…` beyond the first moments, playlist card keeps `x of y · <format>` and clears stale item details on item change, and finished cards/saved files are unchanged.
- Update `README.md`: usage/troubleshooting says the card shows what the phone is doing while waiting (checking video, preparing, downloading, converting, embedding, saving) and that YouTube extraction uses the fast path with automatic fallback. Add a short verification note with measured emulator numbers from the spec.

- [x] **Step 6: Commit**

```bash
git add android/app/src/main/java/dev/phonethis/jobs/DownloadStage.kt \
  android/app/src/main/java/dev/phonethis/jobs/DownloadModels.kt \
  android/app/src/main/java/dev/phonethis/jobs/DownloadEngine.kt \
  android/app/src/main/java/dev/phonethis/jobs/YtDlpJobRunner.kt \
  android/app/src/main/java/dev/phonethis/jobs/YtDlpEngine.kt \
  android/app/src/main/java/dev/phonethis/jobs/JobStore.kt \
  android/app/src/main/java/dev/phonethis/jobs/DownloadCoordinator.kt \
  android/app/src/main/java/dev/phonethis/jobs/Formatting.kt \
  android/app/src/main/java/dev/phonethis/ui/HomeScreen.kt \
  android/app/src/test/java/dev/phonethis/jobs/DownloadStageTest.kt \
  android/app/src/test/java/dev/phonethis/jobs/FormattingTest.kt \
  android/app/src/test/java/dev/phonethis/jobs/JobStoreTest.kt \
  android/app/src/test/java/dev/phonethis/jobs/DownloadCoordinatorTest.kt \
  README.md \
  docs/superpowers/specs/2026-12-18-phonethis-download-speed-design.md \
  docs/superpowers/plans/2026-12-18-phonethis-download-speed-plan.md
git commit -m "feat(android): show live download phases on job cards"
```
