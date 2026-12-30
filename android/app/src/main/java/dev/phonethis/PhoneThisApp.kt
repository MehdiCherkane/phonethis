package dev.phonethis

import android.app.Application
import dev.phonethis.updates.AppUpdates

class PhoneThisApp : Application() {
    lateinit var graph: AppGraph
        private set

    internal val updates by lazy { AppUpdates(this) }

    override fun onCreate() {
        super.onCreate()
        graph = AppGraph(this)
        updates.start()
    }
}
