package dev.phonethis.jobs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProgressTrackerTest {
    private fun template(downloaded: String, total: String, estimate: String = "NA", speed: String = "NA", eta: String = "NA") =
        "PT_PROGRESS|$downloaded|$total|$estimate|$speed|$eta"

    @Test fun parsesTemplateBytesTotalEstimateSpeedAndEta() {
        val tracker = ProgressTracker()
        val progress = tracker.onLine(template("12345678", "NA", "43000000", "4823449.6", "7"))
        assertEquals(29, progress?.percent)
        assertEquals(12345678L, progress?.downloadedBytes)
        assertEquals(43000000L, progress?.totalBytes)
        assertEquals(4823449L, progress?.speedBytesPerSec)
        assertEquals(7L, progress?.etaSeconds)
    }

    @Test fun toleratesMissingFieldsAndZeroValuesWithoutRegressing() {
        val tracker = ProgressTracker()
        val first = tracker.onLine(template("100", "1000", "NA", "0", "NA"))
        assertEquals(10, first?.percent)
        assertEquals(100L, first?.downloadedBytes)
        assertEquals(1000L, first?.totalBytes)
        assertNull(first?.speedBytesPerSec)
        assertNull(first?.etaSeconds)

        val missing = tracker.onLine(template("NA", "NA", "NA", "NA", "NA"))
        assertEquals(10, missing?.percent)
        assertEquals(100L, missing?.downloadedBytes)
        assertEquals(1000L, missing?.totalBytes)

        val zeroTotal = tracker.onLine(template("100", "0", "0", "0", "NA"))
        assertEquals(10, zeroTotal?.percent)
        assertEquals(1000L, zeroTotal?.totalBytes)

        assertNull(tracker.onLine("PT_PROGRESS|1|2"))
    }

    @Test fun keepsDownloadedBytesAndSpeedWhenTotalIsUnknown() {
        val tracker = ProgressTracker()
        val progress = tracker.onLine(template("2500000", "NA", "NA", "1000000", "NA"))
        assertNull(progress?.percent)
        assertEquals(2500000L, progress?.downloadedBytes)
        assertNull(progress?.totalBytes)
        assertEquals(1000000L, progress?.speedBytesPerSec)
        assertNull(progress?.etaSeconds)
    }

    @Test fun parsesLegacyPercentLineWhenTemplateIsMissing() {
        val tracker = ProgressTracker()
        val progress = tracker.onLine("[download]  12.5% of 10.00MiB at 1.00MiB/s ETA 00:05")
        assertEquals(13, progress?.percent)
        assertNull(tracker.onLine("[youtube] Extracting URL"))
        assertEquals(100, tracker.onLine("[download] 100.0% of 10.00MiB in 00:10")?.percent)
    }

    @Test fun combinesCompletedStreamBytesAcrossDestinations() {
        val tracker = ProgressTracker()
        val first = tracker.onLine(template("40000000", "40000000", "NA", "5000000", "0"))
        assertEquals(100, first?.percent)

        assertNull(tracker.onLine("[download] Destination: /tmp/video.f137.mp4"))
        assertNull(tracker.onLine("[download] Destination: /tmp/audio.f140.m4a"))

        val second = tracker.onLine(template("1000000", "4000000", "NA", "500000", "3"))
        assertEquals(93, second?.percent)
        assertEquals(41000000L, second?.downloadedBytes)
        assertEquals(44000000L, second?.totalBytes)
    }

    @Test fun clampsPercentToRange() {
        val tracker = ProgressTracker()
        val over = tracker.onLine(template("46000000", "44000000", "NA", "100", "0"))
        assertEquals(100, over?.percent)
        assertEquals(100, tracker.onLine(template("999999999", "1", "NA", "NA", "NA"))?.percent)
    }
}
