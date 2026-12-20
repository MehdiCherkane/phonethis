package dev.phonethis.jobs

data class StartupTiming(
    val hostMs: Long,
    val launchMs: Long,
    val extractMs: Long,
    val prepareMs: Long,
    val attempts: Int,
    val standardLaunch: Boolean,
) {
    val totalMs get() = hostMs + launchMs + extractMs + prepareMs
}

/** Elapsed time from starting an item through the first reported media bytes, across attempts. */
internal class StartupTimer(private val clock: () -> Long = { System.nanoTime() / 1_000_000 }) {
    private enum class Phase { HOST, LAUNCH, EXTRACT, PREPARE }
    private val elapsed = LongArray(Phase.entries.size)
    private var phase = Phase.HOST
    private var since = clock()
    private var attempts = 0
    private var standard = false
    private var finished = false

    private fun move(next: Phase) {
        val now = clock()
        elapsed[phase.ordinal] += now - since
        since = now
        phase = next
    }

    fun beginAttempt() {
        attempts++
        move(Phase.HOST)
    }

    fun checkedHost() = move(Phase.LAUNCH)
    fun standardLaunch() { standard = true }

    fun stage(stage: DownloadStage) {
        if (finished) return
        when (stage) {
            DownloadStage.RESOLVING -> move(Phase.EXTRACT)
            DownloadStage.PREPARING, DownloadStage.DOWNLOADING -> move(Phase.PREPARE)
            else -> Unit
        }
    }

    fun firstProgress(progress: DownloadProgress): StartupTiming? {
        if (finished || ((progress.downloadedBytes ?: 0L) <= 0L && (progress.percent ?: 0) <= 0)) return null
        finished = true
        move(phase)
        return StartupTiming(
            elapsed[Phase.HOST.ordinal], elapsed[Phase.LAUNCH.ordinal],
            elapsed[Phase.EXTRACT.ordinal], elapsed[Phase.PREPARE.ordinal], attempts, standard,
        )
    }
}
