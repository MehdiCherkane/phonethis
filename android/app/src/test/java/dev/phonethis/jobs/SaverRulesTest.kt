package dev.phonethis.jobs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.nio.file.Files

class SaverRulesTest {
    @Test fun checksContainerBeforePublishing() {
        val dir = Files.createTempDirectory("media").toFile()
        try {
            val mp4 = File(dir, "video.mp4")
            mp4.writeText("plain text disguised as a download")
            assertNull(SaverRules.verifiedMediaType(mp4))
            mp4.writeBytes(byteArrayOf(0, 0, 0, 24) + "ftypisom".toByteArray())
            assertEquals("video/mp4", SaverRules.verifiedMediaType(mp4))
            val mp3 = File(dir, "music.mp3")
            mp3.writeBytes("ID3".toByteArray() + ByteArray(12))
            assertEquals("audio/mpeg", SaverRules.verifiedMediaType(mp3))
            val webm = File(dir, "video.webm")
            webm.writeBytes(byteArrayOf(0x1a, 0x45, 0xdf.toByte(), 0xa3.toByte()) + ByteArray(12))
            assertEquals("video/webm", SaverRules.verifiedMediaType(webm))
        } finally { dir.deleteRecursively() }
    }

    @Test fun pathsMatchTheRequestedFormat() {
        assertEquals("Music/PhoneThis", SaverRules.relativePath(OutputFormat.MP3))
        assertEquals("Movies/PhoneThis", SaverRules.relativePath(OutputFormat.MP4))
    }

    @Test fun mimeTypesFollowFinalExtensionWithoutGuessing() {
        assertEquals("audio/mpeg", SaverRules.mimeTypeFor("Song [abc].mp3"))
        assertEquals("video/mp4", SaverRules.mimeTypeFor("Clip [abc].mp4"))
        assertEquals("video/webm", SaverRules.mimeTypeFor("Clip [abc].WEBM"))
        assertEquals("video/x-matroska", SaverRules.mimeTypeFor("Clip.mkv"))
        assertNull(SaverRules.mimeTypeFor("weird.bin"))
    }
}
