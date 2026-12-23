package com.example.ui.browser

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.example.R
import com.example.auth.findActivity
import com.example.data.MediaSourceType
import com.example.data.MediaUrlParser
import com.example.data.ParsedMedia
import com.example.ui.components.tvFocusHalo
import com.example.ui.theme.DiscordGreen
import com.example.ui.theme.DriftAmber
import com.example.ui.theme.MonoMicroLabel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference

private const val SYNCORA_HOME_URI = "syncora://home"
private const val GOOGLE_HOME_URL = "https://www.google.com/?hl=en"

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MediaBrowserScreen(
    adShieldEnabled: Boolean,
    busy: Boolean,
    onToggleAdShield: (Boolean) -> Unit,
    onWatchWithFriends: (title: String, url: String, posterUrl: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val currentAdShield by rememberUpdatedState(adShieldEnabled)

    var showStartPage by remember { mutableStateOf(true) }
    var addressText by remember { mutableStateOf("") }
    var currentUrl by remember { mutableStateOf(GOOGLE_HOME_URL) }
    var currentPageTitle by remember { mutableStateOf("Syncora Search") }
    var loadProgress by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(false) }
    var canGoBack by remember { mutableStateOf(false) }
    var blockedAdsCount by remember { mutableIntStateOf(0) }
    var blockedRedirectsCount by remember { mutableIntStateOf(0) }
    var blockedRedirectBanner by remember { mutableStateOf<String?>(null) }
    var allowedExternalDomain by remember { mutableStateOf("") }
    var showStreamsSheet by remember { mutableStateOf(false) }
    var showLogSheet by remember { mutableStateOf(false) }
    var extractingEmbed by remember { mutableStateOf<DetectedStream?>(null) }
    var streamFilter by remember { mutableStateOf("ALL") }
    var copiedStreamUrl by remember { mutableStateOf<String?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val diagEntries by BrowserDiagnosticLog.entries.collectAsStateWithLifecycle()

    val prefs = remember(context) {
        context.getSharedPreferences("syncora_browser_prefs", android.content.Context.MODE_PRIVATE)
    }
    val blockedExternalDomains = remember {
        mutableStateListOf<String>().apply {
            prefs.getStringSet("blocked_redirect_domains", emptySet())
                ?.map { it.lowercase(Locale.ROOT) }
                ?.filter { it.isNotBlank() }
                ?.let { addAll(it) }
        }
    }
    val blockedDomainsRef = remember { AtomicReference(blockedExternalDomains.toSet()) }
    val blockDomainPermanently: (String) -> Unit = { rawDomain ->
        val domain = rawDomain.lowercase(Locale.ROOT).trim()
        if (domain.isNotBlank() && domain !in blockedExternalDomains) {
            blockedExternalDomains.add(domain)
            val snapshot = blockedExternalDomains.toSet()
            blockedDomainsRef.set(snapshot)
            prefs.edit().putStringSet("blocked_redirect_domains", snapshot).apply()
        }
    }
    val unblockDomain: (String) -> Unit = { rawDomain ->
        val domain = rawDomain.lowercase(Locale.ROOT).trim()
        if (domain.isNotBlank() && blockedExternalDomains.remove(domain)) {
            val snapshot = blockedExternalDomains.toSet()
            blockedDomainsRef.set(snapshot)
            prefs.edit().putStringSet("blocked_redirect_domains", snapshot).apply()
        }
    }
    val domainForUrl: (String) -> String = { rawUrl ->
        MediaUrlParser.registrableDomain(runCatching { rawUrl.toUri().host.orEmpty() }.getOrDefault(""))
            .lowercase(Locale.ROOT)
    }
    val isDomainSilentlyBlocked: (String) -> Boolean = { rawUrl ->
        val d = domainForUrl(rawUrl)
        d.isNotBlank() && d in blockedExternalDomains
    }
    val handleExternalRedirect: (String) -> Unit = { targetUrl ->
        blockedRedirectsCount += 1
        val host = runCatching { targetUrl.toUri().host.orEmpty() }.getOrDefault("")
        val query = runCatching { targetUrl.toUri().encodedPath.orEmpty() + "?" + targetUrl.toUri().encodedQuery.orEmpty() }.getOrDefault("")
        val alreadyBlocked = isDomainSilentlyBlocked(targetUrl)
        val isTrap = MediaUrlParser.isRedirectTrapUrl(targetUrl)
        val isAdReq = MediaUrlParser.isBlockedAdRequest(host, query)
        val isHardBlocked = !targetUrl.startsWith("http", ignoreCase = true) ||
            isTrap || isAdReq || alreadyBlocked
        val reason = when {
            !targetUrl.startsWith("http", ignoreCase = true) -> "non-http-scheme"
            alreadyBlocked -> "domain-blocked"
            isTrap -> "redirect-trap"
            isAdReq -> "ad-pattern"
            else -> "prompt-user"
        }
        BrowserDiagnosticLog.record(
            DiagCategory.SHIELD,
            if (isHardBlocked) DiagLevel.INFO else DiagLevel.WARN,
            "Redirect intercepted ($reason)",
            url = targetUrl,
            detail = "host=$host"
        )
        // Silently close/drop blocked domains & traps without asking; only prompt once for unknown domains
        if (!isHardBlocked && blockedRedirectBanner == null) {
            blockedRedirectBanner = targetUrl
        }
    }

    val currentUrlRef = remember { AtomicReference(GOOGLE_HOME_URL) }
    val currentTitleRef = remember { AtomicReference("Syncora Search") }

    val detectedStreams = remember { mutableStateListOf<DetectedStream>() }
    val recentUrls = remember { mutableStateListOf<String>() }

    var fullscreenView by remember { mutableStateOf<View?>(null) }
    var fullscreenCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }

    // If user ignores the redirect prompt for 6s, auto-block that domain silently for future attempts
    LaunchedEffect(blockedRedirectBanner) {
        val pendingUrl = blockedRedirectBanner ?: return@LaunchedEffect
        delay(6000L)
        if (blockedRedirectBanner == pendingUrl) {
            blockDomainPermanently(domainForUrl(pendingUrl))
            blockedRedirectBanner = null
        }
    }
    LaunchedEffect(copiedStreamUrl) {
        if (copiedStreamUrl != null) {
            delay(1800L)
            copiedStreamUrl = null
        }
    }
    LaunchedEffect(currentUrl) {
        currentUrlRef.set(currentUrl)
        BrowserDiagnosticLog.lastPageUrl = currentUrl
    }
    LaunchedEffect(currentPageTitle) {
        currentTitleRef.set(currentPageTitle)
        BrowserDiagnosticLog.lastPageTitle = currentPageTitle
    }

    val setImmersiveBars: (Boolean) -> Unit = { immersive ->
        val window = context.findActivity()?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, hostView)
            if (immersive) {
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    val exitFullscreen: () -> Unit = {
        fullscreenCallback?.onCustomViewHidden()
        fullscreenCallback = null
        fullscreenView = null
        setImmersiveBars(false)
    }

    val upsertDetectedStream: (
        rawUrl: String,
        title: String,
        sourceTag: String,
        posterUrl: String,
        width: Int,
        height: Int,
        durationSec: Int,
        contentLengthBytes: Long
    ) -> Unit = { rawUrl, title, sourceTag, posterUrl, width, height, durationSec, contentLengthBytes ->
        val cleanUrl = rawUrl.trim()
        val isProbeConfirmed = sourceTag in setOf("DEEP", "HLS", "DASH", "WEBM") && contentLengthBytes > 0L
        if (!cleanUrl.startsWith("http", ignoreCase = true)) {
            BrowserDiagnosticLog.record(
                DiagCategory.REJECT,
                DiagLevel.INFO,
                "Ignored non-HTTP media ($sourceTag)",
                url = cleanUrl
            )
        } else if (!isProbeConfirmed && MediaUrlParser.isVideoNoiseOrAd(cleanUrl)) {
            BrowserDiagnosticLog.record(
                DiagCategory.REJECT,
                DiagLevel.INFO,
                "Filtered noise/ad candidate ($sourceTag)",
                url = cleanUrl
            )
        } else {
            val isExplicitMediaTag = sourceTag in setOf("MP4", "HLS", "DASH", "WEBM", "VIDEO", "DEEP", "EMBED")
            val parsed = MediaUrlParser.detectSupportedPageMedia(cleanUrl, title)
                ?: if (MediaUrlParser.isDirectVideoStreamUrl(cleanUrl) ||
                    MediaUrlParser.isKnownVideoEmbedUrl(cleanUrl) ||
                    isExplicitMediaTag
                ) {
                    MediaUrlParser.parse(cleanUrl, title).onFailure { err ->
                        BrowserDiagnosticLog.record(
                            DiagCategory.REJECT,
                            DiagLevel.WARN,
                            "Parse failed ($sourceTag): ${err.message}",
                            url = cleanUrl
                        )
                    }.getOrNull()?.let { base ->
                        if (sourceTag == "HLS" && base.type != MediaSourceType.HLS) {
                            base.copy(type = MediaSourceType.HLS)
                        } else base
                    }
                } else {
                    BrowserDiagnosticLog.record(
                        DiagCategory.REJECT,
                        DiagLevel.INFO,
                        "Not recognized as stream ($sourceTag)",
                        url = cleanUrl
                    )
                    null
                }
            if (parsed != null) {
                val pageRef = currentUrlRef.get()
                if (pageRef.startsWith("http", ignoreCase = true) && BrowserDiagnosticLog.getReferer(parsed.normalizedUrl).isNullOrBlank()) {
                    BrowserDiagnosticLog.recordReferer(parsed.normalizedUrl, pageRef)
                }
                val safePoster = posterUrl.trim().takeIf { it.startsWith("http", ignoreCase = true) }.orEmpty()
                val host = runCatching { parsed.normalizedUrl.toUri().host.orEmpty().removePrefix("www.") }.getOrDefault("")
                val quality = when {
                    height >= 2160 -> "4K"
                    height >= 1080 -> "1080p"
                    height >= 720 -> "720p"
                    height >= 480 -> "480p"
                    sourceTag == "HLS" && parsed.normalizedUrl.contains("master", ignoreCase = true) -> "MASTER"
                    sourceTag in setOf("HLS", "DASH", "WEBM", "EMBED") -> sourceTag
                    else -> MediaUrlParser.inferQualityBadge(parsed.normalizedUrl, parsed.type)
                }
                val baseScore = MediaUrlParser.scoreMediaCandidate(parsed.normalizedUrl, parsed.type)
                val sizeBonus = when {
                    contentLengthBytes >= 100L * 1024 * 1024 -> 35
                    contentLengthBytes >= 10L * 1024 * 1024 -> 20
                    parsed.type == MediaSourceType.HLS -> 25
                    else -> 0
                }
                val resBonus = when {
                    height >= 1080 -> 25
                    height >= 720 -> 15
                    else -> 0
                }
                val newScore = baseScore + sizeBonus + resBonus
                val existingIdx = detectedStreams.indexOfFirst { it.media.normalizedUrl == parsed.normalizedUrl }
                val isProbeConfirmed = sourceTag in setOf("HLS", "DASH", "WEBM", "MP4", "SS", "FLV", "MKV", "AUDIO")
                val isEmbedPage = MediaUrlParser.isKnownVideoEmbedUrl(parsed.normalizedUrl) &&
                    !MediaUrlParser.isDirectVideoStreamUrl(parsed.normalizedUrl) &&
                    parsed.type != MediaSourceType.YOUTUBE &&
                    !isProbeConfirmed
                if (existingIdx < 0) {
                    detectedStreams.add(
                        DetectedStream(
                            media = parsed,
                            quality = quality,
                            host = host,
                            sourceTag = sourceTag,
                            score = newScore,
                            posterUrl = safePoster,
                            width = width.coerceAtLeast(0),
                            height = height.coerceAtLeast(0),
                            durationSec = durationSec.coerceAtLeast(0),
                            contentLengthBytes = contentLengthBytes.coerceAtLeast(0L),
                            isEmbedPage = isEmbedPage
                        )
                    )
                    BrowserDiagnosticLog.record(
                        DiagCategory.DETECT,
                        if (isEmbedPage) DiagLevel.WARN else DiagLevel.OK,
                        "Added [$sourceTag/$quality] score=$newScore${if (isEmbedPage) " (EMBED HTML)" else ""}",
                        url = parsed.normalizedUrl,
                        detail = "type=${parsed.type} host=$host bytes=$contentLengthBytes res=${width}x${height} dur=${durationSec}s"
                    )
                } else {
                    val prev = detectedStreams[existingIdx]
                    val mergedTitle = if (prev.media.suggestedTitle.isBlank() || prev.media.suggestedTitle == prev.host) {
                        parsed.suggestedTitle
                    } else prev.media.suggestedTitle
                    detectedStreams[existingIdx] = prev.copy(
                        media = prev.media.copy(
                            suggestedTitle = mergedTitle,
                            type = if (parsed.type == MediaSourceType.HLS) MediaSourceType.HLS else prev.media.type
                        ),
                        quality = if (height > prev.height || quality == "MASTER" || prev.quality == "MP4" && quality != "MP4") quality else prev.quality,
                        sourceTag = if (sourceTag == "DEEP" || prev.sourceTag == "NET") sourceTag else prev.sourceTag,
                        score = maxOf(prev.score, newScore),
                        posterUrl = prev.posterUrl.ifBlank { safePoster },
                        width = maxOf(prev.width, width),
                        height = maxOf(prev.height, height),
                        durationSec = maxOf(prev.durationSec, durationSec),
                        contentLengthBytes = maxOf(prev.contentLengthBytes, contentLengthBytes),
                        isEmbedPage = if (isProbeConfirmed || !isEmbedPage) false else prev.isEmbedPage
                    )
                }
                detectedStreams.sortWith(
                    compareBy<DetectedStream> { it.isEmbedPage }.thenByDescending { it.score }
                )
                if (detectedStreams.size > 24) {
                    detectedStreams.removeAt(detectedStreams.lastIndex)
                }
            }
        }
    }

    val addDetectedStream: (String, String, String) -> Unit = { rawUrl, title, sourceTag ->
        upsertDetectedStream(rawUrl, title, sourceTag, "", 0, 0, 0, 0L)
    }

    val addSniffedStream: (SniffedMediaResult, String) -> Unit = { sniffed, title ->
        val safeTitle = title.ifBlank {
            runCatching { sniffed.url.toUri().host.orEmpty().removePrefix("www.") }.getOrDefault("Stream")
        }.take(120)
        val tag = when {
            sniffed.type == MediaSourceType.HLS -> "HLS"
            sniffed.qualityHint == "DASH" -> "DASH"
            sniffed.qualityHint == "WEBM" -> "WEBM"
            else -> "DEEP"
        }
        upsertDetectedStream(sniffed.url, safeTitle, tag, "", 0, 0, 0, sniffed.contentLengthBytes)
    }

    val ingestExplorerObject: (JSONObject) -> Unit = { obj ->
        val url = obj.optString("url", "").trim()
        if (url.startsWith("http", ignoreCase = true)) {
            upsertDetectedStream(
                url,
                obj.optString("title", "").ifBlank { currentTitleRef.get() },
                obj.optString("tag", "NET").ifBlank { "NET" }.uppercase(Locale.ROOT),
                obj.optString("poster", ""),
                obj.optInt("width", 0),
                obj.optInt("height", 0),
                obj.optInt("duration", 0),
                0L
            )
        }
    }

    val lastPageKeyRef = remember { AtomicReference("") }

    val resetStreamsForNewPage: (String, String, Boolean) -> Unit = { url, title, forceClear ->
        val pageKey = url.substringBefore('#').trim()
        val isDifferentPage = forceClear || (pageKey.isNotEmpty() && pageKey != lastPageKeyRef.get())
        if (isDifferentPage) {
            lastPageKeyRef.set(pageKey)
            detectedStreams.clear()
            streamFilter = "ALL"
            StreamProbe.resetPage()
        }
        val direct = MediaUrlParser.detectSupportedPageMedia(url, title)
        if (direct != null) {
            addDetectedStream(direct.normalizedUrl, direct.suggestedTitle, "PAGE")
        }
    }

    val triggerForceScan: () -> Unit = {
        webViewRef?.evaluateJavascript(DEEP_MEDIA_SNIFFER_JS, null)
        webViewRef?.evaluateJavascript("if(typeof window.__syncoraExploreMedia==='function')window.__syncoraExploreMedia();") { rawResult ->
            val trimmed = rawResult?.trim().orEmpty()
            if (trimmed.isNotEmpty() && trimmed != "null") {
                runCatching {
                    // evaluateJavascript returns a JSON-encoded string literal
                    val decoded = if (trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
                        org.json.JSONTokener(trimmed).nextValue() as? String
                    } else trimmed
                    if (!decoded.isNullOrBlank()) {
                        val arr = JSONArray(decoded)
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            ingestExplorerObject(obj)
                        }
                        BrowserDiagnosticLog.record(
                            DiagCategory.DETECT,
                            DiagLevel.INFO,
                            "Force scan returned ${arr.length()} JS item(s)",
                            url = currentUrlRef.get()
                        )
                    }
                }
            }
        }
        webViewRef?.evaluateJavascript("if(typeof window.__syncoraExploreStats==='function')window.__syncoraExploreStats();") { rawStats ->
            val trimmed = rawStats?.trim().orEmpty()
            if (trimmed.isNotEmpty() && trimmed != "null") {
                runCatching {
                    val decoded = if (trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
                        org.json.JSONTokener(trimmed).nextValue() as? String
                    } else trimmed
                    if (!decoded.isNullOrBlank()) {
                        BrowserDiagnosticLog.record(
                            DiagCategory.PAGE,
                            DiagLevel.INFO,
                            "DOM scan stats",
                            url = currentUrlRef.get(),
                            detail = decoded
                        )
                    }
                }
            }
        }
    }

    val navigateTo: (String) -> Unit = { rawInput ->
        val trimmed = rawInput.trim()
        if (trimmed.equals(SYNCORA_HOME_URI, ignoreCase = true) || trimmed.isEmpty()) {
            focusManager.clearFocus()
            showStartPage = true
            addressText = ""
            isLoading = false
        } else {
            val target = resolveBrowserInput(trimmed)
            focusManager.clearFocus()
            showStartPage = false
            addressText = target
            currentUrl = target
            val targetDomain = domainForUrl(target)
            unblockDomain(targetDomain)
            allowedExternalDomain = targetDomain
            if (target.startsWith("http", ignoreCase = true) && !target.contains("google.com/search")) {
                recentUrls.remove(target)
                recentUrls.add(0, target)
                if (recentUrls.size > 8) recentUrls.removeAt(recentUrls.lastIndex)
            }
            resetStreamsForNewPage(target, currentPageTitle, true)
            webViewRef?.loadUrl(target)
        }
    }

    BackHandler(enabled = fullscreenView != null || !showStartPage) {
        when {
            fullscreenView != null -> exitFullscreen()
            showStreamsSheet -> showStreamsSheet = false
            webViewRef?.canGoBack() == true -> webViewRef?.goBack()
            else -> showStartPage = true
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    webViewRef?.onPause()
                    webViewRef?.pauseTimers()
                }
                Lifecycle.Event.ON_RESUME -> {
                    webViewRef?.resumeTimers()
                    webViewRef?.onResume()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (fullscreenView != null) setImmersiveBars(false)
            webViewRef?.apply {
                stopLoading()
                removeJavascriptInterface("SyncoraMediaBridge")
                clearCache(false)
                removeAllViews()
                destroy()
            }
            webViewRef = null
        }
    }

    val totalBlocked = blockedAdsCount + blockedRedirectsCount
    val bestStream = detectedStreams.firstOrNull()

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isCompactBrowser = maxWidth < 680.dp

        Column(modifier = Modifier.fillMaxSize()) {
            // Adaptive address bar: full-width URL pill on phones, single-row toolbar on tablets
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 5.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(
                        onClick = {
                            if (showStartPage) return@IconButton
                            if (webViewRef?.canGoBack() == true) {
                                webViewRef?.goBack()
                            } else {
                                showStartPage = true
                                addressText = ""
                            }
                        },
                        enabled = !showStartPage,
                        modifier = Modifier
                            .tvFocusHalo(CircleShape)
                            .testTag("browser_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.browser_cd_back),
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    if (!isCompactBrowser) {
                        IconButton(
                            onClick = { navigateTo(SYNCORA_HOME_URI) },
                            modifier = Modifier
                                .tvFocusHalo(CircleShape)
                                .testTag("browser_home_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Home,
                                contentDescription = "Home",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    OutlinedTextField(
                        value = addressText,
                        onValueChange = { addressText = it.take(1000) },
                        placeholder = {
                            Text(
                                text = "Search or enter URL",
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = if (!showStartPage && currentUrl.startsWith("https://")) {
                            {
                                Icon(
                                    imageVector = Icons.Outlined.Lock,
                                    contentDescription = null,
                                    tint = DiscordGreen,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        } else null,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        shape = CircleShape,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Go
                        ),
                        keyboardActions = KeyboardActions(
                            onGo = { navigateTo(addressText) }
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("browser_url_input")
                    )

                    if (!isCompactBrowser) {
                        // Wide screens keep Shield + Explorer + Log right in the top bar
                        Surface(
                            color = if (adShieldEnabled) DiscordGreen.copy(alpha = 0.14f)
                            else MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = CircleShape,
                            border = BorderStroke(
                                1.dp,
                                if (adShieldEnabled) DiscordGreen.copy(alpha = 0.5f)
                                else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .clickable { onToggleAdShield(!adShieldEnabled) }
                                .testTag("browser_shield_toggle")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Shield,
                                    contentDescription = if (adShieldEnabled) "Shield on" else "Shield off",
                                    tint = if (adShieldEnabled) DiscordGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                if (totalBlocked > 0) {
                                    Text(
                                        text = if (totalBlocked > 99) "99+" else "$totalBlocked",
                                        style = MonoMicroLabel,
                                        color = if (adShieldEnabled) DiscordGreen else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        Surface(
                            color = if (detectedStreams.isNotEmpty()) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                            else MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = CircleShape,
                            border = BorderStroke(
                                1.dp,
                                if (detectedStreams.isNotEmpty()) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                                else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .clickable {
                                    if (!showStartPage) triggerForceScan()
                                    showStreamsSheet = true
                                }
                                .testTag("browser_scan_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.VideoLibrary,
                                    contentDescription = "Video explorer",
                                    tint = if (detectedStreams.isNotEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "${detectedStreams.size}",
                                    style = MonoMicroLabel,
                                    color = if (detectedStreams.isNotEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        IconButton(
                            onClick = { showLogSheet = true },
                            modifier = Modifier
                                .tvFocusHalo(CircleShape)
                                .testTag("browser_log_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.BugReport,
                                contentDescription = stringResource(R.string.browser_log_title),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            if (!showStartPage) {
                                if (isLoading) webViewRef?.stopLoading() else webViewRef?.reload()
                            }
                        },
                        enabled = !showStartPage,
                        modifier = Modifier
                            .tvFocusHalo(CircleShape)
                            .testTag("browser_reload_button")
                    ) {
                        Icon(
                            imageVector = if (isLoading) Icons.Outlined.Close else Icons.Outlined.Refresh,
                            contentDescription = stringResource(R.string.browser_cd_reload),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            if (!showStartPage && isLoading && loadProgress in 1..99) {
                LinearProgressIndicator(
                    progress = { loadProgress / 100f },
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                )
            }

            // Viewport: WebView stays mounted (for instant resume/back) beneath the Start Page
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
            ) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            isFocusable = true
                            isFocusableInTouchMode = true
                            setLayerType(View.LAYER_TYPE_HARDWARE, null)

                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                databaseEnabled = true
                                mediaPlaybackRequiresUserGesture = false
                                loadWithOverviewMode = true
                                useWideViewPort = true
                                textZoom = 100
                                builtInZoomControls = true
                                displayZoomControls = false
                                setSupportZoom(true)
                                setSupportMultipleWindows(true)
                                javaScriptCanOpenWindowsAutomatically = false
                                cacheMode = WebSettings.LOAD_DEFAULT
                                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                userAgentString = userAgentString
                                    .replace("; wv", "")
                                    .replace(Regex("""Version/\d+\.\d+\s*"""), "")
                            }

                            val webViewInstance = this
                            val cleanUa = settings.userAgentString.orEmpty()
                            BrowserDiagnosticLog.lastUserAgent = cleanUa
                            CookieManager.getInstance().apply {
                                setAcceptCookie(true)
                                setAcceptThirdPartyCookies(webViewInstance, true)
                            }

                            // Inject BOTH deep video sniffer AND pop-ad shield into ALL frames (including cross-origin iframes) BEFORE any script runs!
                            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                                runCatching {
                                    WebViewCompat.addDocumentStartJavaScript(
                                        webViewInstance,
                                        ANTI_ADBLOCK_AND_REDIRECT_JS,
                                        setOf("*")
                                    )
                                }
                                runCatching {
                                    WebViewCompat.addDocumentStartJavaScript(
                                        webViewInstance,
                                        DEEP_MEDIA_SNIFFER_JS,
                                        setOf("*")
                                    )
                                }
                            }

                            addJavascriptInterface(
                                object {
                                    @JavascriptInterface
                                    fun isShieldEnabled(): Boolean = currentAdShield

                                    @JavascriptInterface
                                    fun onMediaFound(url: String?, title: String?, tag: String?) {
                                        val safeUrl = url.orEmpty().trim()
                                        if (safeUrl.isNotEmpty()) {
                                            post {
                                                addDetectedStream(
                                                    safeUrl,
                                                    title.orEmpty().ifBlank { currentTitleRef.get() },
                                                    tag.orEmpty().ifBlank { "NET" }
                                                )
                                            }
                                        }
                                    }

                                    @JavascriptInterface
                                    fun onMediaFoundJson(json: String?) {
                                        val raw = json.orEmpty().trim()
                                        if (raw.startsWith("{")) {
                                            post {
                                                runCatching { ingestExplorerObject(JSONObject(raw)) }
                                            }
                                        }
                                    }

                                    @JavascriptInterface
                                    fun isDomainBlocked(url: String?): Boolean {
                                        val safe = url.orEmpty().trim()
                                        if (safe.isEmpty()) return false
                                        val d = MediaUrlParser.registrableDomain(
                                            runCatching { safe.toUri().host.orEmpty() }.getOrDefault("")
                                        ).lowercase(Locale.ROOT)
                                        return d.isNotBlank() && d in blockedDomainsRef.get()
                                    }

                                    @JavascriptInterface
                                    fun onRedirectBlocked(url: String?) {
                                        post {
                                            handleExternalRedirect(url.orEmpty().trim())
                                        }
                                    }
                                },
                                "SyncoraMediaBridge"
                            )

                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    loadProgress = newProgress
                                    isLoading = newProgress < 100
                                }

                                override fun onReceivedTitle(view: WebView?, title: String?) {
                                    val clean = title.orEmpty().trim()
                                    if (clean.isNotEmpty()) {
                                        currentPageTitle = clean
                                        val u = view?.url.orEmpty()
                                        if (u.startsWith("http", true)) {
                                            val direct = MediaUrlParser.detectSupportedPageMedia(u, clean)
                                            if (direct != null) addDetectedStream(direct.normalizedUrl, direct.suggestedTitle, "PAGE")
                                        }
                                    }
                                }

                                override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                                    if (view == null) return
                                    if (fullscreenView != null) {
                                        callback?.onCustomViewHidden()
                                        return
                                    }
                                    fullscreenView = view
                                    fullscreenCallback = callback
                                    setImmersiveBars(true)
                                }

                                override fun onHideCustomView() {
                                    exitFullscreen()
                                }

                                override fun onCreateWindow(
                                    view: WebView?,
                                    isDialog: Boolean,
                                    isUserGesture: Boolean,
                                    resultMsg: Message?
                                ): Boolean {
                                    // Strict anti-popunder: never allow ad popups to hijack the browser tab
                                    if (!currentAdShield) {
                                        val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                                        val temp = WebView(ctx).apply {
                                            webViewClient = object : WebViewClient() {
                                                override fun shouldOverrideUrlLoading(w: WebView?, req: WebResourceRequest?): Boolean {
                                                    req?.url?.toString()?.takeIf { it.startsWith("http", true) }?.let { view?.loadUrl(it) }
                                                    destroy()
                                                    return true
                                                }
                                            }
                                        }
                                        transport.webView = temp
                                        resultMsg.sendToTarget()
                                        return true
                                    }
                                    val hitTest = view?.hitTestResult
                                    val isRealLinkTap = hitTest?.type == WebView.HitTestResult.SRC_ANCHOR_TYPE ||
                                        hitTest?.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE
                                    if (!isUserGesture || !isRealLinkTap) {
                                        blockedRedirectsCount += 1
                                        return false
                                    }
                                    val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                                    val pageBaseDomain = MediaUrlParser.registrableDomain(runCatching { currentUrl.toUri().host.orEmpty() }.getOrDefault(""))
                                    val temp = WebView(ctx).apply {
                                        webViewClient = object : WebViewClient() {
                                            override fun shouldOverrideUrlLoading(w: WebView?, req: WebResourceRequest?): Boolean {
                                                val targetUrl = req?.url?.toString().orEmpty()
                                                val targetHost = req?.url?.host.orEmpty()
                                                val targetDomain = MediaUrlParser.registrableDomain(targetHost)
                                                val blocked = MediaUrlParser.isRedirectTrapUrl(targetUrl) ||
                                                    MediaUrlParser.isBlockedAdRequest(targetHost, req?.url?.encodedQuery.orEmpty()) ||
                                                    isDomainSilentlyBlocked(targetUrl)
                                                if (blocked) {
                                                    view?.post { blockedRedirectsCount += 1 }
                                                } else if (targetDomain == pageBaseDomain || MediaUrlParser.isKnownVideoEmbedUrl(targetUrl)) {
                                                    view?.loadUrl(targetUrl)
                                                } else {
                                                    view?.post { handleExternalRedirect(targetUrl) }
                                                }
                                                destroy()
                                                return true
                                            }
                                        }
                                    }
                                    transport.webView = temp
                                    resultMsg.sendToTarget()
                                    return true
                                }
                            }

                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val targetUri = request?.url ?: return false
                                    val targetStr = targetUri.toString()
                                    val scheme = targetUri.scheme?.lowercase().orEmpty()
                                    // Never let ad scripts bounce users out to Play Store / Telegram / intent:// apps
                                    if (scheme != "http" && scheme != "https") {
                                        blockedRedirectsCount += 1
                                        return true
                                    }
                                    if (!currentAdShield) return false

                                    val host = targetUri.host.orEmpty()
                                    val pathAndQuery = targetUri.encodedPath.orEmpty() + "?" + targetUri.encodedQuery.orEmpty()
                                    if (MediaUrlParser.isRedirectTrapUrl(targetStr) ||
                                        MediaUrlParser.isBlockedAdRequest(host, pathAndQuery)
                                    ) {
                                        view?.post { blockedRedirectsCount += 1 }
                                        return true
                                    }
                                    // Strict Pop-Ad Firewall: block unexpected cross-domain main-frame redirects
                                    // EVEN when the ad script piggybacks on the user's Play tap (hasGesture == true)!
                                    if (request.isForMainFrame) {
                                        val curHost = runCatching { currentUrl.toUri().host.orEmpty().lowercase() }.getOrDefault("")
                                        val targetDomain = MediaUrlParser.registrableDomain(host)
                                        val currentDomain = MediaUrlParser.registrableDomain(curHost)
                                        val onSearchEngine = curHost.contains("google.") ||
                                            curHost.contains("bing.com") ||
                                            curHost.contains("duckduckgo.com") ||
                                            curHost.contains("archive.org")
                                        val isUserApproved = targetDomain.isNotEmpty() && targetDomain == allowedExternalDomain
                                        val isKnownMedia = MediaUrlParser.isKnownVideoEmbedUrl(targetStr) ||
                                            MediaUrlParser.isDirectVideoStreamUrl(targetStr)
                                        if (curHost.isNotEmpty() &&
                                            targetDomain != currentDomain &&
                                            !onSearchEngine &&
                                            !isUserApproved &&
                                            !isKnownMedia
                                        ) {
                                            view?.post { handleExternalRedirect(targetStr) }
                                            return true
                                        }
                                    }
                                    return false
                                }

                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): WebResourceResponse? {
                                    val reqUri = request?.url ?: return super.shouldInterceptRequest(view, request)
                                    val reqUrlStr = reqUri.toString()
                                    val host = reqUri.host.orEmpty()
                                    val pathAndQuery = reqUri.encodedPath.orEmpty() + "?" + reqUri.encodedQuery.orEmpty()

                                    // Bait-safe null-route responses so anti-adblock checks pass cleanly
                                    if (currentAdShield && MediaUrlParser.isBlockedAdRequest(host, pathAndQuery)) {
                                        view?.post { blockedAdsCount += 1 }
                                        return when {
                                            MediaUrlParser.isAdScriptUrl(reqUrlStr) -> WebResourceResponse(
                                                "application/javascript",
                                                "utf-8",
                                                ByteArrayInputStream("/*syncora*/".toByteArray())
                                            )
                                            MediaUrlParser.isAdCssUrl(reqUrlStr) -> WebResourceResponse(
                                                "text/css",
                                                "utf-8",
                                                ByteArrayInputStream(ByteArray(0))
                                            )
                                            MediaUrlParser.isTrackingPixelUrl(reqUrlStr) -> WebResourceResponse(
                                                "image/gif",
                                                "binary",
                                                ByteArrayInputStream(TRANSPARENT_GIF_BYTES)
                                            )
                                            else -> WebResourceResponse(
                                                "text/plain",
                                                "utf-8",
                                                ByteArrayInputStream(ByteArray(0))
                                            )
                                        }
                                    }

                                    // Deep network stream sniffing (URL patterns + embeds)
                                    val snapshotTitle = currentTitleRef.get()
                                    val snapshotUrl = currentUrlRef.get()
                                    if (MediaUrlParser.isDirectVideoStreamUrl(reqUrlStr) ||
                                        MediaUrlParser.isKnownVideoEmbedUrl(reqUrlStr)
                                    ) {
                                        view?.post {
                                            addDetectedStream(reqUrlStr, snapshotTitle, "NET")
                                        }
                                    }
                                    // Always probe candidate PHP / extensionless streaming URLs with Range + magic bytes
                                    if (StreamProbe.shouldProbeRequest(reqUrlStr, request.requestHeaders)) {
                                        val ref = request.requestHeaders?.get("Referer").orEmpty().ifBlank { snapshotUrl }
                                        scope.launch {
                                            val sniffed = StreamProbe.probe(reqUrlStr, ref, cleanUa)
                                            if (sniffed != null) {
                                                addSniffedStream(sniffed, snapshotTitle)
                                            }
                                        }
                                    }
                                    return super.shouldInterceptRequest(view, request)
                                }

                                override fun onLoadResource(view: WebView?, url: String?) {
                                    super.onLoadResource(view, url)
                                    val safeUrl = url.orEmpty()
                                    if (MediaUrlParser.isDirectVideoStreamUrl(safeUrl) ||
                                        MediaUrlParser.isKnownVideoEmbedUrl(safeUrl)
                                    ) {
                                        view?.post { addDetectedStream(safeUrl, currentPageTitle, "RES") }
                                    }
                                }

                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    val safeUrl = url.orEmpty()
                                    if (safeUrl.startsWith("http", true)) {
                                        currentUrl = safeUrl
                                        addressText = safeUrl
                                        BrowserDiagnosticLog.record(
                                            DiagCategory.PAGE,
                                            DiagLevel.INFO,
                                            "Page started",
                                            url = safeUrl
                                        )
                                        resetStreamsForNewPage(safeUrl, currentPageTitle, false)
                                    }
                                    canGoBack = view?.canGoBack() == true
                                    if (currentAdShield) {
                                        view?.evaluateJavascript(ANTI_ADBLOCK_AND_REDIRECT_JS, null)
                                    }
                                    view?.evaluateJavascript(DEEP_MEDIA_SNIFFER_JS, null)
                                }

                                override fun doUpdateVisitedHistory(
                                    view: WebView?,
                                    url: String?,
                                    isReload: Boolean
                                ) {
                                    val safeUrl = url.orEmpty()
                                    if (safeUrl.startsWith("http", true)) {
                                        currentUrl = safeUrl
                                        addressText = safeUrl
                                        val direct = MediaUrlParser.detectSupportedPageMedia(safeUrl, view?.title.orEmpty())
                                        if (direct != null) addDetectedStream(direct.normalizedUrl, direct.suggestedTitle, "PAGE")
                                    }
                                    canGoBack = view?.canGoBack() == true
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    isLoading = false
                                    loadProgress = 100
                                    val safeUrl = url.orEmpty()
                                    val title = view?.title.orEmpty()
                                    if (title.isNotBlank()) currentPageTitle = title
                                    if (safeUrl.startsWith("http", true)) {
                                        BrowserDiagnosticLog.record(
                                            DiagCategory.PAGE,
                                            DiagLevel.OK,
                                            "Page finished",
                                            url = safeUrl,
                                            detail = "title=${title.take(100)} streams=${detectedStreams.size}"
                                        )
                                        val direct = MediaUrlParser.detectSupportedPageMedia(safeUrl, title)
                                        if (direct != null) addDetectedStream(direct.normalizedUrl, direct.suggestedTitle, "PAGE")
                                    }
                                    canGoBack = view?.canGoBack() == true
                                    if (currentAdShield) {
                                        view?.evaluateJavascript(ANTI_ADBLOCK_AND_REDIRECT_JS, null)
                                    }
                                    view?.evaluateJavascript(DEEP_MEDIA_SNIFFER_JS, null)
                                    view?.post { triggerForceScan() }
                                    view?.postDelayed({ triggerForceScan() }, 1500L)
                                }
                            }

                            webViewRef = this
                        }
                    },
                    update = { webViewRef = it },
                    modifier = Modifier.fillMaxSize()
                )

                // Beautiful Search-Engine Home overlay
                if (showStartPage) {
                    BrowserStartPage(
                        adShieldEnabled = adShieldEnabled,
                        blockedAds = blockedAdsCount,
                        blockedRedirects = blockedRedirectsCount,
                        recentUrls = recentUrls,
                        onNavigate = navigateTo
                    )
                }

                // Redirect permission prompt: Open once, Block permanently, or ignore (auto-blocks after 6s)
                val blockedTarget = blockedRedirectBanner
                androidx.compose.animation.AnimatedVisibility(
                    visible = blockedTarget != null && !showStartPage && fullscreenView == null,
                    enter = fadeIn() + slideInVertically(initialOffsetY = { -it }),
                    exit = fadeOut() + slideOutVertically(targetOffsetY = { -it }),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    if (blockedTarget != null) {
                        val blockedHost = runCatching { blockedTarget.toUri().host.orEmpty() }.getOrDefault("site")
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.98f),
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            tonalElevation = 6.dp
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Shield,
                                    contentDescription = null,
                                    tint = DiscordGreen,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Open $blockedHost?",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .weight(1f, fill = false)
                                        .padding(horizontal = 4.dp)
                                )
                                TextButton(
                                    onClick = {
                                        blockDomainPermanently(domainForUrl(blockedTarget))
                                        blockedRedirectBanner = null
                                    },
                                    modifier = Modifier.testTag("redirect_block_button")
                                ) {
                                    Text("Block")
                                }
                                TextButton(
                                    onClick = {
                                        val allowUrl = blockedTarget
                                        val domain = domainForUrl(allowUrl)
                                        unblockDomain(domain)
                                        allowedExternalDomain = domain
                                        blockedRedirectBanner = null
                                        navigateTo(allowUrl)
                                    },
                                    modifier = Modifier.testTag("redirect_open_button")
                                ) {
                                    Text("Open")
                                }
                            }
                        }
                    }
                }

                // Floating BrowserHere-style detected video pill + stream count
                androidx.compose.animation.AnimatedVisibility(
                    visible = !showStartPage && bestStream != null && fullscreenView == null,
                    enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                    exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 12.dp, vertical = 14.dp)
                ) {
                    if (bestStream != null) {
                        val posterUrl = if (bestStream.media.type == MediaSourceType.YOUTUBE && bestStream.media.youtubeId.isNotBlank()) {
                            MediaUrlParser.youtubeThumbnailUrl(bestStream.media.youtubeId).orEmpty()
                        } else ""

                        Surface(
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                            shape = RoundedCornerShape(22.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.48f)),
                            tonalElevation = 8.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("browser_detected_banner")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                // Expand full detected list (like BrowserHere/1DM sniffer)
                                Surface(
                                    color = DiscordGreen.copy(alpha = 0.14f),
                                    shape = CircleShape,
                                    border = BorderStroke(1.dp, DiscordGreen.copy(alpha = 0.45f)),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(CircleShape)
                                        .clickable { showStreamsSheet = true }
                                        .testTag("browser_streams_list_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.VideoLibrary,
                                            contentDescription = "Detected videos",
                                            tint = DiscordGreen,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "${detectedStreams.size}",
                                            style = MonoMicroLabel,
                                            color = DiscordGreen
                                        )
                                    }
                                }

                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { showStreamsSheet = true },
                                    verticalArrangement = Arrangement.spacedBy(1.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = if (bestStream.isEmbedPage) "EMBED" else bestStream.quality,
                                            style = MonoMicroLabel,
                                            color = if (bestStream.isEmbedPage) DriftAmber else DiscordGreen
                                        )
                                        Text(
                                            text = bestStream.host.ifBlank { bestStream.sourceTag },
                                            style = MonoMicroLabel,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = bestStream.media.suggestedTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Button(
                                    onClick = {
                                        if (bestStream.isEmbedPage) {
                                            BrowserDiagnosticLog.record(
                                                DiagCategory.DETECT,
                                                DiagLevel.INFO,
                                                "Opening embed extractor (banner) [${bestStream.host}]",
                                                url = bestStream.media.normalizedUrl,
                                                detail = "ref=${BrowserDiagnosticLog.getReferer(bestStream.media.normalizedUrl) ?: currentUrl}"
                                            )
                                            extractingEmbed = bestStream
                                        } else {
                                            BrowserDiagnosticLog.record(
                                                DiagCategory.PLAY,
                                                DiagLevel.INFO,
                                                "User tapped Watch (banner) [${bestStream.sourceTag}/${bestStream.quality}]",
                                                url = bestStream.media.normalizedUrl,
                                                detail = "type=${bestStream.media.type} embed=${bestStream.isEmbedPage} ref=${BrowserDiagnosticLog.getReferer(bestStream.media.normalizedUrl) ?: "-"}"
                                            )
                                            onWatchWithFriends(
                                                bestStream.media.suggestedTitle.take(80),
                                                bestStream.media.normalizedUrl,
                                                posterUrl
                                            )
                                        }
                                    },
                                    enabled = !busy,
                                    shape = CircleShape,
                                    colors = if (bestStream.isEmbedPage) {
                                        ButtonDefaults.buttonColors(
                                            containerColor = DriftAmber,
                                            contentColor = Color.Black
                                        )
                                    } else {
                                        ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.onBackground,
                                            contentColor = MaterialTheme.colorScheme.background
                                        )
                                    },
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("browser_watch_with_friends_button")
                                ) {
                                    if (busy) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            color = MaterialTheme.colorScheme.background,
                                            strokeWidth = 2.dp
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Outlined.PlayArrow,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = if (bestStream.isEmbedPage) {
                                                stringResource(R.string.browser_extract_stream)
                                            } else {
                                                stringResource(R.string.browser_watch_with_friends)
                                            },
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Sleek bottom browser toolbar for compact phones (Home / Shield / Explorer / Log)
            if (isCompactBrowser && fullscreenView == null) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { navigateTo(SYNCORA_HOME_URI) },
                            modifier = Modifier
                                .tvFocusHalo(CircleShape)
                                .testTag("browser_home_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Home,
                                contentDescription = "Home",
                                modifier = Modifier.size(21.dp)
                            )
                        }

                        Surface(
                            color = if (adShieldEnabled) DiscordGreen.copy(alpha = 0.14f)
                            else MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = CircleShape,
                            border = BorderStroke(
                                1.dp,
                                if (adShieldEnabled) DiscordGreen.copy(alpha = 0.5f)
                                else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .clickable { onToggleAdShield(!adShieldEnabled) }
                                .testTag("browser_shield_toggle")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Shield,
                                    contentDescription = if (adShieldEnabled) "Shield on" else "Shield off",
                                    tint = if (adShieldEnabled) DiscordGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (totalBlocked > 99) "99+" else "$totalBlocked",
                                    style = MonoMicroLabel,
                                    color = if (adShieldEnabled) DiscordGreen else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Surface(
                            color = if (detectedStreams.isNotEmpty()) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                            else MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = CircleShape,
                            border = BorderStroke(
                                1.dp,
                                if (detectedStreams.isNotEmpty()) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                                else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .clickable {
                                    if (!showStartPage) triggerForceScan()
                                    showStreamsSheet = true
                                }
                                .testTag("browser_scan_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.VideoLibrary,
                                    contentDescription = "Video explorer",
                                    tint = if (detectedStreams.isNotEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "${detectedStreams.size}",
                                    style = MonoMicroLabel,
                                    color = if (detectedStreams.isNotEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        IconButton(
                            onClick = { showLogSheet = true },
                            modifier = Modifier
                                .tvFocusHalo(CircleShape)
                                .testTag("browser_log_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.BugReport,
                                contentDescription = stringResource(R.string.browser_log_title),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }

        // Detected Streams Picker Sheet (Video Explorer style)
        if (showStreamsSheet) {
            val hlsCount = detectedStreams.count { it.media.type == MediaSourceType.HLS || it.quality == "HLS" || it.quality == "MASTER" }
            val embedCount = detectedStreams.count { it.sourceTag == "EMBED" || it.media.type == MediaSourceType.YOUTUBE }
            val videoCount = detectedStreams.count { it.media.type == MediaSourceType.DIRECT && it.sourceTag != "EMBED" }
            val filteredStreams = when (streamFilter) {
                "HLS" -> detectedStreams.filter { it.media.type == MediaSourceType.HLS || it.quality == "HLS" || it.quality == "MASTER" }
                "VIDEO" -> detectedStreams.filter { it.media.type == MediaSourceType.DIRECT && it.sourceTag != "EMBED" }
                "EMBED" -> detectedStreams.filter { it.sourceTag == "EMBED" || it.media.type == MediaSourceType.YOUTUBE }
                else -> detectedStreams.toList()
            }

            ModalBottomSheet(
                onDismissRequest = { showStreamsSheet = false },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp)
                        .padding(bottom = 26.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Video explorer (${detectedStreams.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(
                                onClick = { showLogSheet = true },
                                modifier = Modifier.testTag("browser_open_log_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.BugReport,
                                    contentDescription = null,
                                    tint = if (diagEntries.any { it.level == DiagLevel.ERROR }) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("${stringResource(R.string.browser_log_open)} (${diagEntries.size})")
                            }
                            TextButton(
                                onClick = { if (!showStartPage) triggerForceScan() },
                                modifier = Modifier.testTag("browser_rescan_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Rescan")
                            }
                        }
                    }

                    if (detectedStreams.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = streamFilter == "ALL",
                                onClick = { streamFilter = "ALL" },
                                label = { Text("All (${detectedStreams.size})", maxLines = 1) },
                                modifier = Modifier.testTag("explorer_filter_all")
                            )
                            if (videoCount > 0) {
                                FilterChip(
                                    selected = streamFilter == "VIDEO",
                                    onClick = { streamFilter = "VIDEO" },
                                    label = { Text("MP4 ($videoCount)", maxLines = 1) },
                                    modifier = Modifier.testTag("explorer_filter_video")
                                )
                            }
                            if (hlsCount > 0) {
                                FilterChip(
                                    selected = streamFilter == "HLS",
                                    onClick = { streamFilter = "HLS" },
                                    label = { Text("HLS ($hlsCount)", maxLines = 1) },
                                    modifier = Modifier.testTag("explorer_filter_hls")
                                )
                            }
                            if (embedCount > 0) {
                                FilterChip(
                                    selected = streamFilter == "EMBED",
                                    onClick = { streamFilter = "EMBED" },
                                    label = { Text("Embed ($embedCount)", maxLines = 1) },
                                    modifier = Modifier.testTag("explorer_filter_embed")
                                )
                            }
                        }
                    }

                    if (filteredStreams.isEmpty()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "No videos found yet",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Play a video on the page, then tap Rescan. MP4, HLS/M3U8, WebM, and direct video links will appear here.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                TextButton(
                                    onClick = { showLogSheet = true },
                                    modifier = Modifier.testTag("browser_empty_open_log_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.BugReport,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("${stringResource(R.string.browser_log_open)} (${diagEntries.size})")
                                }
                            }
                        }
                    }

                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(filteredStreams, key = { it.media.normalizedUrl }) { stream ->
                            val posterUrl = when {
                                stream.posterUrl.isNotBlank() -> stream.posterUrl
                                stream.media.type == MediaSourceType.YOUTUBE && stream.media.youtubeId.isNotBlank() ->
                                    MediaUrlParser.youtubeThumbnailUrl(stream.media.youtubeId).orEmpty()
                                else -> ""
                            }
                            val urlPathHint = runCatching {
                                val u = stream.media.normalizedUrl.toUri()
                                val p = u.path.orEmpty()
                                val q = u.encodedQuery?.let { "?$it" }.orEmpty()
                                (p + q).take(72)
                            }.getOrDefault("")
                            val metaBits = buildList {
                                add(stream.quality)
                                if (stream.host.isNotBlank()) add(stream.host)
                                if (stream.width > 0 && stream.height > 0) add("${stream.width}x${stream.height}")
                                if (stream.durationSec > 0) add(formatDurationSec(stream.durationSec))
                                if (stream.contentLengthBytes > 0L) add(formatMediaSize(stream.contentLengthBytes))
                            }.joinToString(" · ")
                            val isCopied = copiedStreamUrl == stream.media.normalizedUrl

                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier.size(width = 72.dp, height = 44.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (posterUrl.isNotBlank()) {
                                                AsyncImage(
                                                    model = posterUrl,
                                                    contentDescription = stream.media.suggestedTitle,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            } else {
                                                Text(
                                                    text = stream.quality.take(6),
                                                    style = MonoMicroLabel,
                                                    color = if (stream.media.type == MediaSourceType.HLS) DiscordGreen else MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = stream.media.suggestedTitle,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            val isEmbedItem = stream.isEmbedPage
                                            Text(
                                                text = if (isEmbedItem) "$metaBits · EMBED HTML" else metaBits,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (isEmbedItem) DriftAmber else DiscordGreen,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (urlPathHint.isNotBlank()) {
                                                Text(
                                                    text = urlPathHint,
                                                    style = MonoMicroLabel,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        TextButton(
                                            onClick = {
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                cm?.setPrimaryClip(ClipData.newPlainText("Video link", stream.media.normalizedUrl))
                                                copiedStreamUrl = stream.media.normalizedUrl
                                            },
                                            modifier = Modifier.testTag("explorer_copy_link_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.ContentCopy,
                                                contentDescription = "Copy video link",
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(if (isCopied) "Copied" else "Copy")
                                        }
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Button(
                                            onClick = {
                                                if (stream.isEmbedPage) {
                                                    BrowserDiagnosticLog.record(
                                                        DiagCategory.DETECT,
                                                        DiagLevel.INFO,
                                                        "Opening embed extractor (explorer) [${stream.host}]",
                                                        url = stream.media.normalizedUrl,
                                                        detail = "ref=${BrowserDiagnosticLog.getReferer(stream.media.normalizedUrl) ?: currentUrl}"
                                                    )
                                                    showStreamsSheet = false
                                                    extractingEmbed = stream
                                                } else {
                                                    BrowserDiagnosticLog.record(
                                                        DiagCategory.PLAY,
                                                        DiagLevel.INFO,
                                                        "User tapped Watch (explorer) [${stream.sourceTag}/${stream.quality}]",
                                                        url = stream.media.normalizedUrl,
                                                        detail = "type=${stream.media.type} embed=${stream.isEmbedPage} ref=${BrowserDiagnosticLog.getReferer(stream.media.normalizedUrl) ?: "-"}"
                                                    )
                                                    showStreamsSheet = false
                                                    onWatchWithFriends(
                                                        stream.media.suggestedTitle.take(80),
                                                        stream.media.normalizedUrl,
                                                        posterUrl
                                                    )
                                                }
                                            },
                                            shape = CircleShape,
                                            colors = if (stream.isEmbedPage) {
                                                ButtonDefaults.buttonColors(
                                                    containerColor = DriftAmber,
                                                    contentColor = Color.Black
                                                )
                                            } else {
                                                ButtonDefaults.buttonColors()
                                            },
                                            modifier = Modifier.testTag("explorer_watch_button")
                                        ) {
                                            Text(
                                                if (stream.isEmbedPage) {
                                                    stringResource(R.string.browser_extract_stream)
                                                } else {
                                                    "Watch together"
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        val activeEmbed = extractingEmbed
        if (activeEmbed != null) {
            EmbedExtractorOverlay(
                embedUrl = activeEmbed.media.normalizedUrl,
                embedTitle = activeEmbed.media.suggestedTitle,
                parentReferer = BrowserDiagnosticLog.getReferer(activeEmbed.media.normalizedUrl)
                    .orEmpty()
                    .ifBlank { currentUrl },
                adShieldEnabled = adShieldEnabled,
                onStreamExtracted = { url, title, tag, bytes, ref ->
                    BrowserDiagnosticLog.recordReferer(url, ref)
                    extractingEmbed = null
                    upsertDetectedStream(url, title, tag, "", 0, 0, 0, bytes)
                },
                onOpenLog = { showLogSheet = true },
                onDismiss = { extractingEmbed = null }
            )
        }

        if (showLogSheet) {
            BrowserLogSheet(
                currentPageUrl = currentUrl,
                currentPageTitle = currentPageTitle,
                userAgent = BrowserDiagnosticLog.lastUserAgent,
                detectedStreams = detectedStreams.toList(),
                onDismiss = { showLogSheet = false }
            )
        }

        // True fullscreen overlay for HTML5/Web video players
        val fsView = fullscreenView
        if (fsView != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .zIndex(100f)
            ) {
                AndroidView(
                    factory = { ctx ->
                        FrameLayout(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            (fsView.parent as? ViewGroup)?.removeView(fsView)
                            addView(fsView)
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
                IconButton(
                    onClick = exitFullscreen,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                        .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                        .testTag("browser_exit_fullscreen_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Exit fullscreen",
                        tint = Color.White
                    )
                }
            }
        }
    }
}

private fun resolveBrowserInput(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return GOOGLE_HOME_URL
    if (trimmed.startsWith("http://", ignoreCase = true) ||
        trimmed.startsWith("https://", ignoreCase = true)
    ) {
        return trimmed
    }
    if (trimmed.contains('.') && !trimmed.contains(' ')) {
        return "https://$trimmed"
    }
    val encoded = URLEncoder.encode(trimmed, "UTF-8")
    return "https://www.google.com/search?hl=en&q=$encoded"
}

private fun formatMediaSize(bytes: Long): String = when {
    bytes >= 1024L * 1024 * 1024 -> String.format(Locale.US, "%.1f GB", bytes / (1024.0 * 1024 * 1024))
    bytes >= 1024L * 1024 -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024))
    bytes >= 1024L -> "${bytes / 1024L} KB"
    else -> "$bytes B"
}

private fun formatDurationSec(seconds: Int): String {
    val s = seconds.coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, sec)
    else String.format(Locale.US, "%02d:%02d", m, sec)
}
