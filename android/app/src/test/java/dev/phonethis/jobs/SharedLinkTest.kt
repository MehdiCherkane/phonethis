package dev.phonethis.jobs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SharedLinkTest {
    @Test fun extractsOneLinkAndKeepsTheTimestampAndQuery() {
        val short = "https://youtu.be/videoID?si=token&t=32"
        val watch = "https://www.youtube.com/watch?v=videoID&list=abc#t=45"
        assertEquals(short, sharedLink(short))
        assertEquals(short, sharedLink(StringBuilder("   $short\n")))
        assertEquals(watch, sharedLink("A shared video — YouTube\n$watch"))
        assertEquals(short, sharedLink("Watch $short on YouTube"))
    }

    @Test fun rejectsMissingAmbiguousOversizedAndNonPublicLinks() {
        for (text in listOf(
            null, "", "Just a title", "content://media/1", "file:///tmp/file", "http://localhost/1",
            "https://127.0.0.1/video", "https://user:pass@example.org", "https://printer.local",
            "https://example.org/1\nhttps://example.org/2", "http://localhost https://example.org/",
            "https://example.org/" + "a".repeat(2048), "a".repeat(8192) + " https://example.org/",
        )) assertNull(sharedLink(text))
    }
}
