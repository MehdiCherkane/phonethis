package dev.phonethis.jobs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProgressTrackerTest {
    private fun template(
        downloaded: String,
        total: String,
        estimate: String = "NA",
        fragmentIndex: String = "NA",
        fragmentCount: String = "NA",
        speed: String = "NA",
        eta: String = "NA",
    ) = "PT_PROGRESS|$downloaded|$total|$estimate|$fragmentIndex|$fragmentCount|$speed|$eta"

    @Test fun parsesTemplateBytesTotalEstimateSpeedAndEta() {
        val tracker = ProgressTracker()
        val progress = tracker.onLine(template("12345678", "NA", "43000000", speed = "4823449.6", eta = "7"))
        assertEquals(29, progress?.percent)
        assertEquals(12345678L, progress?.downloadedBytes)
        assertEquals(43000000L, progress?.totalBytes)
        assertEquals(4823449L, progress?.speedBytesPerSec)
        assertEquals(7L, progress?.etaSeconds)
    }

    @Test fun toleratesMissingFieldsAndZeroValuesWithoutRegressing() {
        val tracker = ProgressTracker()
        val first = tracker.onLine(template("100", "1000", speed = "0"))
        assertEquals(10, first?.percent)
        assertEquals(100L, first?.downloadedBytes)
        assertEquals(1000L, first?.totalBytes)
        assertNull(first?.speedBytesPerSec)
        assertNull(first?.etaSeconds)

        val missing = tracker.onLine(template("NA", "NA", "NA", "NA", "NA"))
        assertEquals(10, missing?.percent)
        assertEquals(100L, missing?.downloadedBytes)
        assertEquals(1000L, missing?.totalBytes)

        val zeroTotal = tracker.onLine(template("100", "0", "0", speed = "0"))
        assertEquals(10, zeroTotal?.percent)
        assertEquals(1000L, zeroTotal?.totalBytes)

        assertNull(tracker.onLine("PT_PROGRESS|1|2"))
    }

    @Test fun keepsDownloadedBytesAndSpeedWhenTotalIsUnknown() {
        val tracker = ProgressTracker()
        val progress = tracker.onLine(template("2500000", "NA", "NA", speed = "1000000"))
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
        val first = tracker.onLine(template("40000000", "40000000", speed = "5000000", eta = "0"))
        assertEquals(100, first?.percent)

        assertNull(tracker.onLine("[download] Destination: /tmp/video.f137.mp4"))
        assertNull(tracker.onLine("[download] Destination: /tmp/audio.f140.m4a"))

        val second = tracker.onLine(template("1000000", "4000000", speed = "500000", eta = "3"))
        assertEquals(93, second?.percent)
        assertEquals(41000000L, second?.downloadedBytes)
        assertEquals(44000000L, second?.totalBytes)
    }

    @Test fun fragmentedHlsUsesFragmentProgressInsteadOfBogusByteEstimate() {
        val tracker = ProgressTracker()
        val first = tracker.onLine(
            template("712", "NA", "712", fragmentIndex = "0", fragmentCount = "63", speed = "3813.1778"),
        )
        assertEquals(0, first?.percent)
        assertEquals(712L, first?.downloadedBytes)
        assertEquals(712L, first?.totalBytes)

        val later = tracker.onLine(
            template(
                "20026915",
                "NA",
                "104797239",
                fragmentIndex = "11",
                fragmentCount = "63",
                speed = "7346894",
                eta = "13",
            ),
        )
        assertEquals(17, later?.percent)
        assertEquals(20026915L, later?.downloadedBytes)
        assertEquals(104797239L, later?.totalBytes)
        assertEquals(7346894L, later?.speedBytesPerSec)
        assertEquals(13L, later?.etaSeconds)
    }

    @Test fun fragmentProgressMovesOnWithoutEstimateJumps() {
        val tracker = ProgressTracker()
        assertEquals(
            0,
            tracker.onLine(template("0", "NA", "NA", fragmentIndex = "0", fragmentCount = "10"))?.percent,
        )
        assertEquals(
            30,
            tracker.onLine(template("100", "NA", "NA", fragmentIndex = "3", fragmentCount = "10"))?.percent,
        )
        assertEquals(100, tracker.onLine(template("1000", "1000", "NA"))?.percent)
    }

    @Test fun exactStreamTotalsReplaceFragmentEstimateAfterDestination() {
        val tracker = ProgressTracker()
        assertEquals(100, tracker.onLine(template("95361762", "95361762", "NA"))?.percent)
        assertNull(tracker.onLine("[download] Destination: /tmp/audio.f140.m4a"))
        val audio = tracker.onLine(template("1047552", "5435805", "NA", speed = "4516863"))
        assertEquals(96, audio?.percent)
        assertEquals(96409314L, audio?.downloadedBytes)
        assertEquals(100797567L, audio?.totalBytes)
    }

    @Test fun clampsPercentToRange() {
        val tracker = ProgressTracker()
        val over = tracker.onLine(template("46000000", "44000000", speed = "100", eta = "0"))
        assertEquals(100, over?.percent)
        assertEquals(100, tracker.onLine(template("999999999", "1"))?.percent)
    }
}
