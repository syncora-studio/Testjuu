package com.syncora.app.ui.components

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.toColorInt
import androidx.core.net.toUri
import com.syncora.app.data.LocalPlayerTelemetry
import com.syncora.app.data.MediaUrlParser
import com.syncora.app.ui.browser.ANTI_ADBLOCK_AND_REDIRECT_JS
import com.syncora.app.ui.browser.TRANSPARENT_GIF_BYTES
import java.io.ByteArrayInputStream

/**
 * Interactive sandboxed embed player for hosted web players (e.g. Mega, Dailymotion, VK embeds)
 * stored under MediaSourceType.DIRECT so HTML5 embed pages never fail inside ExoPlayer.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun EmbedRoomWebViewPlayer(
    embedUrl: String,
    adShieldEnabled: Boolean = true,
    onTelemetry: (LocalPlayerTelemetry) -> Unit,
    modifier: Modifier = Modifier
) {
    val currentAdShield by rememberUpdatedState(adShieldEnabled)
    val currentOnTelemetry by rememberUpdatedState(onTelemetry)
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var lastLoadedUrl by remember { mutableStateOf("") }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                loadUrl("about:blank")
                destroy()
            }
            webViewRef = null
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WebView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                setBackgroundColor("#000000".toColorInt())
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    mediaPlaybackRequiresUserGesture = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    setSupportMultipleWindows(false)
                    javaScriptCanOpenWindowsAutomatically = false
                    useWideViewPort = true
                    loadWithOverviewMode = true
                }
                webChromeClient = object : WebChromeClient() {
                    override fun onCreateWindow(
                        view: WebView?,
                        isDialog: Boolean,
                        isUserGesture: Boolean,
                        resultMsg: android.os.Message?
                    ): Boolean = false
                }
                webViewClient = object : WebViewClient() {
                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                        if (currentAdShield) {
                            view?.evaluateJavascript(ANTI_ADBLOCK_AND_REDIRECT_JS, null)
                        }
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        if (currentAdShield) {
                            view?.evaluateJavascript(ANTI_ADBLOCK_AND_REDIRECT_JS, null)
                        }
                        currentOnTelemetry(
                            LocalPlayerTelemetry(
                                ready = true,
                                playing = false,
                                buffering = false,
                                positionMs = 0L,
                                durationMs = 0L,
                                errorMessage = null
                            )
                        )
                    }

                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): Boolean {
                        val reqUrl = request?.url?.toString().orEmpty()
                        if (reqUrl.isBlank()) return true
                        val lower = reqUrl.lowercase()
                        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return true
                        if (currentAdShield && MediaUrlParser.isRedirectTrapUrl(reqUrl)) return true
                        val host = runCatching { reqUrl.toUri().host.orEmpty() }.getOrDefault("")
                        if (currentAdShield && host.isNotEmpty() && MediaUrlParser.isBlockedAdHost(host)) return true
                        return false
                    }

                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): WebResourceResponse? {
                        if (!currentAdShield) return null
                        val u: Uri = request?.url ?: return null
                        val reqUrl = u.toString()
                        val host = u.host.orEmpty()
                        val pathAndQuery = (u.encodedPath.orEmpty()) + "?" + (u.encodedQuery.orEmpty())
                        if (MediaUrlParser.isBlockedAdRequest(host, pathAndQuery)) {
                            return when {
                                MediaUrlParser.isTrackingPixelUrl(reqUrl) -> WebResourceResponse(
                                    "image/gif",
                                    "UTF-8",
                                    ByteArrayInputStream(TRANSPARENT_GIF_BYTES)
                                )
                                MediaUrlParser.isAdScriptUrl(reqUrl) -> WebResourceResponse(
                                    "application/javascript",
                                    "UTF-8",
                                    ByteArrayInputStream("/* blocked */".toByteArray())
                                )
                                MediaUrlParser.isAdCssUrl(reqUrl) -> WebResourceResponse(
                                    "text/css",
                                    "UTF-8",
                                    ByteArrayInputStream("".toByteArray())
                                )
                                else -> WebResourceResponse(
                                    "text/plain",
                                    "UTF-8",
                                    ByteArrayInputStream(ByteArray(0))
                                )
                            }
                        }
                        return null
                    }
                }
                webViewRef = this
                if (embedUrl.isNotBlank()) {
                    lastLoadedUrl = embedUrl
                    loadUrl(embedUrl)
                }
            }
        },
        update = { webView ->
            if (embedUrl.isNotBlank() && lastLoadedUrl != embedUrl) {
                lastLoadedUrl = embedUrl
                webView.loadUrl(embedUrl)
            }
        }
    )
}
