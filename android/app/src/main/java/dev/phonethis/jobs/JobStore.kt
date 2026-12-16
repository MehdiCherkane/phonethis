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

    fun markRunning(id: Long) = update(id) { it.copy(status = JobStatus.RUNNING, error = null) }

    fun setProgress(id: Long, progress: DownloadProgress) = update(id) { job ->
        if (job.status != JobStatus.RUNNING) {
            job
        } else {
            job.copy(progress = progress.copy(percent = progress.percent?.coerceIn(0, 100)))
        }
    }

    fun markDone(id: Long, saved: SavedFile) = update(id) {
        it.copy(
            status = JobStatus.DONE,
            progress = null,
            fileName = saved.name,
            mediaUri = saved.uri,
            error = null,
        )
    }

    fun markFailed(id: Long, message: String) = update(id) {
        it.copy(status = JobStatus.FAILED, progress = null, mediaUri = null, error = message)
    }

    fun failActive(message: String) = synchronized(lock) {
        _jobs.value = _jobs.value.map { job ->
            if (job.status == JobStatus.QUEUED || job.status == JobStatus.RUNNING) {
                job.copy(status = JobStatus.FAILED, progress = null, mediaUri = null, error = message)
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
