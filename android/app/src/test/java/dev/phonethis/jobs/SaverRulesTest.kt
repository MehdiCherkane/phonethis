package dev.phonethis.jobs

import org.junit.Assert.assertEquals
import org.junit.Test

class SaverRulesTest {
    @Test fun pathsMatchTheRequestedFormat() {
        assertEquals("Music/PhoneThis", SaverRules.relativePath(OutputFormat.MP3))
        assertEquals("Movies/PhoneThis", SaverRules.relativePath(OutputFormat.MP4))
    }

    @Test fun mimeTypesFollowFinalExtensionWithFallback() {
        assertEquals("audio/mpeg", SaverRules.mimeTypeFor("Song [abc].mp3", OutputFormat.MP3))
        assertEquals("video/mp4", SaverRules.mimeTypeFor("Clip [abc].mp4", OutputFormat.MP4))
        assertEquals("video/webm", SaverRules.mimeTypeFor("Clip [abc].WEBM", OutputFormat.MP4))
        assertEquals("video/x-matroska", SaverRules.mimeTypeFor("Clip.mkv", OutputFormat.MP4))
        assertEquals("audio/mpeg", SaverRules.mimeTypeFor("weird.bin", OutputFormat.MP3))
        assertEquals("video/mp4", SaverRules.mimeTypeFor("weird.bin", OutputFormat.MP4))
    }
}
