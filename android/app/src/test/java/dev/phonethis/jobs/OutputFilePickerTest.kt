package dev.phonethis.jobs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.nio.file.Files

class OutputFilePickerTest {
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
            File(dir, "b.ytdl").writeBytes(ByteArray(5))
            File(dir, "empty.mp3").writeBytes(ByteArray(0))
            assertNull(OutputFilePicker.pick(dir))
        } finally { dir.deleteRecursively() }
    }
}
