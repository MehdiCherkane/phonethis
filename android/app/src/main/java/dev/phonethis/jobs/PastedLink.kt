package dev.phonethis.jobs

import dev.phonethis.net.isHttpUrl

internal fun pastedLink(
    text: String,
    format: OutputFormat,
    quality: VideoQuality,
    playlist: Boolean,
): DownloadRequest? {
    val url = text.trim()
    if (!isHttpUrl(url)) return null
    return DownloadRequest(url, format, if (format == OutputFormat.MP3) VideoQuality.BEST else quality, playlist)
}
