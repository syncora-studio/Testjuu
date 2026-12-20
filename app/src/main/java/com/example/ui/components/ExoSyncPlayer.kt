package com.example.ui.components

import android.view.ViewGroup
import androidx.annotation.OptIn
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
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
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
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val currentOnTelemetry by rememberUpdatedState(onTelemetry)
    val currentOnUserPlay by rememberUpdatedState(onUserPlayStateChanged)
    val currentOnUserSeek by rememberUpdatedState(onUserSeeked)

    var lastHandledCommandId by remember { mutableLongStateOf(-1L) }
    var suppressEventsUntilMs by remember { mutableLongStateOf(0L) }
    var lastError by remember { mutableLongStateOf(0L) }

    val exoPlayer = remember(context) {
        ExoPlayer.Builder(context).build().apply {
            playWhenReady = false
        }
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
                currentOnTelemetry(
                    LocalPlayerTelemetry(
                        positionMs = exoPlayer.currentPosition.coerceAtLeast(0L),
                        durationMs = exoPlayer.duration.coerceAtLeast(0L),
                        ready = false,
                        errorMessage = error.localizedMessage ?: "Unable to stream this media link."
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
        if (mediaUrl.isNotBlank()) {
            suppressEventsUntilMs = System.currentTimeMillis() + 1400L
            exoPlayer.setMediaItem(MediaItem.fromUri(mediaUrl))
            exoPlayer.prepare()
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
                useController = true
                setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                setBackgroundColor(android.graphics.Color.parseColor("#0A0D12"))
            }
        },
        update = { view ->
            if (view.player !== exoPlayer) {
                view.player = exoPlayer
            }
        }
    )
}
