package dev.phonethis.jobs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class YtDlpOptionsTest {
    private val workDir = File("/tmp/phonethis/job-7")
    private val template = File(workDir, "%(title).120B [%(id)s].%(ext)s").path
    private val progressTemplate =
        "download:PT_PROGRESS|%(progress.downloaded_bytes)s|%(progress.total_bytes)s|%(progress.total_bytes_estimate)s|" +
            "%(progress.fragment_index)s|%(progress.fragment_count)s|%(progress.speed)s|%(progress.eta)s"

    private fun common() = listOf(
        "--no-playlist", "--no-mtime", "--newline",
        "--concurrent-fragments", "8",
        "--extractor-args", "youtube:player_client=visionos",
        "--progress-template", progressTemplate,
        "--write-thumbnail", "--convert-thumbnails", "jpg", "--embed-thumbnail",
        "-o", template,
    )

    @Test fun mp3UsesBestAudioAndExtractsAtV0() {
        val args = YtDlpOptions.build(DownloadRequest("https://x.test/a", OutputFormat.MP3, VideoQuality.BEST), workDir)
        assertEquals(common() + listOf("-f", "bestaudio/best", "-x", "--audio-format", "mp3", "--audio-quality", "0"), args)
    }

    @Test fun fallbackOmitsJsFreeClientArg() {
        val args = YtDlpOptions.build(
            DownloadRequest("https://x.test/a", OutputFormat.MP3, VideoQuality.BEST),
            workDir,
            jsFreeYoutube = false,
        )
        assertEquals(common().filterNot { it == "--extractor-args" || it == "youtube:player_client=visionos" } +
            listOf("-f", "bestaudio/best", "-x", "--audio-format", "mp3", "--audio-quality", "0"), args)
    }

    @Test fun mp4BestPrefersMp4StreamsAndMergesIntoMp4() {
        val args = YtDlpOptions.build(DownloadRequest("https://x.test/v", OutputFormat.MP4, VideoQuality.BEST), workDir)
        assertEquals(common() + listOf("-f", "bestvideo[ext=mp4]+bestaudio[ext=m4a]/best[ext=mp4]/best", "--merge-output-format", "mp4"), args)
    }

    @Test fun mp4CapsHeightFor1080And720() {
        val args1080 = YtDlpOptions.build(DownloadRequest("https://x.test/v", OutputFormat.MP4, VideoQuality.P1080), workDir)
        assertTrue(args1080.contains("bestvideo[height<=1080][ext=mp4]+bestaudio[ext=m4a]/best[height<=1080][ext=mp4]/best[height<=1080]/best"))
        val args720 = YtDlpOptions.build(DownloadRequest("https://x.test/v", OutputFormat.MP4, VideoQuality.P720), workDir)
        assertTrue(args720.contains("bestvideo[height<=720][ext=mp4]+bestaudio[ext=m4a]/best[height<=720][ext=mp4]/best[height<=720]/best"))
        assertFalse(args720.contains("1080"))
    }

    @Test fun resolvePlaylistArgsUseFlatJsonEncodedTitleAndEntries() {
        assertEquals(
            listOf(
                "--flat-playlist", "--no-warnings",
                "--print", "playlist:PT_LIST|%(title)j|%(playlist_count)s",
                "--print", "PT_ENTRY|%(url)j|%(webpage_url)j|%(title)j",
            ),
            YtDlpOptions.resolvePlaylistArgs(),
        )
    }
}
