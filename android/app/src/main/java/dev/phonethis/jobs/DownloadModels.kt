package dev.phonethis.jobs

enum class OutputFormat { MP3, MP4 }

enum class VideoQuality(val wire: String, val label: String = "${wire}p") {
    BEST("best", "Best"),
    P2160("2160", "4K · 2160p"),
    P1440("1440", "2K · 1440p"),
    P1080("1080"),
    P720("720"),
    P480("480"),
    P360("360"),
    P240("240"),
    P144("144"),
}

data class DownloadRequest(
    val url: String,
    val format: OutputFormat,
    val quality: VideoQuality,
    val playlist: Boolean = false,
) {
    val label: String
        get() = if (format == OutputFormat.MP3) "Audio (MP3)" else "Video (${quality.label})"
}

enum class JobStatus { QUEUED, RUNNING, PAUSED, DONE, FAILED }

data class DownloadProgress(
    val percent: Int? = null,
    val downloadedBytes: Long? = null,
    val totalBytes: Long? = null,
    val speedBytesPerSec: Long? = null,
    val etaSeconds: Long? = null,
)

data class SavedFile(val uri: String, val name: String)

data class PlaylistEntry(val url: String, val title: String? = null)

data class PlaylistListing(val title: String?, val entries: List<PlaylistEntry>)

data class DownloadJob(
    val id: Long,
    val request: DownloadRequest,
    val status: JobStatus,
    val progress: DownloadProgress? = null,
    val stage: DownloadStage? = null,
    val fileName: String? = null,
    val mediaUri: String? = null,
    val error: String? = null,
    val title: String? = null,
    val thumbnailPath: String? = null,
    val itemIndex: Int? = null,
    val itemCount: Int? = null,
    val itemTitle: String? = null,
    val savedCount: Int = 0,
    val failedCount: Int = 0,
    val playlistEntries: List<PlaylistEntry> = emptyList(),
    val savedIndices: Set<Int> = emptySet(),
    val fromPhone: Boolean = false,
) {
    val canPause: Boolean
        get() = status == JobStatus.QUEUED || (status == JobStatus.RUNNING && when (stage) {
            null, DownloadStage.RESOLVING, DownloadStage.PREPARING, DownloadStage.DOWNLOADING -> true
            else -> false
        })

    val canRetry: Boolean
        get() = status == JobStatus.FAILED || (status == JobStatus.DONE && failedCount > 0)
}
