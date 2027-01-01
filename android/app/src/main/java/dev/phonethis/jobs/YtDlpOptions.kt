package dev.phonethis.jobs

import java.io.File

object YtDlpOptions {
    fun build(request: DownloadRequest, workDir: File, jsFreeYoutube: Boolean = true): List<String> {
        val common = listOf(
            "--no-playlist", "--no-mtime", "--newline",
            "--concurrent-fragments", "8",
        ) + (if (jsFreeYoutube) listOf("--extractor-args", "youtube:player_client=visionos") else emptyList()) + listOf(
            "--progress-template", "download:${ProgressTracker.TEMPLATE}",
            "--write-thumbnail", "--convert-thumbnails", "jpg", "--embed-thumbnail",
            "-o", File(workDir, "%(title).120B [%(id)s].%(ext)s").path,
        )
        if (request.format == OutputFormat.MP3) {
            return common + listOf("-f", "bestaudio/best", "-x", "--audio-format", "mp3", "--audio-quality", "0")
        }
        // Prefer resolution over container so a 4K WebM stream can beat a 1080p MP4.
        return common + listOf(
            "-f", videoSelector(request.quality),
            "--format-sort-force", "-S", "res,ext:mp4:m4a",
            "--merge-output-format", "mp4", "--remux-video", "mp4",
        )
    }

    fun resolvePlaylistArgs(): List<String> = listOf(
        "--flat-playlist", "--no-warnings",
        "--print", "playlist:${PlaylistListingParser.LIST_PREFIX}%(title)j|%(playlist_count)s",
        "--print", "${PlaylistListingParser.ENTRY_PREFIX}%(url)j|%(webpage_url)j|%(title)j",
    )

    private fun videoSelector(quality: VideoQuality): String {
        if (quality == VideoQuality.BEST) return "bv*+ba/b"
        val limit = quality.wire
        // Cap the shorter side. Try wide landscape streams first, then portrait or
        // smaller frames. Only use the height alone when width metadata is missing.
        fun capped(stream: String) =
            "$stream[height<=$limit][width>$limit]/$stream[width<=$limit]/$stream[width=?0][height<=?$limit]"
        return "(${capped("bv*")})+ba/${capped("b")}"
    }
}
