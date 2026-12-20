package dev.phonethis.jobs

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

/** One interpreter per running receiver. Commands are serialized, including playlist listing. */
internal class WarmYtDlp(private val start: (String) -> Process) {
    private val mutex = Mutex()
    private var worker: Worker? = null
    private var unsupported = false

    private class Worker(val process: Process, val marker: String) {
        val output = process.inputStream.bufferedReader()
        val input = process.outputStream.bufferedWriter()
        private var stopped = false

        fun stop() {
            if (stopped) return
            stopped = true
            process.destroy()
            if (!process.waitFor(1, TimeUnit.SECONDS)) process.destroyForcibly().waitFor()
            runCatching { input.close() }
            runCatching { output.close() }
        }

        fun awaitReady(): Boolean {
            // Android's native loader and Python may print warnings before the handshake.
            repeat(24) {
                val line = output.readLine() ?: return false
                if (line == marker + "ready") return true
            }
            return false
        }

        fun execute(args: List<String>, onLine: (String) -> Unit) {
            input.write(JSONArray(args).toString())
            input.newLine()
            input.flush()
            var error: String? = null
            while (true) {
                val line = output.readLine() ?: throw IOException("Downloader stopped unexpectedly")
                if (line.startsWith(marker)) {
                    if (line != marker + "0") throw DownloadFailure(error ?: "Could not download this link")
                    return
                }
                if (line.startsWith("ERROR:")) error = line.take(500)
                if (line.isNotEmpty()) onLine(line)
            }
        }
    }

    private class DownloadFailure(message: String) : IllegalStateException(message)

    // Blocking process reads do not wake up on coroutine cancellation. Stop the process
    // before leaving the scope, so pause/resume never leaves two writers for one file.
    private suspend fun <T> Worker.readUntilDone(block: () -> T): T = supervisorScope {
        val reader = async(Dispatchers.IO) { block() }
        try {
            reader.await()
        } finally {
            if (!reader.isCompleted) withContext(NonCancellable + Dispatchers.IO) { stop() }
        }
    }

    private suspend fun obtain(): Worker? {
        if (unsupported) return null
        worker?.let {
            if (it.process.isAlive) return it
            it.stop()
            worker = null
        }
        val marker = "PT-${UUID.randomUUID()}:"
        val candidate = try {
            Worker(start(marker), marker)
        } catch (_: IOException) {
            unsupported = true
            return null
        }
        try {
            val ready = withTimeoutOrNull(12_000) {
                candidate.readUntilDone { candidate.awaitReady() }
            }
            if (ready == true) {
                worker = candidate
                return candidate
            }
        } catch (_: IOException) {
            // Installed Python or yt-dlp layout may differ. Keep the wrapper available.
        } finally {
            if (worker !== candidate) withContext(NonCancellable) { candidate.stop() }
        }
        unsupported = true
        return null
    }

    suspend fun warmUp() = withContext(Dispatchers.IO) {
        mutex.withLock { obtain() != null }
    }

    /** False means no job was sent, so the standard Android wrapper can safely run it. */
    suspend fun execute(args: List<String>, onLine: (String) -> Unit): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            val active = obtain() ?: return@withLock false
            try {
                active.readUntilDone { active.execute(args, onLine) }
                true
            } catch (e: DownloadFailure) {
                throw e
            } catch (e: Exception) {
                worker = null
                withContext(NonCancellable) { active.stop() }
                if (e !is CancellationException) unsupported = true
                throw e
            }
        }
    }

    suspend fun close() = withContext(NonCancellable + Dispatchers.IO) {
        mutex.withLock {
            unsupported = true
            worker?.stop()
            worker = null
        }
    }
}
