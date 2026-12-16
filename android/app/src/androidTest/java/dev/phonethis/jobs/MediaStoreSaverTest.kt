package dev.phonethis.jobs

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class MediaStoreSaverTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun savesMp3UnderMusicAndMp4UnderMovies() = runBlocking {
        val saver = MediaStoreSaver(context)
        val stamp = System.nanoTime()
        val mp3 = File(context.cacheDir, "s2p-$stamp.mp3").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val mp4 = File(context.cacheDir, "s2p-$stamp.mp4").apply { writeBytes(byteArrayOf(4, 5, 6, 7)) }
        val savedUris = mutableListOf<Uri>()
        try {
            val audioName = saver.save(mp3, OutputFormat.MP3)
            val videoName = saver.save(mp4, OutputFormat.MP4)
            savedUris += findRow(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), audioName, "Music/PhoneThis", "audio/mpeg")
            savedUris += findRow(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), videoName, "Movies/PhoneThis", "video/mp4")
        } finally {
            savedUris.forEach { context.contentResolver.delete(it, null, null) }
            mp3.delete()
            mp4.delete()
        }
    }

    private fun findRow(collection: Uri, displayName: String, relativePath: String, mime: String): Uri {
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.IS_PENDING,
        )
        context.contentResolver.query(collection, projection, "${MediaStore.MediaColumns.DISPLAY_NAME}=?", arrayOf(displayName), null).use { c ->
            assertNotNull(c)
            val cursor = c!!
            assertEquals(1, cursor.count)
            cursor.moveToFirst()
            val id = cursor.getLong(0)
            assertEquals(relativePath, cursor.getString(1)?.trimEnd('/'))
            assertEquals(mime, cursor.getString(2))
            assertEquals(0, cursor.getInt(3))
            return ContentUris.withAppendedId(collection, id)
        }
    }
}
