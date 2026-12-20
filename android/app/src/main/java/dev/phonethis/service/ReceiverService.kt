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
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.BindException

class ReceiverService : Service() {
    private val graph: AppGraph get() = (application as PhoneThisApp).graph
    private var started = false
    private var server: LanServer? = null
    private var serviceScope: CoroutineScope? = null
    private var wakeLockJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action != ACTION_START) return START_NOT_STICKY
        if (started) return START_NOT_STICKY
        started = true
        graph.receiverState.value = ReceiverState.Starting
        createChannel()
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            buildNotification("Starting receiver…"),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            },
        )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        serviceScope = scope
        startWakeLockObserver(scope)
        scope.launch {
            try {
                val relayCode = graph.relayCode.value
                val ip = if (relayCode.isEmpty()) {
                    WifiAddress.currentIpv4(this@ReceiverService)
                        ?: throw StartupException("Connect to Wi-Fi or scan a pairing QR code in Settings.")
                } else null
                val engine = YtDlpEngine(applicationContext) { graph.lastStartup.value = it }
                engine.prepare()
                scope.launch { engine.keepWarm() }
                val workRoot = File(cacheDir, "downloads")
                // Job IDs restart with the process. Discard abandoned partials before reusing them.
                if (graph.jobStore.jobs.value.isEmpty()) {
                    withContext(Dispatchers.IO) { workRoot.deleteRecursively() }
                }
                val downloadCoordinator = DownloadCoordinator(
                    graph.jobStore,
                    engine,
                    MediaStoreSaver(applicationContext),
                    workRoot,
                    scope,
                )
                graph.downloads = downloadCoordinator
                val devices = graph.pairedDevices.takeIf { relayCode == PairedDevices.SECURE }
                val token = when {
                    ip != null -> graph.lanKey
                    devices != null -> devices.receiver ?: throw StartupException("Pair a computer in Settings.")
                    else -> relayCode.substringAfter('#')
                }
                val router = RequestRouter(token, enqueue = downloadCoordinator::tryEnqueue)
                if (ip != null) {
                    val lanServer = LanServer(ip, PairingCode.PORT, token, router)
                    lanServer.start()
                    server = lanServer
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
                fail(e)
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        server?.stop()
        server = null
        graph.downloads?.shutdown()
        graph.downloads = null
        wakeLockJob?.cancel()
        wakeLockJob = null
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        serviceScope?.cancel()
        serviceScope = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        started = false
        val state = graph.receiverState.value
        if (state is ReceiverState.Starting || state is ReceiverState.Ready) {
            graph.receiverState.value = ReceiverState.Stopped
        }
        super.onDestroy()
    }

    @SuppressLint("WakelockTimeout")
    private fun startWakeLockObserver(scope: CoroutineScope) {
        val pm = applicationContext.getSystemService(Context.POWER_SERVICE) as PowerManager
        val lock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PhoneThis:download").apply {
            setReferenceCounted(false)
        }
        wakeLock = lock
        wakeLockJob = scope.launch {
            graph.jobStore.jobs.collectLatest { jobs ->
                val active = jobs.any { it.status == JobStatus.QUEUED || it.status == JobStatus.RUNNING }
                if (active) {
                    if (!lock.isHeld) lock.acquire()
                } else if (lock.isHeld) {
                    lock.release()
                }
            }
        }
    }

    private fun fail(e: Exception) {
        val message = when {
            e is StartupException -> e.message ?: FALLBACK_ERROR
            generateSequence<Throwable>(e) { it.cause }.any { it is BindException } -> PORT_IN_USE
            else -> failureMessage(e)
        }
        graph.receiverState.value = ReceiverState.Error(message)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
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
        const val ACTION_START = "dev.phonethis.action.START"
        const val NOTIFICATION_CHANNEL_ID = "receiver"
        const val NOTIFICATION_ID = 1
        private const val FALLBACK_ERROR = "Could not start the receiver."
        private const val PORT_IN_USE = "Port 8765 is already in use. Close whatever is using it and try again."
    }
}
