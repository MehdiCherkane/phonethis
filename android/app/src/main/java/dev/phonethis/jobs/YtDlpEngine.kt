package dev.phonethis.jobs

import android.content.Context
import android.util.Log
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.YoutubeDLResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class YtDlpEngine(private val context: Context) : DownloadEngine {
    override suspend fun prepare() {
        withContext(Dispatchers.IO) {
            YoutubeDL.getInstance().init(context)
            FFmpeg.getInstance().init(context)
            try {
                YoutubeDL.getInstance().updateYoutubeDL(context, YoutubeDL.UpdateChannel.STABLE)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "yt-dlp update failed; continuing with installed version", e)
            }
        }
    }

    override suspend fun resolvePlaylist(url: String): PlaylistListing {
        val request = YoutubeDLRequest(url).apply { addCommands(YtDlpOptions.resolvePlaylistArgs()) }
        val lines = mutableListOf<String>()
        var lastLine: String? = null
        runYtDlp(request, "resolve-${System.nanoTime()}") { line ->
            synchronized(lines) {
                lines += line
                if (line.isNotBlank()) lastLine = line.trim()
            }
        }
        val listing = synchronized(lines) { PlaylistListingParser.parse(lines.toList()) }
        return listing ?: throw IllegalStateException(lastLine ?: "Could not read playlist")
    }

    override suspend fun download(request: DownloadRequest, workDir: File, onProgress: (DownloadProgress) -> Unit): File {
        val args = YtDlpOptions.build(request, workDir)
        val ytRequest = YoutubeDLRequest(request.url).apply { addCommands(args) }
        val tracker = ProgressTracker()
        runYtDlp(ytRequest, workDir.name) { line ->
            tracker.onLine(line)?.let(onProgress)
        }
        return OutputFilePicker.pick(workDir)
            ?: throw IllegalStateException("yt-dlp produced no output file")
    }

    private suspend fun runYtDlp(request: YoutubeDLRequest, processId: String, onLine: (String) -> Unit) {
        val deferred = CompletableDeferred<Result<YoutubeDLResponse>>()
        coroutineScope {
            val worker = launch(Dispatchers.IO) {
                val result = runCatching {
                    YoutubeDL.getInstance().execute(request, processId) { _, _, line ->
                        onLine(line)
                    }
                }
                deferred.complete(result)
            }
            try {
                deferred.await().getOrThrow()
            } finally {
                if (!deferred.isCompleted) {
                    YoutubeDL.getInstance().destroyProcessById(processId)
                    worker.cancel()
                }
            }
        }
    }

    private companion object {
        const val TAG = "YtDlpEngine"
    }
}
