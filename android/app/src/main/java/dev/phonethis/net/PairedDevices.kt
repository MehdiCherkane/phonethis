package dev.phonethis.net

import android.content.SharedPreferences
import android.security.keystore.KeyProperties
import android.security.keystore.KeyProtection
import dev.phonethis.data.PairingCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.security.KeyStore
import java.util.Base64
import javax.crypto.BadPaddingException
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

internal object RelayCipher {
    private val ticketPattern = Regex("[A-Za-z0-9_-]{22}\\.[0-9]{13}\\.[A-Za-z0-9_-]{43}")
    private val decoder = Base64.getUrlDecoder()

    fun parseQr(code: String): Pair<String, SecretKey> {
        val parts = code.split(':')
        if (parts.size != 3 || parts[0] != "pt2" || !ticketPattern.matches(parts[1]) ||
            !parts[2].matches(Regex("[A-Za-z0-9_-]{43}"))
        ) throw RelayError("invalid_request")
        return parts[1] to SecretKeySpec(decoder.decode(parts[2]), "AES")
    }

    fun open(job: JSONObject, key: SecretKey): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, decoder.decode(job.getString("iv"))))
        cipher.updateAAD("pt2:${job.getString("device")}:${job.getString("id")}".toByteArray())
        return String(cipher.doFinal(decoder.decode(job.getString("ciphertext"))), Charsets.UTF_8)
    }
}

class PairedDevices(private val prefs: SharedPreferences) {
    private val keys by lazy { KeyStore.getInstance("AndroidKeyStore").apply { load(null) } }
    private val mutex = Mutex()
    private val connected = MutableStateFlow(prefs.getStringSet("devices", emptySet()).orEmpty().toSet())
    val devices = connected.asStateFlow()
    val receiver: String? get() = prefs.getString("receiver", null)

    private fun alias(id: String) = "phonethis-$id"

    suspend fun pair(code: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val (ticket, key) = RelayCipher.parseQr(code)
            val id = ticket.substringBefore('.')
            if (id in connected.value) throw RelayError("already_used")
            val seed = prefs.getString("phoneSeed", null) ?: PairingCode.newToken(32).also {
                if (!prefs.edit().putString("phoneSeed", it).commit()) throw IOException()
            }
            val protection = KeyProtection.Builder(KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
            keys.setEntry(alias(id), KeyStore.SecretKeyEntry(key), protection)
            val body = JSONObject().put("ticket", ticket)
            val response = try {
                try {
                    relayRequest("claim", seed, body)
                } catch (_: IOException) {
                    // The server may already have reserved this ticket for this phone.
                    delay(500)
                    relayRequest("claim", seed, body)
                }
            } catch (e: RelayError) {
                keys.deleteEntry(alias(id))
                throw e
            }
            check(response.getString("id") == id)
            val next = connected.value + id
            val saved = prefs.edit().putString("receiver", response.getString("receiver"))
                .putStringSet("devices", next).commit()
            if (!saved) throw IOException()
            connected.value = next
        }
    }

    suspend fun remove(id: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            relayRequest("remove", checkNotNull(receiver), JSONObject().put("id", id))
            forget(setOf(id))
        }
    }

    suspend fun refresh() = withContext(Dispatchers.IO) {
        mutex.withLock {
            val token = receiver ?: return@withLock
            val list = relayRequest("devices", token).getJSONArray("devices")
            val active = List(list.length()) { list.getString(it) }.toSet()
            forget(connected.value - active)
            // Recover an installed device key if the app closed after the server accepted a scan.
            val recovered = (active - connected.value).filter { keys.containsAlias(alias(it)) }
            if (recovered.isNotEmpty()) {
                connected.value += recovered
                prefs.edit().putStringSet("devices", connected.value).apply()
            }
        }
    }

    private fun forget(ids: Set<String>) {
        if (ids.isEmpty()) return
        ids.forEach { keys.deleteEntry(alias(it)) }
        connected.value -= ids
        prefs.edit().putStringSet("devices", connected.value).apply()
    }

    // Serialize local acceptance with removal, including jobs already fetched from the relay.
    suspend fun accept(job: JSONObject, route: (String?) -> HttpReply): HttpReply = mutex.withLock {
        val id = job.optString("device")
        if (id !in connected.value) return@withLock route(null)
        val body = withContext(Dispatchers.IO) {
            val key = keys.getKey(alias(id), null) as? SecretKey ?: return@withContext null
            open(job, key)
        }
        route(body)
    }

    private fun open(job: JSONObject, key: SecretKey): String? =
        try {
            RelayCipher.open(job, key)
        } catch (_: org.json.JSONException) {
            null
        } catch (_: BadPaddingException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }

    companion object {
        const val SECURE = "paired"
    }
}
