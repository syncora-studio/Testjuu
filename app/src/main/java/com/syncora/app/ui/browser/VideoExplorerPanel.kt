package com.syncora.app.ui.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.BookmarkAdded
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.syncora.app.R
import com.syncora.app.data.MediaSourceType
import com.syncora.app.data.MediaUrlParser
import com.syncora.app.ui.components.liquidGlass
import com.syncora.app.ui.components.tvFocusHalo
import com.syncora.app.ui.theme.DiscordGreen
import com.syncora.app.ui.theme.DriftAmber
import com.syncora.app.ui.theme.MonoMicroLabel
import kotlinx.coroutines.delay

enum class ExplorerFilter { ALL, HLS, DASH, VIDEO, EMBED }

/**
 * Smoked-gray Liquid Glass Video Explorer UI.
 * Reused inside a ModalBottomSheet on phones and as a docked side panel on foldables/tablets/TV.
 */
@Composable
fun VideoExplorerPanel(
    snapshot: ExplorerSnapshot,
    selectedFilter: ExplorerFilter,
    adShieldEnabled: Boolean,
    diagCount: Int,
    hasDiagError: Boolean,
    showCloseButton: Boolean,
    onSelectFilter: (ExplorerFilter) -> Unit,
    onRescan: () -> Unit,
    onToggleAdShield: () -> Unit,
    onOpenLog: () -> Unit,
    onWatchStream: (title: String, url: String, posterUrl: String, stream: DetectedStream) -> Unit,
    onExtractEmbed: (DetectedStream) -> Unit,
    onSaveToLibrary: ((title: String, url: String, posterUrl: String) -> Unit)? = null,
    onHideUrl: (String) -> Unit,
    onUnhideUrl: (String) -> Unit,
    onClose: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var menuExpanded by remember { mutableStateOf(false) }
    var showHidden by remember { mutableStateOf(false) }
    var copiedUrl by remember { mutableStateOf<String?>(null) }
    val savedUrls = remember { mutableStateMapOf<String, Boolean>() }
    val selectedVariantByGroup = remember { mutableStateMapOf<String, String>() }

    LaunchedEffect(copiedUrl) {
        if (copiedUrl != null) {
            delay(1800L)
            copiedUrl = null
        }
    }

    val main = snapshot.mainVideos
    val hidden = snapshot.hiddenVideos
    val hlsCount = main.count { it.format == StreamFormat.HLS }
    val dashCount = main.count { it.format == StreamFormat.DASH }
    val videoCount = main.count { it.format == StreamFormat.MP4 || it.format == StreamFormat.WEBM }
    val embedCount = main.count { it.format == StreamFormat.EMBED || it.format == StreamFormat.YOUTUBE }

    val visibleMain = when (selectedFilter) {
        ExplorerFilter.ALL -> main
        ExplorerFilter.HLS -> main.filter { it.format == StreamFormat.HLS }
        ExplorerFilter.DASH -> main.filter { it.format == StreamFormat.DASH }
        ExplorerFilter.VIDEO -> main.filter { it.format == StreamFormat.MP4 || it.format == StreamFormat.WEBM }
        ExplorerFilter.EMBED -> main.filter { it.format == StreamFormat.EMBED || it.format == StreamFormat.YOUTUBE }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header row: Title + Rescan + Overflow menu (contains Ad Shield toggle + Diagnostic Log)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = stringResource(R.string.explorer_title_count, main.size),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onRescan,
                modifier = Modifier
                    .tvFocusHalo(CircleShape)
                    .testTag("browser_rescan_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Refresh,
                    contentDescription = stringResource(R.string.explorer_rescan),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier
                        .tvFocusHalo(CircleShape)
                        .testTag("explorer_overflow_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.MoreVert,
                        contentDescription = stringResource(R.string.explorer_menu_cd),
                        tint = if (hasDiagError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.explorer_rescan)) },
                        leadingIcon = { Icon(Icons.Outlined.Refresh, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onRescan()
                        }
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(
                                    if (adShieldEnabled) R.string.browser_shield_on else R.string.browser_shield_off
                                )
                            )
                        },
                        leadingIcon = {
                            Icon(
                                Icons.Outlined.Shield,
                                contentDescription = null,
                                tint = if (adShieldEnabled) DiscordGreen else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onToggleAdShield()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("${stringResource(R.string.browser_log_open)} ($diagCount)") },
                        leadingIcon = {
                            Icon(
                                Icons.Outlined.BugReport,
                                contentDescription = null,
                                tint = if (hasDiagError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onOpenLog()
                        },
                        modifier = Modifier.testTag("browser_open_log_button")
                    )
                }
            }
            if (showCloseButton) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .tvFocusHalo(CircleShape)
                        .testTag("explorer_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.explorer_close_cd),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // Adaptive filter chips (only show categories with items)
        if (main.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ExplorerChip(
                    selected = selectedFilter == ExplorerFilter.ALL,
                    label = stringResource(R.string.explorer_filter_all, main.size),
                    onClick = { onSelectFilter(ExplorerFilter.ALL) },
                    testTag = "explorer_filter_all"
                )
                if (hlsCount > 0) {
                    ExplorerChip(
                        selected = selectedFilter == ExplorerFilter.HLS,
                        label = stringResource(R.string.explorer_filter_hls, hlsCount),
                        onClick = { onSelectFilter(ExplorerFilter.HLS) },
                        testTag = "explorer_filter_hls"
                    )
                }
                if (dashCount > 0) {
                    ExplorerChip(
                        selected = selectedFilter == ExplorerFilter.DASH,
                        label = stringResource(R.string.explorer_filter_dash, dashCount),
                        onClick = { onSelectFilter(ExplorerFilter.DASH) },
                        testTag = "explorer_filter_dash"
                    )
                }
                if (videoCount > 0) {
                    ExplorerChip(
                        selected = selectedFilter == ExplorerFilter.VIDEO,
                        label = stringResource(R.string.explorer_filter_video, videoCount),
                        onClick = { onSelectFilter(ExplorerFilter.VIDEO) },
                        testTag = "explorer_filter_video"
                    )
                }
                if (embedCount > 0) {
                    ExplorerChip(
                        selected = selectedFilter == ExplorerFilter.EMBED,
                        label = stringResource(R.string.explorer_filter_embed, embedCount),
                        onClick = { onSelectFilter(ExplorerFilter.EMBED) },
                        testTag = "explorer_filter_embed"
                    )
                }
            }
        }

        // Empty state
        if (visibleMain.isEmpty() && hidden.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlass(RoundedCornerShape(18.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.explorer_empty_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.explorer_empty_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(
                    onClick = onRescan,
                    modifier = Modifier
                        .align(Alignment.End)
                        .testTag("explorer_empty_rescan_button")
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.explorer_rescan))
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 8.dp)
            ) {
                items(visibleMain, key = { it.groupKey }) { group ->
                    val chosenUrl = selectedVariantByGroup[group.groupKey] ?: group.primary.media.normalizedUrl
                    VideoExplorerCard(
                        group = group,
                        selectedUrl = chosenUrl,
                        isCopied = copiedUrl == chosenUrl,
                        isSaved = savedUrls[chosenUrl] == true,
                        isHidden = false,
                        onSelectVariant = { variantUrl ->
                            selectedVariantByGroup[group.groupKey] = variantUrl
                        },
                        onCopy = { url ->
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("Video link", url))
                            copiedUrl = url
                        },
                        onSave = onSaveToLibrary?.let { saveFn ->
                            { url, poster ->
                                savedUrls[url] = true
                                saveFn(group.primary.media.suggestedTitle.ifBlank { "Video" }.take(120), url, poster)
                            }
                        },
                        onPrimaryAction = { url, poster ->
                            if (group.primary.isEmbedPage) {
                                onExtractEmbed(group.primary)
                            } else {
                                onWatchStream(
                                    group.primary.media.suggestedTitle.take(80),
                                    url,
                                    poster,
                                    group.primary
                                )
                            }
                        },
                        onToggleHidden = { onHideUrl(group.primary.media.normalizedUrl) }
                    )
                }

                // Auto-hidden / short clips / user-hidden section (collapsed by default)
                if (hidden.isNotEmpty()) {
                    item(key = "hidden_section_toggle") {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .minimumInteractiveComponentSize()
                                    .clickable { showHidden = !showHidden }
                                    .padding(horizontal = 6.dp, vertical = 8.dp)
                                    .tvFocusHalo(RoundedCornerShape(12.dp))
                                    .testTag("explorer_hidden_toggle"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = stringResource(R.string.explorer_hidden_section, hidden.size),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Icon(
                                    imageVector = if (showHidden) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    item(key = "hidden_section_items") {
                        AnimatedVisibility(
                            visible = showHidden,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                hidden.forEach { group ->
                                    val chosenUrl = selectedVariantByGroup[group.groupKey] ?: group.primary.media.normalizedUrl
                                    VideoExplorerCard(
                                        group = group,
                                        selectedUrl = chosenUrl,
                                        isCopied = copiedUrl == chosenUrl,
                                        isSaved = savedUrls[chosenUrl] == true,
                                        isHidden = true,
                                        onSelectVariant = { selectedVariantByGroup[group.groupKey] = it },
                                        onCopy = { url ->
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                            cm?.setPrimaryClip(ClipData.newPlainText("Video link", url))
                                            copiedUrl = url
                                        },
                                        onSave = onSaveToLibrary?.let { saveFn ->
                                            { url, poster ->
                                                savedUrls[url] = true
                                                saveFn(group.primary.media.suggestedTitle.ifBlank { "Video" }.take(120), url, poster)
                                            }
                                        },
                                        onPrimaryAction = { url, poster ->
                                            if (group.primary.isEmbedPage) {
                                                onExtractEmbed(group.primary)
                                            } else {
                                                onWatchStream(
                                                    group.primary.media.suggestedTitle.take(80),
                                                    url,
                                                    poster,
                                                    group.primary
                                                )
                                            }
                                        },
                                        onToggleHidden = { onUnhideUrl(group.primary.media.normalizedUrl) }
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

@Composable
private fun ExplorerChip(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
    testTag: String
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, maxLines = 1, style = MaterialTheme.typography.labelMedium) },
        shape = CircleShape,
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
            selectedLabelColor = MaterialTheme.colorScheme.onSurface
        ),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .tvFocusHalo(CircleShape)
            .testTag(testTag)
    )
}

@Composable
private fun VideoExplorerCard(
    group: ExplorerVideoGroup,
    selectedUrl: String,
    isCopied: Boolean,
    isSaved: Boolean,
    isHidden: Boolean,
    onSelectVariant: (String) -> Unit,
    onCopy: (String) -> Unit,
    onSave: ((url: String, posterUrl: String) -> Unit)? = null,
    onPrimaryAction: (url: String, posterUrl: String) -> Unit,
    onToggleHidden: () -> Unit
) {
    val stream = group.primary
    var qualityMenuOpen by remember { mutableStateOf(false) }

    val posterUrl = when {
        stream.posterUrl.isNotBlank() -> stream.posterUrl
        stream.media.type == MediaSourceType.YOUTUBE && stream.media.youtubeId.isNotBlank() ->
            MediaUrlParser.youtubeThumbnailUrl(stream.media.youtubeId).orEmpty()
        else -> ""
    }

    val activeVariant = group.variants.firstOrNull { it.url == selectedUrl }
    val qualityBadge = activeVariant?.label ?: stream.quality.ifBlank { group.format.label }
    val accentColor = when {
        stream.isEmbedPage -> DriftAmber
        group.format == StreamFormat.HLS || group.format == StreamFormat.DASH -> DiscordGreen
        else -> MaterialTheme.colorScheme.primary
    }

    val metaBits = buildList {
        add(group.format.label)
        if (stream.height > 0 && activeVariant == null) add("${stream.height}p")
        if (stream.durationSec > 0) add(formatExplorerDuration(stream.durationSec))
        if (stream.contentLengthBytes > 0L) add(formatExplorerBytes(stream.contentLengthBytes))
        if (stream.host.isNotBlank()) add(stream.host)
    }.joinToString(" · ")

    val reasonLabel = when (group.hideReason) {
        HideReason.SHORT_CLIP -> stringResource(R.string.explorer_reason_short)
        HideReason.SMALL_FILE -> stringResource(R.string.explorer_reason_small)
        HideReason.AD_OR_PREVIEW -> stringResource(R.string.explorer_reason_ad)
        HideReason.USER_HIDDEN -> stringResource(R.string.explorer_reason_user)
        HideReason.NONE -> ""
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(RoundedCornerShape(18.dp), elevated = group.isMainCandidate)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(width = 78.dp, height = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center
            ) {
                if (posterUrl.isNotBlank()) {
                    AsyncImage(
                        model = posterUrl,
                        contentDescription = stream.media.suggestedTitle,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = group.format.label,
                        style = MonoMicroLabel,
                        fontWeight = FontWeight.Bold,
                        color = accentColor
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (group.isMainCandidate) {
                        Surface(
                            color = DiscordGreen.copy(alpha = 0.18f),
                            shape = CircleShape,
                            border = BorderStroke(1.dp, DiscordGreen.copy(alpha = 0.48f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Star,
                                    contentDescription = null,
                                    tint = DiscordGreen,
                                    modifier = Modifier.size(11.dp)
                                )
                                Text(
                                    text = stringResource(R.string.explorer_badge_main),
                                    style = MonoMicroLabel,
                                    color = DiscordGreen
                                )
                            }
                        }
                    } else if (reasonLabel.isNotEmpty()) {
                        Surface(
                            color = DriftAmber.copy(alpha = 0.14f),
                            shape = CircleShape,
                            border = BorderStroke(1.dp, DriftAmber.copy(alpha = 0.4f))
                        ) {
                            Text(
                                text = reasonLabel,
                                style = MonoMicroLabel,
                                color = DriftAmber,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (stream.isEmbedPage) {
                        Text(
                            text = stringResource(R.string.explorer_badge_embed),
                            style = MonoMicroLabel,
                            color = DriftAmber,
                            maxLines = 1
                        )
                    }
                }
                Text(
                    text = stream.media.suggestedTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = metaBits,
                    style = MaterialTheme.typography.labelSmall,
                    color = accentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Actions row: optional quality variant picker + hide/copy icons + primary Watch/Extract CTA
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (group.variants.size >= 2) {
                Box {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f),
                        shape = CircleShape,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .clickable { qualityMenuOpen = true }
                            .tvFocusHalo(CircleShape)
                            .testTag("explorer_quality_picker")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = if (selectedUrl == stream.media.normalizedUrl) {
                                    stringResource(R.string.explorer_quality_auto)
                                } else {
                                    qualityBadge
                                },
                                style = MonoMicroLabel,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Icon(
                                imageVector = Icons.Outlined.ExpandMore,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                    DropdownMenu(
                        expanded = qualityMenuOpen,
                        onDismissRequest = { qualityMenuOpen = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("${stringResource(R.string.explorer_quality_auto)} (${group.format.label})") },
                            onClick = {
                                qualityMenuOpen = false
                                onSelectVariant(stream.media.normalizedUrl)
                            }
                        )
                        group.variants.forEach { variant ->
                            DropdownMenuItem(
                                text = {
                                    val detail = if (variant.width > 0 && variant.height > 0) {
                                        "${variant.label} · ${variant.width}×${variant.height}"
                                    } else variant.label
                                    Text(detail)
                                },
                                onClick = {
                                    qualityMenuOpen = false
                                    onSelectVariant(variant.url)
                                }
                            )
                        }
                    }
                }
            }

            IconButton(
                onClick = onToggleHidden,
                modifier = Modifier
                    .tvFocusHalo(CircleShape)
                    .testTag("explorer_hide_button")
            ) {
                Icon(
                    imageVector = if (isHidden) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                    contentDescription = stringResource(
                        if (isHidden) R.string.explorer_unhide_cd else R.string.explorer_hide_cd
                    ),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }

            IconButton(
                onClick = { onCopy(selectedUrl) },
                modifier = Modifier
                    .tvFocusHalo(CircleShape)
                    .testTag("explorer_copy_link_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.ContentCopy,
                    contentDescription = stringResource(
                        if (isCopied) R.string.explorer_copied else R.string.explorer_copy
                    ),
                    tint = if (isCopied) DiscordGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }

            if (onSave != null) {
                IconButton(
                    onClick = { onSave(selectedUrl, posterUrl) },
                    modifier = Modifier
                        .tvFocusHalo(CircleShape)
                        .testTag("explorer_save_button")
                ) {
                    Icon(
                        imageVector = if (isSaved) Icons.Outlined.BookmarkAdded else Icons.Outlined.BookmarkAdd,
                        contentDescription = stringResource(
                            if (isSaved) R.string.explorer_saved_library else R.string.explorer_save_library
                        ),
                        tint = if (isSaved) DiscordGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            Button(
                onClick = { onPrimaryAction(selectedUrl, posterUrl) },
                shape = CircleShape,
                colors = if (stream.isEmbedPage) {
                    ButtonDefaults.buttonColors(containerColor = DriftAmber, contentColor = Color.Black)
                } else {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                },
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                modifier = Modifier
                    .height(48.dp)
                    .tvFocusHalo(CircleShape)
                    .testTag("explorer_watch_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = if (stream.isEmbedPage) {
                        stringResource(R.string.browser_extract_stream)
                    } else {
                        stringResource(R.string.browser_watch_with_friends)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    }
}

internal fun formatExplorerBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024 * 1024 -> String.format(java.util.Locale.US, "%.1f GB", bytes / (1024.0 * 1024 * 1024))
    bytes >= 1024L * 1024 -> String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024))
    bytes >= 1024L -> "${bytes / 1024L} KB"
    else -> "$bytes B"
}

internal fun formatExplorerDuration(seconds: Int): String {
    val s = seconds.coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, sec)
    else String.format(java.util.Locale.US, "%02d:%02d", m, sec)
}
