package dev.phonethis.net

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException
import java.net.UnknownHostException

@OptIn(ExperimentalCoroutinesApi::class)
class RelayReceiverTest {
    private val signals = MutableSharedFlow<RelaySignal>()
    private val visible = MutableStateFlow(true)
    private val router = RequestRouter("test", enqueue = { true })

    @Test fun retryNowKeepsPendingAcknowledgementAndRestoresConnection() = runTest {
        val acks = mutableListOf<String>()
        val receiver = RelayReceiver("test", router, { "saved" }, {}, visible, signals = signals, request = { _, _, body ->
            acks += body.optString("ack")
            if (acks.size == 1) throw SocketTimeoutException()
            JSONObject()
        })
        var status = ""
        var retry: (() -> Unit)? = null
        backgroundScope.launch {
            receiver.run { message, action -> status = message; retry = action }
        }
        runCurrent()
        assertEquals("Relay connection timed out", status)
        checkNotNull(retry).invoke()
        runCurrent()
        assertEquals("Relay connected", status)
        assertNull(retry)
        assertEquals(listOf("saved", "saved"), acks)
        signals.emit(RelaySignal.READY)
        runCurrent()
        assertEquals(listOf("saved", "saved", ""), acks)
    }

    @Test fun connectedSocketWakesImmediatelyAndOnlyPollsOnDisconnect() = runTest {
        var polls = 0
        val receiver = RelayReceiver("test", router, { null }, {}, visible, signals = signals, request = { _, _, _ ->
            polls++
            JSONObject()
        })
        backgroundScope.launch { receiver.run { _, _ -> } }
        runCurrent()
        signals.emit(RelaySignal.READY)
        advanceTimeBy(120_000)
        assertEquals(2, polls)
        signals.emit(RelaySignal.READY)
        runCurrent()
        assertEquals(3, polls)
        visible.value = false
        signals.emit(RelaySignal.DISCONNECTED)
        advanceTimeBy(8_001)
        assertEquals(5, polls)
        visible.value = true
        runCurrent()
        assertEquals(6, polls)
    }

    @Test fun pollingRecoversAutomaticallyAndWakesOnReturn() = runTest {
        visible.value = false
        var calls = 0
        val receiver = RelayReceiver("test", router, { null }, {}, visible, signals = signals, request = { _, _, body ->
            assertEquals(0, body.length())
            calls++
            if (calls <= 2) throw UnknownHostException()
            JSONObject()
        })
        val statuses = mutableListOf<String>()
        backgroundScope.launch { receiver.run { message, _ -> statuses += message } }
        runCurrent()
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(2, calls)
        visible.value = true
        runCurrent()
        assertEquals(3, calls)
        assertEquals("Relay connected", statuses.last())
    }

    @Test fun showsHttpStatusAndBacksOffWhenBusy() = runTest {
        var calls = 0
        val receiver = RelayReceiver("test", router, { null }, {}, visible, signals = signals, request = { _, _, _ ->
            calls++
            throw RelayHttpError(429)
        })
        backgroundScope.launch { receiver.run { message, _ -> assertTrue(message.contains("429")) } }
        advanceTimeBy(30_000)
        assertEquals(1, calls)
        runCurrent()
        assertEquals(2, calls)
    }
}
