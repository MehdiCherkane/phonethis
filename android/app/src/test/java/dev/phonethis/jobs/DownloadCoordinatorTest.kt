package dev.phonethis.jobs

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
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
        var gate: CompletableDeferred<Unit>? = null
        var failure: Exception? = null
        override suspend fun prepare() {}
        override suspend fun download(request: DownloadRequest, workDir: File, onProgress: (DownloadProgress) -> Unit): File {
            started += request.url
            onProgress(
                DownloadProgress(
                    percent = 40,
                    downloadedBytes = 400,
                    totalBytes = 1000,
                    speedBytesPerSec = 200,
                    etaSeconds = 3,
                ),
            )
            gate?.await()
            failure?.let { throw it }
            val ext = if (request.format == OutputFormat.MP3) "mp3" else "mp4"
            return File(workDir, "out.$ext").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        }
    }

    private class FakeSaver : FileSaver {
        val saved = mutableListOf<String>()
        override suspend fun save(source: File, format: OutputFormat): SavedFile {
            assertTrue(source.exists())
            saved += source.name
            return SavedFile("content://phonethis/${source.name}", source.name)
        }
    }

    private fun tempRoot(): File = Files.createTempDirectory("coordinator").toFile()
    private fun req(url: String, format: OutputFormat = OutputFormat.MP4, quality: VideoQuality = VideoQuality.BEST) =
        DownloadRequest(url, format, quality)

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
