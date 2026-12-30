package dev.phonethis.updates

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import dev.phonethis.PhoneThisApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

internal const val DAILY = 610
internal const val WIFI = 611

internal fun Context.scheduleUpdateJob(id: Int) {
    val scheduler = getSystemService(JobScheduler::class.java)
    if (scheduler.getPendingJob(id) != null) return
    val job = JobInfo.Builder(id, ComponentName(this, UpdateJobs::class.java)).setPersisted(true)
    if (id == DAILY) {
        job.setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(TimeUnit.DAYS.toMillis(1))
    } else {
        job.setRequiredNetwork(NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            .build())
    }
    scheduler.schedule(job.build())
}

class UpdateJobs : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val tasks = mutableMapOf<Int, Job>()

    override fun onStartJob(params: JobParameters): Boolean {
        val network = params.network ?: return false
        val updates = (application as PhoneThisApp).updates
        tasks[params.jobId] = scope.launch {
            updates.run(if (params.jobId == DAILY) Action.CHECK else Action.DOWNLOAD, network)
            tasks.remove(params.jobId)
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        tasks.remove(params.jobId)?.cancel()
        return params.jobId == WIFI
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
