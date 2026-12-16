package dev.phonethis.net

import dev.phonethis.data.PairingCode
import fi.iki.elonen.NanoHTTPD
import java.io.IOException

class LanServer(host: String, port: Int, private val router: RequestRouter) : NanoHTTPD(host, port) {
    override fun serve(session: IHTTPSession): Response =
        handle(session).apply { closeConnection(true) }

    private fun handle(session: IHTTPSession): Response {
        val path = session.uri.substringBefore('?')
        val method = session.method.name
        val headerToken = header(session, "x-auth-token")
        var body: String? = null
        if (method == "POST" && path == "/enqueue" && router.isAuthorized(headerToken)) {
            val lengthHeader = header(session, "content-length")
            val length = lengthHeader?.toIntOrNull()
            if (length == null || length < 0) return jsonReply(400, INVALID_REQUEST)
            if (length > PairingCode.MAX_BODY_BYTES) return jsonReply(413, INVALID_REQUEST)
            body = try {
                val bytes = ByteArray(length)
                var read = 0
                while (read < length) {
                    val n = session.inputStream.read(bytes, read, length - read)
                    if (n < 0) return jsonReply(400, INVALID_REQUEST)
                    read += n
                }
                String(bytes, Charsets.UTF_8)
            } catch (_: IOException) {
                return jsonReply(400, INVALID_REQUEST)
            }
        }
        val reply = router.handle(method, path, headerToken, body)
        return newFixedLengthResponse(
            Response.Status.lookup(reply.status) ?: Response.Status.INTERNAL_ERROR,
            "application/json; charset=utf-8",
            reply.body,
        )
    }

    private fun header(session: IHTTPSession, name: String): String? =
        session.headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value

    private fun jsonReply(status: Int, body: String): Response =
        newFixedLengthResponse(Response.Status.lookup(status), "application/json; charset=utf-8", body)

    private companion object {
        const val INVALID_REQUEST = """{"ok":false,"error":"invalid_request"}"""
    }
}
