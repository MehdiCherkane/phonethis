package dev.phonethis.jobs

import java.io.File

interface DownloadEngine {
    suspend fun prepare()
    suspend fun resolvePlaylist(url: String): PlaylistListing
    suspend fun download(
        request: DownloadRequest,
        workDir: File,
        onProgress: (DownloadProgress) -> Unit,
        onStage: (DownloadStage) -> Unit = {},
    ): File
}
