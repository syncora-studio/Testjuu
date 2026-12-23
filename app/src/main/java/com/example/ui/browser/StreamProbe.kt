package com.example.ui.browser

import android.webkit.CookieManager
import com.example.data.MediaSourceType
import com.example.data.MediaUrlParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Collections
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

data class SniffedMediaResult(
    val url: String,
    val type: MediaSourceType,
    val qualityHint: String,
    val contentLengthBytes: Long
)

/**
 * Network-level stream sniffer inspired by 1DM / Web Video Caster / BrowserHere.
 * Detects extensionless signed CDN URLs and disguised HLS playlists (.txt/.jpg/.bin)
 * by probing response Content-Type and the first bytes (#EXTM3U, MP4 ftyp, WebM EBML)
 * using the WebView's live Cookie, Referer, and User-Agent headers.
 */
object StreamProbe {

    private const val MAX_PROBES_PER_PAGE = 24
    private const val MIN_VIDEO_BYTES = 64 * 1024L // skip tiny ad bumpers/spinners

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(3, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val probedUrls: MutableSet<String> =
        Collections.synchronizedSet(mutableSetOf())
    private val pageProbeCount = AtomicInteger(0)

    fun resetPage() {
        probedUrls.clear()
        pageProbeCount.set(0)
    }

    /**
     * Quick heuristic deciding whether an intercepted WebView request deserves a lightweight
     * 1KB Range probe (catches extensionless streams and disguised playlists without hurting RAM/data).
     */
    fun shouldProbeRequest(
        url: String,
        headers: Map<String, String>?
    ): Boolean {
        if (!url.startsWith("http", ignoreCase = true)) return false
        if (url.length > 2048) return false
        if (MediaUrlParser.isVideoNoiseOrAd(url)) return false
        val host = runCatching { android.net.Uri.parse(url).host.orEmpty() }.getOrDefault("")
        if (host.isEmpty() || MediaUrlParser.isBlockedAdHost(host)) return false
        if (host.lowercase(Locale.ROOT).endsWith("googlevideo.com")) return false

        val lower = url.lowercase(Locale.ROOT)
        // Skip obvious non-media static assets
        val pathOnly = lower.substringBefore('?')
        if (pathOnly.endsWith(".woff") || pathOnly.endsWith(".ttf") ||
            pathOnly.endsWith(".ico") || pathOnly.endsWith(".json") && !pathOnly.contains("master") ||
            pathOnly.endsWith(".html") || pathOnly.endsWith(".htm") || pathOnly.endsWith(".xml") ||
            pathOnly.endsWith(".ts") || pathOnly.endsWith(".m4s")
        ) {
            return false
        }

        val hasRange = headers?.entries?.any { it.key.equals("Range", ignoreCase = true) } == true
        val accept = headers?.entries?.firstOrNull { it.key.equals("Accept", ignoreCase = true) }?.value.orEmpty().lowercase(Locale.ROOT)
        val mediaAccept = accept.contains("video/") || accept.contains("mpegurl") || accept.contains("dash+xml")
        val pathHint = lower.contains("/stream") || lower.contains("/play") ||
            lower.contains("/hls") || lower.contains("/dash") || lower.contains("/manifest") ||
            lower.contains("playlist") || lower.contains("master.") || lower.contains("index-") ||
            lower.contains("mime=video") || lower.contains("videoplayback") ||
            lower.contains("get_video") || lower.contains("videos=") ||
            pathOnly.endsWith("video.php") || pathOnly.endsWith("stream.php") ||
            pathOnly.endsWith("file.php") || pathOnly.endsWith("dl.php")

        return hasRange || mediaAccept || pathHint
    }

    suspend fun probe(
        url: String,
        referer: String,
        userAgent: String
    ): SniffedMediaResult? = withContext(Dispatchers.IO) {
        if (pageProbeCount.get() >= MAX_PROBES_PER_PAGE) return@withContext null
        if (!probedUrls.add(url)) return@withContext null
        pageProbeCount.incrementAndGet()

        val cookie = runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull().orEmpty()
        val reqBuilder = Request.Builder()
            .url(url)
            .header("Range", "bytes=0-1023")
            .header("Accept", "*/*")
        if (userAgent.isNotBlank()) reqBuilder.header("User-Agent", userAgent)
        if (referer.startsWith("http", ignoreCase = true)) reqBuilder.header("Referer", referer)
        if (cookie.isNotBlank()) reqBuilder.header("Cookie", cookie)

        try {
            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful && resp.code != 206) return@withContext null
                val contentType = resp.header("Content-Type").orEmpty().lowercase(Locale.ROOT)
                val contentRange = resp.header("Content-Range")
                val hasFullTotal = !contentRange.isNullOrBlank() && !contentRange.trim().endsWith("/*")
                val totalBytes = parseTotalLength(
                    contentRange,
                    if (resp.code == 206 && !hasFullTotal) null else resp.header("Content-Length")
                )
                val peekBytes = ByteArray(512)
                val readCount = resp.body?.byteStream()?.read(peekBytes) ?: 0
                val headText = if (readCount > 0) {
                    String(peekBytes, 0, readCount, Charsets.UTF_8)
                } else ""

                // 1) HLS playlist detection (catches disguised .txt / .jpg / .bin playlists!)
                if (contentType.contains("mpegurl") ||
                    contentType.contains("x-mpegurl") ||
                    headText.trimStart().startsWith("#EXTM3U")
                ) {
                    val quality = if (headText.contains("EXT-X-STREAM-INF")) "MASTER" else "HLS"
                    return@withContext SniffedMediaResult(
                        url = url,
                        type = MediaSourceType.HLS,
                        qualityHint = quality,
                        contentLengthBytes = totalBytes
                    )
                }

                // 2) DASH manifest detection
                if (contentType.contains("dash+xml") || headText.contains("<MPD", ignoreCase = true)) {
                    return@withContext SniffedMediaResult(
                        url = url,
                        type = MediaSourceType.DIRECT,
                        qualityHint = "DASH",
                        contentLengthBytes = totalBytes
                    )
                }

                // 3) Direct video Content-Type or magic bytes (MP4 ftyp / WebM EBML)
                val isMp4Magic = readCount >= 8 &&
                    peekBytes[4] == 'f'.code.toByte() &&
                    peekBytes[5] == 't'.code.toByte() &&
                    peekBytes[6] == 'y'.code.toByte() &&
                    peekBytes[7] == 'p'.code.toByte()
                val isWebmMagic = readCount >= 4 &&
                    peekBytes[0] == 0x1A.toByte() &&
                    peekBytes[1] == 0x45.toByte() &&
                    peekBytes[2] == 0xDF.toByte() &&
                    peekBytes[3] == 0xA3.toByte()

                if (contentType.startsWith("video/") || isMp4Magic || isWebmMagic) {
                    if (totalBytes in 1L until MIN_VIDEO_BYTES) return@withContext null
                    val badge = when {
                        contentType.contains("webm") || isWebmMagic -> "WEBM"
                        totalBytes >= 150L * 1024 * 1024 -> "HD MP4"
                        else -> MediaUrlParser.inferQualityBadge(url, MediaSourceType.DIRECT)
                    }
                    return@withContext SniffedMediaResult(
                        url = url,
                        type = MediaSourceType.DIRECT,
                        qualityHint = badge,
                        contentLengthBytes = totalBytes
                    )
                }
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun parseTotalLength(contentRange: String?, contentLength: String?): Long {
        if (!contentRange.isNullOrBlank()) {
            val total = contentRange.substringAfter('/', "").trim().toLongOrNull()
            if (total != null && total > 0L) return total
        }
        return contentLength?.trim()?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
    }
}
