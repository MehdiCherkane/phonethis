package dev.phonethis.updates

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobScheduler
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Network
import android.os.Build
import androidx.core.app.NotificationCompat
import dev.phonethis.MainActivity
import dev.phonethis.PhoneThisApp
import dev.phonethis.R
import dev.phonethis.jobs.JobStatus
import dev.phonethis.service.ReceiverState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

internal enum class Action { CHECK, DOWNLOAD, INSTALL }

internal data class UpdateState(
    val installed: String,
    val release: Release?,
    val ready: Boolean,
    val wifi: Boolean,
    val automatic: Boolean,
    val busy: Boolean = false,
    val message: String? = null,
)

internal class AppUpdates(private val app: PhoneThisApp) {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val lock = Mutex()
    private val installer = UpdateInstaller(app)
    private val prefs = app.getSharedPreferences("app-updates", 0)
    private val apk = File(app.cacheDir, "PhoneThis.apk")
    private val part = File(app.cacheDir, "PhoneThis.part")
    private val notifications = app.getSystemService(NotificationManager::class.java)
    private val pending get() = prefs.getInt("session", -1)
    private val saved = prefs.getString("release", null)?.let {
        runCatching { Release.newer(it, installer.version) }.getOrNull()
    }
    val state = MutableStateFlow(UpdateState(
        installed = installer.version,
        release = saved,
        ready = saved != null && cached(saved),
        wifi = prefs.getBoolean("wifi", true),
        automatic = prefs.getBoolean("automatic", false),
    ))

    private fun cached(release: Release) =
        prefs.getString("verified", null) == release.sha256 && apk.length() == release.bytes

    fun start() {
        if (saved == null) {
            apk.delete()
            prefs.edit().remove("release").remove("verified").remove("session").apply()
            notifications.cancel(NOTICE)
        }
        part.delete()
        app.scheduleUpdateJob(DAILY)
    }

    fun setWifi(enabled: Boolean) {
        prefs.edit().putBoolean("wifi", enabled).apply()
        state.update { it.copy(wifi = enabled) }
        if (!enabled) {
            setAutomatic(false)
            app.getSystemService(JobScheduler::class.java).cancel(WIFI)
        } else if (state.value.release != null) app.scheduleUpdateJob(WIFI)
    }

    fun setAutomatic(enabled: Boolean) {
        prefs.edit().putBoolean("automatic", enabled).apply()
        state.update { it.copy(automatic = enabled) }
    }

    // A foreground check may finish while the user is still looking at Settings.
    // Give a staged automatic update another chance once the app leaves the screen.
    fun onBackground() {
        val value = state.value
        val release = value.release ?: return
        if (!value.busy && value.ready && canAutoInstall(release) && safeToInstall()) {
            app.scheduleUpdateJob(WIFI)
        }
    }

    private fun canAutoInstall(release: Release) =
        state.value.automatic && state.value.wifi && !app.graph.visible.value &&
            Build.VERSION.SDK_INT >= 31 && app.packageManager.canRequestPackageInstalls() &&
            prefs.getString("attempted", null) != release.sha256

    fun request(action: Action) {
        if (!state.value.busy) scope.launch { run(action) }
    }

    private fun safeToInstall(): Boolean {
        val graph = app.graph
        val receiver = graph.receiverState.value
        return (receiver is ReceiverState.Stopped || receiver is ReceiverState.Error) &&
            graph.jobStore.jobs.value.none { it.status in setOf(JobStatus.RUNNING, JobStatus.QUEUED, JobStatus.PAUSED) }
    }

    private fun checkRelease(client: ReleaseClient, job: Job): Release? {
        val json = client.metadata()
        val next = Release.newer(json, installer.version)
        job.ensureActive()
        if (next != state.value.release) {
            apk.delete()
            prefs.edit().remove("verified").putString("release", if (next == null) null else json).apply()
            notifications.cancel(NOTICE)
        }
        state.update { it.copy(release = next, ready = next != null && cached(next)) }
        return next
    }

    private fun download(client: ReleaseClient, job: Job, release: Release) {
        var lastPercent = -1
        client.download(release, part) { percent ->
            if (percent != lastPercent) status("Downloading update · $percent%")
            lastPercent = percent
        }
        status("Verifying update…")
        installer.verify(part, release)
        job.ensureActive()
        if (!part.renameTo(apk)) throw IOException()
        prefs.edit().putString("verified", release.sha256).apply()
        state.update { it.copy(ready = true) }
    }

    private fun install(job: Job, release: Release, automatic: Boolean) {
        if (!safeToInstall()) throw InstallDeferred()
        status("Preparing installer…")
        // Reclaim an unfinished confirmation after process death before retrying.
        if (pending >= 0) abandon(pending)
        installer.install(apk, release, automatic) { id ->
            job.ensureActive()
            if (!safeToInstall() || (automatic && !canAutoInstall(release))) throw InstallDeferred()
            check(prefs.edit().putInt("session", id).putString("attempted", release.sha256).commit())
            status("Waiting for Android…")
        }
    }

    suspend fun run(action: Action, network: Network? = null) = withContext(Dispatchers.IO) {
        lock.withLock {
            val background = network != null
            if (state.value.busy || (background && action == Action.DOWNLOAD && !state.value.wifi)) return@withLock
            val message = if (action == Action.INSTALL) "Preparing installer…" else "Checking GitHub…"
            state.update { it.copy(busy = true, message = message) }
            var committed = false
            try {
                val job = currentCoroutineContext().job
                val client = ReleaseClient(network, job)
                val release = if (action == Action.INSTALL) state.value.release else checkRelease(client, job)
                when {
                    release == null -> status("You’re up to date.")
                    action == Action.CHECK -> {
                        if (state.value.wifi && (!cached(release) || canAutoInstall(release))) {
                            app.scheduleUpdateJob(WIFI)
                        } else if (background) notifyOnce(release)
                        status(null)
                    }
                    action == Action.INSTALL && !cached(release) -> {
                        state.update { it.copy(ready = false, message = "Android cleared the file. Download again.") }
                    }
                    else -> {
                        if (!cached(release)) download(client, job, release)
                        if (action == Action.INSTALL || (background && canAutoInstall(release))) {
                            install(job, release, automatic = background)
                            committed = true
                        } else {
                            status(null)
                            if (background) notifyOnce(release)
                        }
                    }
                }
            } catch (e: CancellationException) {
                status(null)
                throw e
            } catch (_: InstallDeferred) {
                status(null)
                state.value.release?.let(::notifyOnce)
            } catch (_: IllegalArgumentException) {
                if (action == Action.INSTALL || state.value.ready) {
                    apk.delete()
                    prefs.edit().remove("verified").apply()
                }
                state.update { it.copy(ready = false, message = "Update verification failed. Nothing was installed.") }
            } catch (_: Exception) {
                status(when (action) {
                    Action.CHECK -> "Couldn’t check GitHub. Try again later."
                    Action.DOWNLOAD -> "Update download failed. Check your connection and storage."
                    Action.INSTALL -> "Couldn’t open the installer. Check permissions and storage."
                })
                if (background) state.value.release?.let(::notifyOnce)
            } finally {
                part.delete()
                if (!committed) state.update { it.copy(busy = false) }
            }
        }
    }

    private fun status(message: String?) = state.update { it.copy(message = message) }

    private fun abandon(id: Int) {
        prefs.edit().remove("session").apply()
        runCatching { app.packageManager.packageInstaller.abandonSession(id) }
    }

    fun installResult(id: Int, status: Int, approval: Intent?) {
        if (pending != id) return
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            if (approval != null && app.graph.visible.value && safeToInstall() &&
                runCatching { app.startActivity(approval.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
            // A background job cannot open an approval dialog. Let the user retry from Settings.
            abandon(id)
            state.value.release?.let { notifyOnce(it, force = true) }
        }
        if (status != PackageInstaller.STATUS_SUCCESS && status != PackageInstaller.STATUS_PENDING_USER_ACTION &&
            !app.graph.visible.value) state.value.release?.let(::notifyOnce)
        prefs.edit().remove("session").apply()
        state.update { it.copy(busy = false, message = when (status) {
            PackageInstaller.STATUS_SUCCESS -> "Update installed."
            PackageInstaller.STATUS_PENDING_USER_ACTION -> "Android needs confirmation. Tap Update now."
            PackageInstaller.STATUS_FAILURE_ABORTED -> "Installation canceled."
            else -> "Android couldn’t install the update. Try again."
        }) }
    }

    private fun notifyOnce(release: Release, force: Boolean = false) {
        if (!notifications.areNotificationsEnabled() ||
            (!force && prefs.getString("notified", null) == release.version)) return
        val channel = "app-updates"
        notifications.createNotificationChannel(NotificationChannel(channel, "App updates", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(app, NOTICE,
            Intent(app, MainActivity::class.java).setAction(OPEN_UPDATES),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification = NotificationCompat.Builder(app, channel)
            .setSmallIcon(R.drawable.ic_logo_mark)
            .setContentTitle("PhoneThis ${release.version} is available")
            .setContentText(if (cached(release)) "Update ready. Tap to install." else "Tap to review the update.")
            .setContentIntent(open).setAutoCancel(true).build()
        runCatching { notifications.notify(NOTICE, notification) }.onSuccess {
            prefs.edit().putString("notified", release.version).apply()
        }
    }

    private class InstallDeferred : Exception()
    companion object {
        private const val NOTICE = 612
        const val OPEN_UPDATES = "dev.phonethis.UPDATES"
    }
}
