package com.syncora.app

import android.content.Intent
import com.syncora.app.data.SharedMediaIntentParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SharedMediaIntentParserTest {

    @Test
    fun `parses YouTube share text with surrounding title and tracking params`() {
        val result = SharedMediaIntentParser.parseRaw(
            action = Intent.ACTION_SEND,
            extraText = "Great documentary\nhttps://youtu.be/fO9e9jnhYK8?si=tracking123.",
            extraSubject = "Pyramids Inside Look",
            dataUriString = null,
            mimeType = "text/plain"
        )
        assertNotNull(result)
        assertEquals("https://www.youtube.com/watch?v=fO9e9jnhYK8", result?.url)
        assertEquals("Pyramids Inside Look", result?.title)
        assertNull(result?.errorMessage)
    }

    @Test
    fun `parses external player ACTION_VIEW HLS stream from anime or video app`() {
        val result = SharedMediaIntentParser.parseRaw(
            action = Intent.ACTION_VIEW,
            extraText = null,
            extraSubject = "Episode 1",
            dataUriString = "https://cdn.example.com/anime/ep1/master.m3u8?utm_source=app",
            mimeType = "application/vnd.apple.mpegurl"
        )
        assertNotNull(result)
        assertEquals("https://cdn.example.com/anime/ep1/master.m3u8", result?.url)
        assertEquals("Episode 1", result?.title)
        assertNull(result?.errorMessage)
    }

    @Test
    fun `blocks ad host shared via ACTION_SEND`() {
        val result = SharedMediaIntentParser.parseRaw(
            action = Intent.ACTION_SEND,
            extraText = "https://ads.doubleclick.net/video.mp4",
            extraSubject = null,
            dataUriString = null,
            mimeType = "text/plain"
        )
        assertNotNull(result)
        assertEquals("", result?.url)
        assertNotNull(result?.errorMessage)
    }

    @Test
    fun `flags local content URI with helpful synced room notice`() {
        val result = SharedMediaIntentParser.parseRaw(
            action = Intent.ACTION_VIEW,
            extraText = null,
            extraSubject = "movie.mp4",
            dataUriString = "content://media/external/video/media/42",
            mimeType = "video/mp4"
        )
        assertNotNull(result)
        assertTrue(result?.isLocalContentOnly == true)
        assertNotNull(result?.errorMessage)
    }

    @Test
    fun `ignores unrelated launcher intent`() {
        assertNull(
            SharedMediaIntentParser.parseRaw(
                action = Intent.ACTION_MAIN,
                extraText = null,
                extraSubject = null,
                dataUriString = null,
                mimeType = null
            )
        )
    }
}
