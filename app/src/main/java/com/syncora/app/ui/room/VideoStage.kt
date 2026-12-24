package com.syncora.app.ui.room

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.syncora.app.R
import com.syncora.app.data.LocalPlayerTelemetry
import com.syncora.app.data.MediaSourceType
import com.syncora.app.data.MediaUrlParser
import com.syncora.app.data.WatchRoom
import com.syncora.app.ui.browser.BrowserDiagnosticLog
import com.syncora.app.ui.components.CoordinateGridOverlay
import com.syncora.app.ui.components.EmbedRoomWebViewPlayer
import com.syncora.app.ui.components.ExoSyncPlayer
import com.syncora.app.ui.components.PlayerCommand
import com.syncora.app.ui.components.YouTubeSyncPlayer
import com.syncora.app.ui.components.liquidGlass
import com.syncora.app.ui.components.tvFocusHalo
import com.syncora.app.ui.theme.MonoReadoutSmall

internal data class VideoStageSlotState(
    val isFullscreen: Boolean,
    val room: WatchRoom?,
    val command: PlayerCommand?,
    val telemetry: LocalPlayerTelemetry,
    val adShieldEnabled: Boolean,
    val preferredQuality: String,
    val fitModeCover: Boolean,
    val volumeMultiplier: Float = 1f,
    val maxHeightDp: Dp = Dp.Unspecified,
    val onStageTap: () -> Unit = {},
    val modifier: Modifier
)

@Composable
internal fun VideoStage(
    room: WatchRoom?,
    command: PlayerCommand?,
    telemetry: LocalPlayerTelemetry,
    onTelemetry: (LocalPlayerTelemetry) -> Unit,
    onUserPlayStateChanged: (playing: Boolean, positionMs: Long, rate: Double) -> Unit,
    onUserSeeked: (positionMs: Long) -> Unit,
    onOpenLoadSheet: () -> Unit,
    onEnterFullscreen: () -> Unit,
    isFullscreen: Boolean = false,
    adShieldEnabled: Boolean = true,
    preferredQuality: String = "default",
    fitModeCover: Boolean = false,
    volumeMultiplier: Float = 1f,
    maxHeightDp: Dp = Dp.Unspecified,
    onStageTap: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val type = room?.parsedMediaType ?: MediaSourceType.NONE

    val stageContent: @Composable (Modifier) -> Unit = { innerMod ->
        Box(
            modifier = innerMod,
            contentAlignment = Alignment.Center
        ) {
            when {
                type == MediaSourceType.YOUTUBE && !room?.youtubeId.isNullOrBlank() -> {
                    YouTubeSyncPlayer(
                        youtubeId = room?.youtubeId.orEmpty(),
                        command = command,
                        onTelemetry = onTelemetry,
                        onUserPlayStateChanged = onUserPlayStateChanged,
                        onUserSeeked = onUserSeeked,
                        adShieldEnabled = adShieldEnabled,
                        preferredQuality = preferredQuality,
                        volumeMultiplier = volumeMultiplier,
                        onStageTap = onStageTap,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                (type == MediaSourceType.DIRECT || type == MediaSourceType.HLS) && !room?.mediaUrl.isNullOrBlank() -> {
                    val mediaUrl = room?.mediaUrl.orEmpty()
                    val useEmbedPlayer = type == MediaSourceType.DIRECT &&
                        MediaUrlParser.isKnownVideoEmbedUrl(mediaUrl) &&
                        !MediaUrlParser.isDirectVideoStreamUrl(mediaUrl)
                    if (useEmbedPlayer) {
                        EmbedRoomWebViewPlayer(
                            embedUrl = MediaUrlParser.canonicalizeMediaUrl(mediaUrl),
                            adShieldEnabled = adShieldEnabled,
                            onTelemetry = onTelemetry,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        ExoSyncPlayer(
                            mediaUrl = mediaUrl,
                            command = command,
                            onTelemetry = onTelemetry,
                            onUserPlayStateChanged = onUserPlayStateChanged,
                            onUserSeeked = onUserSeeked,
                            isFullscreen = isFullscreen,
                            fitModeCover = fitModeCover,
                            preferredQuality = preferredQuality,
                            volumeMultiplier = volumeMultiplier,
                            onStageTap = onStageTap,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                else -> {
                    val emptyMod = if (isFullscreen) {
                        Modifier
                            .fillMaxSize()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onStageTap
                            )
                    } else {
                        Modifier.fillMaxSize()
                    }
                    Box(modifier = emptyMod, contentAlignment = Alignment.Center) {
                        val poster = room?.resolvedPosterUrl.orEmpty()
                        if (poster.isNotBlank()) {
                            AsyncImage(
                                model = poster,
                                contentDescription = room?.mediaTitle,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.65f))
                            )
                        } else {
                            CoordinateGridOverlay(modifier = Modifier.fillMaxSize())
                        }
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(20.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.room_no_signal),
                            style = MonoReadoutSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = onOpenLoadSheet,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .tvFocusHalo(RoundedCornerShape(14.dp))
                                .testTag("empty_stage_load_button")
                        ) {
                            Icon(Icons.Outlined.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.room_load_link), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }

            if (!isFullscreen && type != MediaSourceType.NONE) {
                IconButton(
                    onClick = onEnterFullscreen,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .tvFocusHalo(CircleShape)
                        .testTag("video_stage_fullscreen_button")
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .liquidGlass(shape = CircleShape, elevated = true),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Fullscreen,
                            contentDescription = stringResource(R.string.cd_fullscreen),
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            telemetry.errorMessage?.let { err ->
                val errorContext = LocalContext.current
                val errorClipboard = LocalClipboardManager.current
                val copiedMsg = stringResource(R.string.browser_log_copied_toast)
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.94f))
                        .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            val report = BrowserDiagnosticLog.buildReport(
                                currentPageUrl = room?.mediaUrl.orEmpty()
                            )
                            errorClipboard.setText(AnnotatedString(report))
                            android.widget.Toast.makeText(errorContext, copiedMsg, android.widget.Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.testTag("room_error_copy_log_button")
                    ) {
                        Text(
                            text = stringResource(R.string.browser_log_copy_short),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }

    if (isFullscreen) {
        stageContent(modifier.background(Color.Black))
    } else if (maxHeightDp != Dp.Unspecified) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(max = maxHeightDp)
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            stageContent(
                Modifier
                    .aspectRatio(16f / 9f)
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            )
        }
    } else {
        stageContent(
            modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
        )
    }
}
