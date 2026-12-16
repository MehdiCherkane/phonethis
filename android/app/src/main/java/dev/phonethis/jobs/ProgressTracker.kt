package dev.phonethis.jobs

import kotlin.math.roundToInt

class ProgressTracker {
    private var completedBytes = 0L
    private var currentDownloaded: Long? = null
    private var currentTotal: Long? = null
    private var lastPercent: Int? = null

    fun onLine(line: String): DownloadProgress? {
        val trimmed = line.trim()
        if (trimmed.startsWith(DESTINATION_PREFIX)) {
            val finished = currentTotal ?: currentDownloaded
            if (finished != null && finished > 0) completedBytes += finished
            currentDownloaded = null
            currentTotal = null
            lastPercent = null
            return null
        }
        if (trimmed.startsWith(PREFIX)) return parseTemplate(trimmed)
        val legacy = LEGACY_PERCENT.find(trimmed) ?: return null
        val percent = legacy.groupValues[1].toDouble().roundToInt().coerceIn(0, 100)
        lastPercent = percent
        return DownloadProgress(percent = percent)
    }

    private fun parseTemplate(line: String): DownloadProgress? {
        val parts = line.split('|')
        if (parts.size < FIELD_COUNT) return null
        parseNumber(parts[1])?.coerceAtLeast(0)?.let { currentDownloaded = it }
        (parseNumber(parts[2])?.takeIf { it > 0 }
            ?: parseNumber(parts[3])?.takeIf { it > 0 })?.let { currentTotal = it }
        val speed = parseNumber(parts[4])?.takeIf { it > 0 }
        val eta = parseNumber(parts[5])?.takeIf { it >= 0 }

        val overallDownloaded = currentDownloaded?.let { completedBytes + it }
        val overallTotal = currentTotal?.let { completedBytes + it }
        if (overallDownloaded != null && overallTotal != null && overallTotal > 0) {
            val computed = ((overallDownloaded.toDouble() / overallTotal) * 100.0).roundToInt().coerceIn(0, 100)
            lastPercent = maxOf(lastPercent ?: 0, computed)
        }
        return DownloadProgress(
            percent = lastPercent,
            downloadedBytes = overallDownloaded,
            totalBytes = overallTotal,
            speedBytesPerSec = speed,
            etaSeconds = eta,
        )
    }

    private fun parseNumber(raw: String): Long? {
        val value = raw.trim()
        if (value.isEmpty() || value.equals("NA", ignoreCase = true) || value.equals("N/A", ignoreCase = true) || value.equals("None", ignoreCase = true)) return null
        return value.toLongOrNull() ?: value.toDoubleOrNull()?.toLong()
    }

    companion object {
        const val PREFIX = "PT_PROGRESS|"
        const val TEMPLATE =
            "${PREFIX}%(progress.downloaded_bytes)s|%(progress.total_bytes)s|%(progress.total_bytes_estimate)s|%(progress.speed)s|%(progress.eta)s"

        private const val FIELD_COUNT = 6
        private const val DESTINATION_PREFIX = "[download] Destination:"
        private val LEGACY_PERCENT = Regex("""^\[download]\s+(\d+(?:\.\d+)?)%""")
    }
}
