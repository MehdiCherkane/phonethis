package dev.phonethis.jobs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DownloadStageTest {
    @Test fun mapsYtDlpLinesToStages() {
        assertEquals(DownloadStage.RESOLVING, DownloadStage.fromLine("[youtube] Extracting URL: https://youtu.be/x"))
        assertEquals(DownloadStage.RESOLVING, DownloadStage.fromLine("[youtube] [jsc:quickjs] Solving JS challenges using quickjs"))
        assertEquals(DownloadStage.PREPARING, DownloadStage.fromLine("[info] Downloading video thumbnail 41 ..."))
        assertEquals(DownloadStage.PREPARING, DownloadStage.fromLine("[ThumbnailsConvertor] Converting thumbnail \"a.webp\" to jpg"))
        assertEquals(DownloadStage.DOWNLOADING, DownloadStage.fromLine("[download] Destination: /tmp/a.webm"))
        assertEquals(DownloadStage.DOWNLOADING, DownloadStage.fromLine("PT_PROGRESS|1024|4096|NA|NA|NA|100|3"))
        assertEquals(DownloadStage.CONVERTING, DownloadStage.fromLine("[ExtractAudio] Destination: /tmp/a.mp3"))
        assertEquals(DownloadStage.MERGING, DownloadStage.fromLine("[Merger] Merging formats into \"/tmp/a.mp4\""))
        assertEquals(DownloadStage.MERGING, DownloadStage.fromLine("[FixupM3u8] Fixing malformed AAC bitstream"))
        assertEquals(DownloadStage.EMBEDDING, DownloadStage.fromLine("[EmbedThumbnail] ffmpeg: Adding thumbnail to \"/tmp/a.mp3\""))
        assertNull(DownloadStage.fromLine("some unrelated warning"))
    }
}
