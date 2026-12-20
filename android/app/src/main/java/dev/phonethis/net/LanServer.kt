package dev.phonethis.net

import dev.phonethis.data.PairingCode
import fi.iki.elonen.NanoHTTPD
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

internal class LanCipher(token: String) {
    private val key = SecretKeySpec(token.chunked(2).map { it.toInt(16).toByte() }.toByteArray(), "AES")
    private val random = SecureRandom()

    init { require(token.length == 64) }

    fun open(packet: ByteArray, aad: ByteArray): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, packet, 0, IV_BYTES))
        cipher.updateAAD(aad)
        return String(cipher.doFinal(packet, IV_BYTES, packet.size - IV_BYTES), Charsets.UTF_8)
    }

    fun seal(text: String, aad: ByteArray): ByteArray {
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        cipher.updateAAD(aad)
        return iv + cipher.doFinal(text.toByteArray())
    }

    companion object {
        const val IV_BYTES = 12
        const val OVERHEAD = IV_BYTES + 16
    }
}

internal class Challenges(private val now: () -> Long = System::nanoTime) {
    private val tickets = linkedMapOf<String, Long>()

    @Synchronized fun issue(): String {
        if (tickets.size >= 128) tickets.remove(tickets.keys.first())
        return PairingCode.newToken().also { tickets[it] = now() }
    }

    @Synchronized fun consume(ticket: String): Boolean {
        val issued = tickets.remove(ticket) ?: return false
        return now() - issued < 30_000_000_000L
    }
}

class LanServer(
    host: String, port: Int, private val token: String, private val router: RequestRouter,
) : NanoHTTPD(host, port) {
    private val cipher = LanCipher(token)
    private val challenges = Challenges()

    init {
        // NanoHTTPD otherwise creates a worker for every socket, even before authentication.
        setAsyncRunner(object : DefaultAsyncRunner() {
            override fun exec(handler: ClientHandler) {
                if (running.size >= 16) handler.close() else super.exec(handler)
            }
        })
    }

    override fun serve(session: IHTTPSession): Response = handle(session).apply {
        addHeader("Cache-Control", "no-store")
        closeConnection(true)
    }

    private fun handle(session: IHTTPSession): Response {
        val path = session.uri
        if (session.method == Method.GET && path == "/challenge") {
            return newFixedLengthResponse(Response.Status.OK, "text/plain", challenges.issue())
        }
        if (session.method != Method.POST || (path != "/ping" && path != "/enqueue")) return reject()
        val ticket = session.headers["x-phonethis-challenge"] ?: return reject()
        if (!challenges.consume(ticket)) return reject()
        if (session.headers["content-type"] != "application/octet-stream" ||
            session.headers.containsKey("transfer-encoding")
        ) return reject(400)
        val size = session.headers["content-length"]?.toIntOrNull() ?: return reject(400)
        if (size < LanCipher.OVERHEAD) return reject(400)
        if (size > PairingCode.MAX_BODY_BYTES + LanCipher.OVERHEAD) return reject(413)
        val packet = ByteArray(size)
        val body = try {
            DataInputStream(session.inputStream).readFully(packet)
            cipher.open(packet, "pt-lan2:request:$path:$ticket".toByteArray())
        } catch (_: IOException) {
            return reject(400)
        } catch (_: GeneralSecurityException) {
            return reject()
        }
        val reply = router.handle(if (path == "/ping") "GET" else "POST", path, token, body)
        val aad = "pt-lan2:response:$path:$ticket:${reply.status}".toByteArray() +
            packet.copyOf(LanCipher.IV_BYTES)
        val encrypted = cipher.seal(reply.body, aad)
        return newFixedLengthResponse(
            Response.Status.lookup(reply.status), "application/octet-stream",
            ByteArrayInputStream(encrypted), encrypted.size.toLong(),
        )
    }

    private fun reject(status: Int = 401): Response =
        newFixedLengthResponse(Response.Status.lookup(status), "text/plain", "")
}
