package dev.phonethis.net

import dev.phonethis.jobs.DownloadRequest
import dev.phonethis.jobs.OutputFormat
import dev.phonethis.jobs.VideoQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URI

class LanServerTest {
    private val token = "0123456789abcdef".repeat(4)
    private val cipher = LanCipher(token)
    private val accepted = mutableListOf<DownloadRequest>()
    private val router = RequestRouter(token, enqueue = { accepted += it; true })
    private val job = """{"url":"https://example.com/v","format":"mp4","quality":"720"}"""

    private fun withServer(block: (port: Int) -> Unit) {
        val port = ServerSocket(0).use { it.localPort }
        val server = LanServer("127.0.0.1", port, token, router)
        server.start()
        try { block(port) } finally { server.stop() }
    }

    private fun call(port: Int, path: String, ticket: String? = null, body: ByteArray? = null): Pair<Int, ByteArray> {
        val conn = URI("http://127.0.0.1:$port$path").toURL().openConnection() as HttpURLConnection
        conn.connectTimeout = 2000
        conn.readTimeout = 2000
        if (ticket != null) conn.setRequestProperty("X-PhoneThis-Challenge", ticket)
        else if (path != "/challenge") conn.setRequestProperty("X-Auth-Token", token)
        if (body != null) {
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/octet-stream")
            conn.outputStream.use { it.write(body) }
        }
        val status = conn.responseCode
        val stream = if (status in 200..299) conn.inputStream else conn.errorStream
        val bytes = stream?.use { it.readBytes() } ?: byteArrayOf()
        conn.disconnect()
        return status to bytes
    }

    private fun challenge(port: Int) = String(call(port, "/challenge").second)

    @Test fun encryptedRoundTripAuthenticatesRepliesAndConsumesEachChallengeOnce() = withServer { port ->
        fun send(path: String, json: String): HttpReply {
            val ticket = challenge(port)
            assertTrue(ticket.matches(Regex("[a-f0-9]{32}")))
            val packet = cipher.seal(json, "pt-lan2:request:$path:$ticket".toByteArray())
            val (status, reply) = call(port, path, ticket, packet)
            val aad = "pt-lan2:response:$path:$ticket:$status".toByteArray() + packet.copyOf(12)
            assertEquals(401, call(port, path, ticket, packet).first)
            return HttpReply(status, cipher.open(reply, aad))
        }
        assertEquals(HttpReply(200, """{"ok":true}"""), send("/ping", "{}"))
        assertEquals(HttpReply(200, """{"ok":true}"""), send("/enqueue", job))
        assertEquals(400, send("/enqueue", "{oops").status)
        assertEquals(listOf(DownloadRequest("https://example.com/v", OutputFormat.MP4, VideoQuality.P720)), accepted)
    }

    @Test fun rejectsLegacyTrafficInvalidPacketsAndWrongKeys() = withServer { port ->
        assertEquals(401, call(port, "/ping").first)
        assertEquals(401, call(port, "/enqueue", body = job.toByteArray()).first)
        val ticket = challenge(port)
        val wrongKey = LanCipher("a".repeat(64))
        val packet = wrongKey.seal(job, "pt-lan2:request:/enqueue:$ticket".toByteArray())
        assertEquals(401, call(port, "/enqueue", ticket, packet).first)
        val second = challenge(port)
        val otherPath = cipher.seal(job, "pt-lan2:request:/ping:$second".toByteArray())
        assertEquals(401, call(port, "/enqueue", second, otherPath).first)
        assertEquals(413, call(port, "/enqueue", challenge(port), ByteArray(8221)).first)
        assertTrue(accepted.isEmpty())
    }

    @Test fun challengesExpireAndAreBounded() {
        var now = 0L
        val tickets = Challenges { now }
        val first = tickets.issue()
        now = 30_000_000_000L
        assertFalse(tickets.consume(first))
        val oldest = tickets.issue()
        repeat(128) { tickets.issue() }
        assertFalse(tickets.consume(oldest))
        assertTrue(tickets.consume(tickets.issue()))
    }
}
