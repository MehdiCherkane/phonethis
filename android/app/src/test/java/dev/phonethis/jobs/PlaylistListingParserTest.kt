package dev.phonethis.jobs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaylistListingParserTest {
    @Test fun parsesPlaylistTitleAndEntriesWithPipesAndEscapes() {
        val listing = PlaylistListingParser.parse(
            listOf(
                "[youtube:tab] Extracting URL",
                """PT_ENTRY|"https://www.youtube.com/watch?v=one"|"https://www.youtube.com/watch?v=one"|"Song | Part \"1\" \u00e9"""",
                """PT_ENTRY|NA|"https://www.youtube.com/watch?v=two"|"Song 2"""",
                """PT_LIST|"My | Playlist"|2""",
            ),
        )
        assertEquals("My | Playlist", listing?.title)
        assertEquals(
            listOf(
                PlaylistEntry("https://www.youtube.com/watch?v=one", """Song | Part "1" é"""),
                PlaylistEntry("https://www.youtube.com/watch?v=two", "Song 2"),
            ),
            listing?.entries,
        )
    }

    @Test fun ignoresInvalidEntriesAndKeepsValidOnes() {
        val listing = PlaylistListingParser.parse(
            listOf(
                """PT_ENTRY|NA|NA|"No URL"""",
                """PT_ENTRY|"ftp://example.com/v"|NA|"Wrong scheme"""",
                """PT_ENTRY|"-bad"|NA|"Leading dash"""",
                """PT_ENTRY|"https://example.com/${"a".repeat(2049)}"|NA|"Too long"""",
                """PT_ENTRY|"https://example.com/ok"|NA|NA""",
                """PT_LIST|NA|1""",
            ),
        )
        assertNull(listing?.title)
        assertEquals(listOf(PlaylistEntry("https://example.com/ok", null)), listing?.entries)
    }

    @Test fun returnsNullWhenNoValidEntries() {
        assertNull(PlaylistListingParser.parse(emptyList()))
        assertNull(PlaylistListingParser.parse(listOf("[youtube] Extracting URL", "ERROR: unavailable")))
        assertNull(PlaylistListingParser.parse(listOf("""PT_ENTRY|NA|NA|"Missing"""", """PT_LIST|"Empty"|0""")))
    }
}
