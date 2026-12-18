package dev.phonethis.jobs

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.floor

class DownloadCoordinator(
    private val store: JobStore,
    private val engine: DownloadEngine,
    private val saver: FileSaver,
    private val workRoot: File,
    scope: CoroutineScope,
    private val maxActive: Int = DEFAULT_MAX_ACTIVE,
    private val thumbnailDir: File = File(workRoot, "thumbnails"),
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
                if (job.request.playlist) downloadPlaylist(job, dir) else downloadSingle(job, dir)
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

    private suspend fun downloadSingle(job: DownloadJob, dir: File) {
        val file = engine.download(
            request = job.request,
            workDir = dir,
            onProgress = { store.setProgress(job.id, it) },
            onStage = { store.setStage(job.id, it) },
        )
        store.setStage(job.id, DownloadStage.SAVING)
        val saved = saver.save(file, job.request.format)
        val thumbnail = copyThumbnail(job.id, null, OutputFilePicker.pickThumbnail(dir))
        store.markDone(job.id, saved, thumbnail)
    }

    private suspend fun downloadPlaylist(job: DownloadJob, dir: File) {
        val listing = engine.resolvePlaylist(job.request.url)
        if (listing.entries.isEmpty()) throw IllegalStateException("No videos found in playlist")
        val total = listing.entries.size
        store.startPlaylist(job.id, listing.title, total)
        var lastError: String? = null
        listing.entries.forEachIndexed { position, entry ->
            currentCoroutineContext().ensureActive()
            val index = position + 1
            store.startPlaylistItem(job.id, index, entry.title)
            val itemDir = File(dir, "item-$index").apply { mkdirs() }
            try {
                val itemRequest = job.request.copy(url = entry.url, playlist = false)
                val file = engine.download(
                    request = itemRequest,
                    workDir = itemDir,
                    onProgress = { progress ->
                        store.setProgress(job.id, progress.copy(percent = playlistPercent(index, total, progress.percent)))
                    },
                    onStage = { store.setStage(job.id, it) },
                )
                store.setStage(job.id, DownloadStage.SAVING)
                val saved = saver.save(file, job.request.format)
                val previous = store.jobs.value.firstOrNull { it.id == job.id }?.thumbnailPath
                val thumbnail = copyThumbnail(job.id, index, OutputFilePicker.pickThumbnail(itemDir))
                if (thumbnail != null && previous != null && previous != thumbnail) {
                    runCatching { File(previous).delete() }
                }
                store.playlistItemSaved(job.id, thumbnail)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = failureMessage(e)
                store.playlistItemFailed(job.id)
            } finally {
                itemDir.deleteRecursively()
            }
        }
        store.finishPlaylist(job.id, lastError)
    }

    private fun copyThumbnail(jobId: Long, index: Int?, source: File?): String? {
        source ?: return null
        return runCatching {
            thumbnailDir.mkdirs()
            val suffix = index?.let { "-item-$it" } ?: ""
            val extension = source.extension.lowercase().ifBlank { "jpg" }
            val dest = File(thumbnailDir, "job-$jobId$suffix.$extension")
            source.copyTo(dest, overwrite = true)
            dest.absolutePath
        }.getOrNull()
    }

    private fun playlistPercent(index: Int, total: Int, itemPercent: Int?): Int {
        if (total <= 0) return 0
        val fraction = (itemPercent ?: 0).coerceIn(0, 100) / 100.0
        return floor(((index - 1) + fraction) / total * 100.0).toInt().coerceIn(0, 100)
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
