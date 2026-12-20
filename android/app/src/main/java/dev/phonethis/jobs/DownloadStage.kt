package dev.phonethis.jobs

enum class DownloadStage(val label: String) {
    RESOLVING("Checking video…"),
    PREPARING("Preparing download…"),
    DOWNLOADING("Downloading…"),
    CONVERTING("Converting to MP3…"),
    MERGING("Finishing video…"),
    EMBEDDING("Embedding cover…"),
    SAVING("Saving to phone…");

    companion object {
        fun fromLine(line: String): DownloadStage? {
            val trimmed = line.trim()
            return when {
                trimmed.contains("[ExtractAudio]") -> CONVERTING
                trimmed.contains("[Merger]") || trimmed.contains("[Fixup") -> MERGING
                trimmed.contains("[EmbedThumbnail]") -> EMBEDDING
                trimmed.startsWith("PT_PROGRESS") || trimmed.startsWith("[download] Destination:") -> DOWNLOADING
                trimmed.contains("Downloading 1 format") ||
                    trimmed.contains("Downloading video thumbnail") ||
                    trimmed.contains("Writing video thumbnail") ||
                    trimmed.startsWith("[ThumbnailsConvertor]") -> PREPARING
                trimmed.contains("Extracting URL") ||
                    trimmed.contains("Downloading webpage") ||
                    trimmed.contains("Downloading player") ||
                    trimmed.contains("player API JSON") ||
                    trimmed.contains("client config") ||
                    trimmed.contains("Downloading m3u8") ||
                    trimmed.contains("Solving JS challenges") -> RESOLVING
                else -> null
            }
        }
    }
}
