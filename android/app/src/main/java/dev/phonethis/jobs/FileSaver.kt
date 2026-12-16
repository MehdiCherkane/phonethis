package dev.phonethis.jobs

import java.io.File

interface FileSaver {
    suspend fun save(source: File, format: OutputFormat): SavedFile
}
