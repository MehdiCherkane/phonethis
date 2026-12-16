package dev.phonethis.jobs

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.system.Os
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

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
            val audio = saver.save(mp3, OutputFormat.MP3)
            val video = saver.save(mp4, OutputFormat.MP4)
            assertEquals("s2p-$stamp.mp3", audio.name)
            assertEquals("s2p-$stamp.mp4", video.name)
            val audioRow = findRow(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), audio.name, "Music/PhoneThis", "audio/mpeg")
            val videoRow = findRow(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), video.name, "Movies/PhoneThis", "video/mp4")
            assertEquals(audioRow, Uri.parse(audio.uri))
            assertEquals(videoRow, Uri.parse(video.uri))
            savedUris += audioRow
            savedUris += videoRow
        } finally {
            savedUris.forEach { context.contentResolver.delete(it, null, null) }
            mp3.delete()
            mp4.delete()
        }
    }

    @Test fun cancellationDuringPublishDeletesPendingRow() = runBlocking {
        val saver = MediaStoreSaver(context)
        val name = "cancel-${System.nanoTime()}.mp3"
        val fifo = File(context.cacheDir, name)
        Os.mkfifo(fifo.path, 384) // 0600
        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val dataWritten = CountDownLatch(1)
        val releaseWriter = CountDownLatch(1)
        val writer = Thread {
            FileOutputStream(fifo).use { out ->
                out.write(byteArrayOf(1, 2, 3, 4))
                out.flush()
                dataWritten.countDown()
                releaseWriter.await(10, TimeUnit.SECONDS)
            }
        }.apply { start() }
        val job = launch(Dispatchers.IO) {
            try {
                saver.save(fifo, OutputFormat.MP3)
                error("save should have been cancelled")
            } catch (_: CancellationException) {
                // expected
            }
        }
        try {
            assertTrue("writer did not hand off data", dataWritten.await(10, TimeUnit.SECONDS))
            job.cancel()
            releaseWriter.countDown()
            writer.join(10_000)
            job.join()
            assertEquals(0, countRows(collection, name))
        } finally {
            releaseWriter.countDown()
            fifo.delete()
            context.contentResolver.delete(collection, "${MediaStore.MediaColumns.DISPLAY_NAME}=?", arrayOf(name))
        }
    }

    private fun countRows(collection: Uri, displayName: String): Int =
        context.contentResolver.query(
            collection,
            arrayOf(MediaStore.MediaColumns._ID),
            "${MediaStore.MediaColumns.DISPLAY_NAME}=?",
            arrayOf(displayName),
            null,
        )?.use { it.count } ?: 0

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
