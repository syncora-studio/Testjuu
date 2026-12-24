package com.syncora.app.ui.browser

import android.webkit.CookieManager
import com.syncora.app.data.MediaSourceType
import com.syncora.app.data.MediaUrlParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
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
    val contentLengthBytes: Long,
    val durationSec: Int = 0,
    val width: Int = 0,
    val height: Int = 0,
    val variants: List<StreamVariant> = emptyList(),
    val isShortOrTiny: Boolean = false
)

/**
 * Lightweight, throttled network stream probe inspired by Video Explorer / 1DM.
 * - Caps simultaneous HTTP probes at 3 and page probes at 24 to preserve battery & RAM.
 * - Uses a page epoch counter so stale probes abort immediately after navigation.
 * - Parses HLS (#EXTM3U) & DASH (<MPD>) manifests once to extract real quality variants
 *   and total duration (enabling automatic short-ad filtering).
 */
object StreamProbe {

    private const val MAX_PROBES_PER_PAGE = 24
    private const val MAX_CONCURRENT_PROBES = 3
    private const val MIN_VIDEO_BYTES = 250 * 1024L // skip tiny ad bumpers, hover loops & spinners
    private const val MAX_MANIFEST_READ_BYTES = 24 * 1024

    private val probeSemaphore = Semaphore(MAX_CONCURRENT_PROBES)
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val probedUrls: MutableSet<String> =
        Collections.synchronizedSet(mutableSetOf())
    private val pageProbeCount = AtomicInteger(0)
    private val pageEpoch = AtomicInteger(1)

    fun resetPage() {
        pageEpoch.incrementAndGet()
        probedUrls.clear()
        pageProbeCount.set(0)
    }

    /**
     * Strict heuristic deciding whether a WebView request merits a lightweight Range/manifest probe.
     */
    fun shouldProbeRequest(
        url: String,
        headers: Map<String, String>?
    ): Boolean {
        if (!url.startsWith("http", ignoreCase = true)) return false
        if (url.length > 2048) return false
        if (pageProbeCount.get() >= MAX_PROBES_PER_PAGE) return false
        val host = runCatching { android.net.Uri.parse(url).host.orEmpty() }.getOrDefault("")
        if (host.isEmpty() || MediaUrlParser.isBlockedAdHost(host) || MediaUrlParser.isVideoNoiseOrAd(url)) return false
        if (host.lowercase(Locale.ROOT).endsWith("googlevideo.com")) return false

        val secFetchDest = headers?.entries
            ?.firstOrNull { it.key.equals("Sec-Fetch-Dest", ignoreCase = true) }
            ?.value.orEmpty().lowercase(Locale.ROOT)
        if (secFetchDest == "video" || secFetchDest == "audio") return true
        if (secFetchDest in setOf("image", "style", "font", "script", "document", "manifest", "empty")) {
            // Allow XHR/fetch ("empty") only when URL strongly hints a stream/manifest
            if (secFetchDest != "empty") return false
        }

        val lower = url.lowercase(Locale.ROOT)
        val pathOnly = lower.substringBefore('?').substringBefore('#')
        if (pathOnly.endsWith(".woff") || pathOnly.endsWith(".woff2") || pathOnly.endsWith(".ttf") ||
            pathOnly.endsWith(".ico") || pathOnly.endsWith(".css") || pathOnly.endsWith(".js") ||
            pathOnly.endsWith(".png") || pathOnly.endsWith(".jpg") || pathOnly.endsWith(".jpeg") ||
            pathOnly.endsWith(".webp") || pathOnly.endsWith(".svg") || pathOnly.endsWith(".gif") ||
            (pathOnly.endsWith(".json") && !pathOnly.contains("master")) ||
            pathOnly.endsWith(".html") || pathOnly.endsWith(".htm") ||
            pathOnly.endsWith(".ts") || pathOnly.endsWith(".m4s") ||
            pathOnly.endsWith(".vtt") || pathOnly.endsWith(".srt")
        ) {
            return false
        }

        val hasRange = headers?.entries?.any { it.key.equals("Range", ignoreCase = true) } == true
        val accept = headers?.entries
            ?.firstOrNull { it.key.equals("Accept", ignoreCase = true) }
            ?.value.orEmpty().lowercase(Locale.ROOT)
        val mediaAccept = accept.contains("video/") || accept.contains("mpegurl") || accept.contains("dash+xml")
        val strongStreamHint = lower.contains(".m3u8") || lower.contains(".mpd") ||
            lower.contains(".mp4") || lower.contains(".webm") ||
            lower.contains("format=m3u8") || lower.contains("type=m3u8") ||
            lower.contains("mime=video") || lower.contains("mpegurl") || lower.contains("dash+xml") ||
            lower.contains("/hls/") || lower.contains("/dash/") ||
            lower.contains("master.") || lower.contains("playlist") ||
            pathOnly.endsWith("get_video.php") || pathOnly.endsWith("video.php") ||
            pathOnly.endsWith("stream.php") || pathOnly.endsWith("play.php") ||
            pathOnly.endsWith("file.php") || pathOnly.endsWith("dl.php")

        return hasRange || mediaAccept || strongStreamHint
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
        val capturedEpoch = pageEpoch.get()
        if (pageProbeCount.get() >= MAX_PROBES_PER_PAGE) return@withContext null
        if (!probedUrls.add(url)) return@withContext null
        val probeIndex = pageProbeCount.incrementAndGet()

        probeSemaphore.withPermit {
            if (pageEpoch.get() != capturedEpoch) return@withPermit null
            val firstAttempt = executeProbe(url, referer, userAgent, useRange = true, probeIndex = probeIndex, expectedEpoch = capturedEpoch)
            if (firstAttempt.result != null) return@withPermit firstAttempt.result
            if (firstAttempt.retryWithoutRange && pageEpoch.get() == capturedEpoch) {
                return@withPermit executeProbe(url, referer, userAgent, useRange = false, probeIndex = probeIndex, expectedEpoch = capturedEpoch).result
            }
            null
        }
    }

    private data class ProbeOutcome(
        val result: SniffedMediaResult?,
        val retryWithoutRange: Boolean,
        val detail: String = ""
    )

    private fun readManifestText(url: String, referer: String, userAgent: String): String {
        return try {
            client.newCall(buildProbeRequest(url, referer, userAgent, useRange = false)).execute().use { resp ->
                if (!resp.isSuccessful) return ""
                val stream = resp.body?.byteStream() ?: return ""
                val buf = ByteArray(MAX_MANIFEST_READ_BYTES)
                var total = 0
                while (total < buf.size) {
                    val read = stream.read(buf, total, buf.size - total)
                    if (read <= 0) break
                    total += read
                }
                String(buf, 0, total, Charsets.UTF_8)
            }
        } catch (_: Exception) {
            ""
        }
    }

    private fun snippetOf(text: String): String =
        text.replace(Regex("""\s+"""), " ").trim().take(90)

    private fun executeProbe(
        url: String,
        referer: String,
        userAgent: String,
        useRange: Boolean,
        probeIndex: Int,
        expectedEpoch: Int
    ): ProbeOutcome {
        val mode = if (useRange) "Range" else "GET"
        if (pageEpoch.get() != expectedEpoch) return ProbeOutcome(null, false)
        return try {
            client.newCall(buildProbeRequest(url, referer, userAgent, useRange)).execute().use { resp ->
                if (pageEpoch.get() != expectedEpoch) return ProbeOutcome(null, false)
                val contentType = resp.header("Content-Type").orEmpty().lowercase(Locale.ROOT)
                val contentRange = resp.header("Content-Range")
                val hasFullTotal = !contentRange.isNullOrBlank() && !contentRange.trim().endsWith("/*")
                val totalBytes = parseTotalLength(
                    contentRange,
                    if (resp.code == 206 && !hasFullTotal) null else resp.header("Content-Length")
                )
                val baseDetail = "mode=$mode http=${resp.code} ct=${contentType.ifBlank { "-" }} " +
                    "bytes=$totalBytes range=${contentRange ?: "-"}"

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

                val peekBytes = ByteArray(1024)
                val readCount = resp.body?.byteStream()?.read(peekBytes) ?: 0
                val headText = if (readCount > 0) String(peekBytes, 0, readCount, Charsets.UTF_8) else ""
                val headTrimmed = headText.removePrefix("\uFEFF").trimStart()

                // 1) HLS playlist detection + variant/duration parsing
                if (contentType.contains("mpegurl") ||
                    contentType.contains("x-mpegurl") ||
                    headTrimmed.startsWith("#EXTM3U")
                ) {
                    val fullManifest = if (useRange || totalBytes > 1024L) {
                        readManifestText(url, referer, userAgent).ifBlank { headTrimmed }
                    } else headTrimmed
                    val variants = StreamManifestParser.parseHlsMaster(fullManifest, url)
                    val durationSec = if (variants.isEmpty()) {
                        StreamManifestParser.parseHlsMediaDurationSec(fullManifest)
                    } else 0
                    val topVariant = variants.firstOrNull()
                    val quality = when {
                        variants.isNotEmpty() -> "MASTER"
                        else -> "HLS"
                    }
                    val isShort = durationSec in 1 until VideoExplorerRanker.MIN_MAIN_DURATION_SEC
                    BrowserDiagnosticLog.recordReferer(url, referer)
                    variants.forEach { v -> BrowserDiagnosticLog.recordReferer(v.url, referer) }
                    BrowserDiagnosticLog.record(
                        DiagCategory.PROBE,
                        DiagLevel.OK,
                        "Probe #$probeIndex confirmed $quality (variants=${variants.size}, dur=${durationSec}s)",
                        url = url,
                        detail = "$baseDetail head=${snippetOf(headTrimmed)}"
                    )
                    return ProbeOutcome(
                        SniffedMediaResult(
                            url = url,
                            type = MediaSourceType.HLS,
                            qualityHint = quality,
                            contentLengthBytes = totalBytes,
                            durationSec = durationSec,
                            width = topVariant?.width ?: 0,
                            height = topVariant?.height ?: 0,
                            variants = variants,
                            isShortOrTiny = isShort
                        ),
                        retryWithoutRange = false,
                        detail = baseDetail
                    )
                }

                // 2) DASH manifest detection + variant/duration parsing
                if (contentType.contains("dash+xml") || headTrimmed.contains("<MPD", ignoreCase = true)) {
                    val fullMpd = if (useRange || totalBytes > 1024L) {
                        readManifestText(url, referer, userAgent).ifBlank { headTrimmed }
                    } else headTrimmed
                    val summary = StreamManifestParser.parseDashMpd(fullMpd, url)
                    val topVariant = summary.variants.firstOrNull()
                    val isShort = summary.durationSec in 1 until VideoExplorerRanker.MIN_MAIN_DURATION_SEC
                    BrowserDiagnosticLog.recordReferer(url, referer)
                    BrowserDiagnosticLog.record(
                        DiagCategory.PROBE,
                        DiagLevel.OK,
                        "Probe #$probeIndex confirmed DASH (reps=${summary.variants.size}, dur=${summary.durationSec}s)",
                        url = url,
                        detail = "$baseDetail head=${snippetOf(headTrimmed)}"
                    )
                    return ProbeOutcome(
                        SniffedMediaResult(
                            url = url,
                            type = MediaSourceType.DIRECT,
                            qualityHint = "DASH",
                            contentLengthBytes = totalBytes,
                            durationSec = summary.durationSec,
                            width = topVariant?.width ?: 0,
                            height = topVariant?.height ?: 0,
                            variants = summary.variants,
                            isShortOrTiny = isShort
                        ),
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
                    val isTiny = totalBytes in 1L until MIN_VIDEO_BYTES
                    val badge = when {
                        contentType.contains("webm") || isWebmMagic -> "WEBM"
                        contentType.contains("x-flv") || isFlvMagic -> "FLV"
                        contentType.contains("matroska") -> "MKV"
                        totalBytes >= 150L * 1024 * 1024 -> "HD MP4"
                        else -> MediaUrlParser.inferQualityBadge(url, MediaSourceType.DIRECT)
                    }
                    BrowserDiagnosticLog.recordReferer(url, referer)
                    BrowserDiagnosticLog.record(
                        DiagCategory.PROBE,
                        if (isTiny) DiagLevel.INFO else DiagLevel.OK,
                        "Probe #$probeIndex confirmed $badge${if (isTiny) " (tiny -> auto-hidden)" else ""}",
                        url = url,
                        detail = baseDetail
                    )
                    return ProbeOutcome(
                        SniffedMediaResult(
                            url = url,
                            type = MediaSourceType.DIRECT,
                            qualityHint = badge,
                            contentLengthBytes = totalBytes,
                            isShortOrTiny = isTiny
                        ),
                        retryWithoutRange = false,
                        detail = baseDetail
                    )
                }

                // 4) Direct audio streams
                if (contentType.startsWith("audio/") && !contentType.contains("mpegurl")) {
                    val isTiny = totalBytes in 1L until MIN_VIDEO_BYTES
                    if (isTiny) return ProbeOutcome(null, retryWithoutRange = false, detail = baseDetail)
                    BrowserDiagnosticLog.recordReferer(url, referer)
                    return ProbeOutcome(
                        SniffedMediaResult(url, MediaSourceType.DIRECT, "AUDIO", totalBytes),
                        retryWithoutRange = false,
                        detail = baseDetail
                    )
                }

                val rejectKind = when {
                    contentType.contains("text/html") || headTrimmed.startsWith("<!doctype", true) || headTrimmed.startsWith("<html", true) -> "HTML"
                    contentType.contains("json") -> "JSON"
                    contentType.startsWith("image/") -> "Image"
                    else -> "Non-media"
                }
                BrowserDiagnosticLog.record(
                    DiagCategory.REJECT,
                    DiagLevel.INFO,
                    "Probe #$probeIndex rejected: $rejectKind",
                    url = url,
                    detail = baseDetail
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
