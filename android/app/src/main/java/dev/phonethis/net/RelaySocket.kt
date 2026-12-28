package dev.phonethis.net

import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit
import kotlin.random.Random

private val socketClient by lazy {
    OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .pingInterval(45, TimeUnit.SECONDS)
        .build()
}

// The socket is a wakeup channel. Only authenticated HTTPS responses carry jobs.
private fun openSocket(token: String) = callbackFlow<Unit> {
    val request = Request.Builder()
        .url("wss://$RELAY_HOST/api/listen")
        .header("X-Auth-Token", token)
        .build()
    val socket = socketClient.newWebSocket(request, object : WebSocketListener() {
        override fun onMessage(webSocket: WebSocket, text: String) {
            if (text == "ready" || text == "pending") trySend(Unit)
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(1000, null)
            channel.close()
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            channel.close()
        }
    })
    awaitClose { socket.cancel() }
}

internal enum class RelaySignal { READY, DISCONNECTED }

internal fun relaySignals(token: String): Flow<RelaySignal> = flow {
    var backoff = 2_000L
    while (true) {
        openSocket(token).collect {
            backoff = 2_000L
            emit(RelaySignal.READY)
        }
        emit(RelaySignal.DISCONNECTED)
        delay(backoff + Random.nextLong(backoff / 4))
        backoff = (backoff * 2).coerceAtMost(60_000L)
    }
}
