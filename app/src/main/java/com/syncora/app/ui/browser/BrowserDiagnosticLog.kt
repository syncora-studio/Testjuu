package com.syncora.app.ui.browser

import android.net.Uri
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

enum class DiagCategory(val label: String) {
    PAGE("PAGE"),
    DETECT("DETECT"),
    PROBE("PROBE"),
    REJECT("REJECT"),
    PLAY("PLAY"),
    SHIELD("SHIELD")
}

enum class DiagLevel(val label: String) {
    INFO("INFO"),
    OK("OK"),
    WARN("WARN"),
    ERROR("ERR")
}

data class DiagEntry(
    val id: Long,
    val timestampMs: Long,
    val category: DiagCategory,
    val level: DiagLevel,
    val message: String,
    val url: String = "",
    val detail: String = ""
)

/**
 * Thread-safe in-app ring buffer for browser stream sniffing, HTTP probing,
 * embed extraction, and ExoPlayer playback diagnostics.
 * Also caches Referer headers per stream URL so ExoPlayer sends matching
 * Referer/Origin headers on CDN requests.
 */
object BrowserDiagnosticLog {

    private const val TAG = "SyncoraDiag"
    private const val MAX_ENTRIES = 350
    private const val MAX_REFERERS = 160

    private val idCounter = AtomicLong(1L)
    private val lock = Any()
    private val buffer = ArrayDeque<DiagEntry>(MAX_ENTRIES)
    private val refererByUrl = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
            size > MAX_REFERERS
    }

    private val _entries = MutableStateFlow<List<DiagEntry>>(emptyList())
    val entries: StateFlow<List<DiagEntry>> = _entries.asStateFlow()

    @Volatile
    var lastUserAgent: String = ""

    @Volatile
    var lastPageUrl: String = ""

    @Volatile
    var lastPageTitle: String = ""

    fun record(
        category: DiagCategory,
        level: DiagLevel,
        message: String,
        url: String = "",
        detail: String = ""
    ) {
        val entry = DiagEntry(
            id = idCounter.getAndIncrement(),
            timestampMs = System.currentTimeMillis(),
            category = category,
            level = level,
            message = message.trim(),
            url = url.trim(),
            detail = detail.trim()
        )
        synchronized(lock) {
            if (buffer.size >= MAX_ENTRIES) {
                buffer.removeFirst()
            }
            buffer.addLast(entry)
            _entries.value = buffer.toList().asReversed()
        }
        val logLine = buildString {
            append('[').append(category.label).append('/').append(level.label).append("] ")
            append(entry.message)
            if (entry.url.isNotBlank()) append(" | ").append(entry.url.take(180))
            if (entry.detail.isNotBlank()) append(" | ").append(entry.detail.take(240))
        }
        when (level) {
            DiagLevel.ERROR -> Log.e(TAG, logLine)
            DiagLevel.WARN -> Log.w(TAG, logLine)
            else -> Log.d(TAG, logLine)
        }
    }

    fun recordReferer(streamUrl: String, refererUrl: String) {
        val cleanStream = streamUrl.trim()
        val cleanRef = refererUrl.trim()
        if (!cleanStream.startsWith("http", ignoreCase = true) ||
            !cleanRef.startsWith("http", ignoreCase = true)
        ) {
            return
        }
        synchronized(lock) {
            refererByUrl[cleanStream] = cleanRef
        }
    }

    fun getReferer(streamUrl: String): String? {
        val clean = streamUrl.trim()
        if (clean.isEmpty()) return null
        return synchronized(lock) {
            refererByUrl[clean]
        }
    }

    fun originFromUrl(rawUrl: String): String {
        val clean = rawUrl.trim()
        if (!clean.startsWith("http", ignoreCase = true)) return ""
        return runCatching {
            val uri = Uri.parse(clean)
            val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return@runCatching ""
            val host = uri.host ?: return@runCatching ""
            val port = uri.port
            if (port != -1 && !((scheme == "https" && port == 443) || (scheme == "http" && port == 80))) {
                "$scheme://$host:$port"
            } else {
                "$scheme://$host"
            }
        }.getOrDefault("")
    }

    fun formatTime(timestampMs: Long): String = runCatching {
        SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(timestampMs))
    }.getOrDefault("--:--:--")

    fun clear() {
        synchronized(lock) {
            buffer.clear()
            _entries.value = emptyList()
        }
    }

    fun buildReport(
        currentPageUrl: String = "",
        currentPageTitle: String = "",
        userAgent: String = "",
        detectedStreams: List<DetectedStream> = emptyList()
    ): String {
        val snapshot = synchronized(lock) { buffer.toList() }
        return buildString {
            appendLine("=== Syncora Diagnostic Log ===")
            val title = currentPageTitle.ifBlank { lastPageTitle }
            val pageUrl = currentPageUrl.ifBlank { lastPageUrl }
            if (title.isNotBlank()) appendLine("Title: $title")
            if (pageUrl.isNotBlank()) appendLine("URL: $pageUrl")
            val ua = userAgent.ifBlank { lastUserAgent }
            if (ua.isNotBlank()) appendLine("UA: $ua")
            appendLine("Detected streams: ${detectedStreams.size}")
            detectedStreams.take(12).forEachIndexed { idx, s ->
                val tag = if (s.isEmbedPage) "EMBED_HTML" else "${s.sourceTag}/${s.quality}"
                appendLine("  #${idx + 1} [$tag] score=${s.score} bytes=${s.contentLengthBytes} ${s.media.normalizedUrl}")
            }
            appendLine("Events (${snapshot.size}):")
            snapshot.forEach { e ->
                append(formatTime(e.timestampMs))
                append(" [").append(e.category.label).append('/').append(e.level.label).append("] ")
                appendLine(e.message)
                if (e.url.isNotBlank()) appendLine("    url: ${e.url}")
                if (e.detail.isNotBlank()) appendLine("    detail: ${e.detail}")
            }
        }.trimEnd()
    }
}
