package dev.phonethis.net

import dev.phonethis.data.PairingCode
import dev.phonethis.jobs.DownloadRequest
import dev.phonethis.jobs.OutputFormat
import dev.phonethis.jobs.VideoQuality
import org.json.JSONObject
import java.net.URI

data class HttpReply(val status: Int, val body: String)

internal fun isHttpUrl(url: String): Boolean {
    if (url.isEmpty() || url.length > 2048 || url.startsWith("-")) return false
    if (url.any { it.isWhitespace() || it.isISOControl() }) return false
    val uri = try { URI(url) } catch (_: Exception) { return false }
    if (uri.scheme != "http" && uri.scheme != "https") return false
    return !uri.host.isNullOrBlank()
}

class RequestRouter(
    private val token: String,
    private val enqueue: (DownloadRequest) -> Boolean,
    private val maxBodyBytes: Int = PairingCode.MAX_BODY_BYTES,
) {
    fun isAuthorized(headerToken: String?): Boolean = PairingCode.tokenMatches(headerToken, token)

    fun handle(method: String, path: String, headerToken: String?, body: String?): HttpReply {
        if (!isAuthorized(headerToken)) return error(401, "unauthorized")
        return when (path) {
            "/ping" -> if (method == "GET") ok() else error(405, "method_not_allowed")
            "/enqueue" -> if (method == "POST") enqueue(body) else error(405, "method_not_allowed")
            else -> error(404, "not_found")
        }
    }

    private fun enqueue(body: String?): HttpReply {
        if (body == null) return error(400, "invalid_request")
        if (body.toByteArray(Charsets.UTF_8).size > maxBodyBytes) return error(413, "invalid_request")
        val request = parseRequest(body) ?: return error(400, "invalid_request")
        return if (enqueue(request)) ok() else error(429, "queue_full")
    }

    private fun parseRequest(body: String): DownloadRequest? {
        val json = try { JSONObject(body) } catch (_: Exception) { return null }
        val url = json.opt("url") as? String ?: return null
        val formatWire = json.opt("format") as? String ?: return null
        val qualityWire = json.opt("quality") as? String ?: return null
        if (!isHttpUrl(url)) return null
        val playlist = if (json.has("playlist")) {
            json.opt("playlist") as? Boolean ?: return null
        } else {
            false
        }
        val format = when (formatWire) {
            "mp3" -> OutputFormat.MP3
            "mp4" -> OutputFormat.MP4
            else -> return null
        }
        val quality = VideoQuality.entries.firstOrNull { it.wire == qualityWire } ?: return null
        if (format == OutputFormat.MP3 && quality != VideoQuality.BEST) return null
        return DownloadRequest(url, format, quality, playlist)
    }

    private fun ok() = HttpReply(200, """{"ok":true}""")
    private fun error(status: Int, code: String) = HttpReply(status, """{"ok":false,"error":"$code"}""")
}
