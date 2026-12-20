package dev.phonethis.jobs

import android.content.Context
import android.util.Log
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.YoutubeDLResponse
import dev.phonethis.net.requirePublicDestination
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class YtDlpEngine(
    private val context: Context,
    private val reportStartup: (StartupTiming) -> Unit = {},
) : DownloadEngine {
    private val binaries = File(context.applicationInfo.nativeLibraryDir)
    private val warm = WarmYtDlp { marker ->
        // Match the Python environment installed by youtubedl-android 0.18.1.
        val root = File(context.noBackupFilesDir, "youtubedl-android")
        val home = File(root, "packages/python/usr")
        val script = context.assets.open("downloader.py").bufferedReader().use { it.readText() }
        val builder = ProcessBuilder(
            File(binaries, "libpython.so").path, "-su", "-c", script,
            File(root, "yt-dlp/yt-dlp").path, marker,
        ).redirectErrorStream(true)
        builder.environment().apply {
            put("LD_LIBRARY_PATH", listOf("python", "ffmpeg", "aria2c").joinToString(":") {
                File(root, "packages/$it/usr/lib").path
            })
            put("PYTHONHOME", home.path)
            put("HOME", home.path)
            put("SSL_CERT_FILE", File(home, "etc/tls/cert.pem").path)
            put("PATH", get("PATH").orEmpty() + ":" + binaries.path)
            put("TMPDIR", context.cacheDir.path)
        }
        builder.start()
    }

    suspend fun keepWarm() {
        try {
            val started = System.nanoTime()
            val available = warm.warmUp()
            Log.i(TAG, "Worker ready=$available after ${(System.nanoTime() - started) / 1_000_000} ms")
            awaitCancellation()
        } finally {
            warm.close()
        }
    }

    override suspend fun prepare() {
        withContext(Dispatchers.IO) {
            YoutubeDL.getInstance().init(context)
            FFmpeg.getInstance().init(context)
            val prefs = context.getSharedPreferences("phonethis", Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            val elapsed = now - prefs.getLong("lastYtDlpCheck", 0)
            if (elapsed in 0 until UPDATE_INTERVAL_MS) return@withContext
            try {
                YoutubeDL.getInstance().updateYoutubeDL(context, YoutubeDL.UpdateChannel.STABLE)
                prefs.edit().putLong("lastYtDlpCheck", now).apply()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "yt-dlp update failed; continuing with installed version", e)
            }
        }
    }

    private suspend fun requestFor(url: String, args: List<String>): YoutubeDLRequest {
        withContext(Dispatchers.IO) { requirePublicDestination(url) }
        return YoutubeDLRequest(url).apply {
            addOption("--ignore-config")
            // The Android wrapper adds --no-cache-dir unless this is an explicit option.
            addOption("--cache-dir", File(context.cacheDir, "yt-dlp").absolutePath)
            addCommands(args)
        }
    }

    override suspend fun resolvePlaylist(url: String): PlaylistListing {
        val request = requestFor(url, YtDlpOptions.resolvePlaylistArgs())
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

    override suspend fun download(
        request: DownloadRequest,
        workDir: File,
        onProgress: (DownloadProgress) -> Unit,
        onStage: (DownloadStage) -> Unit,
    ): File {
        val timing = StartupTimer()
        val runner = YtDlpJobRunner(
            run = { args, processId, onLine ->
                timing.beginAttempt()
                val command = requestFor(request.url, args)
                timing.checkedHost()
                runYtDlp(command, processId, timing, onLine)
            },
        )
        return runner.download(request, workDir, { progress ->
            timing.firstProgress(progress)?.let(reportStartup)
            onProgress(progress)
        }) { stage ->
            timing.stage(stage)
            onStage(stage)
        }
    }

    private suspend fun runYtDlp(
        request: YoutubeDLRequest, processId: String, timing: StartupTimer? = null, onLine: (String) -> Unit,
    ) {
        val flags = listOf(
            "--js-runtimes", "quickjs:${File(binaries, "libqjs.so").path}",
            "--ffmpeg-location", File(binaries, "libffmpeg.so").path,
        )
        if (warm.execute(flags + request.buildCommand(), onLine)) return
        timing?.standardLaunch()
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
                    worker.cancel()
                    // Cancellation can race the wrapper registering its new process.
                    withContext(NonCancellable + Dispatchers.IO) {
                        while (!worker.isCompleted && !deferred.isCompleted) {
                            if (YoutubeDL.getInstance().destroyProcessById(processId)) break
                            delay(50)
                        }
                    }
                }
            }
        }
    }

    private companion object {
        const val UPDATE_INTERVAL_MS = 24L * 60 * 60 * 1000
        const val TAG = "YtDlpEngine"
    }
}
