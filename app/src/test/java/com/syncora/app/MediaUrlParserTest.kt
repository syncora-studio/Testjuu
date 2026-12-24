package com.syncora.app

import com.syncora.app.data.MediaSourceType
import com.syncora.app.data.MediaUrlParser
import com.syncora.app.data.VoiceCallManager
import com.syncora.app.data.formatDriftMs
import com.syncora.app.data.formatTimecode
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

    @Test
    fun `recognizes vkvideo and similar watch clip reel and embed platforms without false positives`() {
        val supportedPages = listOf(
            "https://vkvideo.ru/video787385537_456272083",
            "https://vkvideo.ru/video-123456_7890123?list=abc",
            "https://m.vkvideo.ru/clip-12345_67890",
            "https://vkvideo.ru/playlist/-12345_67890/video-12345_11111",
            "https://vk.com/video787385537_456272083",
            "https://vk.com/video_ext.php?oid=-12345&id=67890&hash=deadbeef",
            "https://vk.com/feed?z=video-12345_67890",
            "https://vk.ru/video-111_222",
            "https://ok.ru/video/1234567890",
            "https://ok.ru/videoembed/1234567890",
            "https://ok.ru/live/1234567890",
            "https://odnoklassniki.ru/video/1234567890",
            "https://my.mail.ru/mail/user/video/123/456.html",
            "https://video.mail.ru/video/embed/12345",
            "https://rutube.ru/video/abcdef1234567890/",
            "https://rutube.ru/play/embed/12345678/",
            "https://rutube.ru/shorts/abcdef1234567890/",
            "https://video.sibnet.ru/shell.php?videoid=123456",
            "https://video.sibnet.ru/video123456",
            "https://vimeo.com/123456789",
            "https://player.vimeo.com/video/123456789",
            "https://www.dailymotion.com/video/x8abcde",
            "https://dai.ly/x8abcde",
            "https://streamable.com/abc123",
            "https://streamable.com/e/abc123",
            "https://www.twitch.tv/videos/123456789",
            "https://clips.twitch.tv/FunClipSlug",
            "https://kick.com/video/abcd-1234-efgh",
            "https://archive.org/details/big_buck_bunny",
            "https://archive.org/embed/big_buck_bunny",
            "https://rumble.com/v123abc-my-video.html",
            "https://rumble.com/embed/v123abc/",
            "https://www.bitchute.com/video/AbCdEf12345/",
            "https://www.bilibili.com/video/BV1xx411c7mD/",
            "https://b23.tv/ab12CD",
            "https://www.nicovideo.jp/watch/sm9",
            "https://nico.ms/sm9",
            "https://odysee.com/@channel:a/video-title:b",
            "https://www.loom.com/share/0123456789abcdef",
            "https://coub.com/view/abc12",
            "https://fast.wistia.net/embed/iframe/abc123",
            "https://drive.google.com/file/d/1AbCdEfGhIjK/view",
            "https://www.facebook.com/watch/?v=1234567890",
            "https://fb.watch/abc123XYZ/",
            "https://www.facebook.com/reel/1234567890",
            "https://www.tiktok.com/@creator/video/7123456789012345678",
            "https://vm.tiktok.com/ZM123456/",
            "https://www.instagram.com/reel/C1234567890/",
            "https://pixeldrain.com/u/abc123",
            "https://gofile.io/d/abc123",
            "https://krakenfiles.com/view/abc123/file.html",
            "https://dood.to/d/abc123",
            "https://filemoon.sx/e/abc123",
            "https://vidhidevip.com/v/abc123",
            "https://mixdrop.ag/f/abc123",
            "https://voe.sx/abcdef1234",
            "https://streamwish.to/e/abc123"
        )
        for (url in supportedPages) {
            assertTrue("Expected embed/watch detection for: $url", MediaUrlParser.isKnownVideoEmbedUrl(url))
            assertFalse("Expected HTML watch/embed page NOT to be flagged as direct raw stream: $url", MediaUrlParser.isDirectVideoStreamUrl(url))
            assertTrue("Expected detectSupportedPageMedia to return non-null for: $url", MediaUrlParser.detectSupportedPageMedia(url, "Test Video - VK Video") != null)
        }

        // Negative cases: non-video pages, marketing routes, and ad domains must remain false
        val rejectedPages = listOf(
            "https://popads.net/embed-123.html",
            "https://doubleclick.net/video/123",
            "https://example.com/blog/my-video-post",
            "https://vkvideo.ru/",
            "https://vk.com/feed",
            "https://streamable.com/pricing",
            "https://streamable.com/login",
            "https://www.facebook.com/watch/",
            "https://dood.to/about.html",
            "https://myfooddood.com/v/recipe"
        )
        for (url in rejectedPages) {
            assertFalse("Expected NOT to match: $url", MediaUrlParser.isKnownVideoEmbedUrl(url))
        }
    }

    @Test
    fun `parses and canonicalizes mega nz urls and iframe snippets while preserving decryption fragment`() {
        val megaFile = "https://mega.nz/file/ZMBUVKTK#XGoF3c_Uw8aFlNMyQkK6rND5TR3Q3noogT-m3tJnw9g"
        val expectedEmbed = "https://mega.nz/embed/ZMBUVKTK#XGoF3c_Uw8aFlNMyQkK6rND5TR3Q3noogT-m3tJnw9g"
        assertTrue(MediaUrlParser.isKnownVideoEmbedUrl(megaFile))
        assertFalse(MediaUrlParser.isDirectVideoStreamUrl(megaFile))

        val parsedMega = MediaUrlParser.parse(megaFile).getOrThrow()
        assertEquals(MediaSourceType.DIRECT, parsedMega.type)
        assertEquals(expectedEmbed, parsedMega.normalizedUrl)

        val iframeSnippet = """<iframe src="https://mega.nz/embed/ZMBUVKTK#XGoF3c_Uw8aFlNMyQkK6rND5TR3Q3noogT-m3tJnw9g" width="640" height="360" frameborder="0" allowfullscreen></iframe>"""
        assertTrue(MediaUrlParser.isKnownVideoEmbedUrl(iframeSnippet))
        val parsedIframe = MediaUrlParser.parse(iframeSnippet).getOrThrow()
        assertEquals(MediaSourceType.DIRECT, parsedIframe.type)
        assertEquals(expectedEmbed, parsedIframe.normalizedUrl)

        val mediafire = "https://www.mediafire.com/file/abcdef12345/movie.mp4/file"
        assertTrue(MediaUrlParser.isKnownVideoEmbedUrl(mediafire))
    }
}

