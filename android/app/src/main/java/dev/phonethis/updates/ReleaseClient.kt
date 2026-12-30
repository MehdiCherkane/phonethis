package dev.phonethis.updates

import android.net.Network
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

// Background transfers use the exact network granted to the job. Never follow a Wi-Fi
// disconnect onto cellular or send pairing credentials to the release host.
internal class ReleaseClient(private val network: Network?, private val job: Job) {
    private fun <T> get(address: String, read: (HttpURLConnection) -> T): T {
        var url = URL(address)
        repeat(5) {
            job.ensureActive()
            require(url.protocol == "https" && url.host in setOf("github.com", "release-assets.githubusercontent.com"))
            require(url.userInfo == null && url.port in setOf(-1, 443))
            val connection = (network?.openConnection(url) ?: url.openConnection()) as HttpURLConnection
            try {
                connection.apply {
                    instanceFollowRedirects = false
                    connectTimeout = 10_000
                    readTimeout = 20_000
                    useCaches = false
                    setRequestProperty("Accept-Encoding", "identity")
                }
                when (connection.responseCode) {
                    200 -> return read(connection)
                    301, 302, 303, 307, 308 -> url = URL(url, requireNotNull(connection.getHeaderField("Location")))
                    else -> throw IOException("Unable to fetch release")
                }
            } finally {
                connection.disconnect()
            }
        }
        throw IOException("Too many redirects")
    }

    fun metadata(): String = get("$RELEASES/latest/download/release.json") { connection ->
        connection.inputStream.bufferedReader().use { reader ->
            val data = CharArray(MAX_METADATA + 1)
            var length = 0
            while (length <= MAX_METADATA) {
                val n = reader.read(data, length, data.size - length)
                if (n == -1) break
                length += n
            }
            require(length <= MAX_METADATA)
            String(data, 0, length)
        }
    }

    fun download(release: Release, file: File, progress: (Int) -> Unit) = get(release.url) { connection ->
        require(connection.contentLengthLong == -1L || connection.contentLengthLong == release.bytes)
        connection.inputStream.use { input ->
            file.outputStream().use { output ->
                release.copyVerified(input, output) {
                    job.ensureActive()
                    progress(it)
                }
            }
        }
    }
}
