package dev.phonethis.jobs

import android.content.ContentValues
import android.content.Context
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

class MediaStoreSaver(private val context: Context) : FileSaver {
    override suspend fun save(source: File, format: OutputFormat): SavedFile = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val collection = if (format == OutputFormat.MP3) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, source.name)
            put(MediaStore.MediaColumns.MIME_TYPE, SaverRules.mimeTypeFor(source.name, format))
            put(MediaStore.MediaColumns.RELATIVE_PATH, SaverRules.relativePath(format))
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values) ?: throw IOException("Could not create MediaStore entry")
        try {
            val out = resolver.openOutputStream(uri) ?: throw IOException("Could not open MediaStore output")
            out.use { output -> source.inputStream().use { it.copyTo(output) } }
            currentCoroutineContext().ensureActive()
            val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        SavedFile(uri.toString(), source.name)
    }
}
