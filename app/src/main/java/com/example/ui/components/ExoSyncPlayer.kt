package com.example.ui.components

import android.net.Uri
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.CookieManager
import androidx.annotation.OptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.toColorInt
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.data.LocalPlayerTelemetry
import com.example.data.MediaUrlParser
import com.example.ui.browser.BrowserDiagnosticLog
import com.example.ui.browser.DiagCategory
import com.example.ui.browser.DiagLevel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.util.Locale

private const val STREAM_USER_AGENT =
    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

private val fallbackMimeChain = listOf(
    MimeTypes.APPLICATION_M3U8,
    MimeTypes.APPLICATION_MPD,
    MimeTypes.APPLICATION_SS
)

private fun mimeHintForUrl(url: String): String? {
    val fullLower = url.trim().lowercase(Locale.ROOT)
    val pathLower = fullLower.substringBefore('?').substringBefore('#')
    return when {
        pathLower.endsWith(".m3u8") || pathLower.endsWith(".m3u") ||
            fullLower.contains(".m3u8?") || fullLower.contains(".m3u8&") ||
            fullLower.contains(".m3u8%3f") || fullLower.contains("format=m3u8") ||
            fullLower.contains("type=m3u8") || fullLower.contains("master.json") ||
            fullLower.contains("mpegurl") -> MimeTypes.APPLICATION_M3U8
        pathLower.endsWith(".mpd") || fullLower.contains(".mpd?") ||
            fullLower.contains(".mpd&") || fullLower.contains(".mpd%3f") ||
            fullLower.contains("dash+xml") || fullLower.contains("format=dash") -> MimeTypes.APPLICATION_MPD
        pathLower.contains(".ism/manifest") || pathLower.contains(".isml/manifest") ||
            fullLower.contains("vnd.ms-sstr+xml") -> MimeTypes.APPLICATION_SS
        fullLower.startsWith("rtsp://") || fullLower.startsWith("rtsps://") -> MimeTypes.APPLICATION_RTSP
        else -> null
    }
}

private fun buildMediaItem(url: String, mimeOverride: String?): MediaItem {
    val builder = MediaItem.Builder().setUri(Uri.parse(url))
    val effectiveMime = mimeOverride ?: mimeHintForUrl(url)
    if (!effectiveMime.isNullOrBlank()) {
        builder.setMimeType(effectiveMime)
    }
    return builder.build()
}

/**
 * Synchronized native stream player backed by Media3 ExoPlayer with OkHttp header
 * forwarding (User-Agent, WebView Cookies, Referer, Origin), automatic manifest
 * fallback (HLS -> DASH -> SmoothStreaming), and detailed diagnostic error logging.
 */
@OptIn(UnstableApi::class)
@Composable
fun ExoSyncPlayer(
    mediaUrl: String,
    command: PlayerCommand?,
    onTelemetry: (LocalPlayerTelemetry) -> Unit,
    onUserPlayStateChanged: (playing: Boolean, positionMs: Long, rate: Double) -> Unit,
    onUserSeeked: (positionMs: Long) -> Unit,
    isFullscreen: Boolean = false,
    fitModeCover: Boolean = false,
    preferredQuality: String = "default",
    volumeMultiplier: Float = 1f,
    onStageTap: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val currentOnTelemetry by rememberUpdatedState(onTelemetry)
    val currentOnUserPlay by rememberUpdatedState(onUserPlayStateChanged)
    val currentOnUserSeek by rememberUpdatedState(onUserSeeked)
    val currentOnStageTap by rememberUpdatedState(onStageTap)
    val currentIsFullscreen by rememberUpdatedState(isFullscreen)
    val currentMediaUrl by rememberUpdatedState(mediaUrl)

    var lastHandledCommandId by remember { mutableLongStateOf(-1L) }
    var suppressEventsUntilMs by remember { mutableLongStateOf(0L) }
    var lastError by remember { mutableLongStateOf(0L) }
    var fallbackStep by remember { mutableIntStateOf(0) }
    val triedMimes = remember { mutableSetOf<String>() }

    val exoPlayer = remember(context) {
        val baseHttpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
        val resolvingFactory = ResolvingDataSource.Factory(baseHttpFactory) { dataSpec ->
            val reqUrl = dataSpec.uri.toString()
            val headers = LinkedHashMap<String, String>(4)
            headers["User-Agent"] = BrowserDiagnosticLog.lastUserAgent.ifBlank { STREAM_USER_AGENT }
            val cookie = runCatching { CookieManager.getInstance().getCookie(reqUrl) }
                .getOrNull().orEmpty()
            if (cookie.isNotBlank()) {
                headers["Cookie"] = cookie
            }
            val cachedRef = BrowserDiagnosticLog.getReferer(reqUrl)
                ?: BrowserDiagnosticLog.getReferer(currentMediaUrl)
            if (!cachedRef.isNullOrBlank()) {
                headers["Referer"] = cachedRef
                val origin = BrowserDiagnosticLog.originFromUrl(cachedRef)
                if (origin.isNotBlank()) {
                    headers["Origin"] = origin
                }
            }
            dataSpec.withAdditionalHeaders(headers)
        }
        val mediaSourceFactory = DefaultMediaSourceFactory(context)
            .setDataSourceFactory(resolvingFactory)
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(mediaSourceFactory)
            .build()
            .apply {
                playWhenReady = false
            }
    }

    val animatedVolume by animateFloatAsState(
        targetValue = volumeMultiplier.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 220),
        label = "exo_duck_volume"
    )
    LaunchedEffect(exoPlayer, animatedVolume) {
        exoPlayer.volume = animatedVolume
    }

    LaunchedEffect(exoPlayer, preferredQuality) {
        val builder = exoPlayer.trackSelectionParameters.buildUpon()
        when (preferredQuality) {
            "medium" -> builder.setMaxVideoSize(640, 360).setMaxVideoBitrate(750_000)
            "large" -> builder.setMaxVideoSize(854, 480).setMaxVideoBitrate(1_400_000)
            "hd720" -> builder.setMaxVideoSize(1280, 720).setMaxVideoBitrate(2_800_000)
            "hd1080" -> builder.setMaxVideoSize(1920, 1080).setMaxVideoBitrate(5_500_000)
            else -> builder.clearVideoSizeConstraints().setMaxVideoBitrate(Int.MAX_VALUE)
        }
        exoPlayer.trackSelectionParameters = builder.build()
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                val now = System.currentTimeMillis()
                currentOnTelemetry(
                    LocalPlayerTelemetry(
                        positionMs = exoPlayer.currentPosition.coerceAtLeast(0L),
                        durationMs = exoPlayer.duration.coerceAtLeast(0L),
                        playing = isPlaying,
                        buffering = exoPlayer.playbackState == Player.STATE_BUFFERING,
                        ready = exoPlayer.playbackState == Player.STATE_READY,
                        playbackRate = exoPlayer.playbackParameters.speed.toDouble()
                    )
                )
                if (now > suppressEventsUntilMs &&
                    (exoPlayer.playbackState == Player.STATE_READY || !isPlaying)
                ) {
                    currentOnUserPlay(
                        isPlaying,
                        exoPlayer.currentPosition.coerceAtLeast(0L),
                        exoPlayer.playbackParameters.speed.toDouble()
                    )
                }
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                    val now = System.currentTimeMillis()
                    if (now > suppressEventsUntilMs) {
                        currentOnUserSeek(newPosition.positionMs.coerceAtLeast(0L))
                    }
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY && currentMediaUrl.isNotBlank()) {
                    BrowserDiagnosticLog.record(
                        DiagCategory.PLAY,
                        DiagLevel.OK,
                        "ExoPlayer ready (duration=${exoPlayer.duration.coerceAtLeast(0L)}ms)",
                        url = currentMediaUrl,
                        detail = "mimeHint=${mimeHintForUrl(currentMediaUrl) ?: "auto"} fallbackStep=$fallbackStep"
                    )
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val parseFailure = error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
                    error.errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED ||
                    error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
                    error.errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED
                val url = currentMediaUrl
                if (parseFailure && url.isNotBlank() && !url.startsWith("rtsp", ignoreCase = true)) {
                    val nextMime = fallbackMimeChain.firstOrNull { it !in triedMimes }
                    if (nextMime != null) {
                        triedMimes.add(nextMime)
                        fallbackStep += 1
                        BrowserDiagnosticLog.record(
                            DiagCategory.PLAY,
                            DiagLevel.WARN,
                            "ExoPlayer ${error.errorCodeName}; retrying as $nextMime",
                            url = url,
                            detail = "cause=${error.cause?.javaClass?.simpleName}: ${error.cause?.message ?: "-"}"
                        )
                        val resumePos = exoPlayer.currentPosition.coerceAtLeast(0L)
                        val shouldPlay = exoPlayer.playWhenReady
                        suppressEventsUntilMs = System.currentTimeMillis() + 1400L
                        exoPlayer.stop()
                        exoPlayer.clearMediaItems()
                        exoPlayer.setMediaItem(buildMediaItem(url, nextMime))
                        exoPlayer.prepare()
                        if (resumePos > 0L) exoPlayer.seekTo(resumePos)
                        exoPlayer.playWhenReady = shouldPlay
                        return
                    }
                }

                lastError = System.currentTimeMillis()
                val httpStatus = (error.cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode
                val causeCt = (error.cause as? HttpDataSource.InvalidResponseCodeException)
                    ?.headerFields?.entries
                    ?.firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }
                    ?.value?.firstOrNull()
                val friendly = when (error.errorCode) {
                    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                        "Stream returned HTTP ${httpStatus ?: "error"} (expired link or forbidden)."
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                        "Network error while loading stream. Check connection."
                    PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ->
                        "Stream URL was not found (404)."
                    PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
                    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ->
                        "Unsupported video or audio codec on this device."
                    PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
                    PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED ->
                        "Stream container or HLS/DASH manifest is invalid."
                    PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
                    PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED ->
                        "Unsupported stream format. Supported: HLS, DASH, Smooth, MP4, MKV, WebM, MOV, FLV, AVI, Audio."
                    else -> error.localizedMessage ?: "Unable to stream this media link."
                }
                val isEmbedPage = MediaUrlParser.isKnownVideoEmbedUrl(url)
                BrowserDiagnosticLog.record(
                    DiagCategory.PLAY,
                    DiagLevel.ERROR,
                    "ExoPlayer error: ${error.errorCodeName}${if (httpStatus != null) " (HTTP $httpStatus)" else ""}",
                    url = url,
                    detail = buildString {
                        append("code=").append(error.errorCode)
                        if (isEmbedPage) append(" EMBED_HTML_PAGE=true")
                        if (!causeCt.isNullOrBlank()) append(" ct=").append(causeCt)
                        append(" ref=").append(BrowserDiagnosticLog.getReferer(url) ?: "-")
                        append(" tried=").append(triedMimes.joinToString(","))
                        append(" cause=").append(error.cause?.javaClass?.simpleName ?: "-")
                        append(": ").append(error.cause?.message ?: error.message ?: "-")
                    }
                )
                currentOnTelemetry(
                    LocalPlayerTelemetry(
                        positionMs = exoPlayer.currentPosition.coerceAtLeast(0L),
                        durationMs = exoPlayer.duration.coerceAtLeast(0L),
                        ready = false,
                        errorMessage = friendly
                    )
                )
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    LaunchedEffect(mediaUrl) {
        lastError = 0L
        fallbackStep = 0
        triedMimes.clear()
        if (mediaUrl.isNotBlank()) {
            val hint = mimeHintForUrl(mediaUrl)
            hint?.let { triedMimes.add(it) }
            val ref = BrowserDiagnosticLog.getReferer(mediaUrl)
            val cookie = runCatching { CookieManager.getInstance().getCookie(mediaUrl) }.getOrNull().orEmpty()
            BrowserDiagnosticLog.record(
                DiagCategory.PLAY,
                DiagLevel.INFO,
                "ExoPlayer loading stream",
                url = mediaUrl,
                detail = "mimeHint=${hint ?: "auto"} hasRef=${!ref.isNullOrBlank()} hasCookie=${cookie.isNotBlank()} embed=${MediaUrlParser.isKnownVideoEmbedUrl(mediaUrl)}"
            )
            suppressEventsUntilMs = System.currentTimeMillis() + 1400L
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            exoPlayer.setMediaItem(buildMediaItem(mediaUrl, null))
            exoPlayer.prepare()
        } else {
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
        }
    }

    LaunchedEffect(exoPlayer) {
        while (isActive) {
            if (lastError == 0L || exoPlayer.playbackState == Player.STATE_READY) {
                currentOnTelemetry(
                    LocalPlayerTelemetry(
                        positionMs = exoPlayer.currentPosition.coerceAtLeast(0L),
                        durationMs = exoPlayer.duration.coerceAtLeast(0L),
                        playing = exoPlayer.isPlaying,
                        buffering = exoPlayer.playbackState == Player.STATE_BUFFERING,
                        ready = exoPlayer.playbackState == Player.STATE_READY,
                        playbackRate = exoPlayer.playbackParameters.speed.toDouble()
                    )
                )
            }
            delay(250L)
        }
    }

    LaunchedEffect(command?.id) {
        val cmd = command ?: return@LaunchedEffect
        if (cmd.id == lastHandledCommandId) return@LaunchedEffect
        lastHandledCommandId = cmd.id
        suppressEventsUntilMs = System.currentTimeMillis() + 1200L
        when (cmd) {
            is PlayerCommand.PlayAt -> {
                if (exoPlayer.playbackState == Player.STATE_IDLE || exoPlayer.playbackState == Player.STATE_ENDED) {
                    lastError = 0L
                    exoPlayer.prepare()
                }
                exoPlayer.setPlaybackSpeed(cmd.playbackRate.toFloat().coerceIn(0.25f, 4.0f))
                if (kotlin.math.abs(exoPlayer.currentPosition - cmd.positionMs) > 1200L) {
                    exoPlayer.seekTo(cmd.positionMs.coerceAtLeast(0L))
                }
                exoPlayer.playWhenReady = true
            }

            is PlayerCommand.PauseAt -> {
                exoPlayer.setPlaybackSpeed(cmd.playbackRate.toFloat().coerceIn(0.25f, 4.0f))
                exoPlayer.playWhenReady = false
                if (kotlin.math.abs(exoPlayer.currentPosition - cmd.positionMs) > 500L) {
                    exoPlayer.seekTo(cmd.positionMs.coerceAtLeast(0L))
                }
            }

            is PlayerCommand.SeekTo -> {
                exoPlayer.seekTo(cmd.positionMs.coerceAtLeast(0L))
            }

            is PlayerCommand.SetRate -> {
                exoPlayer.setPlaybackSpeed(cmd.playbackRate.toFloat().coerceIn(0.25f, 4.0f))
            }
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            PlayerView(ctx).apply {
                player = exoPlayer
                useController = !isFullscreen
                resizeMode = if (fitModeCover) {
                    AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                } else {
                    AspectRatioFrameLayout.RESIZE_MODE_FIT
                }
                setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                setBackgroundColor("#0A0D12".toColorInt())
                val tapDetector = GestureDetector(
                    ctx,
                    object : GestureDetector.SimpleOnGestureListener() {
                        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                            if (currentIsFullscreen) {
                                currentOnStageTap()
                            }
                            return false
                        }
                    }
                )
                setOnTouchListener { _, ev ->
                    if (currentIsFullscreen) {
                        tapDetector.onTouchEvent(ev)
                    }
                    false
                }
            }
        },
        update = { view ->
            if (view.player !== exoPlayer) {
                view.player = exoPlayer
            }
            if (view.useController == isFullscreen) {
                view.useController = !isFullscreen
            }
            val targetResize = if (fitModeCover) {
                AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            } else {
                AspectRatioFrameLayout.RESIZE_MODE_FIT
            }
            if (view.resizeMode != targetResize) {
                view.resizeMode = targetResize
            }
        }
    )
}
