package dev.phonethis.jobs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PastedLinkTest {
    @Test fun trimsOnlyOuterWhitespaceAndPreservesQueryAndFormat() {
        val url = "https://example.org/media?name=a%20b&part=2#time"
        for (quality in VideoQuality.entries) {
            assertEquals(
                DownloadRequest(url, OutputFormat.MP4, quality, playlist = true),
                pastedLink("  $url\n", OutputFormat.MP4, quality, playlist = true),
            )
            assertEquals(
                DownloadRequest(url, OutputFormat.MP3, VideoQuality.BEST),
                pastedLink(url, OutputFormat.MP3, quality, playlist = false),
            )
        }
    }

    @Test fun acceptsTheExactLimitAndRejectsLongerLinksWithoutTruncating() {
        val url = "https://example.org/".padEnd(2048, 'a')
        assertEquals(url, pastedLink(url, OutputFormat.MP4, VideoQuality.BEST, false)?.url)
        assertNull(pastedLink(url + "b", OutputFormat.MP4, VideoQuality.BEST, false))
    }

    @Test fun acceptsOnlyOnePublicWebsiteUrl() {
        for (bad in listOf(
            "", " ", "just text", "file:///tmp/video", "content://files/1", "javascript:alert(1)",
            "https://localhost/file", "http://192.168.1.1/path", "https://printer.local/video",
            "https://user:password@example.org", "https://example.org\nhttps://example.org/other",
            "https://example.org/" + "a".repeat(2048),
        )) {
            assertNull(bad, pastedLink(bad, OutputFormat.MP4, VideoQuality.BEST, playlist = false))
        }
    }
}
