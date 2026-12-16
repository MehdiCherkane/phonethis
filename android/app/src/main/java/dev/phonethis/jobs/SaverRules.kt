package dev.phonethis.jobs

object SaverRules {
    fun relativePath(format: OutputFormat): String = when (format) {
        OutputFormat.MP3 -> "Music/PhoneThis"
        OutputFormat.MP4 -> "Movies/PhoneThis"
    }

    fun mimeTypeFor(fileName: String, format: OutputFormat): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "mp4", "m4v" -> "video/mp4"
            "webm" -> "video/webm"
            "mkv" -> "video/x-matroska"
            "mov" -> "video/quicktime"
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "opus", "ogg", "oga" -> "audio/ogg"
            "flac" -> "audio/flac"
            "wav" -> "audio/wav"
            "aac" -> "audio/aac"
            else -> if (format == OutputFormat.MP3) "audio/mpeg" else "video/mp4"
        }
    }
}
