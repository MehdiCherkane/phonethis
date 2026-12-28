package dev.phonethis.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import javax.net.ssl.SSLException

internal const val RELAY_HOST = "phonethis-relay.mehdicherkane538.workers.dev"

internal class RelayHttpError(val status: Int) : IOException("Relay returned HTTP $status")

internal fun connectionProblem(error: IOException): String = when (error) {
    is RelayHttpError -> when (error.status) {
        429 -> "Relay busy (HTTP 429)"
        403 -> "Relay access blocked (HTTP 403)"
        else -> "Relay error (HTTP ${error.status})"
    }
    is UnknownHostException -> "Can’t find the relay address"
    is SocketTimeoutException -> "Relay connection timed out"
    is SSLException -> "Couldn’t establish a secure connection"
    else -> "Can’t connect to the relay"
}

class RelayError(val code: String) : IllegalStateException(
    when (code) {
        "expired" -> "QR code expired. Get a new code in the extension."
        "already_used" -> "Code already used. Get a new code in the extension."
        "device_limit" -> "Remove a computer before pairing another one."
        "invalid_request" -> "Scan the QR code shown in the PhoneThis extension."
        else -> "Pairing no longer valid. Pair again in Settings."
    },
)

internal suspend fun relayRequest(path: String, token: String, body: JSONObject? = JSONObject()): JSONObject =
    withContext(Dispatchers.IO) {
        val connection = URL("https://$RELAY_HOST/api/$path").openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("X-Auth-Token", token)
            if (body != null) {
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            when (val status = connection.responseCode) {
                200 -> connection.inputStream.bufferedReader().use { JSONObject(it.readText()) }
                400, 401, 409, 410 -> {
                    val error = connection.errorStream?.bufferedReader()?.use { JSONObject(it.readText()) }
                    throw RelayError(error?.optString("error") ?: "unauthorized")
                }
                else -> throw RelayHttpError(status)
            }
        } finally {
            connection.disconnect()
        }
    }
