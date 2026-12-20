package dev.phonethis.jobs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StartupTimingTest {
    @Test fun countsRetriesAndStopsOnlyAtRealProgress() {
        var now = 0L
        val timer = StartupTimer { now }
        timer.beginAttempt()
        now = 5
        timer.checkedHost()
        now = 35
        timer.stage(DownloadStage.RESOLVING)
        now = 85
        timer.beginAttempt()
        now = 90
        timer.checkedHost()
        timer.standardLaunch()
        now = 110
        timer.stage(DownloadStage.RESOLVING)
        now = 210
        timer.stage(DownloadStage.PREPARING)
        now = 230
        timer.stage(DownloadStage.DOWNLOADING)
        assertNull(timer.firstProgress(DownloadProgress(0, downloadedBytes = 0)))
        now = 270
        val result = timer.firstProgress(DownloadProgress(0, downloadedBytes = 512))
        assertEquals(StartupTiming(10, 50, 150, 60, 2, true), result)
        assertEquals(270L, result!!.totalMs)
        assertNull(timer.firstProgress(DownloadProgress(5)))
    }
}
