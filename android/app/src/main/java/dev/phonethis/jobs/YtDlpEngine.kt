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

    override suspend fun download(request: DownloadRequest, workDir: File, onProgress: (DownloadProgress) -> Unit): File {
        val args = YtDlpOptions.build(request, workDir)
        val ytRequest = YoutubeDLRequest(request.url).apply { addCommands(args) }
        val processId = workDir.name
        val tracker = ProgressTracker()
        val deferred = CompletableDeferred<Result<YoutubeDLResponse>>()
        coroutineScope {
            val worker = launch(Dispatchers.IO) {
                val result = runCatching {
                    YoutubeDL.getInstance().execute(ytRequest, processId) { _, _, line ->
                        tracker.onLine(line)?.let(onProgress)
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
        return OutputFilePicker.pick(workDir)
            ?: throw IllegalStateException("yt-dlp produced no output file")
    }

    private companion object {
        const val TAG = "YtDlpEngine"
    }
}
