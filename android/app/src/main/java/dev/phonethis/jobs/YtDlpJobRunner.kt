package dev.phonethis.jobs

import kotlinx.coroutines.CancellationException
import java.io.File

internal class YtDlpJobRunner(
    private val run: suspend (args: List<String>, processId: String, onLine: (String) -> Unit) -> Unit,
    private val pickOutput: (File) -> File? = OutputFilePicker::pick,
    private val clearWorkDir: (File) -> Unit = ::clearDirectory,
) {
    suspend fun download(request: DownloadRequest, workDir: File, onProgress: (DownloadProgress) -> Unit): File {
        var sawProgress = false

        suspend fun attempt(jsFreeYoutube: Boolean): File {
            sawProgress = false
            val tracker = ProgressTracker()
            run(YtDlpOptions.build(request, workDir, jsFreeYoutube), workDir.name) { line ->
                tracker.onLine(line)?.let { progress ->
                    sawProgress = true
                    onProgress(progress)
                }
            }
            return pickOutput(workDir) ?: throw IllegalStateException("yt-dlp produced no output file")
        }

        try {
            return attempt(jsFreeYoutube = true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (sawProgress) throw e
        }
        clearWorkDir(workDir)
        return attempt(jsFreeYoutube = false)
    }
}

internal fun clearDirectory(dir: File) {
    dir.listFiles()?.forEach { it.deleteRecursively() }
}
