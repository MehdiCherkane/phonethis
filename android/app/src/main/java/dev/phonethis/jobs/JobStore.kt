package dev.phonethis.jobs

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class JobStore {
    private val lock = Any()
    private var nextId = 1L
    private val _jobs = MutableStateFlow<List<DownloadJob>>(emptyList())
    val jobs: StateFlow<List<DownloadJob>> = _jobs.asStateFlow()

    fun enqueue(request: DownloadRequest, maxActive: Int): DownloadJob? = synchronized(lock) {
        val current = _jobs.value
        val active = current.count { it.status == JobStatus.QUEUED || it.status == JobStatus.RUNNING }
        if (active >= maxActive) return null
        val job = DownloadJob(id = nextId++, request = request, status = JobStatus.QUEUED)
        _jobs.value = current + job
        job
    }

    fun markRunning(id: Long) = update(id) { it.copy(status = JobStatus.RUNNING, error = null, stage = null) }

    fun setProgress(id: Long, progress: DownloadProgress) = update(id) { job ->
        if (job.status != JobStatus.RUNNING) {
            job
        } else {
            job.copy(progress = progress.copy(percent = progress.percent?.coerceIn(0, 100)))
        }
    }

    fun setStage(id: Long, stage: DownloadStage) = update(id) { job ->
        if (job.status != JobStatus.RUNNING) job else job.copy(stage = stage)
    }

    fun markDone(id: Long, saved: SavedFile, thumbnailPath: String? = null) = update(id) {
        it.copy(
            status = JobStatus.DONE,
            progress = null,
            stage = null,
            fileName = saved.name,
            mediaUri = saved.uri,
            error = null,
            thumbnailPath = thumbnailPath ?: it.thumbnailPath,
            savedCount = 1,
        )
    }

    fun startPlaylist(id: Long, title: String?, itemCount: Int) = update(id) { job ->
        if (job.status != JobStatus.RUNNING) {
            job
        } else {
            job.copy(
                title = title?.takeIf { it.isNotBlank() },
                itemCount = itemCount,
                itemIndex = null,
                itemTitle = null,
                savedCount = 0,
                failedCount = 0,
                progress = null,
                stage = null,
                error = null,
            )
        }
    }

    fun startPlaylistItem(id: Long, index: Int, title: String?) = update(id) { job ->
        if (job.status != JobStatus.RUNNING) {
            job
        } else {
            job.copy(
                itemIndex = index,
                itemTitle = title?.takeIf { it.isNotBlank() },
                progress = null,
                stage = null,
            )
        }
    }

    fun playlistItemSaved(id: Long, thumbnailPath: String? = null) = update(id) { job ->
        if (job.status != JobStatus.RUNNING) {
            job
        } else {
            job.copy(
                savedCount = job.savedCount + 1,
                thumbnailPath = thumbnailPath ?: job.thumbnailPath,
            )
        }
    }

    fun playlistItemFailed(id: Long) = update(id) { job ->
        if (job.status != JobStatus.RUNNING) job else job.copy(failedCount = job.failedCount + 1)
    }

    fun finishPlaylist(id: Long, lastError: String?) = update(id) { job ->
        when {
            job.status != JobStatus.RUNNING -> job
            job.savedCount > 0 -> job.copy(
                status = JobStatus.DONE,
                progress = null,
                stage = null,
                itemTitle = null,
                error = null,
            )
            else -> job.copy(
                status = JobStatus.FAILED,
                progress = null,
                stage = null,
                itemTitle = null,
                mediaUri = null,
                error = lastError?.takeIf { it.isNotBlank() } ?: "No items downloaded",
            )
        }
    }

    fun markFailed(id: Long, message: String) = update(id) {
        it.copy(status = JobStatus.FAILED, progress = null, stage = null, mediaUri = null, error = message)
    }

    fun failActive(message: String) = synchronized(lock) {
        _jobs.value = _jobs.value.map { job ->
            if (job.status == JobStatus.QUEUED || job.status == JobStatus.RUNNING) {
                job.copy(status = JobStatus.FAILED, progress = null, stage = null, mediaUri = null, error = message)
            } else {
                job
            }
        }
    }

    private inline fun update(id: Long, transform: (DownloadJob) -> DownloadJob) {
        synchronized(lock) {
            _jobs.value = _jobs.value.map { if (it.id == id) transform(it) else it }
        }
    }
}
