package com.syncora.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.syncora.app.R
import com.syncora.app.data.AppUpdateChecker
import com.syncora.app.data.AppUpdateInfo
import com.syncora.app.data.PlayUpdateState
import com.syncora.app.ui.theme.LockEmerald
import com.syncora.app.ui.theme.LockEmeraldContainer
import com.syncora.app.ui.theme.MonoMicroLabel
import com.syncora.app.ui.theme.OnLockEmerald

@Composable
fun AppUpdateBanner(
    update: AppUpdateInfo,
    onOpenDownload: (AppUpdateInfo) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("app_update_banner")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 10.dp, end = 6.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.SystemUpdate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (update.buildNumber > 0) {
                            stringResource(R.string.update_available_title_build, update.version, update.buildNumber)
                        } else {
                            stringResource(R.string.update_available_title, update.version)
                        },
                        style = MonoMicroLabel,
                        color = MaterialTheme.colorScheme.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("update_dismiss_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.incoming_dismiss),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (update.notes.isNotBlank()) {
                Text(
                    text = update.notes,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = 8.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onOpenDownload(update) },
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.testTag("update_download_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.SystemUpdate,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.update_open_release), style = MaterialTheme.typography.labelLarge)
                }
                val sizeLabel = AppUpdateChecker.formatApkSize(update.apkSizeBytes)
                if (sizeLabel.isNotBlank()) {
                    Text(
                        text = sizeLabel,
                        style = MonoMicroLabel,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
fun PlayInAppUpdateBanner(
    state: PlayUpdateState,
    onStartUpdate: () -> Unit,
    onRestartToInstall: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (state is PlayUpdateState.Idle) return

    val isReady = state is PlayUpdateState.Downloaded
    val containerColor = if (isReady) {
        LockEmeraldContainer.copy(alpha = 0.85f)
    } else {
        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
    }
    val borderColor = if (isReady) {
        LockEmerald.copy(alpha = 0.65f)
    } else {
        MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f)
    }
    val accentColor = if (isReady) LockEmerald else MaterialTheme.colorScheme.secondary

    Surface(
        color = containerColor,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .testTag("play_in_app_update_banner")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 10.dp, end = 6.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (isReady) Icons.Outlined.RestartAlt else Icons.Outlined.SystemUpdate,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                    val titleText = when (state) {
                        is PlayUpdateState.Available ->
                            stringResource(R.string.play_update_title, state.versionCode)
                        is PlayUpdateState.Downloading -> {
                            if (state.totalBytes > 0L) {
                                stringResource(
                                    R.string.play_update_downloading_pct,
                                    (state.progress * 100f).toInt().coerceIn(0, 100)
                                )
                            } else {
                                stringResource(R.string.play_update_downloading)
                            }
                        }
                        PlayUpdateState.Downloaded ->
                            stringResource(R.string.play_update_ready_title)
                        PlayUpdateState.Idle -> ""
                    }
                    Text(
                        text = titleText,
                        style = MonoMicroLabel,
                        color = accentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (state is PlayUpdateState.Available) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("play_update_dismiss_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.incoming_dismiss),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            when (state) {
                is PlayUpdateState.Available -> {
                    Text(
                        text = stringResource(R.string.play_update_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(end = 8.dp)
                    )
                    Button(
                        onClick = onStartUpdate,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.testTag("play_update_start_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.SystemUpdate,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            stringResource(R.string.play_update_action),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }

                is PlayUpdateState.Downloading -> {
                    val dlLabel = AppUpdateChecker.formatApkSize(state.bytesDownloaded)
                    val totalLabel = AppUpdateChecker.formatApkSize(state.totalBytes)
                    if (state.totalBytes > 0L) {
                        LinearProgressIndicator(
                            progress = { state.progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(end = 8.dp),
                            color = accentColor
                        )
                        if (dlLabel.isNotBlank() && totalLabel.isNotBlank()) {
                            Text(
                                text = "$dlLabel / $totalLabel",
                                style = MonoMicroLabel,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(end = 8.dp),
                            color = accentColor
                        )
                    }
                }

                PlayUpdateState.Downloaded -> {
                    Text(
                        text = stringResource(R.string.play_update_ready_sub),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(end = 8.dp)
                    )
                    Button(
                        onClick = onRestartToInstall,
                        shape = MaterialTheme.shapes.small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = LockEmerald,
                            contentColor = OnLockEmerald
                        ),
                        modifier = Modifier.testTag("play_update_restart_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.RestartAlt,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            stringResource(R.string.play_update_restart),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }

                PlayUpdateState.Idle -> Unit
            }
        }
    }
}
