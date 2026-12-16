package dev.phonethis.net

import dev.phonethis.jobs.DownloadRequest
import dev.phonethis.jobs.OutputFormat
import dev.phonethis.jobs.VideoQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URI

class LanServerTest {
    private val token = "0123456789abcdef0123456789abcdef"
    private val accepted = mutableListOf<DownloadRequest>()
    private val router = RequestRouter(token, enqueue = { accepted += it; true })

    private fun withServer(block: (port: Int) -> Unit) {
        val port = ServerSocket(0).use { it.localPort }
        val server = LanServer("127.0.0.1", port, router)
        server.start()
        try { block(port) } finally { server.stop() }
    }

    private fun call(port: Int, method: String, path: String, tokenHeader: String?, body: String?): Pair<Int, String> {
        val conn = URI("http://127.0.0.1:$port$path").toURL().openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 2000
        conn.readTimeout = 2000
        tokenHeader?.let { conn.setRequestProperty("X-Auth-Token", it) }
        if (body != null) {
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        }
        val status = conn.responseCode
        val stream = if (status in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
        conn.disconnect()
        return status to text
    }

    @Test fun pingAndEnqueueRoundTripOverRealHttp() = withServer { port ->
        assertEquals(200 to """{"ok":true}""", call(port, "GET", "/ping", token, null))
        assertEquals(401 to """{"ok":false,"error":"unauthorized"}""", call(port, "GET", "/ping", "bad", null))
        assertEquals(200 to """{"ok":true}""", call(port, "POST", "/enqueue", token, """{"url":"https://example.com/v","format":"mp4","quality":"720"}"""))
        assertEquals(listOf(DownloadRequest("https://example.com/v", OutputFormat.MP4, VideoQuality.P720)), accepted)
        assertEquals(400 to """{"ok":false,"error":"invalid_request"}""", call(port, "POST", "/enqueue", token, "{oops"))
    }

    @Test fun oversizedBodyIsRejectedWithoutReachingRouter() = withServer { port ->
        val big = """{"url":"https://example.com/${"a".repeat(8200)}"}"""
        assertEquals(401 to """{"ok":false,"error":"unauthorized"}""", call(port, "POST", "/enqueue", "bad", big))
        assertEquals(413 to """{"ok":false,"error":"invalid_request"}""", call(port, "POST", "/enqueue", token, big))
        assertTrue(accepted.isEmpty())
    }
}
