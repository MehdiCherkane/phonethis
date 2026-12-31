package dev.phonethis

import android.content.Context
import dev.phonethis.data.PairingCode
import dev.phonethis.jobs.DownloadCoordinator
import dev.phonethis.jobs.JobStore
import dev.phonethis.jobs.StartupTiming
import dev.phonethis.net.PairedDevices
import dev.phonethis.service.ReceiverState
import kotlinx.coroutines.flow.MutableStateFlow

class AppGraph(context: Context) {
    private val prefs = context.getSharedPreferences("phonethis", Context.MODE_PRIVATE)

    // The previous LAN bearer went over HTTP. Never reuse it as an encryption key.
    val lanKey: String
        @Synchronized get() = prefs.getString("lanKeyV2", null) ?: replaceLanKey()

    @Synchronized fun resetLanKey(): Boolean {
        val state = receiverState.value
        if (state !is ReceiverState.Stopped && state !is ReceiverState.Error) return false
        replaceLanKey()
        return true
    }

    private fun replaceLanKey(): String {
        val key = PairingCode.newToken(32)
        prefs.edit().remove("token").putString("lanKeyV2", key).apply()
        return key
    }
    val pairedDevices = PairedDevices(prefs)
    val relayCode = MutableStateFlow(prefs.getString("relayCode", "").orEmpty())

    fun saveRelayCode(code: String) {
        prefs.edit().putString("relayCode", code).apply()
        relayCode.value = code
    }

    var lastRelayJob: String?
        get() = prefs.getString("lastRelayJob", null)
        set(value) { prefs.edit().putString("lastRelayJob", value).apply() }

    val jobStore = JobStore()
    val lastStartup = MutableStateFlow<StartupTiming?>(null)
    val visible = MutableStateFlow(false)
    var downloadCacheReady = false
    var downloads: DownloadCoordinator? = null
    val receiverState = MutableStateFlow<ReceiverState>(ReceiverState.Stopped)
}
