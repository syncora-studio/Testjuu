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
        if (trimmed.length > 2048) {
            return Result.failure(IllegalArgumentException("URL exceeds 2048 character limit."))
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
        val fullLower = trimmed.lowercase(Locale.ROOT)
        val type = if (isHlsStreamUrl(fullLower, pathLower)) {
            MediaSourceType.HLS
        } else {
            MediaSourceType.DIRECT
        }

        val queryMediaName = extractQueryMediaFilename(uri)
        val fallbackName = queryMediaName
            ?: uri.lastPathSegment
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
        // Major ad & analytics networks
        "doubleclick.net", "googlesyndication.com", "googleadservices.com", "adservice.google.com",
        "google-analytics.com", "googletagmanager.com", "googletagservices.com",
        "pagead2.googlesyndication.com", "imasdk.googleapis.com", "ads.youtube.com",
        "amazon-adsystem.com", "adnxs.com", "criteo.com", "criteo.net", "pubmatic.com",
        "rubiconproject.com", "openx.net", "casalemedia.com", "advertising.com", "moatads.com",
        "adroll.com", "media.net", "bidswitch.net", "smartadserver.com", "yieldmo.com",
        "triplelift.com", "sharethrough.com", "indexww.com", "adform.net", "track.adform.net",
        "outbrain.com", "taboola.com", "mgid.com", "revcontent.com", "scorecardresearch.com",
        "quantserve.com", "hotjar.com", "mixpanel.com", "segment.io", "amplitude.com",
        "clarity.ms", "newrelic.com", "nr-data.net", "bugsnag.com", "sentry.io",
        "adcolony.com", "applovin.com", "unityads.unity3d.com", "chartboost.com", "inmobi.com",
        "vungle.com", "ironsrc.com", "fyber.com", "tapjoy.com", "startapp.com", "facebook.net",
        // Aggressive streaming popunder, redirect & malvertising networks
        "popads.net", "popcash.net", "popunder.net", "propellerads.com", "propellerclick.com",
        "exoclick.com", "exosrv.com", "syndication.exoclick.com", "syndication.realsrv.com",
        "realsrv.com", "magsrv.com", "tsyndicate.com", "a.magsrv.com", "s.magsrv.com",
        "adsterra.com", "highperformanceformat.com", "effectivegatecpm.com", "profitablecpmrate.com",
        "topcreativeformat.com", "pl23.com", "bauction.com", "onclickalgo.com", "onclkds.com",
        "onclickmax.com", "onclicksuper.com", "onclickperformance.com", "onclickprediction.com",
        "deloton.com", "go.oclasrv.com", "oclasrv.com", "ouo.io", "ouo.press", "bc.vc",
        "adf.ly", "linkvertise.com", "shorte.st", "festyy.com", "gestyy.com", "destyy.com",
        "clickadu.com", "trafficjunky.com", "trafficjunky.net", "juicyads.com", "ero-advertising.com",
        "hilltopads.net", "hilltopads.com", "a-ads.com", "admaven.com", "ad-maven.com",
        "monetag.com", "alwingulla.com", "upskittyan.com", "richpush.co", "evadav.com",
        "pushwoosh.com", "onesignal.com", "galaksion.com", "bidgear.com", "adcash.com",
        "acint.net", "trafic.xyz", "trafficstars.com", "trafficforce.com", "trafficfactory.biz",
        "plugrush.com", "zeroredirect.com", "directrev.com", "redintelligence.net",
        "d.adroll.com", "t.dtscout.com", "dtscout.com", "acscdn.com", "bm-ads.com",
        "dolohen.com", "intentiq.com", "id5-sync.com", "liadm.com", "bluekai.com",
        "exelator.com", "demdex.net", "krxd.net", "rlcdn.com", "agkn.com", "tapad.com",
        "mathtag.com", "adhigh.net", "ssp.yad.com", "yandexadexchange.net", "an.yandex.ru",
        "mc.yandex.ru", "ads.yahoo.com", "adserver.juicyads.com", "p.adxcore.com",
        "go.transfermarkt.com", "go.xlivrdr.com", "creative.xlivrdr.com", "creative.mnaspm.com",
        "go.mnaspm.com", "stripchat.com", "chaturbate.com", "bongacams.com", "bet365.com",
        "1xbet.com", "melbet.com", "mostbet.com", "22bet.com", "parimatch.com"
    )

    private val blockedAdPathHints = listOf(
        "/pagead/", "/adsbygoogle", "/doubleclick/", "/prebid", "/adserver/",
        "/popunder", "/pop.js", "/popunder.js", "/pu.js", "/vast.xml", "/vpaid",
        "/adframe", "/banner_ad", "/ad_banner", "/ad-banner", "/interstitial",
        "/click.php", "/redirect.php", "/pop.php", "/adclick", "/ad_script",
        "/adscript", "/ima3.js", "/adtag", "/native-ad", "/native_ad", "/sponsor-ad",
        "/openx/", "/exoclick", "/adsterra", "/zone.php", "/invoke.js"
    )

    private val blockedAdQueryHints = listOf(
        "clickid=", "zoneid=", "popunder=", "pop=", "ad_type=", "adunit=", "vast="
    )

    private val redirectTrapHosts = listOf(
        "popads.net", "popcash.net", "propellerads.com", "propellerclick.com",
        "adsterra.com", "effectivegatecpm.com", "profitablecpmrate.com",
        "onclickalgo.com", "onclkds.com", "onclickmax.com", "oclasrv.com",
        "ouo.io", "ouo.press", "adf.ly", "bc.vc", "shorte.st", "linkvertise.com",
        "clickadu.com", "admaven.com", "ad-maven.com", "monetag.com", "alwingulla.com",
        "highperformanceformat.com", "topcreativeformat.com", "juicyads.com",
        "exoclick.com", "trafficjunky.com", "hilltopads.net", "adcash.com"
    )

    private val embedVideoHosts = listOf(
        "player.vimeo.com", "vimeo.com", "dailymotion.com", "dai.ly",
        "streamable.com", "ok.ru", "odnoklassniki.ru", "twitch.tv",
        "player.twitch.tv", "clips.twitch.tv", "archive.org",
        "dood.", "ds2play.", "filemoon.", "streamwish.", "strwish.", "wishembed.",
        "vidmoly.", "mixdrop.", "voe.sx", "streamtape.", "lulustream.", "vidsrc.",
        "2embed.", "embasic.", "superembed.", "autoembed.",
        "mp4upload.", "uqload.", "vidoza.", "upstream.", "sendvid.", "sibnet.",
        "myvi.", "rutube.ru", "vk.com", "ok.ru", "fembed.", "streamsb.", "sbplay.",
        "vidhide.", "vidhidevip.", "filelions.", "d0000d.", "d0o0d.", "doodstream.",
        "luluvdo.", "emturbovid.", "streamhub.", "hgcloud.", "goodstream.",
        "vkvideo.", "myvidplay.", "vidtube.", "strcloud.", "alions.", "vembed.",
        "sfastwish.", "cdnwish.", "mivalyo.", "cybervynx."
    )

    fun isBlockedAdHost(host: String): Boolean {
        val lower = host.lowercase(Locale.ROOT)
        return blockedAdHosts.any { lower == it || lower.endsWith(".$it") }
    }

    fun isBlockedAdRequest(host: String, pathAndQuery: String): Boolean {
        if (host.isNotEmpty() && isBlockedAdHost(host)) return true
        val lower = pathAndQuery.lowercase(Locale.ROOT)
        if (blockedAdPathHints.any { lower.contains(it) }) return true
        if (blockedAdQueryHints.any { lower.contains(it) }) return true
        return false
    }

    fun isRedirectTrapUrl(rawUrl: String): Boolean {
        val lower = rawUrl.lowercase(Locale.ROOT)
        if (lower.startsWith("intent://") || lower.startsWith("market://") ||
            lower.startsWith("tg://") || lower.startsWith("whatsapp://")
        ) {
            return true
        }
        val host = runCatching { rawUrl.toUri().host.orEmpty().lowercase(Locale.ROOT) }.getOrDefault("")
        if (host.isEmpty()) return false
        return isBlockedAdHost(host) || redirectTrapHosts.any { host == it || host.endsWith(".$it") }
    }

    fun isAdScriptUrl(rawUrl: String): Boolean {
        val lower = rawUrl.lowercase(Locale.ROOT).substringBefore('?')
        return lower.endsWith(".js") || lower.contains("adsbygoogle") || lower.contains("ima3") || lower.contains("prebid")
    }

    fun isAdCssUrl(rawUrl: String): Boolean =
        rawUrl.lowercase(Locale.ROOT).substringBefore('?').endsWith(".css")

    fun isTrackingPixelUrl(rawUrl: String): Boolean {
        val lower = rawUrl.lowercase(Locale.ROOT).substringBefore('?')
        return lower.endsWith(".gif") || lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".webp") || lower.endsWith(".svg")
    }

    fun registrableDomain(rawHost: String): String {
        val parts = rawHost.lowercase(Locale.ROOT).trim('.').split('.').filter { it.isNotBlank() }
        if (parts.size <= 2) return parts.joinToString(".")
        val lastTwo = "${parts[parts.size - 2]}.${parts.last()}"
        val multiPartTlds = setOf("co.uk", "com.br", "com.eg", "com.sa", "com.tr", "co.jp", "com.au", "org.uk", "net.au")
        return if (lastTwo in multiPartTlds && parts.size >= 3) {
            parts.takeLast(3).joinToString(".")
        } else {
            lastTwo
        }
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

    private val queryVideoExtRegex = Regex(
        """[?&][^=&#]+=[^&#]*\.(?:m3u8|m3u|mpd|mp4|webm|m4v|mov|mkv|flv|ogv)(?:[&#]|%26|%23|%3f|$)""",
        RegexOption.IGNORE_CASE
    )
    private val queryHlsExtRegex = Regex(
        """[?&][^=&#]+=[^&#]*\.m3u8(?:[&#]|%26|%23|%3f|$)""",
        RegexOption.IGNORE_CASE
    )
    private val noiseWordRegex = Regex(
        """(?:/ads?/|/ad[-_]|preroll|vpaid|doubleclick|googlesyndication|ad_break|bumper_ad|preview_tiny|storyboard|sprite|(?:^|[/?&_-])vast(?:[/?&._=-]|$))""",
        RegexOption.IGNORE_CASE
    )

    private fun isHlsStreamUrl(fullLower: String, pathLower: String): Boolean =
        pathLower.endsWith(".m3u8") ||
            pathLower.endsWith(".m3u") ||
            fullLower.contains(".m3u8?") ||
            fullLower.contains(".m3u8#") ||
            fullLower.contains(".m3u8&") ||
            queryHlsExtRegex.containsMatchIn(fullLower) ||
            fullLower.contains("format=m3u8") ||
            fullLower.contains("type=m3u8") ||
            fullLower.contains("mime=application%2fx-mpegurl") ||
            fullLower.contains("mime=application/x-mpegurl") ||
            fullLower.contains("mime=application/vnd.apple.mpegurl") ||
            fullLower.contains("master.m3u8") ||
            fullLower.contains("index.m3u8") ||
            fullLower.contains("master.json")

    private fun extractQueryMediaFilename(uri: Uri): String? {
        val names = try {
            uri.queryParameterNames
        } catch (_: Exception) {
            return null
        }
        for (name in names) {
            for (value in uri.getQueryParameters(name)) {
                val lower = value.lowercase(Locale.ROOT)
                if (lower.endsWith(".mp4") || lower.endsWith(".m3u8") || lower.endsWith(".webm") ||
                    lower.endsWith(".m4v") || lower.endsWith(".mov") || lower.endsWith(".mpd")
                ) {
                    val file = value.substringAfterLast('/').substringBeforeLast('.')
                        .replace('_', ' ').replace('-', ' ').trim()
                    if (file.isNotBlank()) return file
                }
            }
        }
        return null
    }

    fun isVideoNoiseOrAd(rawUrl: String): Boolean {
        val lower = rawUrl.lowercase(Locale.ROOT)
        val pathOnly = lower.substringBefore('?').substringBefore('#')
        if (noiseWordRegex.containsMatchIn(lower)) return true
        return pathOnly.endsWith(".vtt") ||
            pathOnly.endsWith(".srt") ||
            pathOnly.endsWith(".jpg") ||
            pathOnly.endsWith(".jpeg") ||
            pathOnly.endsWith(".png") ||
            pathOnly.endsWith(".webp") ||
            pathOnly.endsWith(".svg") ||
            pathOnly.endsWith(".ico") ||
            pathOnly.endsWith(".woff") ||
            pathOnly.endsWith(".woff2") ||
            pathOnly.endsWith(".ttf") ||
            pathOnly.endsWith(".css") ||
            pathOnly.endsWith(".js")
    }

    fun isDirectVideoStreamUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty() || trimmed.length > 2048) return false
        val uri = try {
            trimmed.toUri()
        } catch (_: Exception) {
            return false
        }
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        if (scheme != "http" && scheme != "https") return false
        val host = uri.host ?: return false
        if (isBlockedAdHost(host) || isVideoNoiseOrAd(trimmed)) return false
        val lowerHost = host.lowercase(Locale.ROOT)
        if (lowerHost.endsWith("googlevideo.com")) return false
        val pathLower = uri.path?.lowercase(Locale.ROOT).orEmpty()
        val fullLower = trimmed.lowercase(Locale.ROOT)
        // Skip individual tiny HLS/DASH segments (.ts / .m4s) — keep playlists/manifests and full files
        if ((pathLower.endsWith(".ts") || pathLower.endsWith(".m4s")) && !pathLower.contains("master")) return false
        return isHlsStreamUrl(fullLower, pathLower) ||
            pathLower.endsWith(".mpd") ||
            pathLower.endsWith(".mp4") ||
            pathLower.endsWith(".webm") ||
            pathLower.endsWith(".mov") ||
            pathLower.endsWith(".m4v") ||
            pathLower.endsWith(".mkv") ||
            pathLower.endsWith(".flv") ||
            pathLower.endsWith(".ogv") ||
            fullLower.contains(".mpd?") ||
            fullLower.contains(".mp4?") ||
            fullLower.contains(".webm?") ||
            fullLower.contains(".mov?") ||
            fullLower.contains(".m4v?") ||
            fullLower.contains(".mkv?") ||
            fullLower.contains(".flv?") ||
            fullLower.contains(".m3u8%3f") ||
            fullLower.contains(".mp4%3f") ||
            queryVideoExtRegex.containsMatchIn(fullLower) ||
            fullLower.contains("mime=video%2f") ||
            fullLower.contains("mime=video/") ||
            fullLower.contains("application/vnd.apple.mpegurl") ||
            fullLower.contains("application/x-mpegurl") ||
            (fullLower.contains("/hls/") && fullLower.contains("playlist")) ||
            (fullLower.contains("/dash/") && fullLower.contains("manifest")) ||
            (pathLower.endsWith("/get_video.php") && fullLower.contains("?")) ||
            (pathLower.endsWith("/get_video") && fullLower.contains("?")) ||
            (Regex("""/(?:video|stream|play|dl|file)\.php$""", RegexOption.IGNORE_CASE).containsMatchIn(pathLower) && fullLower.contains("?")) ||
            Regex("""[?&](?:videos|video|file|src|stream)=[^&#]+""", RegexOption.IGNORE_CASE)
                .containsMatchIn(fullLower) &&
            (pathLower.endsWith(".php") || pathLower.contains("get_video") || pathLower.contains("/video"))
    }

    fun isKnownVideoEmbedUrl(rawUrl: String): Boolean {
        val lower = rawUrl.lowercase(Locale.ROOT)
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
        val host = runCatching { rawUrl.toUri().host.orEmpty().lowercase(Locale.ROOT) }.getOrDefault("")
        if (host.isEmpty() || isBlockedAdHost(host) || isVideoNoiseOrAd(rawUrl)) return false
        if (extractYoutubeId(rawUrl) != null) return true
        val pathOnly = lower.substringBefore('?').substringBefore('#')
        val matchesHost = embedVideoHosts.any { host == it || host.endsWith(".$it") || host.contains(it) }
        val matchesPlayerPath = pathOnly.contains("/embed/") || pathOnly.contains("/embed-") ||
            pathOnly.contains("/video/") || pathOnly.contains("/e/") || pathOnly.contains("/v/") ||
            host.startsWith("player.") || host.startsWith("embed.")
        if (matchesHost && matchesPlayerPath) return true
        // Generic third-party player embeds used by multi-server PHP watch pages
        return (pathOnly.contains("/embed-") || pathOnly.contains("/embed/")) && !pathOnly.endsWith(".js") && !pathOnly.endsWith(".css")
    }

    fun inferQualityBadge(url: String, type: MediaSourceType): String {
        val lower = url.lowercase(Locale.ROOT)
        return when {
            lower.contains("2160") || lower.contains("4k") || lower.contains("uhd") -> "4K"
            lower.contains("1080") || lower.contains("fhd") -> "1080p"
            lower.contains("720") || lower.contains("_hd") || lower.contains("/hd/") -> "720p"
            lower.contains("480") || lower.contains("_sd") -> "480p"
            lower.contains("360") -> "360p"
            lower.contains("master.m3u8") || lower.contains("master.json") -> "MASTER"
            type == MediaSourceType.HLS || lower.contains(".m3u8") -> "HLS"
            lower.contains(".mpd") -> "DASH"
            type == MediaSourceType.YOUTUBE -> "YOUTUBE"
            lower.contains(".webm") -> "WEBM"
            else -> "MP4"
        }
    }

    fun scoreMediaCandidate(url: String, type: MediaSourceType): Int {
        val lower = url.lowercase(Locale.ROOT)
        var score = when (type) {
            MediaSourceType.HLS -> 100
            MediaSourceType.YOUTUBE -> 90
            MediaSourceType.DIRECT -> 70
            MediaSourceType.NONE -> 10
        }
        if (lower.contains("master.m3u8") || lower.contains("master.json")) score += 40
        if (lower.contains("1080") || lower.contains("fhd")) score += 30
        if (lower.contains("720") || lower.contains("_hd")) score += 20
        if (lower.contains("2160") || lower.contains("4k")) score += 35
        if (lower.contains("index.m3u8")) score += 15
        if (lower.contains(".mpd")) score += 10
        if (lower.contains("360") || lower.contains("240")) score -= 15
        if (lower.contains("trailer") || lower.contains("teaser")) score -= 20
        return score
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
        if (isKnownVideoEmbedUrl(trimmed)) {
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
