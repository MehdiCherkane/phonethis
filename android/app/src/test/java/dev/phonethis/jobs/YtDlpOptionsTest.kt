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

    @Test fun bestPrioritizesResolutionAndOutputsMp4() {
        val args = YtDlpOptions.build(DownloadRequest("https://x.test/v", OutputFormat.MP4, VideoQuality.BEST), workDir)
        assertEquals(common() + listOf(
            "-f", "bv*+ba/b", "--format-sort-force", "-S", "res,ext:mp4:m4a",
            "--merge-output-format", "mp4", "--remux-video", "mp4",
        ), args)
    }

    @Test fun everyResolutionCapsSeparateAndCombinedStreamsIncludingPortrait() {
        val limits = listOf("2160", "1440", "1080", "720", "480", "360", "240", "144")
        assertEquals(listOf("best") + limits, VideoQuality.entries.map { it.wire })
        for (quality in VideoQuality.entries.drop(1)) {
            val request = DownloadRequest("https://x.test/v", OutputFormat.MP4, quality)
            val limit = quality.wire
            val args = YtDlpOptions.build(request, workDir)
            val selector = args[args.indexOf("-f") + 1]
            for (stream in listOf("bv*", "b")) {
                assertTrue(selector.contains("$stream[height<=$limit][width>$limit]"))
                assertTrue(selector.contains("$stream[width<=$limit]"))
            }
            assertFalse(selector.endsWith("/best") || selector.endsWith("/b"))
            assertTrue(request.label.contains("${limit}p"))
        }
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
