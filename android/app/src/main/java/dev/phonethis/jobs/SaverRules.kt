package dev.phonethis.jobs

import java.io.DataInputStream
import java.io.File

object SaverRules {
    fun relativePath(format: OutputFormat): String = when (format) {
        OutputFormat.MP3 -> "Music/PhoneThis"
        OutputFormat.MP4 -> "Movies/PhoneThis"
    }

    fun mimeTypeFor(fileName: String): String? {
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
            else -> null
        }
    }

    // Catch mislabeled output before publishing it. This is only a container signature check.
    fun verifiedMediaType(file: File): String? {
        if (!OutputFilePicker.usable(file) || file.length() < 12) return null
        val type = mimeTypeFor(file.name) ?: return null
        val bytes = ByteArray(12)
        DataInputStream(file.inputStream()).use { it.readFully(bytes) }
        val header = String(bytes, Charsets.ISO_8859_1)
        val matches = when (type) {
            "video/mp4", "audio/mp4" -> header.startsWith("ftyp", 4)
            "video/quicktime" -> header.substring(4, 8) in setOf("ftyp", "moov", "mdat", "wide")
            "video/webm", "video/x-matroska" -> header.startsWith("\u001a\u0045\u00df\u00a3")
            "audio/mpeg", "audio/aac" -> header.startsWith("ID3") ||
                (bytes[0] == 0xff.toByte() && bytes[1].toInt() and 0xe0 == 0xe0)
            "audio/ogg" -> header.startsWith("OggS")
            "audio/flac" -> header.startsWith("fLaC")
            "audio/wav" -> header.startsWith("RIFF") && header.startsWith("WAVE", 8)
            else -> false
        }
        return type.takeIf { matches }
    }
}
