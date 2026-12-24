package com.syncora.app.ui.room

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.syncora.app.R
import com.syncora.app.data.SyncDiagnosticsSnapshot
import com.syncora.app.data.SyncLockStatus
import com.syncora.app.data.formatDriftMs
import com.syncora.app.ui.components.StatusPill
import com.syncora.app.ui.theme.DiscordGreen
import com.syncora.app.ui.theme.DriftAmber
import com.syncora.app.ui.theme.MonoMicroLabel
import com.syncora.app.ui.theme.MonoReadoutSmall
import java.util.Locale

@Composable
fun RoomDiagnosticsDialog(
    diagnostics: SyncDiagnosticsSnapshot,
    onForceSync: () -> Unit,
    onResetCounters: () -> Unit,
    onDismiss: () -> Unit
) {
    val (statusColor, statusBg) = when (diagnostics.status) {
        SyncLockStatus.LOCKED -> DiscordGreen to DiscordGreen.copy(alpha = 0.16f)
        SyncLockStatus.NUDGING -> MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.primaryContainer
        SyncLockStatus.DRIFT -> DriftAmber to DriftAmber.copy(alpha = 0.18f)
        SyncLockStatus.SYNCING -> MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.primaryContainer
        SyncLockStatus.DECOUPLED -> MaterialTheme.colorScheme.onSurfaceVariant to MaterialTheme.colorScheme.surfaceVariant
        SyncLockStatus.STANDBY -> MaterialTheme.colorScheme.onSurfaceVariant to MaterialTheme.colorScheme.surfaceVariant
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Outlined.Analytics,
                contentDescription = stringResource(R.string.diag_title),
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.diag_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                StatusPill(
                    label = diagnostics.status.label,
                    color = statusColor,
                    containerColor = statusBg,
                    dotActive = diagnostics.status != SyncLockStatus.STANDBY
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sync_diagnostics_panel"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DiagnosticMetricCard(
                        label = stringResource(R.string.diag_drift),
                        value = formatDriftMs(diagnostics.driftMs),
                        accent = statusColor,
                        modifier = Modifier.weight(1f)
                    )
                    DiagnosticMetricCard(
                        label = stringResource(R.string.diag_jumps),
                        value = diagnostics.jumpCount.toString(),
                        accent = if (diagnostics.jumpCount > 0) DriftAmber else DiscordGreen,
                        modifier = Modifier.weight(1f)
                    )
                    DiagnosticMetricCard(
                        label = stringResource(R.string.diag_stalls),
                        value = "${diagnostics.stallCount} (${diagnostics.totalStallMs / 1000.0}s)".replace(".0s", "s"),
                        accent = if (diagnostics.stallCount > 0) DriftAmber else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                DiagnosticDetailRow(
                    label = stringResource(R.string.diag_soft_nudges),
                    value = "${diagnostics.nudgeCount} (0.97x / 1.03x)"
                )
                DiagnosticDetailRow(
                    label = stringResource(R.string.diag_peak_drift),
                    value = "${diagnostics.maxAbsDriftMs}ms"
                )
                DiagnosticDetailRow(
                    label = stringResource(R.string.diag_clock_offset),
                    value = "${if (diagnostics.clockOffsetMs >= 0) "+" else ""}${diagnostics.clockOffsetMs}ms"
                )
                DiagnosticDetailRow(
                    label = stringResource(R.string.diag_rate),
                    value = String.format(Locale.US, "%.2fx", diagnostics.effectiveRate)
                )
                DiagnosticDetailRow(
                    label = stringResource(R.string.diag_mode),
                    value = if (diagnostics.softCorrectionSupported) {
                        stringResource(R.string.diag_mode_soft)
                    } else {
                        stringResource(R.string.diag_mode_seek_only)
                    }
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onForceSync()
                    onDismiss()
                },
                modifier = Modifier.testTag("diag_sync_now_button")
            ) {
                Icon(Icons.Outlined.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.size(6.dp))
                Text(stringResource(R.string.cd_sync_now))
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(
                    onClick = onResetCounters,
                    modifier = Modifier.testTag("diag_reset_button")
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.size(4.dp))
                    Text(stringResource(R.string.diag_reset))
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_done))
                }
            }
        }
    )
}

@Composable
private fun DiagnosticMetricCard(
    label: String,
    value: String,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = label,
                style = MonoMicroLabel,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Text(
                text = value,
                style = MonoReadoutSmall,
                color = accent,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun DiagnosticDetailRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(24.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MonoMicroLabel,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
