package dev.phonethis.data

import java.security.MessageDigest
import java.security.SecureRandom

object PairingCode {
    const val PORT = 8765
    const val MAX_BODY_BYTES = 8192
    private val random = SecureRandom()

    fun newToken(size: Int = 16): String {
        val bytes = ByteArray(size)
        random.nextBytes(bytes)
        return bytes.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
    }

    fun format(ip: String, port: Int = PORT, token: String): String {
        require(token.length == 64)
        return "lan2@$ip:$port#$token"
    }

    fun tokenMatches(provided: String?, expected: String): Boolean {
        if (provided == null) return false
        return MessageDigest.isEqual(
            provided.toByteArray(Charsets.UTF_8),
            expected.toByteArray(Charsets.UTF_8),
        )
    }
}
