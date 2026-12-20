package dev.phonethis.jobs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.nio.file.Files

class OutputFilePickerTest {
    @Test fun skipsNonMediaLinksAndMisleadingFilenames() {
        val dir = Files.createTempDirectory("picker").toFile()
        try {
            val other = File(dir, "recording.mp4.apk").apply { writeBytes(ByteArray(256)) }
            File(dir, "title\u202E.mp4").writeBytes(ByteArray(128))
            Files.createSymbolicLink(File(dir, "shortcut.mp4").toPath(), other.toPath())
            Files.createSymbolicLink(File(dir, "shortcut.jpg").toPath(), other.toPath())
            assertNull(OutputFilePicker.pick(dir))
            assertNull(OutputFilePicker.pickThumbnail(dir))
        } finally { dir.deleteRecursively() }
    }

    @Test fun picksLargestRealFileAndIgnoresYtDlpLeftovers() {
        val dir = Files.createTempDirectory("picker").toFile()
        try {
            File(dir, "video.f137.mp4").writeBytes(ByteArray(10))
            File(dir, "video.mp4").writeBytes(ByteArray(50))
            File(dir, "video.mp4.part").writeBytes(ByteArray(100))
            File(dir, "video.info.json").writeBytes(ByteArray(80))
            File(dir, "video.description").writeBytes(ByteArray(90))
            assertEquals("video.mp4", OutputFilePicker.pick(dir)?.name)
        } finally { dir.deleteRecursively() }
    }

    @Test fun returnsNullWhenOnlyPartialOrEmpty() {
        val dir = Files.createTempDirectory("picker").toFile()
        try {
            assertNull(OutputFilePicker.pick(dir))
            File(dir, "a.mp3.part").writeBytes(ByteArray(5))
            File(dir, "a.mp3.part-Frag12").writeBytes(ByteArray(5))
            File(dir, "b.ytdl").writeBytes(ByteArray(5))
            File(dir, "empty.mp3").writeBytes(ByteArray(0))
            assertNull(OutputFilePicker.pick(dir))
        } finally { dir.deleteRecursively() }
    }

    @Test fun pickIgnoresThumbnailImages() {
        val dir = Files.createTempDirectory("picker").toFile()
        try {
            File(dir, "clip.mp4").writeBytes(ByteArray(50))
            File(dir, "clip.jpg").writeBytes(ByteArray(500))
            File(dir, "clip.webp").writeBytes(ByteArray(800))
            File(dir, "clip.png").writeBytes(ByteArray(900))
            assertEquals("clip.mp4", OutputFilePicker.pick(dir)?.name)
            assertNull(OutputFilePicker.pick(File(dir, "no-media").apply { mkdirs() }))
        } finally { dir.deleteRecursively() }
    }

    @Test fun pickThumbnailPicksLargestUsableImage() {
        val dir = Files.createTempDirectory("picker").toFile()
        try {
            File(dir, "clip.mp4").writeBytes(ByteArray(50))
            File(dir, "empty.jpg").writeBytes(ByteArray(0))
            File(dir, "small.webp").writeBytes(ByteArray(10))
            File(dir, "cover.jpg").writeBytes(ByteArray(40))
            assertEquals("cover.jpg", OutputFilePicker.pickThumbnail(dir)?.name)
            File(dir, "cover.jpg").delete()
            assertEquals("small.webp", OutputFilePicker.pickThumbnail(dir)?.name)
        } finally { dir.deleteRecursively() }
    }

    @Test fun pickThumbnailReturnsNullWithoutImage() {
        val dir = Files.createTempDirectory("picker").toFile()
        try {
            assertNull(OutputFilePicker.pickThumbnail(dir))
            File(dir, "clip.mp4").writeBytes(ByteArray(50))
            assertNull(OutputFilePicker.pickThumbnail(dir))
        } finally { dir.deleteRecursively() }
    }
}
