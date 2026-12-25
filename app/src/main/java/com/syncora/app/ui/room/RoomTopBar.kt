package com.syncora.app.ui.room

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.syncora.app.R
import com.syncora.app.data.WatchRoom
import com.syncora.app.ui.components.tvFocusHalo
import com.syncora.app.ui.theme.MonoMicroLabel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RoomTopBar(
    room: WatchRoom?,
    roomCode: String,
    participantCount: Int,
    isCompactTopBar: Boolean,
    hasSettings: Boolean,
    overflowExpanded: Boolean,
    onOverflowChange: (Boolean) -> Unit,
    clipboard: ClipboardManager,
    context: Context,
    shareSubject: String,
    shareBody: String,
    onBack: () -> Unit,
    onEnterFullscreen: () -> Unit,
    onOpenLoadSheet: () -> Unit,
    onOpenRoomQr: () -> Unit = {},
    onOpenSettings: () -> Unit
) {
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.80f),
            titleContentColor = MaterialTheme.colorScheme.onSurface
        ),
        navigationIcon = {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .tvFocusHalo(CircleShape)
                    .testTag("room_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back)
                )
            }
        },
        title = {
            Column {
                Text(
                    text = room?.title ?: stringResource(R.string.room_default_title),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(R.string.room_subtitle_fmt, roomCode, participantCount),
                    style = MonoMicroLabel,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        actions = {
            IconButton(
                onClick = onEnterFullscreen,
                modifier = Modifier
                    .tvFocusHalo(CircleShape)
                    .testTag("room_fullscreen_topbar_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Fullscreen,
                    contentDescription = stringResource(R.string.cd_fullscreen),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
            }
            IconButton(
                onClick = onOpenLoadSheet,
                modifier = Modifier
                    .tvFocusHalo(CircleShape)
                    .testTag("load_media_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Link,
                    contentDescription = stringResource(R.string.cd_load_media),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            if (!isCompactTopBar) {
                IconButton(
                    onClick = { clipboard.setText(AnnotatedString(roomCode)) },
                    modifier = Modifier
                        .tvFocusHalo(CircleShape)
                        .testTag("copy_room_code_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ContentCopy,
                        contentDescription = stringResource(R.string.cd_copy_code),
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onOpenRoomQr,
                    modifier = Modifier
                        .tvFocusHalo(CircleShape)
                        .testTag("room_qr_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.QrCode2,
                        contentDescription = stringResource(R.string.cd_room_qr),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = {
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, shareSubject)
                            putExtra(Intent.EXTRA_TEXT, shareBody)
                        }
                        context.startActivity(Intent.createChooser(sendIntent, shareSubject))
                    },
                    modifier = Modifier
                        .tvFocusHalo(CircleShape)
                        .testTag("share_room_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Share,
                        contentDescription = stringResource(R.string.cd_share_room),
                        modifier = Modifier.size(18.dp)
                    )
                }
                if (hasSettings) {
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier
                            .tvFocusHalo(CircleShape)
                            .testTag("room_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = stringResource(R.string.cd_settings),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            } else {
                Box {
                    IconButton(
                        onClick = { onOverflowChange(true) },
                        modifier = Modifier
                            .tvFocusHalo(CircleShape)
                            .testTag("room_more_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.MoreVert,
                            contentDescription = stringResource(R.string.cd_more_options)
                        )
                    }
                    DropdownMenu(
                        expanded = overflowExpanded,
                        onDismissRequest = { onOverflowChange(false) }
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_copy_code)) },
                            leadingIcon = { Icon(Icons.Outlined.ContentCopy, contentDescription = null) },
                            onClick = {
                                onOverflowChange(false)
                                clipboard.setText(AnnotatedString(roomCode))
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.room_qr_title)) },
                            leadingIcon = { Icon(Icons.Outlined.QrCode2, contentDescription = null) },
                            onClick = {
                                onOverflowChange(false)
                                onOpenRoomQr()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_share_invite)) },
                            leadingIcon = { Icon(Icons.Outlined.Share, contentDescription = null) },
                            onClick = {
                                onOverflowChange(false)
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, shareSubject)
                                    putExtra(Intent.EXTRA_TEXT, shareBody)
                                }
                                context.startActivity(Intent.createChooser(sendIntent, shareSubject))
                            }
                        )
                        if (hasSettings) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.settings_title)) },
                                leadingIcon = { Icon(Icons.Outlined.Settings, contentDescription = null) },
                                onClick = {
                                    onOverflowChange(false)
                                    onOpenSettings()
                                }
                            )
                        }
                    }
                }
            }
        }
    )
}
