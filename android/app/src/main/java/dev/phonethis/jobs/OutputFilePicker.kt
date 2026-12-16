package dev.phonethis.jobs

import java.io.File

object OutputFilePicker {
    private val ignoredSuffixes = listOf(".part", ".ytdl", ".temp", ".json", ".description")

    fun pick(workDir: File): File? =
        workDir.listFiles()
            ?.filter { it.isFile && it.length() > 0 && ignoredSuffixes.none { s -> it.name.endsWith(s) } }
            ?.maxByOrNull { it.length() }
}
