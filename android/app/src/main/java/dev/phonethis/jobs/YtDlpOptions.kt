package dev.phonethis.jobs

import java.io.File

object YtDlpOptions {
    private const val MP4_BEST = "bestvideo[ext=mp4]+bestaudio[ext=m4a]/best[ext=mp4]/best"

    fun build(request: DownloadRequest, workDir: File, jsFreeYoutube: Boolean = true): List<String> {
        val common = listOf(
            "--no-playlist", "--no-mtime", "--newline",
            "--concurrent-fragments", "8",
        ) + (if (jsFreeYoutube) listOf("--extractor-args", "youtube:player_client=visionos") else emptyList()) + listOf(
            "--progress-template", "download:${ProgressTracker.TEMPLATE}",
            "--write-thumbnail", "--convert-thumbnails", "jpg", "--embed-thumbnail",
            "-o", File(workDir, "%(title).120B [%(id)s].%(ext)s").path,
        )
        return common + when {
            request.format == OutputFormat.MP3 ->
                listOf("-f", "bestaudio/best", "-x", "--audio-format", "mp3", "--audio-quality", "0")
            request.quality == VideoQuality.BEST ->
                listOf("-f", MP4_BEST, "--merge-output-format", "mp4")
            else ->
                listOf("-f", mp4Capped(request.quality.wire), "--merge-output-format", "mp4")
        }
    }

    fun resolvePlaylistArgs(): List<String> = listOf(
        "--flat-playlist", "--no-warnings",
        "--print", "playlist:${PlaylistListingParser.LIST_PREFIX}%(title)j|%(playlist_count)s",
        "--print", "${PlaylistListingParser.ENTRY_PREFIX}%(url)j|%(webpage_url)j|%(title)j",
    )

    private fun mp4Capped(h: String): String =
        "bestvideo[height<=$h][ext=mp4]+bestaudio[ext=m4a]/best[height<=$h][ext=mp4]/best[height<=$h]/best"
}
