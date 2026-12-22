package com.example.ui.components

import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.toColorInt
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.data.LocalPlayerTelemetry
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * Synchronized native video player backed by Media3 ExoPlayer (supports MP4, WebM, MOV, MKV, HLS .m3u8).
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

    var lastHandledCommandId by remember { mutableLongStateOf(-1L) }
    var suppressEventsUntilMs by remember { mutableLongStateOf(0L) }
    var lastError by remember { mutableLongStateOf(0L) }

    val exoPlayer = remember(context) {
        ExoPlayer.Builder(context).build().apply {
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

    // Real Data Saver cap: enforce max resolution & bitrate on HLS / adaptive streams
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

            override fun onPlayerError(error: PlaybackException) {
                lastError = System.currentTimeMillis()
                val friendly = when (error.errorCode) {
                    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                        "Stream returned an HTTP error (expired link or forbidden)."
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
                        "Stream container or HLS manifest is invalid."
                    PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
                    PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED ->
                        "Unsupported stream format. Use MP4, WebM, or HLS (.m3u8)."
                    else -> error.localizedMessage ?: "Unable to stream this media link."
                }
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

    // Load new URL
    LaunchedEffect(mediaUrl) {
        lastError = 0L
        if (mediaUrl.isNotBlank()) {
            suppressEventsUntilMs = System.currentTimeMillis() + 1400L
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            exoPlayer.setMediaItem(MediaItem.fromUri(mediaUrl))
            exoPlayer.prepare()
        } else {
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
        }
    }

    // Telemetry tick loop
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

    // Remote sync command executor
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
