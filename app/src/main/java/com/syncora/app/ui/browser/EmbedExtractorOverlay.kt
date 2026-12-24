package com.syncora.app.ui.browser

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.core.net.toUri
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.syncora.app.R
import com.syncora.app.data.MediaSourceType
import com.syncora.app.data.MediaUrlParser
import com.syncora.app.ui.components.liquidGlass
import com.syncora.app.ui.components.tvFocusHalo
import com.syncora.app.ui.theme.DriftAmber
import com.syncora.app.ui.theme.MonoMicroLabel
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Dedicated in-app embed stream extractor for third-party anime/movie iframe hosts
 * (StreamWish, FileMoon, VidMoly, Doodstream, MP4Upload, VidHide, Uqload, etc.).
 * Loads the embed with the parent page's Referer/Origin headers, blocks pop-ads,
 * unpacks JS players (DEEP_MEDIA_SNIFFER_JS v10 + StreamProbe), and automatically
 * returns the real playable HLS/MP4/DASH/WEBM stream to ExoSyncPlayer.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun EmbedExtractorOverlay(
    embedUrl: String,
    embedTitle: String,
    parentReferer: String,
    adShieldEnabled: Boolean,
    onStreamExtracted: (url: String, title: String, tag: String, bytes: Long, referer: String) -> Unit,
    onOpenLog: () -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val embedHost = remember(embedUrl) {
        runCatching { embedUrl.toUri().host.orEmpty().removePrefix("www.") }.getOrDefault("embed")
    }
    var progress by remember { mutableIntStateOf(10) }
    var statusText by remember { mutableStateOf("Opening $embedHost…") }
    var extractorWebView by remember { mutableStateOf<WebView?>(null) }
    val extractedOnce = remember(embedUrl) { AtomicBoolean(false) }

    val tryFinishWithMedia: (String, String, String, Long, String) -> Unit =
        { rawUrl, title, sourceTag, bytes, referer ->
            val clean = rawUrl.trim()
            val isRealStream = clean.startsWith("http", ignoreCase = true) &&
                !MediaUrlParser.isVideoNoiseOrAd(clean) &&
                (bytes > 0L || MediaUrlParser.isDirectVideoStreamUrl(clean)) &&
                !(MediaUrlParser.isKnownVideoEmbedUrl(clean) && !MediaUrlParser.isDirectVideoStreamUrl(clean))
            if (isRealStream && extractedOnce.compareAndSet(false, true)) {
                val finalRef = referer.ifBlank { embedUrl }
                BrowserDiagnosticLog.recordReferer(clean, finalRef)
                BrowserDiagnosticLog.record(
                    DiagCategory.DETECT,
                    DiagLevel.OK,
                    "Extracted playable stream from embed [$sourceTag]",
                    url = clean,
                    detail = "embed=$embedUrl bytes=$bytes ref=$finalRef"
                )
                onStreamExtracted(
                    clean,
                    title.ifBlank { embedTitle }.ifBlank { embedHost },
                    sourceTag.ifBlank { "HLS" },
                    bytes,
                    finalRef
                )
            }
        }

    DisposableEffect(embedUrl) {
        BrowserDiagnosticLog.record(
            DiagCategory.DETECT,
            DiagLevel.INFO,
            "Starting embed extractor",
            url = embedUrl,
            detail = "parentRef=${parentReferer.ifBlank { "-" }}"
        )
        onDispose {
            extractorWebView?.apply {
                stopLoading()
                removeJavascriptInterface("SyncoraMediaBridge")
                removeAllViews()
                destroy()
            }
            extractorWebView = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .zIndex(90f)
            .padding(14.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(420.dp)
                .liquidGlass(RoundedCornerShape(24.dp), elevated = true)
                .testTag("embed_extractor_overlay")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.browser_extracting_title, embedHost),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = statusText,
                            style = MonoMicroLabel,
                            color = DriftAmber,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onOpenLog,
                        modifier = Modifier
                            .tvFocusHalo(androidx.compose.foundation.shape.CircleShape)
                            .testTag("embed_extractor_log_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.BugReport,
                            contentDescription = stringResource(R.string.browser_log_open),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = {
                            extractorWebView?.reload()
                            statusText = "Retrying $embedHost…"
                        },
                        modifier = Modifier
                            .tvFocusHalo(androidx.compose.foundation.shape.CircleShape)
                            .testTag("embed_extractor_reload_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = stringResource(R.string.browser_cd_reload),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .tvFocusHalo(androidx.compose.foundation.shape.CircleShape)
                            .testTag("embed_extractor_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.incoming_dismiss),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }

                if (progress in 1..99) {
                    LinearProgressIndicator(
                        progress = { progress / 100f },
                        color = DriftAmber,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(Color.Black)
                ) {
                    AndroidView(
                        factory = { ctx ->
                            WebView(ctx).apply {
                                settings.apply {
                                    javaScriptEnabled = true
                                    domStorageEnabled = true
                                    databaseEnabled = true
                                    mediaPlaybackRequiresUserGesture = false
                                    loadWithOverviewMode = true
                                    useWideViewPort = true
                                    setSupportMultipleWindows(true)
                                    javaScriptCanOpenWindowsAutomatically = false
                                    cacheMode = WebSettings.LOAD_DEFAULT
                                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                    userAgentString = userAgentString
                                        .replace("; wv", "")
                                        .replace(Regex("""Version/\d+\.\d+\s*"""), "")
                                }
                                val cleanUa = settings.userAgentString.orEmpty()
                                val instance = this
                                CookieManager.getInstance().apply {
                                    setAcceptCookie(true)
                                    setAcceptThirdPartyCookies(instance, true)
                                }

                                if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                                    runCatching {
                                        WebViewCompat.addDocumentStartJavaScript(instance, ANTI_ADBLOCK_AND_REDIRECT_JS, setOf("*"))
                                    }
                                    runCatching {
                                        WebViewCompat.addDocumentStartJavaScript(instance, DEEP_MEDIA_SNIFFER_JS, setOf("*"))
                                    }
                                }

                                addJavascriptInterface(
                                    object {
                                        @JavascriptInterface
                                        fun isShieldEnabled(): Boolean = adShieldEnabled

                                        @JavascriptInterface
                                        fun isDomainBlocked(url: String?): Boolean = false

                                        @JavascriptInterface
                                        fun onRedirectBlocked(url: String?) {
                                            BrowserDiagnosticLog.record(
                                                DiagCategory.SHIELD,
                                                DiagLevel.INFO,
                                                "Blocked embed popup/redirect",
                                                url = url.orEmpty()
                                            )
                                        }

                                        @JavascriptInterface
                                        fun onMediaFound(url: String?, title: String?, tag: String?) {
                                            post {
                                                tryFinishWithMedia(
                                                    url.orEmpty(),
                                                    title.orEmpty(),
                                                    tag.orEmpty().uppercase(Locale.ROOT),
                                                    0L,
                                                    instance.url.orEmpty().ifBlank { embedUrl }
                                                )
                                            }
                                        }

                                        @JavascriptInterface
                                        fun onMediaFoundJson(json: String?) {
                                            val raw = json.orEmpty().trim()
                                            if (raw.startsWith("{")) {
                                                post {
                                                    runCatching {
                                                        val obj = JSONObject(raw)
                                                        tryFinishWithMedia(
                                                            obj.optString("url", ""),
                                                            obj.optString("title", ""),
                                                            obj.optString("tag", "NET").uppercase(Locale.ROOT),
                                                            0L,
                                                            instance.url.orEmpty().ifBlank { embedUrl }
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    },
                                    "SyncoraMediaBridge"
                                )

                                webChromeClient = object : WebChromeClient() {
                                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                        progress = newProgress
                                    }

                                    override fun onCreateWindow(
                                        view: WebView?,
                                        isDialog: Boolean,
                                        isUserGesture: Boolean,
                                        resultMsg: android.os.Message?
                                    ): Boolean = false
                                }

                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): Boolean {
                                        val targetUri = request?.url ?: return false
                                        val targetStr = targetUri.toString()
                                        val scheme = targetUri.scheme?.lowercase(Locale.ROOT).orEmpty()
                                        if (scheme != "http" && scheme != "https") return true
                                        if (MediaUrlParser.isDirectVideoStreamUrl(targetStr)) {
                                            view?.post {
                                                tryFinishWithMedia(targetStr, embedTitle, "MP4", 0L, embedUrl)
                                            }
                                            return true
                                        }
                                        val targetHost = targetUri.host.orEmpty()
                                        val pathAndQuery = targetUri.encodedPath.orEmpty() + "?" + targetUri.encodedQuery.orEmpty()
                                        if (adShieldEnabled && (MediaUrlParser.isRedirectTrapUrl(targetStr) ||
                                                MediaUrlParser.isBlockedAdRequest(targetHost, pathAndQuery))
                                        ) {
                                            return true
                                        }
                                        // Keep extractor locked on the embed host (block cross-domain popunders)
                                        val curDomain = MediaUrlParser.registrableDomain(embedHost)
                                        val dstDomain = MediaUrlParser.registrableDomain(targetHost)
                                        return request.isForMainFrame && curDomain.isNotBlank() && dstDomain != curDomain
                                    }

                                    override fun shouldInterceptRequest(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): WebResourceResponse? {
                                        val reqUri = request?.url ?: return super.shouldInterceptRequest(view, request)
                                        val reqUrlStr = reqUri.toString()
                                        val host = reqUri.host.orEmpty()
                                        val pathAndQuery = reqUri.encodedPath.orEmpty() + "?" + reqUri.encodedQuery.orEmpty()

                                        if (adShieldEnabled && MediaUrlParser.isBlockedAdRequest(host, pathAndQuery)) {
                                            return when {
                                                MediaUrlParser.isAdScriptUrl(reqUrlStr) -> WebResourceResponse(
                                                    "application/javascript", "utf-8",
                                                    ByteArrayInputStream("/*syncora*/".toByteArray())
                                                )
                                                MediaUrlParser.isAdCssUrl(reqUrlStr) -> WebResourceResponse(
                                                    "text/css", "utf-8",
                                                    ByteArrayInputStream(ByteArray(0))
                                                )
                                                MediaUrlParser.isTrackingPixelUrl(reqUrlStr) -> WebResourceResponse(
                                                    "image/gif", "binary",
                                                    ByteArrayInputStream(TRANSPARENT_GIF_BYTES)
                                                )
                                                else -> WebResourceResponse(
                                                    "text/plain", "utf-8",
                                                    ByteArrayInputStream(ByteArray(0))
                                                )
                                            }
                                        }

                                        if (MediaUrlParser.isDirectVideoStreamUrl(reqUrlStr)) {
                                            val ref = request.requestHeaders?.get("Referer").orEmpty().ifBlank { embedUrl }
                                            view?.post {
                                                val lower = reqUrlStr.lowercase(Locale.ROOT)
                                                val tag = when {
                                                    MediaUrlParser.detectSupportedPageMedia(reqUrlStr, embedTitle)?.type == MediaSourceType.HLS -> "HLS"
                                                    lower.contains(".mpd") || lower.contains("format=dash") -> "DASH"
                                                    lower.contains(".webm") -> "WEBM"
                                                    lower.contains(".mp4") -> "MP4"
                                                    else -> "NET"
                                                }
                                                tryFinishWithMedia(reqUrlStr, embedTitle, tag, 0L, ref)
                                            }
                                        }
                                        if (StreamProbe.shouldProbeRequest(reqUrlStr, request.requestHeaders)) {
                                            val ref = request.requestHeaders?.get("Referer").orEmpty().ifBlank { embedUrl }
                                            scope.launch {
                                                val sniffed = StreamProbe.probe(reqUrlStr, ref, cleanUa)
                                                if (sniffed != null) {
                                                    val tag = when {
                                                        sniffed.type == MediaSourceType.HLS -> "HLS"
                                                        sniffed.qualityHint == "DASH" -> "DASH"
                                                        sniffed.qualityHint == "WEBM" -> "WEBM"
                                                        else -> "DEEP"
                                                    }
                                                    view?.post {
                                                        tryFinishWithMedia(
                                                            sniffed.url,
                                                            embedTitle,
                                                            tag,
                                                            sniffed.contentLengthBytes,
                                                            ref
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        return super.shouldInterceptRequest(view, request)
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        progress = 100
                                        statusText = "Scanning player & scripts…"
                                        if (adShieldEnabled) view?.evaluateJavascript(ANTI_ADBLOCK_AND_REDIRECT_JS, null)
                                        view?.evaluateJavascript(DEEP_MEDIA_SNIFFER_JS, null)
                                        view?.postDelayed({
                                            view.evaluateJavascript("if(typeof window.__syncoraTriggerEmbedPlay==='function')window.__syncoraTriggerEmbedPlay();", null)
                                            view.evaluateJavascript("if(typeof window.__syncoraForceScan==='function')window.__syncoraForceScan();", null)
                                        }, 700L)
                                        view?.postDelayed({
                                            view.evaluateJavascript("if(typeof window.__syncoraTriggerEmbedPlay==='function')window.__syncoraTriggerEmbedPlay();", null)
                                            view.evaluateJavascript("if(typeof window.__syncoraForceScan==='function')window.__syncoraForceScan();", null)
                                            if (!extractedOnce.get()) {
                                                statusText = "Tap Play inside player if needed"
                                            }
                                        }, 2200L)
                                    }
                                }

                                val headers = buildMap {
                                    if (parentReferer.startsWith("http", ignoreCase = true)) {
                                        put("Referer", parentReferer)
                                        val origin = BrowserDiagnosticLog.originFromUrl(parentReferer)
                                        if (origin.isNotBlank()) put("Origin", origin)
                                    }
                                }
                                extractorWebView = this
                                if (headers.isNotEmpty()) loadUrl(embedUrl, headers) else loadUrl(embedUrl)
                            }
                        },
                        update = { extractorWebView = it },
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = stringResource(R.string.browser_extracting_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }
    }
}
