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

    private const val MAX_PROBES_PER_PAGE = 64
    private const val MIN_VIDEO_BYTES = 32 * 1024L // skip tiny ad bumpers/spinners

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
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
        val host = runCatching { android.net.Uri.parse(url).host.orEmpty() }.getOrDefault("")
        if (host.isEmpty() || MediaUrlParser.isBlockedAdHost(host)) return false
        if (host.lowercase(Locale.ROOT).endsWith("googlevideo.com")) return false

        val secFetchDest = headers?.entries
            ?.firstOrNull { it.key.equals("Sec-Fetch-Dest", ignoreCase = true) }
            ?.value.orEmpty().lowercase(Locale.ROOT)
        // Always probe Chromium video/audio requests regardless of URL extension or query shape!
        if (secFetchDest == "video" || secFetchDest == "audio") return true
        // Skip obvious non-media browser subresource destinations
        if (secFetchDest == "image" || secFetchDest == "style" || secFetchDest == "font" ||
            secFetchDest == "script" || secFetchDest == "document" || secFetchDest == "manifest"
        ) {
            return false
        }

        val lower = url.lowercase(Locale.ROOT)
        val pathOnly = lower.substringBefore('?').substringBefore('#')
        if (pathOnly.endsWith(".woff") || pathOnly.endsWith(".woff2") || pathOnly.endsWith(".ttf") ||
            pathOnly.endsWith(".ico") || pathOnly.endsWith(".css") || pathOnly.endsWith(".js") ||
            (pathOnly.endsWith(".json") && !pathOnly.contains("master")) ||
            pathOnly.endsWith(".html") || pathOnly.endsWith(".htm") ||
            pathOnly.endsWith(".ts") || pathOnly.endsWith(".m4s") ||
            pathOnly.endsWith(".vtt") || pathOnly.endsWith(".srt")
        ) {
            return false
        }

        val hasRange = headers?.entries?.any { it.key.equals("Range", ignoreCase = true) } == true
        val accept = headers?.entries?.firstOrNull { it.key.equals("Accept", ignoreCase = true) }?.value.orEmpty().lowercase(Locale.ROOT)
        val mediaAccept = accept.contains("video/") || accept.contains("mpegurl") || accept.contains("dash+xml")
        val pathHint = lower.contains("/stream") || lower.contains("/play") ||
            lower.contains("/hls") || lower.contains("/dash") || lower.contains("/manifest") ||
            lower.contains("playlist") || lower.contains("master.") || lower.contains("index-") ||
            lower.contains("m3u8") || lower.contains(".mpd") || lower.contains(".mp4") ||
            lower.contains(".webm") || lower.contains("mime=video") || lower.contains("videoplayback") ||
            lower.contains("get_video") || lower.contains("videos=") || lower.contains("file=") ||
            lower.contains("source=") || lower.contains("/media/") ||
            pathOnly.endsWith("video.php") || pathOnly.endsWith("stream.php") ||
            pathOnly.endsWith("play.php") || pathOnly.endsWith("file.php") || pathOnly.endsWith("dl.php")

        return hasRange || mediaAccept || pathHint
    }

    private fun originFromReferer(referer: String): String {
        if (!referer.startsWith("http", ignoreCase = true)) return ""
        return runCatching {
            val uri = android.net.Uri.parse(referer)
            val scheme = uri.scheme.orEmpty()
            val authority = uri.authority.orEmpty()
            if (scheme.isNotBlank() && authority.isNotBlank()) "$scheme://$authority" else ""
        }.getOrDefault("")
    }

    private fun buildProbeRequest(url: String, referer: String, userAgent: String, useRange: Boolean): Request {
        val cookie = runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull().orEmpty()
        val reqBuilder = Request.Builder()
            .url(url)
            .header("Accept", "*/*")
        if (useRange) reqBuilder.header("Range", "bytes=0-1023")
        if (userAgent.isNotBlank()) reqBuilder.header("User-Agent", userAgent)
        if (referer.startsWith("http", ignoreCase = true)) {
            reqBuilder.header("Referer", referer)
            val origin = originFromReferer(referer)
            if (origin.isNotBlank()) reqBuilder.header("Origin", origin)
        }
        if (cookie.isNotBlank()) reqBuilder.header("Cookie", cookie)
        return reqBuilder.build()
    }

    suspend fun probe(
        url: String,
        referer: String,
        userAgent: String
    ): SniffedMediaResult? = withContext(Dispatchers.IO) {
        if (pageProbeCount.get() >= MAX_PROBES_PER_PAGE) {
            BrowserDiagnosticLog.record(
                DiagCategory.PROBE,
                DiagLevel.WARN,
                "Skipped probe: page cap reached ($MAX_PROBES_PER_PAGE)",
                url = url
            )
            return@withContext null
        }
        if (!probedUrls.add(url)) return@withContext null
        val probeIndex = pageProbeCount.incrementAndGet()

        val firstAttempt = executeProbe(url, referer, userAgent, useRange = true, probeIndex = probeIndex)
        if (firstAttempt.result != null) return@withContext firstAttempt.result
        if (firstAttempt.retryWithoutRange) {
            BrowserDiagnosticLog.record(
                DiagCategory.PROBE,
                DiagLevel.INFO,
                "Probe #$probeIndex retrying without Range header",
                url = url,
                detail = firstAttempt.detail
            )
            return@withContext executeProbe(url, referer, userAgent, useRange = false, probeIndex = probeIndex).result
        }
        null
    }

    private data class ProbeOutcome(
        val result: SniffedMediaResult?,
        val retryWithoutRange: Boolean,
        val detail: String = ""
    )

    private fun snippetOf(text: String): String =
        text.replace(Regex("""\s+"""), " ").trim().take(90)

    private fun executeProbe(
        url: String,
        referer: String,
        userAgent: String,
        useRange: Boolean,
        probeIndex: Int
    ): ProbeOutcome {
        val mode = if (useRange) "Range" else "GET"
        return try {
            client.newCall(buildProbeRequest(url, referer, userAgent, useRange)).execute().use { resp ->
                val contentType = resp.header("Content-Type").orEmpty().lowercase(Locale.ROOT)
                val contentRange = resp.header("Content-Range")
                val hasFullTotal = !contentRange.isNullOrBlank() && !contentRange.trim().endsWith("/*")
                val totalBytes = parseTotalLength(
                    contentRange,
                    if (resp.code == 206 && !hasFullTotal) null else resp.header("Content-Length")
                )
                val baseDetail = "mode=$mode http=${resp.code} ct=${contentType.ifBlank { "-" }} " +
                    "bytes=$totalBytes range=${contentRange ?: "-"} ref=${referer.take(80).ifBlank { "-" }}"

                if (useRange && (resp.code == 403 || resp.code == 405 || resp.code == 416 || resp.code == 501)) {
                    return ProbeOutcome(null, retryWithoutRange = true, detail = baseDetail)
                }
                if (!resp.isSuccessful && resp.code != 206) {
                    BrowserDiagnosticLog.record(
                        DiagCategory.PROBE,
                        DiagLevel.WARN,
                        "Probe #$probeIndex HTTP ${resp.code}",
                        url = url,
                        detail = baseDetail
                    )
                    return ProbeOutcome(null, retryWithoutRange = false, detail = baseDetail)
                }

                val peekBytes = ByteArray(512)
                val readCount = resp.body?.byteStream()?.read(peekBytes) ?: 0
                val headText = if (readCount > 0) {
                    String(peekBytes, 0, readCount, Charsets.UTF_8)
                } else ""
                val headTrimmed = headText.removePrefix("\uFEFF").trimStart()

                // 1) HLS playlist detection
                if (contentType.contains("mpegurl") ||
                    contentType.contains("x-mpegurl") ||
                    headTrimmed.startsWith("#EXTM3U")
                ) {
                    val quality = if (headTrimmed.contains("EXT-X-STREAM-INF")) "MASTER" else "HLS"
                    BrowserDiagnosticLog.recordReferer(url, referer)
                    BrowserDiagnosticLog.record(
                        DiagCategory.PROBE,
                        DiagLevel.OK,
                        "Probe #$probeIndex confirmed $quality",
                        url = url,
                        detail = "$baseDetail head=${snippetOf(headTrimmed)}"
                    )
                    return ProbeOutcome(
                        SniffedMediaResult(url, MediaSourceType.HLS, quality, totalBytes),
                        retryWithoutRange = false,
                        detail = baseDetail
                    )
                }

                // 2) DASH manifest detection
                if (contentType.contains("dash+xml") || headTrimmed.contains("<MPD", ignoreCase = true)) {
                    BrowserDiagnosticLog.recordReferer(url, referer)
                    BrowserDiagnosticLog.record(
                        DiagCategory.PROBE,
                        DiagLevel.OK,
                        "Probe #$probeIndex confirmed DASH",
                        url = url,
                        detail = "$baseDetail head=${snippetOf(headTrimmed)}"
                    )
                    return ProbeOutcome(
                        SniffedMediaResult(url, MediaSourceType.DIRECT, "DASH", totalBytes),
                        retryWithoutRange = false,
                        detail = baseDetail
                    )
                }

                // 2b) SmoothStreaming manifest detection
                if (contentType.contains("vnd.ms-sstr+xml") || headTrimmed.contains("<SmoothStreamingMedia", ignoreCase = true)) {
                    BrowserDiagnosticLog.recordReferer(url, referer)
                    BrowserDiagnosticLog.record(
                        DiagCategory.PROBE,
                        DiagLevel.OK,
                        "Probe #$probeIndex confirmed SMOOTH",
                        url = url,
                        detail = baseDetail
                    )
                    return ProbeOutcome(
                        SniffedMediaResult(url, MediaSourceType.DIRECT, "SMOOTH", totalBytes),
                        retryWithoutRange = false,
                        detail = baseDetail
                    )
                }

                // 3) Direct video Content-Type or magic bytes (MP4 ftyp / WebM EBML / FLV)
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
                val isFlvMagic = readCount >= 3 &&
                    peekBytes[0] == 'F'.code.toByte() &&
                    peekBytes[1] == 'L'.code.toByte() &&
                    peekBytes[2] == 'V'.code.toByte()

                if (contentType.startsWith("video/") || isMp4Magic || isWebmMagic || isFlvMagic) {
                    if (totalBytes in 1L until MIN_VIDEO_BYTES) {
                        BrowserDiagnosticLog.record(
                            DiagCategory.REJECT,
                            DiagLevel.INFO,
                            "Probe #$probeIndex too small (${totalBytes}B < ${MIN_VIDEO_BYTES}B)",
                            url = url,
                            detail = baseDetail
                        )
                        return ProbeOutcome(null, retryWithoutRange = false, detail = baseDetail)
                    }
                    val badge = when {
                        contentType.contains("webm") || isWebmMagic -> "WEBM"
                        contentType.contains("x-flv") || isFlvMagic -> "FLV"
                        contentType.contains("matroska") -> "MKV"
                        totalBytes >= 150L * 1024 * 1024 -> "HD MP4"
                        else -> MediaUrlParser.inferQualityBadge(url, MediaSourceType.DIRECT)
                    }
                    val magic = when {
                        isMp4Magic -> "mp4-ftyp"
                        isWebmMagic -> "webm-ebml"
                        isFlvMagic -> "flv"
                        else -> "ct-only"
                    }
                    BrowserDiagnosticLog.recordReferer(url, referer)
                    BrowserDiagnosticLog.record(
                        DiagCategory.PROBE,
                        DiagLevel.OK,
                        "Probe #$probeIndex confirmed $badge ($magic)",
                        url = url,
                        detail = baseDetail
                    )
                    return ProbeOutcome(
                        SniffedMediaResult(url, MediaSourceType.DIRECT, badge, totalBytes),
                        retryWithoutRange = false,
                        detail = baseDetail
                    )
                }

                // 4) Direct audio streams
                if (contentType.startsWith("audio/") && !contentType.contains("mpegurl")) {
                    if (totalBytes in 1L until MIN_VIDEO_BYTES) {
                        BrowserDiagnosticLog.record(
                            DiagCategory.REJECT,
                            DiagLevel.INFO,
                            "Probe #$probeIndex audio too small (${totalBytes}B)",
                            url = url,
                            detail = baseDetail
                        )
                        return ProbeOutcome(null, retryWithoutRange = false, detail = baseDetail)
                    }
                    BrowserDiagnosticLog.recordReferer(url, referer)
                    BrowserDiagnosticLog.record(
                        DiagCategory.PROBE,
                        DiagLevel.OK,
                        "Probe #$probeIndex confirmed AUDIO",
                        url = url,
                        detail = baseDetail
                    )
                    return ProbeOutcome(
                        SniffedMediaResult(url, MediaSourceType.DIRECT, "AUDIO", totalBytes),
                        retryWithoutRange = false,
                        detail = baseDetail
                    )
                }

                val rejectKind = when {
                    contentType.contains("text/html") || headTrimmed.startsWith("<!doctype", true) || headTrimmed.startsWith("<html", true) -> "HTML page"
                    contentType.contains("json") -> "JSON payload"
                    contentType.startsWith("image/") -> "Image"
                    else -> "Non-media response"
                }
                BrowserDiagnosticLog.record(
                    DiagCategory.REJECT,
                    DiagLevel.INFO,
                    "Probe #$probeIndex rejected: $rejectKind",
                    url = url,
                    detail = "$baseDetail head=${snippetOf(headTrimmed)}"
                )
                ProbeOutcome(null, retryWithoutRange = false, detail = baseDetail)
            }
        } catch (e: Exception) {
            BrowserDiagnosticLog.record(
                DiagCategory.PROBE,
                DiagLevel.ERROR,
                "Probe #$probeIndex failed: ${e.javaClass.simpleName}",
                url = url,
                detail = "mode=$mode err=${e.message ?: "-"}"
            )
            ProbeOutcome(null, retryWithoutRange = false)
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
