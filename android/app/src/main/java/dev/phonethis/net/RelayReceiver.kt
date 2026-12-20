package dev.phonethis.net

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException

class RelayReceiver(
    private val token: String,
    private val router: RequestRouter,
    private val lastAccepted: () -> String?,
    private val rememberAccepted: (String) -> Unit,
    private val visible: StateFlow<Boolean>,
    private val pairedDevices: PairedDevices? = null,
    private val request: suspend (String, String, JSONObject) -> JSONObject = ::relayRequest,
) {
    suspend fun run(onStatus: (String, (() -> Unit)?) -> Unit) {
        val path = if (pairedDevices == null) "poll" else "receive"
        var ack = lastAccepted()
        var retryMillis = 2_000L
        var recentJobSeconds = 0
        var foregroundBurst = 0
        var wasVisible = false
        while (true) {
            val response = try {
                val body = JSONObject()
                ack?.let { body.put("ack", it) }
                request(path, token, body)
            } catch (error: IOException) {
                val retry = CompletableDeferred<Unit>()
                val rateLimited = error is RelayHttpError && error.status == 429
                val wait = if (rateLimited) 30_000L else if (visible.value) retryMillis.coerceAtMost(15_000L) else retryMillis
                onStatus(connectionProblem(error)) { retry.complete(Unit) }
                withTimeoutOrNull(wait) {
                    if (visible.value || rateLimited) retry.await() else visible.first { it }
                }
                retryMillis = (retryMillis * 2).coerceAtMost(60_000L)
                continue
            } catch (_: JSONException) {
                throw IllegalStateException("Unexpected relay response.")
            }
            retryMillis = 2_000L
            val job = response.optJSONObject("job")
            onStatus("Relay connected", null)
            val foreground = visible.value
            if (foreground && !wasVisible) foregroundBurst = 20
            wasVisible = foreground
            if (job == null) {
                ack = null
                if (foreground && foregroundBurst > 0) {
                    foregroundBurst--
                    if (recentJobSeconds > 0) recentJobSeconds--
                    delay(1_000)
                } else if (foreground || recentJobSeconds > 0) {
                    recentJobSeconds = (recentJobSeconds - 2).coerceAtLeast(0)
                    delay(2_000)
                } else {
                    withTimeoutOrNull(8_000) { visible.first { it } }
                }
                continue
            }
            recentJobSeconds = 30
            foregroundBurst = 20
            val id = job.getString("id")
            if (id != lastAccepted()) {
                fun route(body: String?) = router.handle("POST", "/enqueue", token, body)
                val reply = if (pairedDevices == null) {
                    route(job.getJSONObject("request").toString())
                } else {
                    pairedDevices.accept(job, ::route)
                }
                when (reply.status) {
                    200 -> rememberAccepted(id)
                    429 -> {
                        onStatus("Waiting for download space", null)
                        delay(15_000)
                        continue
                    }
                    else -> {
                        onStatus("Skipped an invalid relay link", null)
                        delay(5_000)
                    }
                }
            }
            // Acknowledge only after local acceptance, or a permanent validation failure.
            ack = id
        }
    }

    companion object {
        suspend fun verifyCode(code: String): Boolean {
            if (!code.matches(Regex("relay#[0-9a-f]{32}"))) return false
            return try {
                relayRequest("ping", code.substringAfter('#'), null).optBoolean("ok")
            } catch (e: CancellationException) {
                throw e
            } catch (_: IllegalStateException) {
                false
            }
        }
    }
}
