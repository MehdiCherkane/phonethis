package dev.phonethis

import android.content.Context
import dev.phonethis.data.PairingCode
import dev.phonethis.jobs.JobStore
import dev.phonethis.service.ReceiverState
import kotlinx.coroutines.flow.MutableStateFlow

class AppGraph(context: Context) {
    private val prefs = context.getSharedPreferences("phonethis", Context.MODE_PRIVATE)

    val token: String = prefs.getString("token", null)
        ?: PairingCode.newToken().also { prefs.edit().putString("token", it).apply() }
    val jobStore = JobStore()
    val receiverState = MutableStateFlow<ReceiverState>(ReceiverState.Stopped)
}
