package com.syncora.app.ui.components

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.Keep
import java.io.ByteArrayInputStream
import java.util.Locale
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.toColorInt
import com.syncora.app.data.LocalPlayerTelemetry
import com.syncora.app.data.MediaUrlParser

private val safeYoutubeIdRegex = Regex("^[a-zA-Z0-9_-]{11}$")

@Keep
private class YouTubeJsBridge(
    private val mainHandler: Handler,
    private val onReadyCallback: (Double) -> Unit,
    private val onStateCallback: (Int, Double, Double, Double) -> Unit,
    private val onTickCallback: (Double, Double, Int, Double) -> Unit,
    private val onErrorCallback: (Int) -> Unit
) {
    @JavascriptInterface
    fun onReady(durationSec: Double) {
        mainHandler.post { onReadyCallback(durationSec) }
    }

    @JavascriptInterface
    fun onState(stateCode: Int, posSec: Double, durationSec: Double, rate: Double) {
        mainHandler.post { onStateCallback(stateCode, posSec, durationSec, rate) }
    }

    @JavascriptInterface
    fun onTick(posSec: Double, durationSec: Double, stateCode: Int, rate: Double) {
        mainHandler.post { onTickCallback(posSec, durationSec, stateCode, rate) }
    }

    @JavascriptInterface
    fun onError(code: Int) {
        mainHandler.post { onErrorCallback(code) }
    }
}

/**
 * Synchronized YouTube player powered by the official YouTube IFrame Player API
 * with a JavaScript-to-Kotlin telemetry bridge.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubeSyncPlayer(
    youtubeId: String,
    command: PlayerCommand?,
    onTelemetry: (LocalPlayerTelemetry) -> Unit,
    onUserPlayStateChanged: (playing: Boolean, positionMs: Long, rate: Double) -> Unit,
    onUserSeeked: (positionMs: Long) -> Unit,
    adShieldEnabled: Boolean = true,
    preferredQuality: String = "default",
    volumeMultiplier: Float = 1f,
    onStageTap: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val sanitizedId = youtubeId.takeIf { safeYoutubeIdRegex.matches(it) }.orEmpty()
    val safeQuality = remember(preferredQuality) {
        if (preferredQuality in setOf("default", "hd1080", "hd720", "large", "medium", "small")) preferredQuality else "default"
    }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var playerReady by remember { mutableStateOf(false) }
    var lastHandledCommandId by remember { mutableLongStateOf(-1L) }
    var lastLoadedId by remember { mutableStateOf("") }
    var suppressEventsUntilMs by remember { mutableLongStateOf(0L) }
    var lastObservedPosMs by remember { mutableLongStateOf(0L) }
    var lastObservedPlaying by remember { mutableStateOf(false) }
    var lastObservedRate by remember { mutableDoubleStateOf(1.0) }

    val currentOnTelemetry by rememberUpdatedState(onTelemetry)
    val currentOnUserPlay by rememberUpdatedState(onUserPlayStateChanged)
    val currentOnUserSeek by rememberUpdatedState(onUserSeeked)
    val currentAdShield by rememberUpdatedState(adShieldEnabled)
    val currentOnStageTap by rememberUpdatedState(onStageTap)

    val animatedVolume by animateFloatAsState(
        targetValue = volumeMultiplier.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 220),
        label = "yt_duck_volume"
    )
    LaunchedEffect(animatedVolume, playerReady) {
        if (playerReady) {
            val pct = (animatedVolume * 100f).toInt().coerceIn(0, 100)
            webViewRef?.evaluateJavascript("window.psSetVolume && window.psSetVolume($pct);", null)
        }
    }

    // Load new video ID if changed after player is ready
    LaunchedEffect(sanitizedId, playerReady) {
        if (playerReady && sanitizedId.isNotEmpty() && lastLoadedId != sanitizedId) {
            lastLoadedId = sanitizedId
            suppressEventsUntilMs = System.currentTimeMillis() + 1800L
            webViewRef?.evaluateJavascript("window.psLoad && window.psLoad('$sanitizedId', 0);", null)
        }
    }

    LaunchedEffect(safeQuality, playerReady) {
        if (playerReady) {
            webViewRef?.evaluateJavascript("window.psSetQuality && window.psSetQuality('$safeQuality');", null)
        }
    }

    // Execute remote sync commands
    LaunchedEffect(command?.id, playerReady) {
        val cmd = command ?: return@LaunchedEffect
        if (!playerReady || cmd.id == lastHandledCommandId) return@LaunchedEffect
        lastHandledCommandId = cmd.id
        suppressEventsUntilMs = System.currentTimeMillis() + 1600L
        val webView = webViewRef ?: return@LaunchedEffect
        when (cmd) {
            is PlayerCommand.PlayAt -> {
                val sec = cmd.positionMs / 1000.0
                webView.evaluateJavascript(
                    "window.psPlayAt && window.psPlayAt($sec, ${cmd.playbackRate});",
                    null
                )
                lastObservedPlaying = true
                lastObservedPosMs = cmd.positionMs
            }

            is PlayerCommand.PauseAt -> {
                val sec = cmd.positionMs / 1000.0
                webView.evaluateJavascript(
                    "window.psPauseAt && window.psPauseAt($sec, ${cmd.playbackRate});",
                    null
                )
                lastObservedPlaying = false
                lastObservedPosMs = cmd.positionMs
            }

            is PlayerCommand.SeekTo -> {
                val sec = cmd.positionMs / 1000.0
                webView.evaluateJavascript("window.psSeek && window.psSeek($sec);", null)
                lastObservedPosMs = cmd.positionMs
            }

            is PlayerCommand.SetRate -> {
                webView.evaluateJavascript("window.psSetRate && window.psSetRate(${cmd.playbackRate});", null)
                lastObservedRate = cmd.playbackRate
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            mainHandler.removeCallbacksAndMessages(null)
            webViewRef?.apply {
                evaluateJavascript("if (window.ticker) clearInterval(window.ticker);", null)
                stopLoading()
                loadUrl("about:blank")
                removeJavascriptInterface("PhaseSyncBridge")
                destroy()
            }
            webViewRef = null
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                setBackgroundColor("#0A0D12".toColorInt())
                val tapDetector = GestureDetector(
                    context,
                    object : GestureDetector.SimpleOnGestureListener() {
                        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                            currentOnStageTap()
                            return false
                        }
                    }
                )
                setOnTouchListener { _, ev ->
                    tapDetector.onTouchEvent(ev)
                    false
                }
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    mediaPlaybackRequiresUserGesture = false
                    cacheMode = WebSettings.LOAD_DEFAULT
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    allowFileAccess = false
                    setSupportMultipleWindows(false)
                }
                webChromeClient = WebChromeClient()
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): Boolean {
                        val host = request?.url?.host?.lowercase(Locale.ROOT).orEmpty()
                        val allowed = listOf("youtube.com", "youtube-nocookie.com", "googlevideo.com", "ytimg.com")
                        return allowed.none { domain -> host == domain || host.endsWith(".$domain") }
                    }

                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): WebResourceResponse? {
                        val host = request?.url?.host.orEmpty()
                        if (currentAdShield && host.isNotEmpty() && MediaUrlParser.isBlockedAdHost(host)) {
                            return WebResourceResponse(
                                "text/plain",
                                "utf-8",
                                204,
                                "No Content",
                                emptyMap(),
                                ByteArrayInputStream(ByteArray(0))
                            )
                        }
                        return super.shouldInterceptRequest(view, request)
                    }
                }
                addJavascriptInterface(
                    YouTubeJsBridge(
                        mainHandler = mainHandler,
                        onReadyCallback = { durationSec ->
                            playerReady = true
                            currentOnTelemetry(
                                LocalPlayerTelemetry(
                                    positionMs = 0L,
                                    durationMs = (durationSec * 1000.0).toLong().coerceAtLeast(0L),
                                    ready = true
                                )
                            )
                        },
                        onStateCallback = { stateCode, posSec, durationSec, rate ->
                            val posMs = (posSec * 1000.0).toLong().coerceAtLeast(0L)
                            val durMs = (durationSec * 1000.0).toLong().coerceAtLeast(0L)
                            val playing = stateCode == 1
                            val buffering = stateCode == 3
                            val prevPlaying = lastObservedPlaying
                            lastObservedPosMs = posMs
                            lastObservedPlaying = playing
                            lastObservedRate = rate.coerceIn(0.25, 4.0)

                            currentOnTelemetry(
                                LocalPlayerTelemetry(
                                    positionMs = posMs,
                                    durationMs = durMs,
                                    playing = playing,
                                    buffering = buffering,
                                    ready = true,
                                    playbackRate = lastObservedRate
                                )
                            )

                            val now = System.currentTimeMillis()
                            if (now > suppressEventsUntilMs && (stateCode == 1 || stateCode == 2)) {
                                if (playing != prevPlaying) {
                                    currentOnUserPlay(playing, posMs, lastObservedRate)
                                }
                            }
                        },
                        onTickCallback = { posSec, durationSec, stateCode, rate ->
                            val posMs = (posSec * 1000.0).toLong().coerceAtLeast(0L)
                            val durMs = (durationSec * 1000.0).toLong().coerceAtLeast(0L)
                            val playing = stateCode == 1
                            val buffering = stateCode == 3
                            val jumpDelta = kotlin.math.abs(posMs - lastObservedPosMs)
                            val now = System.currentTimeMillis()
                            if (now > suppressEventsUntilMs && jumpDelta > 3000L && lastObservedPosMs > 0L) {
                                currentOnUserSeek(posMs)
                            }
                            lastObservedPosMs = posMs
                            lastObservedPlaying = playing
                            lastObservedRate = rate.coerceIn(0.25, 4.0)

                            currentOnTelemetry(
                                LocalPlayerTelemetry(
                                    positionMs = posMs,
                                    durationMs = durMs,
                                    playing = playing,
                                    buffering = buffering,
                                    ready = true,
                                    playbackRate = lastObservedRate
                                )
                            )
                        },
                        onErrorCallback = { code ->
                            val message = when (code) {
                                2 -> "Invalid YouTube video ID."
                                5 -> "HTML5 playback error for this video."
                                100 -> "YouTube video not found or private."
                                101, 150 -> "Video owner disabled embedded playback."
                                else -> "YouTube playback error ($code)."
                            }
                            currentOnTelemetry(
                                LocalPlayerTelemetry(
                                    positionMs = lastObservedPosMs,
                                    ready = playerReady,
                                    errorMessage = message
                                )
                            )
                        }
                    ),
                    "PhaseSyncBridge"
                )
                lastLoadedId = sanitizedId
                loadDataWithBaseURL(
                    "https://www.youtube-nocookie.com",
                    buildYouTubeHtml(sanitizedId, safeQuality),
                    "text/html",
                    "UTF-8",
                    null
                )
                webViewRef = this
            }
        }
    )
}

private fun buildYouTubeHtml(initialVideoId: String, initialQuality: String): String = """
<!DOCTYPE html>
<html>
<head>
<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
<style>
  html, body {
    margin: 0; padding: 0; width: 100%; height: 100%;
    background: #09090b; overflow: hidden;
    position: relative;
  }
  #player {
    position: absolute; left: 0; top: 0;
    width: 100%; height: 100%; border: 0;
    pointer-events: none;
  }
</style>
</head>
<body>
<div id="player"></div>
<script>
  var tag = document.createElement('script');
  tag.src = "https://www.youtube.com/iframe_api";
  var firstScriptTag = document.getElementsByTagName('script')[0];
  firstScriptTag.parentNode.insertBefore(tag, firstScriptTag);

  var player = null;
  var ticker = null;

  function onYouTubeIframeAPIReady() {
    player = new YT.Player('player', {
      videoId: '$initialVideoId',
      playerVars: {
        autoplay: 0,
        controls: 0,
        playsinline: 1,
        rel: 0,
        modestbranding: 1,
        fs: 0,
        iv_load_policy: 3,
        disablekb: 1,
        cc_load_policy: 0,
        enablejsapi: 1,
        origin: 'https://www.youtube-nocookie.com'
      },
      events: {
        onReady: function() {
          try {
            if ('$initialQuality' && '$initialQuality' !== 'default' && player.setPlaybackQuality) {
              player.setPlaybackQuality('$initialQuality');
            }
          } catch (e) {}
          var dur = player.getDuration() || 0;
          PhaseSyncBridge.onReady(dur);
          if (ticker) clearInterval(ticker);
          ticker = setInterval(function() {
            if (!player || !player.getCurrentTime) return;
            try {
              PhaseSyncBridge.onTick(
                player.getCurrentTime() || 0,
                player.getDuration() || 0,
                player.getPlayerState(),
                player.getPlaybackRate() || 1
              );
            } catch (e) {}
          }, 300);
        },
        onStateChange: function(ev) {
          try {
            PhaseSyncBridge.onState(
              ev.data,
              player.getCurrentTime() || 0,
              player.getDuration() || 0,
              player.getPlaybackRate() || 1
            );
          } catch (e) {}
        },
        onError: function(ev) {
          PhaseSyncBridge.onError(ev.data);
        }
      }
    });
  }

  window.psLoad = function(videoId, startSec) {
    if (player && player.loadVideoById) {
      player.loadVideoById({ videoId: videoId, startSeconds: startSec || 0 });
    }
  };
  window.psPlayAt = function(sec, rate) {
    if (!player) return;
    if (rate && player.setPlaybackRate) player.setPlaybackRate(rate);
    var cur = player.getCurrentTime ? (player.getCurrentTime() || 0) : 0;
    if (Math.abs(cur - sec) > 1.2 && player.seekTo) {
      player.seekTo(sec, true);
    }
    if (player.playVideo) player.playVideo();
  };
  window.psPauseAt = function(sec, rate) {
    if (!player) return;
    if (rate && player.setPlaybackRate) player.setPlaybackRate(rate);
    if (player.pauseVideo) player.pauseVideo();
    var cur = player.getCurrentTime ? (player.getCurrentTime() || 0) : 0;
    if (Math.abs(cur - sec) > 0.6 && player.seekTo) {
      player.seekTo(sec, true);
    }
  };
  window.psSeek = function(sec) {
    if (player && player.seekTo) player.seekTo(sec, true);
  };
  window.psSetRate = function(rate) {
    if (player && player.setPlaybackRate) player.setPlaybackRate(rate);
  };
  window.psSetVolume = function(pct) {
    if (player && player.setVolume) {
      try {
        player.setVolume(Math.max(0, Math.min(100, Number(pct) || 0)));
      } catch (e) {}
    }
  };
  window.psSetQuality = function(q) {
    if (!player) return;
    try {
      if (player.setPlaybackQualityRange) {
        if (!q || q === 'default') player.setPlaybackQualityRange('small', 'highres');
        else player.setPlaybackQualityRange(q, q);
      }
      if (q && q !== 'default' && player.setPlaybackQuality) player.setPlaybackQuality(q);
    } catch (e) {}
  };
</script>
</body>
</html>
""".trimIndent()
