package dev.phonethis.jobs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JobStoreTest {
    private val req = DownloadRequest("https://x.test/v", OutputFormat.MP4, VideoQuality.P1080)

    @Test fun enqueueAssignsIncreasingIdsAndCapsActiveJobs() {
        val store = JobStore()
        assertEquals(1L, store.enqueue(req, maxActive = 2)?.id)
        assertEquals(2L, store.enqueue(req, maxActive = 2)?.id)
        assertNull(store.enqueue(req, maxActive = 2))
        store.markDone(1L, SavedFile("content://phonethis/a", "a.mp4"))
        assertEquals(3L, store.enqueue(req, maxActive = 2)?.id)
    }

    @Test fun statusTransitionsClampProgressAndUpdateOnlyTargetJob() {
        val store = JobStore()
        val a = store.enqueue(req, 20)!!
        val b = store.enqueue(req, 20)!!
        store.markRunning(a.id)
        store.markRunning(b.id)
        store.setProgress(a.id, DownloadProgress(percent = 150, downloadedBytes = 50, totalBytes = 100, speedBytesPerSec = 10, etaSeconds = 2))
        assertEquals(100, store.jobs.value[0].progress?.percent)
        assertEquals(50L, store.jobs.value[0].progress?.downloadedBytes)
        store.markDone(a.id, SavedFile("content://phonethis/a", "a.mp4"))
        store.markFailed(b.id, "boom")
        val jobs = store.jobs.value
        assertEquals(JobStatus.DONE, jobs[0].status)
        assertEquals("a.mp4", jobs[0].fileName)
        assertEquals("content://phonethis/a", jobs[0].mediaUri)
        assertNull(jobs[0].progress)
        assertEquals(JobStatus.FAILED, jobs[1].status)
        assertEquals("boom", jobs[1].error)
        assertNull(jobs[1].progress)
        store.failActive("Receiver stopped")
        assertEquals("boom", store.jobs.value[1].error)
    }

    @Test fun progressUpdatesIgnoredWhenJobIsNotRunning() {
        val store = JobStore()
        val a = store.enqueue(req, 20)!!
        store.setProgress(a.id, DownloadProgress(percent = 50, downloadedBytes = 5, totalBytes = 10))
        assertNull(store.jobs.value.single().progress)
        store.markDone(a.id, SavedFile("content://phonethis/a", "a.mp4"))
        store.setProgress(a.id, DownloadProgress(percent = 90, downloadedBytes = 9, totalBytes = 10))
        assertNull(store.jobs.value.single().progress)
    }

    @Test fun failActiveMarksQueuedAndRunningOnly() {
        val store = JobStore()
        val a = store.enqueue(req, 20)!!
        val b = store.enqueue(req, 20)!!
        val c = store.enqueue(req, 20)!!
        store.markDone(a.id, SavedFile("content://phonethis/a", "a.mp4"))
        store.markRunning(b.id)
        store.setProgress(b.id, DownloadProgress(percent = 20))
        store.failActive("Receiver stopped")
        assertEquals(listOf(JobStatus.DONE, JobStatus.FAILED, JobStatus.FAILED), store.jobs.value.map { it.status })
        assertEquals("Receiver stopped", store.jobs.value[2].error)
        assertNull(store.jobs.value[1].progress)
    }
}
