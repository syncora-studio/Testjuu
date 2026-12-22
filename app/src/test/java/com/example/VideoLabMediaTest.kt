package com.example

import com.example.data.MediaSourceType
import com.example.data.MediaUrlParser
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VideoLabMediaTest {
    private val lab = "https://syncora-studio.github.io/syncora/lab/media"

    @Test
    fun `lab MP4 clips are recognized as direct videos`() {
        listOf("test-a.mp4", "test-b.mp4").forEach { name ->
            val media = MediaUrlParser.parse("$lab/$name").getOrThrow()
            assertEquals(MediaSourceType.DIRECT, media.type)
            assertEquals("$lab/$name", media.normalizedUrl)
        }
    }

    @Test
    fun `lab playlist is recognized as HLS`() {
        val media = MediaUrlParser.parse("$lab/test.m3u8").getOrThrow()
        assertEquals(MediaSourceType.HLS, media.type)
    }
}
