package dev.phonethis.jobs

import java.io.File
import java.nio.file.Files

object OutputFilePicker {
    private val thumbnailTypes = setOf("jpg", "jpeg", "png", "webp")
    private val unsafeNames = Regex("[\\p{Cc}\\u202a-\\u202e\\u2066-\\u2069]")

    internal fun usable(file: File): Boolean =
        !Files.isSymbolicLink(file.toPath()) && file.isFile && file.length() > 0 &&
            !file.name.contains(".part-Frag") && !unsafeNames.containsMatchIn(file.name)

    fun pick(workDir: File): File? = workDir.listFiles()
        ?.filter { usable(it) && SaverRules.mimeTypeFor(it.name) != null }
        ?.maxByOrNull { it.length() }

    fun pickThumbnail(workDir: File): File? = workDir.listFiles()
        ?.filter { usable(it) && it.length() <= 8L * 1024 * 1024 && it.extension.lowercase() in thumbnailTypes }
        ?.maxByOrNull { it.length() }
}
