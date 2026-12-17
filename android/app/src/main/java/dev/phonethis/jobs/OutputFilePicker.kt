package dev.phonethis.jobs

import java.io.File

object OutputFilePicker {
    private val ignoredSuffixes = listOf(
        ".part", ".ytdl", ".temp", ".json", ".description",
        ".jpg", ".jpeg", ".png", ".webp",
    )
    private val thumbnailSuffixes = listOf(".jpg", ".jpeg", ".png", ".webp")

    fun pick(workDir: File): File? =
        workDir.listFiles()
            ?.filter { it.isFile && it.length() > 0 && ignoredSuffixes.none { suffix -> it.name.endsWith(suffix, ignoreCase = true) } }
            ?.maxByOrNull { it.length() }

    fun pickThumbnail(workDir: File): File? =
        workDir.listFiles()
            ?.filter { file ->
                file.isFile && file.length() > 0 &&
                    thumbnailSuffixes.any { suffix -> file.name.endsWith(suffix, ignoreCase = true) }
            }
            ?.maxByOrNull { it.length() }
}
