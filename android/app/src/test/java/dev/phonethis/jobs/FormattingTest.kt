package dev.phonethis.jobs

import org.junit.Assert.assertEquals
import org.junit.Test

class FormattingTest {
    @Test fun formatsBytesWithBinaryUnits() {
        assertEquals("", Formatting.bytes(null))
        assertEquals("512 B", Formatting.bytes(512))
        assertEquals("1.0 KB", Formatting.bytes(1024))
        assertEquals("18.4 MB", Formatting.bytes(19_293_798))
        assertEquals("2.0 GB", Formatting.bytes(2L * 1024 * 1024 * 1024))
    }

    @Test fun formatsSpeedAndIgnoresUnknownOrZero() {
        assertEquals("", Formatting.speed(null))
        assertEquals("", Formatting.speed(0))
        assertEquals("500 B/s", Formatting.speed(500))
        assertEquals("4.8 MB/s", Formatting.speed(5_033_165))
    }

    @Test fun formatsEta() {
        assertEquals("", Formatting.eta(null))
        assertEquals("", Formatting.eta(-1))
        assertEquals("0s left", Formatting.eta(0))
        assertEquals("5s left", Formatting.eta(5))
        assertEquals("1m 05s left", Formatting.eta(65))
        assertEquals("1h 2m left", Formatting.eta(3720))
    }

    @Test fun percentLabelUsesEllipsisWhenUnknown() {
        assertEquals("42%", Formatting.percentLabel(42))
        assertEquals("…", Formatting.percentLabel(null))
    }

    @Test fun buildsProgressDetailsLine() {
        assertEquals("", Formatting.progressDetails(null))
        val full = DownloadProgress(
            percent = 42,
            downloadedBytes = 19_293_798,
            totalBytes = 45_088_768,
            speedBytesPerSec = 5_033_165,
            etaSeconds = 5,
        )
        assertEquals("18.4 MB / 43.0 MB · 4.8 MB/s · 5s left", Formatting.progressDetails(full))
        assertEquals(
            "2.5 MB · 1.0 MB/s",
            Formatting.progressDetails(DownloadProgress(percent = null, downloadedBytes = 2_621_440, speedBytesPerSec = 1_048_576)),
        )
    }

    @Test fun runningDetailShowsStageLabelsOrProgressWhileDownloading() {
        val full = DownloadProgress(percent = 100, downloadedBytes = 1024, totalBytes = 1024, speedBytesPerSec = 512, etaSeconds = 0)
        assertEquals("Checking video…", Formatting.runningDetail(full, DownloadStage.RESOLVING))
        assertEquals("Converting to MP3…", Formatting.runningDetail(full, DownloadStage.CONVERTING))
        assertEquals("1.0 KB / 1.0 KB · 512 B/s · 0s left", Formatting.runningDetail(full, DownloadStage.DOWNLOADING))
        assertEquals("Downloading…", Formatting.runningDetail(null, DownloadStage.DOWNLOADING))
        assertEquals("Starting download…", Formatting.runningDetail(null, null))
    }
}
