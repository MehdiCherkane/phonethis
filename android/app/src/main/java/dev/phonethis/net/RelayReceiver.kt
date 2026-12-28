package dev.phonethis.net

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException

class RelayReceiver internal constructor(
    private val token: String,
    private val router: RequestRouter,
    private val lastAccepted: () -> String?,
    private val rememberAccepted: (String) -> Unit,
    private val visible: StateFlow<Boolean>,
    private val pairedDevices: PairedDevices? = null,
    private val signals: Flow<RelaySignal> = relaySignals(token),
    private val request: suspend (String, String, JSONObject) -> JSONObject = ::relayRequest,
) {
    suspend fun run(onStatus: (String, (() -> Unit)?) -> Unit) = coroutineScope {
        // Conflate bursts while a download is being accepted. Always drain until empty.
        val wake = Channel<Unit>(Channel.CONFLATED)
        var connected = false
        launch {
            signals.collect { signal ->
                connected = signal == RelaySignal.READY
                wake.trySend(Unit)
            }
        }
        launch {
            visible.drop(1).collect { if (it) wake.trySend(Unit) }
        }
        val path = if (pairedDevices == null) "poll" else "receive"
        var ack = lastAccepted()
        var retryMillis = 2_000L
        while (true) {
            // A request about to start already covers any queued wakeup.
            wake.tryReceive()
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
                    if (visible.value || rateLimited) retry.await() else wake.receive()
                }
                retryMillis = (retryMillis * 2).coerceAtMost(60_000L)
                continue
            } catch (_: JSONException) {
                throw IllegalStateException("Unexpected relay response.")
            }
            retryMillis = 2_000L
            val job = response.optJSONObject("job")
            onStatus("Relay connected", null)
            if (job == null) {
                ack = null
                // Recover missed frames, or keep receiving over HTTPS on networks
                // where WebSocket upgrades are blocked.
                val timeout = if (connected) 300_000L else if (visible.value) 2_000L else 8_000L
                withTimeoutOrNull(timeout) { wake.receive() }
                continue
            }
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
