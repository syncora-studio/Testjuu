package com.example

import com.example.data.MediaSourceType
import com.example.data.MediaUrlParser
import com.example.data.VoiceCallManager
import com.example.data.formatDriftMs
import com.example.data.formatTimecode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MediaUrlParserTest {

    @Test
    fun `extractYoutubeId handles standard watch short live embed and raw id`() {
        assertEquals("fO9e9jnhYK8", MediaUrlParser.extractYoutubeId("fO9e9jnhYK8"))
        assertEquals("fO9e9jnhYK8", MediaUrlParser.extractYoutubeId("https://www.youtube.com/watch?v=fO9e9jnhYK8&t=12"))
        assertEquals("fO9e9jnhYK8", MediaUrlParser.extractYoutubeId("https://youtu.be/fO9e9jnhYK8?si=abc123"))
        assertEquals("fO9e9jnhYK8", MediaUrlParser.extractYoutubeId("https://www.youtube.com/shorts/fO9e9jnhYK8"))
        assertEquals("fO9e9jnhYK8", MediaUrlParser.extractYoutubeId("https://www.youtube.com/live/fO9e9jnhYK8"))
        assertEquals("fO9e9jnhYK8", MediaUrlParser.extractYoutubeId("https://www.youtube.com/embed/fO9e9jnhYK8"))
        assertNull(MediaUrlParser.extractYoutubeId("https://example.com/video.mp4"))
    }

    @Test
    fun `parse classifies youtube hls and direct mp4`() {
        val yt = MediaUrlParser.parse("https://youtu.be/fO9e9jnhYK8").getOrThrow()
        assertEquals(MediaSourceType.YOUTUBE, yt.type)
        assertEquals("fO9e9jnhYK8", yt.youtubeId)
        assertEquals("https://www.youtube.com/watch?v=fO9e9jnhYK8", yt.normalizedUrl)

        val hls = MediaUrlParser.parse("https://cdn.example.com/stream/master.m3u8?token=xyz").getOrThrow()
        assertEquals(MediaSourceType.HLS, hls.type)
        assertTrue(hls.normalizedUrl.contains("token=xyz"))

        val mp4 = MediaUrlParser.parse("https://cdn.example.com/videos/Sintel_Trailer.mp4").getOrThrow()
        assertEquals(MediaSourceType.DIRECT, mp4.type)
        assertEquals("Sintel Trailer", mp4.suggestedTitle)
    }

    @Test
    fun `parse strips tracking params while preserving playback params`() {
        val parsed = MediaUrlParser.parse(
            "https://cdn.example.com/clip.mp4?utm_source=x&fbclid=123&gclid=456&quality=1080p&mc_eid=9"
        ).getOrThrow()
        assertFalse(parsed.normalizedUrl.contains("utm_source"))
        assertFalse(parsed.normalizedUrl.contains("fbclid"))
        assertFalse(parsed.normalizedUrl.contains("gclid"))
        assertFalse(parsed.normalizedUrl.contains("mc_eid"))
        assertTrue(parsed.normalizedUrl.contains("quality=1080p"))
    }

    @Test
    fun `parse rejects blank unsafe scheme and blocked ad hosts`() {
        assertTrue(MediaUrlParser.parse("   ").isFailure)
        assertTrue(MediaUrlParser.parse("javascript:alert(1)").isFailure)
        assertTrue(MediaUrlParser.parse("file:///sdcard/movie.mp4").isFailure)
        assertTrue(MediaUrlParser.parse("https://ads.doubleclick.net/video.mp4").isFailure)
        assertTrue(MediaUrlParser.parse("https://popads.net/stream.m3u8").isFailure)
    }

    @Test
    fun `isBlockedAdHost enforces exact or dot-prefixed domain matching`() {
        assertTrue(MediaUrlParser.isBlockedAdHost("doubleclick.net"))
        assertTrue(MediaUrlParser.isBlockedAdHost("googleads.g.doubleclick.net"))
        assertTrue(MediaUrlParser.isBlockedAdHost("ADS.YOUTUBE.COM"))
        assertFalse(MediaUrlParser.isBlockedAdHost("notdoubleclick.net"))
        assertFalse(MediaUrlParser.isBlockedAdHost("www.youtube.com"))
    }

    @Test
    fun `timecode and drift formatting cover edge values`() {
        assertEquals("00:00", formatTimecode(-500L))
        assertEquals("01:05", formatTimecode(65_000L))
        assertEquals("01:05.4", formatTimecode(65_400L, includeTenths = true))
        assertEquals("01:02:03", formatTimecode(3_723_000L))

        assertEquals("+0ms", formatDriftMs(0L))
        assertEquals("+250ms", formatDriftMs(250L))
        assertEquals("-120ms", formatDriftMs(-120L))
        assertEquals("+1.50s", formatDriftMs(1_500L))
        assertEquals("-2.25s", formatDriftMs(-2_250L))
        assertEquals("+100.00s", formatDriftMs(500_000L))
        assertEquals("-100.00s", formatDriftMs(-500_000L))
    }

    @Test
    fun `parseTurnUrls keeps only unique valid turn and turns uris`() {
        assertTrue(VoiceCallManager.parseTurnUrls("").isEmpty())
        assertTrue(VoiceCallManager.parseTurnUrls("  ,  ").isEmpty())
        val urls = VoiceCallManager.parseTurnUrls(
            "turns:turn.example.com:5349?transport=tcp, http://bad.example.com, turn:turn.example.com:3478, turns:turn.example.com:5349?transport=tcp"
        )
        assertEquals(
            listOf(
                "turns:turn.example.com:5349?transport=tcp",
                "turn:turn.example.com:3478"
            ),
            urls
        )
    }

    @Test
    fun `detects php query param mp4 and hls streams without false positives`() {
        val phpMp4 = "https://www.ccdko80.com/get_video.php?videos=c11/EP1.mp4"
        assertTrue(MediaUrlParser.isDirectVideoStreamUrl(phpMp4))
        val parsedMp4 = MediaUrlParser.parse(phpMp4).getOrThrow()
        assertEquals(MediaSourceType.DIRECT, parsedMp4.type)
        assertEquals("EP1", parsedMp4.suggestedTitle)

        val phpHls = "https://cdn.example.com/get.php?src=live/master.m3u8&token=abc"
        assertTrue(MediaUrlParser.isDirectVideoStreamUrl(phpHls))
        val parsedHls = MediaUrlParser.parse(phpHls).getOrThrow()
        assertEquals(MediaSourceType.HLS, parsedHls.type)
        assertEquals("master", parsedHls.suggestedTitle)

        // Ensure query-string image params and words like "devastation" are not falsely dropped
        assertTrue(MediaUrlParser.isDirectVideoStreamUrl("https://cdn.example.com/clip.mp4?poster=thumb.jpg"))
        assertTrue(MediaUrlParser.isDirectVideoStreamUrl("https://cdn.example.com/devastation.mp4"))
        assertFalse(MediaUrlParser.isDirectVideoStreamUrl("https://cdn.example.com/ads/vast.xml"))
        assertFalse(MediaUrlParser.isDirectVideoStreamUrl("https://cdn.example.com/seg_001.ts"))
        assertFalse(MediaUrlParser.isDirectVideoStreamUrl("https://cdn.example.com/seg_001.m4s"))

        // Ensure generic pages with "play" or "stream" in path are NOT falsely flagged
        assertFalse(MediaUrlParser.isDirectVideoStreamUrl("https://example.com/play"))
        assertFalse(MediaUrlParser.isDirectVideoStreamUrl("https://example.com/stream-list"))
        assertFalse(MediaUrlParser.isDirectVideoStreamUrl("https://example.com/googleplay/store"))

        // URL-encoded proxy links and additional PHP video endpoints
        assertTrue(MediaUrlParser.isDirectVideoStreamUrl("https://proxy.example.com/fetch?url=https%3A%2F%2Fcdn.site%2Fmaster.m3u8%3Ftoken%3D123"))
        assertTrue(MediaUrlParser.isDirectVideoStreamUrl("https://cdn.example.com/play.php?id=991"))
        assertTrue(MediaUrlParser.isDirectVideoStreamUrl("https://cdn.example.com/get_video.php?videos=ep1.mp4&thumb=cover.jpg"))
        assertTrue(MediaUrlParser.isDirectVideoStreamUrl("https://cdn.example.com/movie.mkv"))

        // Multi-server watch pages (HTML) must NOT be misclassified as raw MP4 streams, while their embeds ARE detected
        assertFalse(MediaUrlParser.isDirectVideoStreamUrl("https://dramacafe-tv1.click/watch.php?vid=a8c521110"))
        assertTrue(MediaUrlParser.isKnownVideoEmbedUrl("https://vidhidevip.com/v/abc123"))
        assertTrue(MediaUrlParser.isKnownVideoEmbedUrl("https://some-cdn.xyz/embed-abc123.html"))
        assertFalse(MediaUrlParser.isKnownVideoEmbedUrl("https://popads.net/embed-123.html"))
    }
}
