package dev.phonethis.jobs

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import java.io.File

class DownloadCoordinator(
    private val store: JobStore,
    private val engine: DownloadEngine,
    private val saver: FileSaver,
    private val workRoot: File,
    scope: CoroutineScope,
    private val maxActive: Int = DEFAULT_MAX_ACTIVE,
) {
    private val pending = Channel<Long>(Channel.UNLIMITED)

    @Volatile
    private var stopped = false

    private val worker: Job = scope.launch {
        for (id in pending) {
            val job = store.jobs.value.firstOrNull { it.id == id } ?: continue
            val dir = File(workRoot, "job-$id")
            try {
                dir.mkdirs()
                store.markRunning(id)
                val file = engine.download(job.request, dir) { store.setProgress(id, it) }
                val saved = saver.save(file, job.request.format)
                store.markDone(id, saved)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                store.markFailed(id, failureMessage(e))
            } finally {
                dir.deleteRecursively()
            }
        }
    }

    fun tryEnqueue(request: DownloadRequest): Boolean {
        if (stopped) return false
        val job = store.enqueue(request, maxActive) ?: return false
        if (pending.trySend(job.id).isFailure) {
            store.markFailed(job.id, STOPPED_MESSAGE)
            return false
        }
        return true
    }

    fun shutdown() {
        stopped = true
        worker.cancel()
        pending.close()
        store.failActive(STOPPED_MESSAGE)
    }

    private fun failureMessage(e: Exception): String {
        val line = e.message?.lineSequence()?.map { it.trim() }?.lastOrNull { it.isNotEmpty() }
        return line?.take(200) ?: "Download failed"
    }

    companion object {
        const val DEFAULT_MAX_ACTIVE = 20
        const val STOPPED_MESSAGE = "Receiver stopped"
    }
}
