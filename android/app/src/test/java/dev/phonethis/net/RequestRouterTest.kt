package dev.phonethis.net

import dev.phonethis.jobs.DownloadRequest
import dev.phonethis.jobs.OutputFormat
import dev.phonethis.jobs.VideoQuality
import org.junit.Assert.assertEquals
import org.junit.Test

class RequestRouterTest {
    private val token = "0123456789abcdef0123456789abcdef"
    private val accepted = mutableListOf<DownloadRequest>()
    private var hasRoom = true
    private val router = RequestRouter(token, enqueue = { if (!hasRoom) false else { accepted += it; true } })

    private fun post(body: String, auth: String? = token, path: String = "/enqueue") =
        router.handle("POST", path, auth, body)

    @Test fun pingWithValidTokenReturnsOk() {
        assertEquals(HttpReply(200, """{"ok":true}"""), router.handle("GET", "/ping", token, null))
    }

    @Test fun missingOrWrongTokenIsRejectedBeforeRouting() {
        assertEquals(HttpReply(401, """{"ok":false,"error":"unauthorized"}"""), router.handle("GET", "/ping", null, null))
        assertEquals(HttpReply(401, """{"ok":false,"error":"unauthorized"}"""), router.handle("POST", "/enqueue", "wrong", "{not json"))
        assertEquals(HttpReply(401, """{"ok":false,"error":"unauthorized"}"""), router.handle("GET", "/nope", "wrong", null))
    }

    @Test fun unknownPathAndWrongMethod() {
        assertEquals(HttpReply(404, """{"ok":false,"error":"not_found"}"""), router.handle("GET", "/other", token, null))
        assertEquals(HttpReply(405, """{"ok":false,"error":"method_not_allowed"}"""), router.handle("GET", "/enqueue", token, null))
        assertEquals(HttpReply(405, """{"ok":false,"error":"method_not_allowed"}"""), router.handle("POST", "/ping", token, null))
    }

    @Test fun validMp4RequestIsAcceptedAndNormalized() {
        val reply = post("""{"url":"https://www.youtube.com/watch?v=abc123","format":"mp4","quality":"1080"}""")
        assertEquals(HttpReply(200, """{"ok":true}"""), reply)
        assertEquals(listOf(DownloadRequest("https://www.youtube.com/watch?v=abc123", OutputFormat.MP4, VideoQuality.P1080)), accepted)
    }

    @Test fun everyValidFormatQualityPairIsAccepted() {
        for (q in VideoQuality.entries.map { it.wire }) {
            assertEquals(200, post("""{"url":"https://example.com/v","format":"mp4","quality":"$q"}""").status)
        }
        assertEquals(200, post("""{"url":"https://example.com/a","format":"mp3","quality":"best"}""").status)
        assertEquals(VideoQuality.entries.size + 1, accepted.size)
        assertEquals(OutputFormat.MP3, accepted.last().format)
        assertEquals(VideoQuality.BEST, accepted.last().quality)
    }

    @Test fun invalidBodiesAndPairsAreRejected() {
        val bad = listOf(
            "",
            "{not json",
            """{"url":"https://example.com/v","format":"mp4"}""",
            """{"url":"https://example.com/v","format":"mp4","quality":"4k"}""",
            """{"url":"https://example.com/v","format":"mkv","quality":"best"}""",
            """{"url":"https://example.com/v","format":"mp3","quality":"1080"}""",
            """{"url":123,"format":"mp4","quality":"best"}""",
            """{"url":"ftp://example.com/v","format":"mp4","quality":"best"}""",
            """{"url":"javascript:alert(1)","format":"mp4","quality":"best"}""",
            """{"url":"-x","format":"mp4","quality":"best"}""",
            """{"url":"https://example.com/a b","format":"mp4","quality":"best"}""",
            """{"url":"https://example.com/${"a".repeat(2049)}","format":"mp4","quality":"best"}""",
        )
        for (body in bad) {
            assertEquals("body=$body", HttpReply(400, """{"ok":false,"error":"invalid_request"}"""), post(body))
        }
        assertEquals(emptyList<DownloadRequest>(), accepted)
        assertEquals(HttpReply(413, """{"ok":false,"error":"invalid_request"}"""), post("""{"url":"https://example.com/${"a".repeat(8200)}"}"""))
        assertEquals(emptyList<DownloadRequest>(), accepted)
    }

    @Test fun nonBooleanPlaylistFlagIsRejected() {
        for (value in listOf("\"yes\"", "1", "null", "{}", "[]")) {
            val body = """{"url":"https://example.com/v","format":"mp4","quality":"best","playlist":$value}"""
            assertEquals("value=$value", HttpReply(400, """{"ok":false,"error":"invalid_request"}"""), post(body))
        }
        assertEquals(emptyList<DownloadRequest>(), accepted)
    }

    @Test fun playlistFlagIsParsedAndDefaultsFalse() {
        assertEquals(
            200,
            post("""{"url":"https://www.youtube.com/playlist?list=PL1","format":"mp3","quality":"best","playlist":true}""").status,
        )
        assertEquals(
            200,
            post("""{"url":"https://example.com/v","format":"mp4","quality":"best","playlist":false}""").status,
        )
        assertEquals(
            200,
            post("""{"url":"https://example.com/v","format":"mp4","quality":"best"}""").status,
        )
        assertEquals(
            listOf(
                DownloadRequest("https://www.youtube.com/playlist?list=PL1", OutputFormat.MP3, VideoQuality.BEST, playlist = true),
                DownloadRequest("https://example.com/v", OutputFormat.MP4, VideoQuality.BEST, playlist = false),
                DownloadRequest("https://example.com/v", OutputFormat.MP4, VideoQuality.BEST, playlist = false),
            ),
            accepted,
        )
    }

    @Test fun fullQueueReturns429() {
        hasRoom = false
        assertEquals(HttpReply(429, """{"ok":false,"error":"queue_full"}"""), post("""{"url":"https://example.com/v","format":"mp4","quality":"best"}"""))
    }
}
