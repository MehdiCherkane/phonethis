package dev.phonethis.jobs

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

@OptIn(ExperimentalCoroutinesApi::class)
class DownloadCoordinatorTest {
    private class FakeEngine : DownloadEngine {
        val started = mutableListOf<String>()
        val resolved = mutableListOf<String>()
        val requests = mutableListOf<DownloadRequest>()
        var playlist: PlaylistListing? = null
        var resolveFailure: Exception? = null
        var gate: CompletableDeferred<Unit>? = null
        val gates = mutableMapOf<String, CompletableDeferred<Unit>>()
        var failure: Exception? = null
        val itemFailures = mutableMapOf<String, Exception>()
        val itemProgress = mutableMapOf<String, List<DownloadProgress>>()
        var stages: List<DownloadStage> = emptyList()
        var writeThumbnail = true

        override suspend fun prepare() {}

        override suspend fun resolvePlaylist(url: String): PlaylistListing {
            resolved += url
            resolveFailure?.let { throw it }
            return playlist ?: throw IllegalStateException("ERROR: empty playlist")
        }

        override suspend fun download(
            request: DownloadRequest,
            workDir: File,
            onProgress: (DownloadProgress) -> Unit,
            onStage: (DownloadStage) -> Unit,
        ): File {
            started += request.url
            requests += request
            val progress = itemProgress[request.url] ?: listOf(
                DownloadProgress(
                    percent = 40,
                    downloadedBytes = 400,
                    totalBytes = 1000,
                    speedBytesPerSec = 200,
                    etaSeconds = 3,
                ),
            )
            progress.forEach(onProgress)
            stages.forEach(onStage)
            gates[request.url]?.await()
            gate?.await()
            itemFailures[request.url]?.let { throw it }
            failure?.let { throw it }
            if (writeThumbnail) File(workDir, "thumb.jpg").apply { writeBytes(byteArrayOf(9, 8, 7)) }
            val ext = if (request.format == OutputFormat.MP3) "mp3" else "mp4"
            return File(workDir, "out.$ext").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        }
    }

    private class FakeSaver(private val onSave: () -> Unit = {}) : FileSaver {
        val saved = mutableListOf<String>()
        override suspend fun save(source: File, format: OutputFormat): SavedFile {
            assertTrue(source.exists())
            onSave()
            saved += source.name
            return SavedFile("content://phonethis/${source.name}", source.name)
        }
    }

    private fun tempRoot(): File = Files.createTempDirectory("coordinator").toFile()
    private fun req(url: String, format: OutputFormat = OutputFormat.MP4, quality: VideoQuality = VideoQuality.BEST) =
        DownloadRequest(url, format, quality)

    @Test fun phoneQueueSurvivesColdStartPauseAndIdleServiceRestart() = runTest {
        val root = tempRoot()
        val store = JobStore()
        val engine = FakeEngine()
        val saver = FakeSaver()
        val request = pastedLink(" https://x.test/video ", OutputFormat.MP3, VideoQuality.P720, false)!!
        val job = store.enqueue(request, 1, fromPhone = true)!!
        assertTrue(store.pause(job.id))
        assertNull(store.enqueue(request, 1, fromPhone = true))
        val first = DownloadCoordinator(store, engine, saver, root, this)
        advanceUntilIdle()
        assertTrue(engine.started.isEmpty())
        first.shutdown()
        assertTrue(store.requeue(job.id, 1))
        val second = DownloadCoordinator(store, engine, saver, root, this)
        advanceUntilIdle()
        assertEquals(listOf(request), engine.requests)
        assertEquals(listOf("out.mp3"), saver.saved)
        assertTrue(store.jobs.value.single().fromPhone)
        second.shutdown()
        root.deleteRecursively()
    }

    @Test fun stoppingReceiverCancelsBrowserWorkButRunsPendingPhoneDownload() = runTest {
        val root = tempRoot()
        val store = JobStore()
        val engine = FakeEngine().apply { gates["https://x.test/1"] = CompletableDeferred() }
        val coordinator = DownloadCoordinator(store, engine, FakeSaver(), root, this)
        coordinator.tryEnqueue(req("https://x.test/1"))
        coordinator.tryEnqueue(req("https://x.test/2"))
        store.enqueue(req("https://x.test/3"), 3, fromPhone = true)
        advanceUntilIdle()
        coordinator.stopReceiving()
        advanceUntilIdle()
        assertEquals(listOf(JobStatus.FAILED, JobStatus.FAILED, JobStatus.DONE), store.jobs.value.map { it.status })
        assertEquals(listOf("https://x.test/1", "https://x.test/3"), engine.started)
        coordinator.shutdown()
        root.deleteRecursively()
    }

    @Test fun stoppingReceiverLeavesRunningPhoneDownloadAloneAndRetryWorks() = runTest {
        val root = tempRoot()
        val store = JobStore()
        val engine = FakeEngine().apply { gate = CompletableDeferred() }
        val coordinator = DownloadCoordinator(store, engine, FakeSaver(), root, this)
        val phone = store.enqueue(req("https://x.test/phone"), 2, fromPhone = true)!!
        coordinator.tryEnqueue(req("https://x.test/desktop"))
        advanceUntilIdle()
        coordinator.stopReceiving()
        advanceUntilIdle()
        assertEquals(listOf(JobStatus.RUNNING, JobStatus.FAILED), store.jobs.value.map { it.status })
        engine.failure = IllegalStateException("offline")
        engine.gate!!.complete(Unit)
        advanceUntilIdle()
        assertTrue(store.jobs.value.first().canRetry)
        engine.failure = null
        assertTrue(store.requeue(phone.id, 2))
        advanceUntilIdle()
        assertEquals(JobStatus.DONE, store.jobs.value.first().status)
        assertEquals(listOf(phone.request, phone.request), engine.requests)
        coordinator.shutdown()
        root.deleteRecursively()
    }

    @Test fun processesJobsInOrderWithProgressAndCleanup() = runTest {
        val root = tempRoot()
        val store = JobStore()
        val engine = FakeEngine()
        val saver = FakeSaver()
        val coordinator = DownloadCoordinator(store, engine, saver, root, this)
        assertTrue(coordinator.tryEnqueue(req("https://x.test/1", OutputFormat.MP3)))
        assertTrue(coordinator.tryEnqueue(req("https://x.test/2", quality = VideoQuality.P1080)))
        advanceUntilIdle()
        assertEquals(listOf("https://x.test/1", "https://x.test/2"), engine.started)
        assertEquals(listOf("out.mp3", "out.mp4"), saver.saved)
        assertEquals(listOf(JobStatus.DONE, JobStatus.DONE), store.jobs.value.map { it.status })
        assertEquals(listOf("out.mp3", "out.mp4"), store.jobs.value.map { it.fileName })
        assertEquals(
            listOf("content://phonethis/out.mp3", "content://phonethis/out.mp4"),
            store.jobs.value.map { it.mediaUri },
        )
        assertFalse(File(root, "job-1").exists())
        assertFalse(File(root, "job-2").exists())
        coordinator.shutdown()
        root.deleteRecursively()
    }

    @Test fun progressFlowsIntoStoreWhileJobIsRunning() = runTest {
        val root = tempRoot()
        val store = JobStore()
        val gate = CompletableDeferred<Unit>()
        val engine = FakeEngine().apply { this.gate = gate }
        val coordinator = DownloadCoordinator(store, engine, FakeSaver(), root, this)
        assertTrue(coordinator.tryEnqueue(req("https://x.test/1")))
        advanceUntilIdle()
        val running = store.jobs.value.single()
        assertEquals(JobStatus.RUNNING, running.status)
        assertEquals(
            DownloadProgress(
                percent = 40,
                downloadedBytes = 400,
                totalBytes = 1000,
                speedBytesPerSec = 200,
                etaSeconds = 3,
            ),
            running.progress,
        )
        gate.complete(Unit)
        advanceUntilIdle()
        val done = store.jobs.value.single()
        assertEquals(JobStatus.DONE, done.status)
        assertNull(done.progress)
        coordinator.shutdown()
        root.deleteRecursively()
    }

    @Test fun pauseKeepsPartialFileAndFreesTheWorkerForTheNextJob() = runTest {
        val root = tempRoot()
        val store = JobStore()
        val first = "https://x.test/1"
        val second = "https://x.test/2"
        val engine = FakeEngine().apply { gates[first] = CompletableDeferred() }
        val saver = FakeSaver()
        val coordinator = DownloadCoordinator(store, engine, saver, root, this)
        coordinator.tryEnqueue(req(first))
        coordinator.tryEnqueue(req(second))
        advanceUntilIdle()
        val partial = File(root, "job-1/file.mp4.part").apply { writeText("partial") }
        assertTrue(coordinator.pause(1))
        advanceUntilIdle()
        assertEquals(listOf(JobStatus.PAUSED, JobStatus.DONE), store.jobs.value.map { it.status })
        assertEquals(40, store.jobs.value.first().progress?.percent)
        assertEquals("partial", partial.readText())
        engine.gates.clear()
        assertTrue(coordinator.requeue(1))
        assertFalse(coordinator.requeue(1))
        advanceUntilIdle()
        assertEquals(listOf(first, second, first), engine.started)
        assertEquals(2, saver.saved.size)
        assertFalse(partial.exists())
        assertFalse(coordinator.requeue(1))
        coordinator.shutdown()
        root.deleteRecursively()
    }

    @Test fun queuedPauseAndFailedRetryRespectCapacityAndRunOnlyOnce() = runTest {
        val root = tempRoot()
        val store = JobStore()
        val engine = FakeEngine().apply { failure = IllegalStateException("offline") }
        val coordinator = DownloadCoordinator(store, engine, FakeSaver(), root, this, maxActive = 1)
        coordinator.tryEnqueue(req("https://x.test/1"))
        advanceUntilIdle()
        assertTrue(store.jobs.value.single().canRetry)
        engine.failure = null
        coordinator.tryEnqueue(req("https://x.test/2"))
        assertTrue(coordinator.pause(2))
        advanceUntilIdle()
        assertFalse(coordinator.requeue(1))
        assertEquals(1, engine.started.size)
        assertTrue(coordinator.requeue(2))
        advanceUntilIdle()
        assertTrue(coordinator.requeue(1))
        assertFalse(coordinator.requeue(1))
        advanceUntilIdle()
        assertTrue(store.jobs.value.all { it.status == JobStatus.DONE && it.error == null })
        assertEquals(3, engine.started.size)
        coordinator.shutdown()
        root.deleteRecursively()
    }

    @Test fun playlistResumesAtInterruptedItemAndRetriesOnlyFailures() = runTest {
        val root = tempRoot()
        val store = JobStore()
        val one = "https://x.test/1"
        val two = "https://x.test/2"
        val three = "https://x.test/3"
        val engine = FakeEngine().apply {
            playlist = PlaylistListing("List", listOf(one, two, three).map { PlaylistEntry(it) })
            itemFailures[two] = IllegalStateException("temporary")
            gates[three] = CompletableDeferred()
        }
        val saver = FakeSaver()
        val coordinator = DownloadCoordinator(store, engine, saver, root, this)
        coordinator.tryEnqueue(req("https://x.test/list").copy(playlist = true))
        advanceUntilIdle()
        val partial = File(root, "job-1/item-3/file.part").apply { writeText("fragment") }
        assertTrue(coordinator.pause(1))
        assertTrue(coordinator.requeue(1))
        advanceUntilIdle()
        assertTrue(partial.exists())
        engine.gates.getValue(three).complete(Unit)
        advanceUntilIdle()
        assertEquals(2, saver.saved.size)
        assertEquals(1, store.jobs.value.single().failedCount)
        assertTrue(store.jobs.value.single().canRetry)
        engine.itemFailures.clear()
        assertTrue(coordinator.requeue(1))
        advanceUntilIdle()
        assertEquals(1, engine.resolved.size)
        assertEquals(listOf(one, two, three, three, two), engine.started)
        assertEquals(3, saver.saved.size)
        assertEquals(3, store.jobs.value.single().savedCount)
        assertFalse(store.jobs.value.single().canRetry)
        coordinator.shutdown()
        root.deleteRecursively()
    }

    @Test fun stageFlowsWhileRunningAndSavingThenClearsOnDone() = runTest {
        val root = tempRoot()
        val store = JobStore()
        val gate = CompletableDeferred<Unit>()
        val engine = FakeEngine().apply {
            this.gate = gate
            stages = listOf(DownloadStage.RESOLVING, DownloadStage.CONVERTING)
        }
        val saver = FakeSaver(onSave = {
            assertEquals(DownloadStage.SAVING, store.jobs.value.single().stage)
        })
        val coordinator = DownloadCoordinator(store, engine, saver, root, this)
        assertTrue(coordinator.tryEnqueue(req("https://x.test/1")))
        advanceUntilIdle()
        val running = store.jobs.value.single()
        assertEquals(JobStatus.RUNNING, running.status)
        assertEquals(DownloadStage.CONVERTING, running.stage)
        gate.complete(Unit)
        advanceUntilIdle()
        val done = store.jobs.value.single()
        assertEquals(JobStatus.DONE, done.status)
        assertNull(done.stage)
        coordinator.shutdown()
        root.deleteRecursively()
    }

    @Test fun singleJobCopiesThumbnailIntoCacheAndStoresPath() = runTest {
        val root = tempRoot()
        val store = JobStore()
        val coordinator = DownloadCoordinator(store, FakeEngine(), FakeSaver(), root, this)
        assertTrue(coordinator.tryEnqueue(req("https://x.test/1")))
        advanceUntilIdle()
        val job = store.jobs.value.single()
        val expected = File(File(root, "thumbnails"), "job-1.jpg").absolutePath
        assertEquals(expected, job.thumbnailPath)
        assertArrayEquals(byteArrayOf(9, 8, 7), File(expected).readBytes())
        assertFalse(File(root, "job-1").exists())
        coordinator.shutdown()
        root.deleteRecursively()
    }

    @Test fun playlistDownloadsEachEntrySavesIncrementallyAndReportsOverallProgress() = runTest {
        val root = tempRoot()
        val store = JobStore()
        val engine = FakeEngine().apply {
            playlist = PlaylistListing(
                "My Playlist",
                listOf(PlaylistEntry("https://x.test/1", "One"), PlaylistEntry("https://x.test/2", "Two")),
            )
            gates["https://x.test/1"] = CompletableDeferred()
            gates["https://x.test/2"] = CompletableDeferred()
        }
        val saver = FakeSaver()
        val coordinator = DownloadCoordinator(store, engine, saver, root, this)
        assertTrue(coordinator.tryEnqueue(req("https://x.test/list", OutputFormat.MP3).copy(playlist = true)))
        advanceUntilIdle()

        var job = store.jobs.value.single()
        assertEquals(listOf("https://x.test/list"), engine.resolved)
        assertEquals(listOf("https://x.test/1"), engine.started)
        assertEquals(JobStatus.RUNNING, job.status)
        assertEquals("My Playlist", job.title)
        assertEquals(2, job.itemCount)
        assertEquals(1, job.itemIndex)
        assertEquals("One", job.itemTitle)
        assertEquals(20, job.progress?.percent)
        assertEquals(0, job.savedCount)
        assertNull(job.thumbnailPath)
        assertTrue(saver.saved.isEmpty())

        engine.gates.getValue("https://x.test/1").complete(Unit)
        advanceUntilIdle()
        job = store.jobs.value.single()
        val firstThumb = job.thumbnailPath
        assertEquals(File(File(root, "thumbnails"), "job-1-item-1.jpg").absolutePath, firstThumb)
        assertTrue(File(firstThumb!!).exists())
        assertEquals(1, job.savedCount)
        assertEquals(2, job.itemIndex)
        assertEquals("Two", job.itemTitle)
        assertEquals(70, job.progress?.percent)
        assertEquals(listOf("out.mp3"), saver.saved)
        assertEquals(listOf("https://x.test/1", "https://x.test/2"), engine.started)

        engine.gates.getValue("https://x.test/2").complete(Unit)
        advanceUntilIdle()
        job = store.jobs.value.single()
        assertEquals(JobStatus.DONE, job.status)
        assertEquals(2, job.savedCount)
        assertEquals(0, job.failedCount)
        assertEquals(2, saver.saved.size)
        assertNull(job.progress)
        assertNull(job.itemTitle)
        assertNull(job.mediaUri)
        assertNull(job.error)
        val secondThumb = job.thumbnailPath
        assertEquals(File(File(root, "thumbnails"), "job-1-item-2.jpg").absolutePath, secondThumb)
        assertTrue(File(secondThumb!!).exists())
        assertFalse(File(firstThumb).exists())
        assertFalse(File(root, "job-1").exists())
        assertEquals(listOf(OutputFormat.MP3, OutputFormat.MP3), engine.requests.map { it.format })
        assertTrue(engine.requests.none { it.playlist })
        coordinator.shutdown()
        root.deleteRecursively()
    }

    @Test fun playlistContinuesAfterFailedItemAndReportsSavedAndFailedCounts() = runTest {
        val root = tempRoot()
        val store = JobStore()
        val engine = FakeEngine().apply {
            playlist = PlaylistListing(
                "Mixed",
                listOf(
                    PlaylistEntry("https://x.test/1", "One"),
                    PlaylistEntry("https://x.test/2", "Two"),
                    PlaylistEntry("https://x.test/3", "Three"),
                ),
            )
            itemFailures["https://x.test/2"] = IllegalStateException("first line\nERROR: video unavailable")
        }
        val saver = FakeSaver()
        val coordinator = DownloadCoordinator(store, engine, saver, root, this)
        assertTrue(coordinator.tryEnqueue(req("https://x.test/list").copy(playlist = true)))
        advanceUntilIdle()
        val job = store.jobs.value.single()
        assertEquals(JobStatus.DONE, job.status)
        assertEquals(2, job.savedCount)
        assertEquals(1, job.failedCount)
        assertNull(job.error)
        assertEquals(2, saver.saved.size)
        assertEquals(listOf("https://x.test/1", "https://x.test/2", "https://x.test/3"), engine.started)
        assertEquals(File(File(root, "thumbnails"), "job-1-item-3.jpg").absolutePath, job.thumbnailPath)
        assertTrue(File(job.thumbnailPath!!).exists())
        assertFalse(File(File(root, "thumbnails"), "job-1-item-1.jpg").exists())
        assertFalse(File(root, "job-1").exists())
        coordinator.shutdown()
        root.deleteRecursively()
    }

    @Test fun playlistFailsWithLastErrorWhenNoItemSucceeds() = runTest {
        val root = tempRoot()
        val store = JobStore()
        val engine = FakeEngine().apply {
            playlist = PlaylistListing(
                "Bad",
                listOf(PlaylistEntry("https://x.test/1", "One"), PlaylistEntry("https://x.test/2", "Two")),
            )
            itemFailures["https://x.test/1"] = IllegalStateException("ERROR: one")
            itemFailures["https://x.test/2"] = IllegalStateException("first\nERROR: two")
        }
        val saver = FakeSaver()
        val coordinator = DownloadCoordinator(store, engine, saver, root, this)
        assertTrue(coordinator.tryEnqueue(req("https://x.test/list").copy(playlist = true)))
        advanceUntilIdle()
        val job = store.jobs.value.single()
        assertEquals(JobStatus.FAILED, job.status)
        assertEquals("ERROR: two", job.error)
        assertEquals(0, job.savedCount)
        assertEquals(2, job.failedCount)
        assertTrue(saver.saved.isEmpty())
        assertEquals(listOf("https://x.test/1", "https://x.test/2"), engine.started)
        assertNull(job.thumbnailPath)
        assertFalse(File(root, "job-1").exists())
        coordinator.shutdown()
        root.deleteRecursively()
    }

    @Test fun playlistResolveFailureMarksJobFailedWithoutDownloading() = runTest {
        val root = tempRoot()
        val store = JobStore()
        val engine = FakeEngine().apply { resolveFailure = IllegalStateException("ERROR: playlist unavailable") }
        val coordinator = DownloadCoordinator(store, engine, FakeSaver(), root, this)
        assertTrue(coordinator.tryEnqueue(req("https://x.test/list").copy(playlist = true)))
        advanceUntilIdle()
        val job = store.jobs.value.single()
        assertEquals(JobStatus.FAILED, job.status)
        assertEquals("ERROR: playlist unavailable", job.error)
        assertNull(job.title)
        assertNull(job.itemCount)
        assertTrue(engine.started.isEmpty())
        assertFalse(File(root, "job-1").exists())
        coordinator.shutdown()
        root.deleteRecursively()
    }

    @Test fun failureMarksJobFailedWithLastLineAndDeletesWorkDir() = runTest {
        val root = tempRoot()
        val store = JobStore()
        val engine = FakeEngine().apply { failure = IllegalStateException("first line\nERROR: video unavailable") }
        val coordinator = DownloadCoordinator(store, engine, FakeSaver(), root, this)
        assertTrue(coordinator.tryEnqueue(req("https://x.test/1")))
        advanceUntilIdle()
        val job = store.jobs.value.single()
        assertEquals(JobStatus.FAILED, job.status)
        assertEquals("ERROR: video unavailable", job.error)
        assertFalse(File(root, "job-1").exists())
        coordinator.shutdown()
        root.deleteRecursively()
    }

    @Test fun rejectsWhenQueueIsFullAndShutdownFailsRunningJob() = runTest {
        val root = tempRoot()
        val store = JobStore()
        val engine = FakeEngine().apply { gate = CompletableDeferred() }
        val coordinator = DownloadCoordinator(store, engine, FakeSaver(), root, this, maxActive = 1)
        assertTrue(coordinator.tryEnqueue(req("https://x.test/1")))
        advanceUntilIdle()
        assertFalse(coordinator.tryEnqueue(req("https://x.test/2")))
        coordinator.shutdown()
        advanceUntilIdle()
        val job = store.jobs.value.single()
        assertEquals(JobStatus.FAILED, job.status)
        assertEquals(DownloadCoordinator.STOPPED_MESSAGE, job.error)
        assertFalse(File(root, "job-1").exists())
        root.deleteRecursively()
    }

    @Test fun shutdownFailsRunningAndQueuedJobs() = runTest {
        val root = tempRoot()
        val store = JobStore()
        val engine = FakeEngine().apply { gate = CompletableDeferred() }
        val coordinator = DownloadCoordinator(store, engine, FakeSaver(), root, this)
        assertTrue(coordinator.tryEnqueue(req("https://x.test/1")))
        assertTrue(coordinator.tryEnqueue(req("https://x.test/2", quality = VideoQuality.P720)))
        advanceUntilIdle()
        assertEquals(listOf(JobStatus.RUNNING, JobStatus.QUEUED), store.jobs.value.map { it.status })
        coordinator.shutdown()
        assertFalse(coordinator.tryEnqueue(req("https://x.test/3")))
        advanceUntilIdle()
        assertEquals(listOf(JobStatus.FAILED, JobStatus.FAILED), store.jobs.value.map { it.status })
        assertTrue(store.jobs.value.all { it.error == DownloadCoordinator.STOPPED_MESSAGE })
        assertFalse(File(root, "job-1").exists())
        root.deleteRecursively()
    }
}
