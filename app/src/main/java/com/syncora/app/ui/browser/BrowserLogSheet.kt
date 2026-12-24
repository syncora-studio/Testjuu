package com.syncora.app.ui.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.syncora.app.R
import com.syncora.app.ui.theme.DiscordGreen
import com.syncora.app.ui.theme.DriftAmber
import com.syncora.app.ui.theme.MonoMicroLabel
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserLogSheet(
    currentPageUrl: String,
    currentPageTitle: String,
    userAgent: String,
    detectedStreams: List<DetectedStream>,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val allEntries by BrowserDiagnosticLog.entries.collectAsStateWithLifecycle()
    var selectedFilter by remember { mutableStateOf("ALL") }
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1800L)
            copied = false
        }
    }

    val filtered = remember(allEntries, selectedFilter) {
        when (selectedFilter) {
            "ERRORS" -> allEntries.filter { it.level == DiagLevel.ERROR || it.level == DiagLevel.WARN }
            "DETECT" -> allEntries.filter { it.category == DiagCategory.DETECT || it.category == DiagCategory.PAGE }
            "PROBE" -> allEntries.filter { it.category == DiagCategory.PROBE }
            "REJECT" -> allEntries.filter { it.category == DiagCategory.REJECT }
            "PLAY" -> allEntries.filter { it.category == DiagCategory.PLAY }
            "SHIELD" -> allEntries.filter { it.category == DiagCategory.SHIELD }
            else -> allEntries
        }
    }

    val errorWarnCount = remember(allEntries) {
        allEntries.count { it.level == DiagLevel.ERROR || it.level == DiagLevel.WARN }
    }

    val copyReport = {
        val report = BrowserDiagnosticLog.buildReport(
            currentPageUrl = currentPageUrl,
            currentPageTitle = currentPageTitle,
            userAgent = userAgent,
            detectedStreams = detectedStreams
        )
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("Syncora Diagnostic Log", report))
        copied = true
    }

    val shareReport: () -> Unit = {
        val report = BrowserDiagnosticLog.buildReport(
            currentPageUrl = currentPageUrl,
            currentPageTitle = currentPageTitle,
            userAgent = userAgent,
            detectedStreams = detectedStreams
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Syncora Browser Diagnostic Log")
            putExtra(Intent.EXTRA_TEXT, report)
        }
        runCatching {
            context.startActivity(Intent.createChooser(shareIntent, "Share diagnostic log"))
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.BugReport,
                        contentDescription = null,
                        tint = if (errorWarnCount > 0) DriftAmber else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(R.string.browser_log_title, allEntries.size),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = shareReport,
                        modifier = Modifier.testTag("diag_log_share_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Share,
                            contentDescription = stringResource(R.string.browser_log_share),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    IconButton(
                        onClick = { BrowserDiagnosticLog.clear() },
                        modifier = Modifier.testTag("diag_log_clear_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = stringResource(R.string.browser_log_clear),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    TextButton(
                        onClick = copyReport,
                        modifier = Modifier.testTag("diag_log_copy_button")
                    ) {
                        Icon(
                            imageVector = if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (copied) stringResource(R.string.browser_log_copied)
                            else stringResource(R.string.browser_log_copy)
                        )
                    }
                }
            }

            Text(
                text = stringResource(R.string.browser_log_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    "ALL" to "All (${allEntries.size})",
                    "ERRORS" to "Warn/Err ($errorWarnCount)",
                    "DETECT" to "Detect",
                    "PROBE" to "Probe",
                    "REJECT" to "Reject",
                    "PLAY" to "Play",
                    "SHIELD" to "Shield"
                ).forEach { (key, label) ->
                    FilterChip(
                        selected = selectedFilter == key,
                        onClick = { selectedFilter = key },
                        label = { Text(label, maxLines = 1) },
                        modifier = Modifier.testTag("diag_log_filter_${key.lowercase()}")
                    )
                }
            }

            if (filtered.isEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.browser_log_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 180.dp, max = 440.dp)
                        .testTag("diag_log_list")
                ) {
                    items(filtered, key = { it.id }) { entry ->
                        val levelColor = when (entry.level) {
                            DiagLevel.OK -> DiscordGreen
                            DiagLevel.WARN -> DriftAmber
                            DiagLevel.ERROR -> MaterialTheme.colorScheme.error
                            DiagLevel.INFO -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                1.dp,
                                if (entry.level == DiagLevel.ERROR) {
                                    MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                }
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = BrowserDiagnosticLog.formatTime(entry.timestampMs),
                                        style = MonoMicroLabel,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = "${entry.category.label}/${entry.level.label}",
                                        style = MonoMicroLabel,
                                        color = levelColor,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Text(
                                    text = entry.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (entry.url.isNotBlank()) {
                                    Text(
                                        text = entry.url,
                                        style = MonoMicroLabel,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (entry.detail.isNotBlank()) {
                                    Text(
                                        text = entry.detail,
                                        style = MonoMicroLabel,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
