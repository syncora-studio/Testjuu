package com.syncora.app.ui.browser

import com.syncora.app.data.MediaSourceType
import java.net.URI
import java.util.Locale
import kotlin.math.roundToInt

enum class StreamFormat(val label: String) {
    HLS("HLS"),
    DASH("DASH"),
    MP4("MP4"),
    WEBM("WEBM"),
    EMBED("EMBED"),
    YOUTUBE("YT"),
    AUDIO("AUDIO")
}

data class StreamVariant(
    val label: String,
    val url: String,
    val width: Int = 0,
    val height: Int = 0,
    val bandwidthBps: Long = 0L
)

enum class HideReason {
    NONE,
    SHORT_CLIP,
    SMALL_FILE,
    AD_OR_PREVIEW,
    USER_HIDDEN
}

data class ExplorerVideoGroup(
    val groupKey: String,
    val primary: DetectedStream,
    val format: StreamFormat,
    val variants: List<StreamVariant>,
    val isMainCandidate: Boolean,
    val hideReason: HideReason
)

data class ExplorerSnapshot(
    val mainVideos: List<ExplorerVideoGroup>,
    val hiddenVideos: List<ExplorerVideoGroup>
)

data class DashManifestSummary(
    val durationSec: Int,
    val variants: List<StreamVariant>
)

/**
 * Pure-Kotlin HLS & DASH manifest parser (zero Android framework dependency, fully unit-testable).
 * Extracts quality variants (1080p/720p/480p) and total playback duration in one pass.
 */
object StreamManifestParser {

    private val resolutionRegex = Regex("""RESOLUTION\s*=\s*(\d{2,5})x(\d{2,5})""", RegexOption.IGNORE_CASE)
    private val bandwidthRegex = Regex("""BANDWIDTH\s*=\s*(\d+)""", RegexOption.IGNORE_CASE)
    private val extInfRegex = Regex("""#EXTINF:\s*([0-9]+(?:\.[0-9]+)?)""", RegexOption.IGNORE_CASE)
    private val mpdDurationRegex = Regex("""mediaPresentationDuration\s*=\s*"([^"]+)"""", RegexOption.IGNORE_CASE)
    private val isoDurationRegex = Regex("""^P(?:(\d+)D)?(?:T(?:(\d+)H)?(?:(\d+)M)?(?:(\d+(?:\.\d+)?)S)?)?$""", RegexOption.IGNORE_CASE)
    private val mpdRepRegex = Regex("""<Representation\b([^>]*)>""", RegexOption.IGNORE_CASE)
    private val attrWidthRegex = Regex("""\bwidth\s*=\s*"(\d+)"""", RegexOption.IGNORE_CASE)
    private val attrHeightRegex = Regex("""\bheight\s*=\s*"(\d+)"""", RegexOption.IGNORE_CASE)
    private val attrBandwidthRegex = Regex("""\bbandwidth\s*=\s*"(\d+)"""", RegexOption.IGNORE_CASE)
    private val attrMimeRegex = Regex("""\bmimeType\s*=\s*"([^"]+)"""", RegexOption.IGNORE_CASE)

    fun parseHlsMaster(text: String, baseUrl: String): List<StreamVariant> {
        if (!text.contains("EXT-X-STREAM-INF", ignoreCase = true)) return emptyList()
        val lines = text.lineSequence().map { it.trim() }.toList()
        val variants = mutableListOf<StreamVariant>()
        val seenUrls = mutableSetOf<String>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (line.startsWith("#EXT-X-STREAM-INF:", ignoreCase = true)) {
                val resMatch = resolutionRegex.find(line)
                val w = resMatch?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                val h = resMatch?.groupValues?.getOrNull(2)?.toIntOrNull() ?: 0
                val bw = bandwidthRegex.find(line)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
                var nextIdx = i + 1
                while (nextIdx < lines.size && (lines[nextIdx].isEmpty() || lines[nextIdx].startsWith("#"))) {
                    nextIdx++
                }
                if (nextIdx < lines.size) {
                    val resolved = resolveRelativeUrl(baseUrl, lines[nextIdx])
                    if (resolved.startsWith("http", ignoreCase = true) && seenUrls.add(resolved)) {
                        variants.add(
                            StreamVariant(
                                label = qualityLabelFor(h, bw),
                                url = resolved,
                                width = w,
                                height = h,
                                bandwidthBps = bw
                            )
                        )
                    }
                    i = nextIdx
                }
            }
            i++
        }
        return variants
            .sortedWith(compareByDescending<StreamVariant> { it.height }.thenByDescending { it.bandwidthBps })
            .distinctBy { it.label + "|" + it.height }
            .take(8)
    }

    fun parseHlsMediaDurationSec(text: String): Int {
        var total = 0.0
        var count = 0
        for (match in extInfRegex.findAll(text)) {
            val sec = match.groupValues[1].toDoubleOrNull() ?: continue
            if (sec > 0.0 && sec < 36000.0) {
                total += sec
                count++
            }
            if (count > 2000) break
        }
        return total.roundToInt().coerceAtLeast(0)
    }

    fun parseDashMpd(text: String, baseUrl: String): DashManifestSummary {
        val rawDur = mpdDurationRegex.find(text)?.groupValues?.getOrNull(1).orEmpty()
        val durationSec = parseIsoDurationSec(rawDur)
        val reps = mutableListOf<StreamVariant>()
        for (match in mpdRepRegex.findAll(text)) {
            val attrs = match.groupValues[1]
            val mime = attrMimeRegex.find(attrs)?.groupValues?.getOrNull(1).orEmpty().lowercase(Locale.ROOT)
            if (mime.startsWith("audio/") || mime.startsWith("text/")) continue
            val w = attrWidthRegex.find(attrs)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            val h = attrHeightRegex.find(attrs)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            val bw = attrBandwidthRegex.find(attrs)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
            if (h > 0 || bw > 0L) {
                reps.add(
                    StreamVariant(
                        label = qualityLabelFor(h, bw),
                        url = baseUrl,
                        width = w,
                        height = h,
                        bandwidthBps = bw
                    )
                )
            }
        }
        val sorted = reps
            .sortedWith(compareByDescending<StreamVariant> { it.height }.thenByDescending { it.bandwidthBps })
            .distinctBy { it.label }
            .take(6)
        return DashManifestSummary(durationSec = durationSec, variants = sorted)
    }

    fun parseIsoDurationSec(iso: String): Int {
        val clean = iso.trim()
        if (clean.isEmpty()) return 0
        val m = isoDurationRegex.find(clean) ?: return 0
        val days = m.groupValues[1].toIntOrNull() ?: 0
        val hours = m.groupValues[2].toIntOrNull() ?: 0
        val mins = m.groupValues[3].toIntOrNull() ?: 0
        val secs = m.groupValues[4].toDoubleOrNull() ?: 0.0
        return (days * 86400 + hours * 3600 + mins * 60 + secs.roundToInt()).coerceAtLeast(0)
    }

    fun resolveRelativeUrl(baseUrl: String, candidate: String): String {
        val trimmed = candidate.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) return trimmed
        return runCatching {
            URI(baseUrl).resolve(trimmed).toString()
        }.getOrDefault(trimmed)
    }

    fun qualityLabelFor(height: Int, bandwidthBps: Long): String = when {
        height >= 2160 -> "4K"
        height >= 1440 -> "1440p"
        height >= 1080 -> "1080p"
        height >= 720 -> "720p"
        height >= 480 -> "480p"
        height >= 360 -> "360p"
        height > 0 -> "${height}p"
        bandwidthBps >= 4_500_000L -> "1080p~"
        bandwidthBps >= 2_200_000L -> "720p~"
        bandwidthBps >= 1_000_000L -> "480p~"
        bandwidthBps > 0L -> "${bandwidthBps / 1000L}kbps"
        else -> "Auto"
    }
}

/**
 * Smart ranking, variant collapsing, deduplication, and automatic junk/short-clip filtering
 * modeled after Video Explorer / 1DM / Video DownloadHelper.
 */
object VideoExplorerRanker {

    const val MIN_MAIN_DURATION_SEC = 20
    const val MIN_MAIN_FILE_BYTES = 250L * 1024L

    private val shortOrPreviewKeywords = Regex(
        """(?:/thumb|/preview|/hover|/loop|/bumper|/promo|/banner|/intro_ad|/ad[_-]|pre[-_]?roll|mid[-_]?roll|post[-_]?roll|/sponsor|/trailer_mini|sprite|storyboard)""",
        RegexOption.IGNORE_CASE
    )
    private val qualitySuffixRegex = Regex(
        """(?:[_-](?:2160|1440|1080|720|540|480|360|240)p?|(?:2160|1440|1080|720|540|480|360|240)p?/(?:index|playlist|video)|chunklist_[^/?#]+)""",
        RegexOption.IGNORE_CASE
    )

    fun classifyFormat(stream: DetectedStream): StreamFormat {
        val lower = stream.media.normalizedUrl.lowercase(Locale.ROOT)
        val tag = stream.sourceTag.uppercase(Locale.ROOT)
        val q = stream.quality.uppercase(Locale.ROOT)
        return when {
            stream.media.type == MediaSourceType.YOUTUBE -> StreamFormat.YOUTUBE
            stream.isEmbedPage || tag == "EMBED" -> StreamFormat.EMBED
            tag == "AUDIO" || q == "AUDIO" -> StreamFormat.AUDIO
            tag == "DASH" || q == "DASH" || lower.contains(".mpd") || lower.contains("dash+xml") -> StreamFormat.DASH
            stream.media.type == MediaSourceType.HLS || tag == "HLS" || q == "HLS" || q == "MASTER" || lower.contains(".m3u8") -> StreamFormat.HLS
            tag == "WEBM" || q == "WEBM" || lower.contains(".webm") -> StreamFormat.WEBM
            else -> StreamFormat.MP4
        }
    }

    fun detectHideReason(stream: DetectedStream, hiddenUrls: Set<String> = emptySet()): HideReason {
        val url = stream.media.normalizedUrl
        if (url in hiddenUrls) return HideReason.USER_HIDDEN
        val format = classifyFormat(stream)
        // Always keep YouTube pages & embeds visible so user can launch or extract them.
        if (format == StreamFormat.YOUTUBE || format == StreamFormat.EMBED) return HideReason.NONE
        if (shortOrPreviewKeywords.containsMatchIn(url)) return HideReason.AD_OR_PREVIEW
        if (stream.durationSec in 1 until MIN_MAIN_DURATION_SEC) return HideReason.SHORT_CLIP
        if (format != StreamFormat.HLS && format != StreamFormat.DASH &&
            stream.contentLengthBytes in 1L until MIN_MAIN_FILE_BYTES
        ) {
            return HideReason.SMALL_FILE
        }
        return HideReason.NONE
    }

    fun canonicalGroupKey(stream: DetectedStream): String {
        val url = stream.media.normalizedUrl
        val uri = runCatching { URI(url) }.getOrNull() ?: return url
        val host = uri.host.orEmpty().lowercase(Locale.ROOT).removePrefix("www.")
        val path = uri.rawPath.orEmpty().lowercase(Locale.ROOT)
        // Collapse signed HLS/DASH variant paths under a common stem on the same host
        val stem = if (path.endsWith(".m3u8") || path.endsWith(".mpd")) {
            val normalizedPath = qualitySuffixRegex.replace(path, "")
                .replace(Regex("""/(?:master|index|playlist)\.(?:m3u8|mpd)$"""), "")
            normalizedPath.trimEnd('/').ifEmpty { path }
        } else {
            val queryKey = uri.rawQuery.orEmpty()
                .split('&')
                .filter { p ->
                    val k = p.substringBefore('=').lowercase(Locale.ROOT)
                    k in setOf("id", "v", "video", "videos", "file", "ep")
                }
                .sorted()
                .joinToString("&")
            if (queryKey.isNotEmpty()) "$path?$queryKey" else path
        }
        return "$host|$stem"
    }

    fun computeRankScore(stream: DetectedStream, format: StreamFormat, variantCount: Int): Int {
        var score = stream.score
        score += when (format) {
            StreamFormat.HLS -> 35
            StreamFormat.DASH -> 30
            StreamFormat.YOUTUBE -> 25
            StreamFormat.MP4 -> 15
            StreamFormat.WEBM -> 12
            StreamFormat.EMBED -> -30
            StreamFormat.AUDIO -> -20
        }
        if (stream.quality == "MASTER" || variantCount >= 2) score += 28
        if (stream.durationSec >= 120) score += 35
        else if (stream.durationSec >= 60) score += 20
        else if (stream.durationSec in 1 until MIN_MAIN_DURATION_SEC) score -= 50
        if (stream.contentLengthBytes >= 25L * 1024 * 1024) score += 25
        else if (stream.contentLengthBytes >= 5L * 1024 * 1024) score += 12
        if (stream.height >= 1080) score += 22
        else if (stream.height >= 720) score += 12
        return score
    }

    fun buildGroups(
        streams: List<DetectedStream>,
        hiddenUrls: Set<String> = emptySet()
    ): ExplorerSnapshot {
        if (streams.isEmpty()) return ExplorerSnapshot(emptyList(), emptyList())

        // Map every variant URL belonging to a master playlist so standalone variant entries fold cleanly
        val masterUrlByVariant = mutableMapOf<String, String>()
        for (s in streams) {
            if (s.variants.isNotEmpty()) {
                for (v in s.variants) {
                    if (v.url != s.media.normalizedUrl) {
                        masterUrlByVariant[v.url] = s.media.normalizedUrl
                    }
                }
            }
        }

        val buckets = linkedMapOf<String, MutableList<DetectedStream>>()
        for (s in streams) {
            val masterOwner = masterUrlByVariant[s.media.normalizedUrl]
            val key = if (masterOwner != null) {
                "master|$masterOwner"
            } else if (s.variants.isNotEmpty()) {
                "master|${s.media.normalizedUrl}"
            } else {
                canonicalGroupKey(s)
            }
            buckets.getOrPut(key) { mutableListOf() }.add(s)
        }

        val allGroups = buckets.entries.map { (groupKey, items) ->
            val primary = items.maxWith(
                compareBy<DetectedStream> { !it.isEmbedPage }
                    .thenBy { it.variants.size }
                    .thenBy { it.quality == "MASTER" }
                    .thenBy { it.durationSec }
                    .thenBy { it.height }
                    .thenBy { it.contentLengthBytes }
                    .thenBy { it.score }
            )
            val format = classifyFormat(primary)
            val mergedVariants = buildList {
                addAll(primary.variants)
                items.forEach { item ->
                    if (item.media.normalizedUrl != primary.media.normalizedUrl &&
                        none { it.url == item.media.normalizedUrl }
                    ) {
                        add(
                            StreamVariant(
                                label = item.quality.ifBlank { format.label },
                                url = item.media.normalizedUrl,
                                width = item.width,
                                height = item.height
                            )
                        )
                    }
                }
            }
                .distinctBy { it.url + "|" + it.label }
                .sortedWith(compareByDescending<StreamVariant> { it.height }.thenByDescending { it.bandwidthBps })
                .take(8)

            val enrichedPrimary = primary.copy(
                score = computeRankScore(primary, format, mergedVariants.size),
                variants = mergedVariants,
                posterUrl = primary.posterUrl.ifBlank { items.firstOrNull { it.posterUrl.isNotBlank() }?.posterUrl.orEmpty() },
                durationSec = maxOf(primary.durationSec, items.maxOfOrNull { it.durationSec } ?: 0),
                contentLengthBytes = maxOf(primary.contentLengthBytes, items.maxOfOrNull { it.contentLengthBytes } ?: 0L),
                height = maxOf(primary.height, mergedVariants.maxOfOrNull { it.height } ?: 0),
                width = maxOf(primary.width, mergedVariants.maxOfOrNull { it.width } ?: 0)
            )
            val hideReason = detectHideReason(enrichedPrimary, hiddenUrls)
            ExplorerVideoGroup(
                groupKey = groupKey,
                primary = enrichedPrimary,
                format = format,
                variants = mergedVariants,
                isMainCandidate = false,
                hideReason = hideReason
            )
        }

        val sortedMain = allGroups
            .filter { it.hideReason == HideReason.NONE }
            .sortedWith(
                compareBy<ExplorerVideoGroup> { it.primary.isEmbedPage }
                    .thenByDescending { it.primary.score }
            )
            .mapIndexed { idx, group ->
                group.copy(isMainCandidate = idx == 0 && !group.primary.isEmbedPage)
            }

        val sortedHidden = allGroups
            .filter { it.hideReason != HideReason.NONE }
            .sortedByDescending { it.primary.score }

        return ExplorerSnapshot(
            mainVideos = sortedMain,
            hiddenVideos = sortedHidden
        )
    }
}
