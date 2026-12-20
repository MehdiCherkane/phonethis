package dev.phonethis.jobs

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.nio.file.Files

class YtDlpJobRunnerTest {
    private val mp3Request = DownloadRequest("https://x.test/a", OutputFormat.MP3, VideoQuality.BEST)
    private val expectedProgress = DownloadProgress(
        percent = 40,
        downloadedBytes = 400,
        totalBytes = 1000,
        speedBytesPerSec = 200,
        etaSeconds = 3,
    )

    @Test fun primarySuccessRunsOnceWithVisionosClient() = runTest {
        val workDir = Files.createTempDirectory("runner").toFile()
        try {
            val calls = mutableListOf<List<String>>()
            val progress = mutableListOf<DownloadProgress>()
            val output = File(workDir, "out.mp3")
            val runner = YtDlpJobRunner(
                run = { args, processId, onLine ->
                    calls += args
                    assertEquals(workDir.name, processId)
                    onLine("PT_PROGRESS|400|1000|NA|NA|NA|200|3")
                },
                pickOutput = { output },
            )

            val result = runner.download(mp3Request, workDir, progress::add)

            assertSame(output, result)
            assertEquals(1, calls.size)
            val extractorIndex = calls.single().indexOf("--extractor-args")
            assertTrue(extractorIndex >= 0)
            assertEquals("youtube:player_client=visionos", calls.single()[extractorIndex + 1])
            assertEquals(listOf(expectedProgress), progress)
        } finally {
            workDir.deleteRecursively()
        }
    }

    @Test fun extractionFailureBeforeProgressClearsWorkDirAndRetriesWithoutVisionosArg() = runTest {
        val workDir = Files.createTempDirectory("runner").toFile()
        try {
            val calls = mutableListOf<List<String>>()
            val progress = mutableListOf<DownloadProgress>()
            val output = File(workDir, "out.mp3")
            val runner = YtDlpJobRunner(
                run = { args, _, onLine ->
                    calls += args
                    if (calls.size == 1) {
                        File(workDir, "partial.part").writeText("partial")
                        throw IllegalStateException("ERROR: unsupported")
                    }
                    assertFalse(File(workDir, "partial.part").exists())
                    assertFalse(args.contains("youtube:player_client=visionos"))
                    onLine("PT_PROGRESS|400|1000|NA|NA|NA|200|3")
                },
                pickOutput = { output },
            )

            val result = runner.download(mp3Request, workDir, progress::add)

            assertSame(output, result)
            assertEquals(2, calls.size)
            assertEquals(listOf(expectedProgress), progress)
        } finally {
            workDir.deleteRecursively()
        }
    }

    @Test fun fallbackRetainsExistingPartialDownload() = runTest {
        val workDir = Files.createTempDirectory("runner").toFile()
        try {
            val partial = File(workDir, "audio.webm.part").apply { writeText("partial") }
            val runner = YtDlpJobRunner(
                run = { args, _, _ ->
                    if ("--extractor-args" in args) error("extraction failed")
                    assertEquals("partial", partial.readText())
                    File(workDir, "audio.mp3").writeText("complete")
                },
            )
            assertEquals("audio.mp3", runner.download(mp3Request, workDir, {}).name)
        } finally {
            workDir.deleteRecursively()
        }
    }

    @Test fun failureAfterProgressDoesNotRetry() = runTest {
        val workDir = Files.createTempDirectory("runner").toFile()
        try {
            val calls = mutableListOf<List<String>>()
            val failure = IllegalStateException("network stopped")
            val runner = YtDlpJobRunner(
                run = { args, _, onLine ->
                    calls += args
                    onLine("PT_PROGRESS|400|1000|NA|NA|NA|200|3")
                    throw failure
                },
                pickOutput = { error("pickOutput must not run after failure") },
            )

            try {
                runner.download(mp3Request, workDir, onProgress = {})
                fail("expected failure")
            } catch (e: IllegalStateException) {
                assertSame(failure, e)
            }
            assertEquals(1, calls.size)
        } finally {
            workDir.deleteRecursively()
        }
    }

    @Test fun cancellationDoesNotRetry() = runTest {
        val workDir = Files.createTempDirectory("runner").toFile()
        try {
            val calls = mutableListOf<List<String>>()
            val runner = YtDlpJobRunner(
                run = { args, _, _ ->
                    calls += args
                    throw CancellationException("stopped")
                },
                pickOutput = { error("pickOutput must not run after cancellation") },
            )

            try {
                runner.download(mp3Request, workDir, onProgress = {})
                fail("expected cancellation")
            } catch (e: CancellationException) {
                assertEquals("stopped", e.message)
            }
            assertEquals(1, calls.size)
        } finally {
            workDir.deleteRecursively()
        }
    }

    @Test fun fallbackFailurePropagatesFallbackError() = runTest {
        val workDir = Files.createTempDirectory("runner").toFile()
        try {
            var calls = 0
            val runner = YtDlpJobRunner(
                run = { _, _, _ ->
                    calls++
                    if (calls == 1) throw IllegalStateException("ERROR: primary")
                    throw IllegalStateException("ERROR: fallback failed")
                },
                pickOutput = { error("pickOutput must not run after failure") },
            )

            try {
                runner.download(mp3Request, workDir, onProgress = {})
                fail("expected fallback failure")
            } catch (e: IllegalStateException) {
                assertEquals("ERROR: fallback failed", e.message)
            }
            assertEquals(2, calls)
        } finally {
            workDir.deleteRecursively()
        }
    }

    @Test fun emitsStageOnlyWhenMappedStageChanges() = runTest {
        val workDir = Files.createTempDirectory("runner").toFile()
        try {
            val stages = mutableListOf<DownloadStage>()
            val progress = mutableListOf<DownloadProgress>()
            val output = File(workDir, "out.mp3")
            val runner = YtDlpJobRunner(
                run = { _, _, onLine ->
                    onLine("[youtube] Extracting URL: https://youtu.be/a")
                    onLine("[youtube] Extracting URL: https://youtu.be/a")
                    onLine("[download] Destination: /tmp/a.webm")
                    onLine("PT_PROGRESS|400|1000|NA|NA|NA|200|3")
                    onLine("[ExtractAudio] Destination: /tmp/a.mp3")
                },
                pickOutput = { output },
            )

            val result = runner.download(mp3Request, workDir, progress::add, stages::add)

            assertSame(output, result)
            assertEquals(
                listOf(DownloadStage.RESOLVING, DownloadStage.DOWNLOADING, DownloadStage.CONVERTING),
                stages,
            )
            assertEquals(listOf(expectedProgress), progress)
        } finally {
            workDir.deleteRecursively()
        }
    }

    @Test fun fallbackResetsStageDedupeAndReEmitsStage() = runTest {
        val workDir = Files.createTempDirectory("runner").toFile()
        try {
            val stages = mutableListOf<DownloadStage>()
            var calls = 0
            val output = File(workDir, "out.mp3")
            val runner = YtDlpJobRunner(
                run = { _, _, onLine ->
                    calls++
                    onLine("[youtube] Extracting URL: https://youtu.be/a")
                    if (calls == 1) throw IllegalStateException("ERROR: unsupported")
                },
                pickOutput = { output },
            )

            val result = runner.download(mp3Request, workDir, {}, stages::add)

            assertSame(output, result)
            assertEquals(2, calls)
            assertEquals(listOf(DownloadStage.RESOLVING, DownloadStage.RESOLVING), stages)
        } finally {
            workDir.deleteRecursively()
        }
    }
}
