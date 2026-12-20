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
        store.setStage(b.id, DownloadStage.SAVING)
        store.failActive("Receiver stopped")
        assertEquals(listOf(JobStatus.DONE, JobStatus.FAILED, JobStatus.FAILED), store.jobs.value.map { it.status })
        assertEquals("Receiver stopped", store.jobs.value[2].error)
        assertNull(store.jobs.value[1].progress)
        assertNull(store.jobs.value[1].stage)
    }

    @Test fun markDoneStoresThumbnailPath() {
        val store = JobStore()
        val a = store.enqueue(req, 20)!!
        store.markRunning(a.id)
        store.markDone(a.id, SavedFile("content://phonethis/a", "a.mp4"), "/cache/job-1.jpg")
        val done = store.jobs.value.single()
        assertEquals("/cache/job-1.jpg", done.thumbnailPath)
        assertEquals(1, done.savedCount)
    }

    @Test fun playlistLifecycleTracksItemsThumbnailsAndSummary() {
        val store = JobStore()
        val playlistReq = req.copy(playlist = true)
        val job = store.enqueue(playlistReq, 20)!!
        store.markRunning(job.id)
        store.startPlaylist(job.id, "My Playlist", 3)
        var current = store.jobs.value.single()
        assertEquals("My Playlist", current.title)
        assertEquals(3, current.itemCount)
        assertNull(current.itemIndex)
        assertNull(current.itemTitle)

        store.startPlaylistItem(job.id, 1, "One")
        store.setProgress(job.id, DownloadProgress(percent = 13))
        store.playlistItemSaved(job.id, "/cache/job-1-item-1.jpg")
        current = store.jobs.value.single()
        assertEquals(1, current.itemIndex)
        assertEquals("One", current.itemTitle)
        assertEquals(13, current.progress?.percent)
        assertEquals(1, current.savedCount)
        assertEquals("/cache/job-1-item-1.jpg", current.thumbnailPath)

        store.startPlaylistItem(job.id, 2, "Two")
        store.playlistItemFailed(job.id)
        current = store.jobs.value.single()
        assertEquals(2, current.itemIndex)
        assertEquals(1, current.failedCount)
        assertEquals("/cache/job-1-item-1.jpg", current.thumbnailPath)

        store.startPlaylistItem(job.id, 3, "Three")
        store.playlistItemSaved(job.id, null)
        current = store.jobs.value.single()
        assertEquals(2, current.savedCount)
        assertEquals("/cache/job-1-item-1.jpg", current.thumbnailPath)

        store.finishPlaylist(job.id, "ERROR: ignored because some saved")
        current = store.jobs.value.single()
        assertEquals(JobStatus.DONE, current.status)
        assertEquals(2, current.savedCount)
        assertEquals(1, current.failedCount)
        assertNull(current.progress)
        assertNull(current.itemTitle)
        assertNull(current.error)
        assertNull(current.mediaUri)
        assertNull(current.fileName)
    }

    @Test fun finishPlaylistFailsWhenNothingWasSaved() {
        val store = JobStore()
        val job = store.enqueue(req.copy(playlist = true), 20)!!
        store.markRunning(job.id)
        store.startPlaylist(job.id, "Bad List", 2)
        store.startPlaylistItem(job.id, 1, "One")
        store.playlistItemFailed(job.id)
        store.startPlaylistItem(job.id, 2, "Two")
        store.playlistItemFailed(job.id)
        store.finishPlaylist(job.id, "ERROR: nope")
        var failed = store.jobs.value.single()
        assertEquals(JobStatus.FAILED, failed.status)
        assertEquals("ERROR: nope", failed.error)
        assertEquals(0, failed.savedCount)
        assertEquals(2, failed.failedCount)
        assertNull(failed.progress)

        val second = store.enqueue(req.copy(playlist = true), 20)!!
        store.markRunning(second.id)
        store.startPlaylist(second.id, null, 1)
        store.finishPlaylist(second.id, null)
        failed = store.jobs.value.last()
        assertEquals(JobStatus.FAILED, failed.status)
        assertEquals("No items downloaded", failed.error)
    }

    @Test fun playlistUpdatesIgnoredWhenNotRunning() {
        val store = JobStore()
        val job = store.enqueue(req.copy(playlist = true), 20)!!
        store.startPlaylist(job.id, "Ignored", 2)
        store.startPlaylistItem(job.id, 1, "One")
        store.playlistItemSaved(job.id, "/cache/no.jpg")
        store.playlistItemFailed(job.id)
        store.finishPlaylist(job.id, "ERROR: ignored")
        val queued = store.jobs.value.single()
        assertEquals(JobStatus.QUEUED, queued.status)
        assertNull(queued.title)
        assertEquals(0, queued.savedCount)
        assertEquals(0, queued.failedCount)
        assertNull(queued.thumbnailPath)
    }

    @Test fun stageUpdatesOnlyRunningJobsAndClearsOnCompletion() {
        val store = JobStore()
        val a = store.enqueue(req, 20)!!
        val queued = store.enqueue(req, 20)!!
        store.markRunning(a.id)
        store.setStage(a.id, DownloadStage.CONVERTING)
        assertEquals(DownloadStage.CONVERTING, store.jobs.value.first { it.id == a.id }.stage)
        store.setStage(queued.id, DownloadStage.RESOLVING)
        assertNull(store.jobs.value.first { it.id == queued.id }.stage)
        store.markDone(a.id, SavedFile("content://phonethis/a", "a.mp4"))
        assertNull(store.jobs.value.first { it.id == a.id }.stage)
        store.setStage(a.id, DownloadStage.SAVING)
        assertNull(store.jobs.value.first { it.id == a.id }.stage)

        store.markRunning(queued.id)
        store.setStage(queued.id, DownloadStage.PREPARING)
        store.markFailed(queued.id, "boom")
        assertNull(store.jobs.value.first { it.id == queued.id }.stage)

        val playlist = store.enqueue(req.copy(playlist = true), 20)!!
        store.markRunning(playlist.id)
        store.startPlaylist(playlist.id, "List", 2)
        store.startPlaylistItem(playlist.id, 1, "One")
        store.setProgress(playlist.id, DownloadProgress(percent = 50))
        store.setStage(playlist.id, DownloadStage.DOWNLOADING)
        store.startPlaylistItem(playlist.id, 2, "Two")
        val second = store.jobs.value.first { it.id == playlist.id }
        assertNull(second.progress)
        assertNull(second.stage)
        store.setStage(playlist.id, DownloadStage.SAVING)
        assertEquals(DownloadStage.SAVING, store.jobs.value.first { it.id == playlist.id }.stage)
        store.playlistItemSaved(playlist.id)
        store.finishPlaylist(playlist.id, null)
        val done = store.jobs.value.first { it.id == playlist.id }
        assertEquals(JobStatus.DONE, done.status)
        assertNull(done.stage)

        val failedPlaylist = store.enqueue(req.copy(playlist = true), 20)!!
        store.markRunning(failedPlaylist.id)
        store.startPlaylist(failedPlaylist.id, "Bad", 1)
        store.startPlaylistItem(failedPlaylist.id, 1, "One")
        store.setStage(failedPlaylist.id, DownloadStage.CONVERTING)
        store.finishPlaylist(failedPlaylist.id, "ERROR: nope")
        val failed = store.jobs.value.first { it.id == failedPlaylist.id }
        assertEquals(JobStatus.FAILED, failed.status)
        assertNull(failed.stage)
    }
}
