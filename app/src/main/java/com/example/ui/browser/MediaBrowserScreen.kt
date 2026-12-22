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
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.example.R
import com.example.auth.findActivity
import com.example.data.MediaSourceType
import com.example.data.MediaUrlParser
import com.example.data.ParsedMedia
import com.example.ui.components.tvFocusHalo
import com.example.ui.theme.DiscordGreen
import com.example.ui.theme.MonoMicroLabel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.ByteArrayInputStream
import java.net.URLEncoder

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
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val detectedStreams = remember { mutableStateListOf<DetectedStream>() }
    val recentUrls = remember { mutableStateListOf<String>() }

    var fullscreenView by remember { mutableStateOf<View?>(null) }
    var fullscreenCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }

    // Auto-hide blocked redirect toast after 4s
    LaunchedEffect(blockedRedirectBanner) {
        if (blockedRedirectBanner != null) {
            delay(4000L)
            blockedRedirectBanner = null
        }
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

    val addDetectedStream: (String, String, String) -> Unit = { rawUrl, title, sourceTag ->
        val cleanUrl = rawUrl.trim()
        if (cleanUrl.startsWith("http", ignoreCase = true) && !MediaUrlParser.isVideoNoiseOrAd(cleanUrl)) {
            val parsed = MediaUrlParser.detectSupportedPageMedia(cleanUrl, title)
                ?: if (MediaUrlParser.isDirectVideoStreamUrl(cleanUrl) || MediaUrlParser.isKnownVideoEmbedUrl(cleanUrl)) {
                    MediaUrlParser.parse(cleanUrl, title).getOrNull()
                } else null
            if (parsed != null) {
                val existingIdx = detectedStreams.indexOfFirst { it.media.normalizedUrl == parsed.normalizedUrl }
                if (existingIdx < 0) {
                    val host = runCatching { parsed.normalizedUrl.toUri().host.orEmpty().removePrefix("www.") }.getOrDefault("")
                    val stream = DetectedStream(
                        media = parsed,
                        quality = MediaUrlParser.inferQualityBadge(parsed.normalizedUrl, parsed.type),
                        host = host,
                        sourceTag = sourceTag,
                        score = MediaUrlParser.scoreMediaCandidate(parsed.normalizedUrl, parsed.type)
                    )
                    detectedStreams.add(stream)
                    detectedStreams.sortByDescending { it.score }
                    if (detectedStreams.size > 16) {
                        detectedStreams.removeAt(detectedStreams.lastIndex)
                    }
                }
            }
        }
    }

    val addSniffedStream: (SniffedMediaResult, String) -> Unit = { sniffed, title ->
        val existingIdx = detectedStreams.indexOfFirst { it.media.normalizedUrl == sniffed.url }
        if (existingIdx < 0) {
            val host = runCatching { sniffed.url.toUri().host.orEmpty().removePrefix("www.") }.getOrDefault("")
            val safeTitle = title.ifBlank { host.ifBlank { "Stream" } }.take(120)
            val parsed = ParsedMedia(
                normalizedUrl = sniffed.url,
                type = sniffed.type,
                youtubeId = MediaUrlParser.extractYoutubeId(sniffed.url).orEmpty(),
                suggestedTitle = safeTitle
            )
            val baseScore = MediaUrlParser.scoreMediaCandidate(sniffed.url, sniffed.type)
            val sizeBonus = when {
                sniffed.contentLengthBytes >= 100L * 1024 * 1024 -> 35
                sniffed.contentLengthBytes >= 10L * 1024 * 1024 -> 20
                sniffed.type == MediaSourceType.HLS -> 25
                else -> 0
            }
            detectedStreams.add(
                DetectedStream(
                    media = parsed,
                    quality = sniffed.qualityHint,
                    host = host,
                    sourceTag = "DEEP",
                    score = baseScore + sizeBonus
                )
            )
            detectedStreams.sortByDescending { it.score }
            if (detectedStreams.size > 20) {
                detectedStreams.removeAt(detectedStreams.lastIndex)
            }
        }
    }

    val resetStreamsForNewPage: (String, String) -> Unit = { url, title ->
        detectedStreams.clear()
        StreamProbe.resetPage()
        val direct = MediaUrlParser.detectSupportedPageMedia(url, title)
        if (direct != null) {
            addDetectedStream(direct.normalizedUrl, direct.suggestedTitle, "PAGE")
        }
    }

    val triggerForceScan: () -> Unit = {
        webViewRef?.evaluateJavascript(DEEP_MEDIA_SNIFFER_JS, null)
        webViewRef?.evaluateJavascript("if(window.__syncoraForceScan)window.__syncoraForceScan();", null)
        webViewRef?.evaluateJavascript("if(typeof window.__syncoraGrabActiveVideo==='function')window.__syncoraGrabActiveVideo();") { value ->
            val unquoted = value?.trim('"')?.trim('\'').orEmpty()
            if (unquoted.startsWith("http", ignoreCase = true)) {
                addDetectedStream(unquoted, currentPageTitle, "ACTIVE")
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
            allowedExternalDomain = MediaUrlParser.registrableDomain(
                runCatching { target.toUri().host.orEmpty() }.getOrDefault("")
            )
            if (target.startsWith("http", ignoreCase = true) && !target.contains("google.com/search")) {
                recentUrls.remove(target)
                recentUrls.add(0, target)
                if (recentUrls.size > 8) recentUrls.removeAt(recentUrls.lastIndex)
            }
            resetStreamsForNewPage(target, currentPageTitle)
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

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Sleek slim single-row floating address bar
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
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
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    IconButton(
                        onClick = { navigateTo(SYNCORA_HOME_URI) },
                        modifier = Modifier
                            .tvFocusHalo(CircleShape)
                            .testTag("browser_home_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Home,
                            contentDescription = "Home",
                            modifier = Modifier.size(19.dp)
                        )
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
                        textStyle = MaterialTheme.typography.bodySmall.copy(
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

                    // Compact Shield badge button (shows live blocked ads + redirects count)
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
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Shield,
                                contentDescription = if (adShieldEnabled) "Shield on" else "Shield off",
                                tint = if (adShieldEnabled) DiscordGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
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

                    // Deep Scan Video Radar button (always reachable, shows live stream count)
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
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.VideoLibrary,
                                contentDescription = "Video explorer",
                                tint = if (detectedStreams.isNotEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "${detectedStreams.size}",
                                style = MonoMicroLabel,
                                color = if (detectedStreams.isNotEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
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
                            modifier = Modifier.size(19.dp)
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
                                                    title.orEmpty().ifBlank { currentPageTitle },
                                                    tag.orEmpty().ifBlank { "NET" }
                                                )
                                            }
                                        }
                                    }

                                    @JavascriptInterface
                                    fun onRedirectBlocked(url: String?) {
                                        post {
                                            blockedRedirectsCount += 1
                                            val safe = url.orEmpty().trim()
                                            if (safe.startsWith("http", true) && !MediaUrlParser.isRedirectTrapUrl(safe)) {
                                                blockedRedirectBanner = safe
                                            }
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
                                                    MediaUrlParser.isBlockedAdRequest(targetHost, req?.url?.encodedQuery.orEmpty())
                                                if (blocked) {
                                                    view?.post { blockedRedirectsCount += 1 }
                                                } else if (targetDomain == pageBaseDomain || MediaUrlParser.isKnownVideoEmbedUrl(targetUrl)) {
                                                    view?.loadUrl(targetUrl)
                                                } else {
                                                    view?.post {
                                                        blockedRedirectsCount += 1
                                                        blockedRedirectBanner = targetUrl
                                                    }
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
                                            view?.post {
                                                blockedRedirectsCount += 1
                                                blockedRedirectBanner = targetStr
                                            }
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
                                    if (MediaUrlParser.isDirectVideoStreamUrl(reqUrlStr) ||
                                        MediaUrlParser.isKnownVideoEmbedUrl(reqUrlStr)
                                    ) {
                                        view?.post {
                                            addDetectedStream(reqUrlStr, currentPageTitle, "NET")
                                        }
                                    } else if (StreamProbe.shouldProbeRequest(reqUrlStr, request.requestHeaders)) {
                                        val ref = request.requestHeaders?.get("Referer").orEmpty().ifBlank { currentUrl }
                                        scope.launch {
                                            val sniffed = StreamProbe.probe(reqUrlStr, ref, cleanUa)
                                            if (sniffed != null) {
                                                addSniffedStream(sniffed, currentPageTitle)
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
                                        resetStreamsForNewPage(safeUrl, currentPageTitle)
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
                                        val direct = MediaUrlParser.detectSupportedPageMedia(safeUrl, title)
                                        if (direct != null) addDetectedStream(direct.normalizedUrl, direct.suggestedTitle, "PAGE")
                                    }
                                    canGoBack = view?.canGoBack() == true
                                    if (currentAdShield) {
                                        view?.evaluateJavascript(ANTI_ADBLOCK_AND_REDIRECT_JS, null)
                                    }
                                    view?.evaluateJavascript(DEEP_MEDIA_SNIFFER_JS, null)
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

                // Subtle blocked-redirect toast with optional Allow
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
                            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.96f),
                            shape = CircleShape,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            tonalElevation = 4.dp
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Shield,
                                    contentDescription = null,
                                    tint = DiscordGreen,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = "Blocked redirect · $blockedHost",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                TextButton(
                                    onClick = {
                                        val allowUrl = blockedTarget
                                        blockedRedirectBanner = null
                                        navigateTo(allowUrl)
                                    }
                                ) {
                                    Text("Allow")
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
                                            text = bestStream.quality,
                                            style = MonoMicroLabel,
                                            color = DiscordGreen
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
                                        onWatchWithFriends(
                                            bestStream.media.suggestedTitle.take(80),
                                            bestStream.media.normalizedUrl,
                                            posterUrl
                                        )
                                    },
                                    enabled = !busy,
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.onBackground,
                                        contentColor = MaterialTheme.colorScheme.background
                                    ),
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
                                            text = stringResource(R.string.browser_watch_with_friends),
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
        }

        // Detected Streams Picker Sheet (BrowserHere / 1DM style)
        if (showStreamsSheet) {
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
                            fontWeight = FontWeight.SemiBold
                        )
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

                    if (detectedStreams.isEmpty()) {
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
                                    text = "Open a video on the page, then tap Rescan. Available videos will appear here.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(detectedStreams, key = { it.media.normalizedUrl }) { stream ->
                            val posterUrl = if (stream.media.type == MediaSourceType.YOUTUBE && stream.media.youtubeId.isNotBlank()) {
                                MediaUrlParser.youtubeThumbnailUrl(stream.media.youtubeId).orEmpty()
                            } else ""

                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier.size(width = 64.dp, height = 40.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (posterUrl.isNotBlank()) {
                                                AsyncImage(
                                                    model = posterUrl,
                                                    contentDescription = null,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            } else {
                                                Icon(Icons.Outlined.PlayArrow, contentDescription = null)
                                            }
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = stream.media.suggestedTitle,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${stream.host.ifBlank { stream.sourceTag }} · ${stream.quality}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        IconButton(
                                            onClick = {
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                cm?.setPrimaryClip(ClipData.newPlainText("Video link", stream.media.normalizedUrl))
                                            }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.ContentCopy,
                                                contentDescription = "Copy video link",
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        Button(
                                            onClick = {
                                                showStreamsSheet = false
                                                onWatchWithFriends(
                                                    stream.media.suggestedTitle.take(80),
                                                    stream.media.normalizedUrl,
                                                    posterUrl
                                                )
                                            },
                                            shape = CircleShape
                                        ) {
                                            Text("Watch together")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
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
