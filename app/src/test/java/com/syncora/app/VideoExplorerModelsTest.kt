package com.syncora.app

import com.syncora.app.data.MediaSourceType
import com.syncora.app.data.ParsedMedia
import com.syncora.app.ui.browser.DetectedStream
import com.syncora.app.ui.browser.HideReason
import com.syncora.app.ui.browser.StreamFormat
import com.syncora.app.ui.browser.StreamManifestParser
import com.syncora.app.ui.browser.VideoExplorerRanker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoExplorerModelsTest {

    @Test
    fun parseHlsMaster_extractsAndSortsVariants() {
        val m3u8 = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=1200000,RESOLUTION=854x480
            480p/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=5200000,RESOLUTION=1920x1080
            1080p/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=2800000,RESOLUTION=1280x720
            720p/index.m3u8
        """.trimIndent()
        val variants = StreamManifestParser.parseHlsMaster(m3u8, "https://cdn.example.com/movie/master.m3u8")
        assertEquals(3, variants.size)
        assertEquals("1080p", variants[0].label)
        assertEquals("https://cdn.example.com/movie/1080p/index.m3u8", variants[0].url)
        assertEquals("720p", variants[1].label)
        assertEquals("480p", variants[2].label)
    }

    @Test
    fun parseHlsDuration_flagsShortAdPlaylist() {
        val shortAd = """
            #EXTM3U
            #EXTINF:5.0,
            seg1.ts
            #EXTINF:6.5,
            seg2.ts
        """.trimIndent()
        assertEquals(12, StreamManifestParser.parseHlsMediaDurationSec(shortAd))
    }

    @Test
    fun parseDashMpd_extractsDurationAndVideoRepresentations() {
        val mpd = """
            <MPD mediaPresentationDuration="PT1H2M15S">
              <Period>
                <AdaptationSet mimeType="video/mp4">
                  <Representation id="1" width="1280" height="720" bandwidth="2500000"></Representation>
                  <Representation id="2" width="1920" height="1080" bandwidth="5000000"></Representation>
                </AdaptationSet>
                <AdaptationSet mimeType="audio/mp4">
                  <Representation id="a1" bandwidth="128000" mimeType="audio/mp4"></Representation>
                </AdaptationSet>
              </Period>
            </MPD>
        """.trimIndent()
        val summary = StreamManifestParser.parseDashMpd(mpd, "https://cdn.example.com/dash/manifest.mpd")
        assertEquals(3735, summary.durationSec)
        assertEquals(2, summary.variants.size)
        assertEquals("1080p", summary.variants[0].label)
    }

    @Test
    fun ranker_autoHidesShortClipsAndTinyFilesAndFoldsVariantsIntoMainCard() {
        val masterUrl = "https://cdn.example.com/ep1/master.m3u8"
        val variantUrl = "https://cdn.example.com/ep1/720p/index.m3u8"
        val master = DetectedStream(
            media = ParsedMedia(masterUrl, MediaSourceType.HLS, "", "Episode 1"),
            quality = "MASTER",
            host = "cdn.example.com",
            sourceTag = "HLS",
            score = 140,
            durationSec = 1440,
            variants = StreamManifestParser.parseHlsMaster(
                "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=2800000,RESOLUTION=1280x720\n720p/index.m3u8",
                masterUrl
            )
        )
        val childVariant = DetectedStream(
            media = ParsedMedia(variantUrl, MediaSourceType.HLS, "", "Episode 1"),
            quality = "720p",
            host = "cdn.example.com",
            sourceTag = "HLS",
            score = 110
        )
        val shortClip = DetectedStream(
            media = ParsedMedia("https://cdn.example.com/clips/intro.mp4", MediaSourceType.DIRECT, "", "Intro"),
            quality = "MP4",
            host = "cdn.example.com",
            sourceTag = "DEEP",
            score = 70,
            durationSec = 9
        )
        val tinyPreview = DetectedStream(
            media = ParsedMedia("https://cdn.example.com/hover/thumb.mp4", MediaSourceType.DIRECT, "", "Thumb"),
            quality = "MP4",
            host = "cdn.example.com",
            sourceTag = "DEEP",
            score = 70,
            contentLengthBytes = 120_000L
        )
        val dashMain = DetectedStream(
            media = ParsedMedia("https://cdn.example.com/show/stream.mpd", MediaSourceType.DIRECT, "", "Dash Show"),
            quality = "DASH",
            host = "cdn.example.com",
            sourceTag = "DASH",
            score = 120,
            durationSec = 900
        )

        val snapshot = VideoExplorerRanker.buildGroups(listOf(tinyPreview, shortClip, childVariant, dashMain, master))
        assertEquals(2, snapshot.mainVideos.size)
        assertTrue(snapshot.mainVideos[0].isMainCandidate)
        assertEquals(StreamFormat.HLS, snapshot.mainVideos[0].format)
        assertEquals(masterUrl, snapshot.mainVideos[0].primary.media.normalizedUrl)
        assertEquals(StreamFormat.DASH, snapshot.mainVideos[1].format)

        assertEquals(2, snapshot.hiddenVideos.size)
        assertTrue(snapshot.hiddenVideos.any { it.hideReason == HideReason.SHORT_CLIP })
        assertTrue(snapshot.hiddenVideos.any { it.hideReason == HideReason.AD_OR_PREVIEW || it.hideReason == HideReason.SMALL_FILE })
    }
}
