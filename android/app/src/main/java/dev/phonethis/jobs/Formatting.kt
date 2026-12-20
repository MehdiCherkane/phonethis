package dev.phonethis.jobs

import java.util.Locale

object Formatting {
    fun bytes(bytes: Long?): String {
        if (bytes == null) return ""
        return when {
            bytes < 1024 -> "$bytes B"
            bytes < 1024L * 1024 -> unit(bytes / 1024.0, "KB")
            bytes < 1024L * 1024 * 1024 -> unit(bytes / (1024.0 * 1024), "MB")
            else -> unit(bytes / (1024.0 * 1024 * 1024), "GB")
        }
    }

    fun speed(speedBytesPerSec: Long?): String {
        if (speedBytesPerSec == null || speedBytesPerSec <= 0) return ""
        return "${bytes(speedBytesPerSec)}/s"
    }

    fun eta(seconds: Long?): String {
        if (seconds == null || seconds < 0) return ""
        return when {
            seconds < 60 -> "${seconds}s left"
            seconds < 3600 -> "${seconds / 60}m ${(seconds % 60).toString().padStart(2, '0')}s left"
            else -> "${seconds / 3600}h ${(seconds % 3600) / 60}m left"
        }
    }

    fun percentLabel(percent: Int?): String = percent?.let { "$it%" } ?: "…"

    fun progressDetails(progress: DownloadProgress?): String {
        if (progress == null) return ""
        val size = when {
            progress.downloadedBytes != null && progress.totalBytes != null ->
                "${bytes(progress.downloadedBytes)} / ${bytes(progress.totalBytes)}"
            progress.downloadedBytes != null -> bytes(progress.downloadedBytes)
            progress.totalBytes != null -> bytes(progress.totalBytes)
            else -> null
        }
        return listOfNotNull(
            size,
            speed(progress.speedBytesPerSec).takeIf { it.isNotEmpty() },
            eta(progress.etaSeconds).takeIf { it.isNotEmpty() },
        ).joinToString(" · ")
    }

    fun runningDetail(progress: DownloadProgress?, stage: DownloadStage?): String {
        if (stage != null && stage != DownloadStage.DOWNLOADING) return stage.label
        return progressDetails(progress).ifEmpty { stage?.label ?: "Starting download…" }
    }

    private fun unit(value: Double, suffix: String): String = String.format(Locale.US, "%.1f %s", value, suffix)
}
