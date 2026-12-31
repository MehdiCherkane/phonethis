package dev.phonethis.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import dev.phonethis.AppGraph
import dev.phonethis.MainActivity
import dev.phonethis.PhoneThisApp
import dev.phonethis.R
import dev.phonethis.data.PairingCode
import dev.phonethis.jobs.DownloadCoordinator
import dev.phonethis.jobs.JobStatus
import dev.phonethis.jobs.MediaStoreSaver
import dev.phonethis.jobs.YtDlpEngine
import dev.phonethis.net.LanServer
import dev.phonethis.net.PairedDevices
import dev.phonethis.net.RelayReceiver
import dev.phonethis.net.RequestRouter
import dev.phonethis.net.WifiAddress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.BindException

class ReceiverService : Service() {
    private val graph: AppGraph get() = (application as PhoneThisApp).graph
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var server: LanServer? = null
    private var receiver: Job? = null
    private var lastStartId = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val firstStart = lastStartId == 0
        lastStartId = startId
        if (intent?.action == ACTION_STOP) {
            stopReceiving(ReceiverState.Stopped)
            return START_NOT_STICKY
        }
        val startReceiver = intent?.action == ACTION_START && !receiving()
        if (startReceiver) graph.receiverState.value = ReceiverState.Starting
        if (firstStart) {
            createChannel()
            foreground()
            observeWork()
            prepareDownloads()
        } else if (startReceiver) {
            foreground()
            graph.downloads?.let(::startReceiving)
        }
        return START_NOT_STICKY
    }

    private fun receiving() = when (graph.receiverState.value) {
        ReceiverState.Starting, is ReceiverState.Ready -> true
        else -> false
    }

    private fun foreground() {
        val text = if (receiving()) "Starting receiver…" else "Downloading on this phone…"
        val type = when {
            !receiving() -> ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            Build.VERSION.SDK_INT >= 34 -> ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            else -> 0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(text), type)
    }

    private fun prepareDownloads() {
        scope.launch {
            try {
                val engine = YtDlpEngine(applicationContext) { graph.lastStartup.value = it }
                engine.prepare()
                val workRoot = File(cacheDir, "downloads")
                // IDs restart with the process. Keep partials when a paused job restarts the service.
                if (!graph.downloadCacheReady) {
                    withContext(Dispatchers.IO) { workRoot.deleteRecursively() }
                    graph.downloadCacheReady = true
                }
                launch { engine.keepWarm() }
                val downloads = DownloadCoordinator(
                    graph.jobStore, engine, MediaStoreSaver(applicationContext), workRoot, scope,
                )
                graph.downloads = downloads
                if (receiving()) startReceiving(downloads)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = failureMessage(e)
                graph.jobStore.failActive(message)
                if (receiving()) graph.receiverState.value = ReceiverState.Error(message)
                stopSelf()
            }
        }
    }

    private fun startReceiving(downloads: DownloadCoordinator) {
        receiver = scope.launch {
            try {
                val relayCode = graph.relayCode.value
                val ip = if (relayCode.isEmpty()) {
                    WifiAddress.currentIpv4(this@ReceiverService)
                        ?: throw StartupException("Connect to Wi-Fi or scan a pairing QR code in Settings.")
                } else null
                val devices = graph.pairedDevices.takeIf { relayCode == PairedDevices.SECURE }
                val token = when {
                    ip != null -> graph.lanKey
                    devices != null -> devices.receiver ?: throw StartupException("Pair a computer in Settings.")
                    else -> relayCode.substringAfter('#')
                }
                val router = RequestRouter(token, enqueue = downloads::tryEnqueue)
                if (ip != null) {
                    val lanServer = LanServer(ip, PairingCode.PORT, token, router)
                    server = lanServer
                    lanServer.start()
                    graph.receiverState.value = ReceiverState.Ready(PairingCode.format(ip, token = token), "On")
                    notify("Ready to receive · $ip:${PairingCode.PORT}")
                } else {
                    val relay = RelayReceiver(
                        token, router,
                        lastAccepted = { graph.lastRelayJob },
                        rememberAccepted = { graph.lastRelayJob = it },
                        pairedDevices = devices,
                        visible = graph.visible,
                    )
                    relay.run { status, retry ->
                        val state = ReceiverState.Ready(relayCode, status, retry)
                        val previous = graph.receiverState.value
                        if (previous != state) {
                            graph.receiverState.value = state
                            if (previous !is ReceiverState.Ready || previous.status != status) notify(status)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = when {
                    e is StartupException -> e.message ?: FALLBACK_ERROR
                    generateSequence<Throwable>(e) { it.cause }.any { it is BindException } -> PORT_IN_USE
                    else -> failureMessage(e)
                }
                stopReceiving(ReceiverState.Error(message))
            }
        }
    }

    private fun stopReceiving(state: ReceiverState) {
        receiver?.cancel()
        receiver = null
        server?.stop()
        server = null
        graph.downloads?.stopReceiving()
        graph.receiverState.value = state
        if (hasWork()) foreground() else stopSelfResult(lastStartId)
    }

    private fun hasWork() = graph.jobStore.jobs.value.any {
        it.status == JobStatus.QUEUED || it.status == JobStatus.RUNNING
    }

    override fun onDestroy() {
        server?.stop()
        graph.downloads?.shutdown()
        graph.downloads = null
        scope.cancel()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        if (receiving()) graph.receiverState.value = ReceiverState.Stopped
        super.onDestroy()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        graph.jobStore.failActive("Android stopped the download service. Tap Retry to continue.")
        stopSelf()
    }

    @SuppressLint("WakelockTimeout")
    private fun observeWork() {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        val lock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PhoneThis:download").apply {
            setReferenceCounted(false)
        }
        scope.launch {
            combine(graph.jobStore.jobs, graph.receiverState) { _, _ -> hasWork() to receiving() }
                .distinctUntilChanged().collectLatest { (active, listening) ->
                    if (active) {
                        lock.acquire()
                        try {
                            awaitCancellation()
                        } finally {
                            lock.release()
                        }
                    } else if (!listening) {
                        // Allow a quick resume without keeping a background service for paused jobs.
                        delay(5_000)
                        if (!hasWork() && !receiving()) stopSelfResult(lastStartId)
                    }
                }
        }
    }

    private fun failureMessage(e: Exception): String {
        val line = e.message?.lineSequence()?.map { it.trim() }?.lastOrNull { it.isNotEmpty() }
        return line?.take(200) ?: FALLBACK_ERROR
    }

    private fun createChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(NOTIFICATION_CHANNEL_ID, "Receiver", NotificationManager.IMPORTANCE_LOW),
        )
    }

    private fun buildNotification(text: String): Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(open)
            .build()
    }

    private fun notify(text: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification(text))
    }

    private class StartupException(message: String) : Exception(message)

    companion object {
        const val ACTION_DOWNLOAD = "dev.phonethis.action.DOWNLOAD"
        const val ACTION_STOP = "dev.phonethis.action.STOP"
        const val ACTION_START = "dev.phonethis.action.START"
        const val NOTIFICATION_CHANNEL_ID = "receiver"
        const val NOTIFICATION_ID = 1
        private const val FALLBACK_ERROR = "Could not start the receiver."
        private const val PORT_IN_USE = "Port 8765 is already in use. Close whatever is using it and try again."
    }
}
