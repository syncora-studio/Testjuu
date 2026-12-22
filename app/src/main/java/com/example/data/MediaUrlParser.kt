package com.example.data

import android.net.Uri
import androidx.core.net.toUri
import java.util.Locale

enum class MediaSourceType(val wire: String) {
    NONE("NONE"),
    YOUTUBE("YOUTUBE"),
    DIRECT("DIRECT"),
    HLS("HLS");

    companion object {
        fun fromWire(value: String?): MediaSourceType =
            entries.firstOrNull { it.wire == value?.uppercase(Locale.ROOT) } ?: NONE
    }
}

data class ParsedMedia(
    val normalizedUrl: String,
    val type: MediaSourceType,
    val youtubeId: String,
    val suggestedTitle: String
)

data class MediaPreset(
    val title: String,
    val subtitle: String,
    val url: String,
    val type: MediaSourceType
)

object MediaUrlParser {

    private val youtubeIdRegex = Regex("^[a-zA-Z0-9_-]{11}$")
    private val youtubePatterns = listOf(
        Regex("""(?:youtube\.com/watch\?.*?v=|youtu\.be/|youtube\.com/embed/|youtube\.com/shorts/|youtube\.com/live/)([a-zA-Z0-9_-]{11})"""),
        Regex("""[?&]v=([a-zA-Z0-9_-]{11})""")
    )

    // Curated public open-access streams so users can test sync immediately if they don't have a link handy.
    val quickPresets: List<MediaPreset> = listOf(
        MediaPreset(
            title = "NASA ISS Earth View",
            subtitle = "YouTube · Orbital telemetry feed",
            url = "https://www.youtube.com/watch?v=fO9e9jnhYK8",
            type = MediaSourceType.YOUTUBE
        ),
        MediaPreset(
            title = "Sintel Open Film",
            subtitle = "Direct MP4 · Blender Foundation",
            url = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/Sintel.mp4",
            type = MediaSourceType.DIRECT
        ),
        MediaPreset(
            title = "Big Buck Bunny",
            subtitle = "Direct MP4 · Reference 1080p stream",
            url = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4",
            type = MediaSourceType.DIRECT
        ),
        MediaPreset(
            title = "Tears of Steel",
            subtitle = "Direct MP4 · Sci-Fi VFX benchmark",
            url = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/TearsOfSteel.mp4",
            type = MediaSourceType.DIRECT
        )
    )

    fun extractYoutubeId(input: String): String? {
        val trimmed = input.trim()
        if (youtubeIdRegex.matches(trimmed)) return trimmed
        for (pattern in youtubePatterns) {
            val match = pattern.find(trimmed)
            val id = match?.groupValues?.getOrNull(1)
            if (id != null && youtubeIdRegex.matches(id)) return id
        }
        return null
    }

    fun parse(rawInput: String, customTitle: String = ""): Result<ParsedMedia> {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Enter a YouTube or video URL."))
        }
        if (trimmed.length > 1000) {
            return Result.failure(IllegalArgumentException("URL exceeds 1000 character limit."))
        }

        val ytId = extractYoutubeId(trimmed)
        if (ytId != null) {
            val title = customTitle.trim().ifBlank { "YouTube · $ytId" }.take(120)
            return Result.success(
                ParsedMedia(
                    normalizedUrl = "https://www.youtube.com/watch?v=$ytId",
                    type = MediaSourceType.YOUTUBE,
                    youtubeId = ytId,
                    suggestedTitle = title
                )
            )
        }

        val uri = try {
            trimmed.toUri()
        } catch (_: Exception) {
            return Result.failure(IllegalArgumentException("Invalid URL syntax."))
        }
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme != "http" && scheme != "https") {
            return Result.failure(IllegalArgumentException("Only http:// or https:// video links are supported."))
        }
        val host = uri.host
        if (host.isNullOrBlank()) {
            return Result.failure(IllegalArgumentException("Video URL must include a valid host."))
        }
        if (isBlockedAdHost(host)) {
            return Result.failure(IllegalArgumentException("Blocked known ad or redirect link by Clean Shield."))
        }

        val pathLower = uri.path?.lowercase(Locale.ROOT).orEmpty()
        val type = if (pathLower.endsWith(".m3u8") || trimmed.contains(".m3u8?", ignoreCase = true)) {
            MediaSourceType.HLS
        } else {
            MediaSourceType.DIRECT
        }

        val fallbackName = uri.lastPathSegment
            ?.substringBeforeLast('.')
            ?.replace('_', ' ')
            ?.replace('-', ' ')
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: host
        val sanitizedUrl = stripTrackingParams(uri)
        val title = customTitle.trim().ifBlank { fallbackName }.take(120)

        return Result.success(
            ParsedMedia(
                normalizedUrl = sanitizedUrl,
                type = type,
                youtubeId = "",
                suggestedTitle = title
            )
        )
    }

    private val blockedAdHosts = listOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google.com",
        "google-analytics.com",
        "googletagmanager.com",
        "googletagservices.com",
        "pagead2.googlesyndication.com",
        "imasdk.googleapis.com",
        "ads.youtube.com",
        "popads.net",
        "popcash.net",
        "propellerads.com",
        "exoclick.com",
        "exosrv.com",
        "adsterra.com",
        "highperformanceformat.com",
        "outbrain.com",
        "taboola.com",
        "clickadu.com",
        "trafficjunky.com",
        "juicyads.com",
        "adnxs.com",
        "criteo.com",
        "criteo.net",
        "pubmatic.com",
        "rubiconproject.com",
        "openx.net",
        "casalemedia.com",
        "mgid.com",
        "revcontent.com",
        "scorecardresearch.com",
        "quantserve.com",
        "advertising.com",
        "moatads.com",
        "amazon-adsystem.com",
        "adroll.com",
        "media.net",
        "bidswitch.net",
        "smartadserver.com",
        "yieldmo.com",
        "triplelift.com",
        "sharethrough.com",
        "indexww.com",
        "adform.net",
        "adcolony.com",
        "applovin.com",
        "unityads.unity3d.com",
        "chartboost.com",
        "inmobi.com",
        "vungle.com",
        "hilltopads.net",
        "a-ads.com",
        "admaven.com",
        "monetag.com",
        "pushwoosh.com",
        "onesignal.com",
        "hotjar.com",
        "mixpanel.com",
        "segment.io",
        "amplitude.com",
        "clarity.ms",
        "newrelic.com",
        "nr-data.net",
        "bugsnag.com",
        "syndication.realsrv.com",
        "t.dtscout.com",
        "track.adform.net"
    )

    private val blockedAdPathHints = listOf(
        "/pagead/", "/adsbygoogle", "/doubleclick/", "/prebid", "/adserver/",
        "/popunder", "/vast.xml", "/vpaid", "/adframe", "/banner_ad"
    )

    fun isBlockedAdHost(host: String): Boolean {
        val lower = host.lowercase(Locale.ROOT)
        return blockedAdHosts.any { lower == it || lower.endsWith(".$it") }
    }

    fun isBlockedAdRequest(host: String, path: String): Boolean {
        if (host.isNotEmpty() && isBlockedAdHost(host)) return true
        val lowerPath = path.lowercase(Locale.ROOT)
        return blockedAdPathHints.any { lowerPath.contains(it) }
    }

    private val trackingParams = setOf(
        "fbclid", "gclid", "si", "feature", "ref", "igshid", "spm", "pp", "ab_channel"
    )

    private fun stripTrackingParams(uri: Uri): String {
        val names = try {
            uri.queryParameterNames
        } catch (_: Exception) {
            return uri.toString()
        }
        if (names.isNullOrEmpty()) return uri.toString()
        val hasTracking = names.any { name ->
            val lower = name.lowercase(Locale.ROOT)
            lower.startsWith("utm_") || lower.startsWith("mc_") || lower in trackingParams
        }
        if (!hasTracking) return uri.toString()

        val builder = uri.buildUpon().clearQuery()
        for (name in names) {
            val lower = name.lowercase(Locale.ROOT)
            if (lower.startsWith("utm_") || lower.startsWith("mc_") || lower in trackingParams) continue
            for (value in uri.getQueryParameters(name)) {
                builder.appendQueryParameter(name, value)
            }
        }
        return builder.build().toString()
    }

    fun isDirectVideoStreamUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty() || trimmed.length > 1000) return false
        val uri = try {
            trimmed.toUri()
        } catch (_: Exception) {
            return false
        }
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        if (scheme != "http" && scheme != "https") return false
        val host = uri.host ?: return false
        if (isBlockedAdHost(host)) return false
        val lowerHost = host.lowercase(Locale.ROOT)
        if (lowerHost.endsWith("googlevideo.com")) return false
        val pathLower = uri.path?.lowercase(Locale.ROOT).orEmpty()
        val fullLower = trimmed.lowercase(Locale.ROOT)
        return pathLower.endsWith(".m3u8") ||
            pathLower.endsWith(".mpd") ||
            pathLower.endsWith(".mp4") ||
            pathLower.endsWith(".webm") ||
            pathLower.endsWith(".mov") ||
            pathLower.endsWith(".m4v") ||
            fullLower.contains(".m3u8?") ||
            fullLower.contains(".mpd?") ||
            fullLower.contains(".mp4?") ||
            fullLower.contains(".webm?") ||
            fullLower.contains("format=m3u8") ||
            fullLower.contains("mime=video%2fmp4") ||
            fullLower.contains("mime=video/mp4")
    }

    fun detectSupportedPageMedia(rawUrl: String, pageTitle: String = ""): ParsedMedia? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return null
        val cleanTitle = pageTitle
            .replace(Regex("""\s*[-|–]\s*(YouTube|Vimeo|Dailymotion|Twitch|Google)\s*$""", RegexOption.IGNORE_CASE), "")
            .trim()
            .take(120)
        val ytId = extractYoutubeId(trimmed)
        if (ytId != null) {
            return ParsedMedia(
                normalizedUrl = "https://www.youtube.com/watch?v=$ytId",
                type = MediaSourceType.YOUTUBE,
                youtubeId = ytId,
                suggestedTitle = cleanTitle.ifBlank { "YouTube · $ytId" }
            )
        }
        if (isDirectVideoStreamUrl(trimmed)) {
            return parse(trimmed, cleanTitle).getOrNull()
        }
        return null
    }

    fun youtubeThumbnailUrl(youtubeId: String): String? =
        youtubeId.takeIf { youtubeIdRegex.matches(it) }
            ?.let { "https://img.youtube.com/vi/$it/hqdefault.jpg" }
}

fun formatTimecode(ms: Long, includeTenths: Boolean = false): String {
    val safe = ms.coerceAtLeast(0L)
    val totalSeconds = safe / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    val tenths = (safe % 1000L) / 100L
    return if (hours > 0L) {
        if (includeTenths) {
            String.format(Locale.US, "%02d:%02d:%02d.%d", hours, minutes, seconds, tenths)
        } else {
            String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
        }
    } else {
        if (includeTenths) {
            String.format(Locale.US, "%02d:%02d.%d", minutes, seconds, tenths)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }
}

fun formatDriftMs(driftMs: Long): String {
    val clamped = driftMs.coerceIn(-99999L, 99999L)
    val sign = if (clamped >= 0L) "+" else ""
    return if (kotlin.math.abs(clamped) >= 1000L) {
        String.format(Locale.US, "%s%.2fs", sign, clamped / 1000.0)
    } else {
        String.format(Locale.US, "%s%dms", sign, clamped)
    }
}
