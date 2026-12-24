package com.syncora.app.ui.browser

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.syncora.app.R
import com.syncora.app.data.MediaSourceType
import com.syncora.app.data.MediaUrlParser
import com.syncora.app.ui.components.liquidGlass
import com.syncora.app.ui.components.tvFocusHalo
import com.syncora.app.ui.theme.DiscordGreen
import com.syncora.app.ui.theme.DriftAmber
import com.syncora.app.ui.theme.MonoMicroLabel
import kotlinx.coroutines.delay

/**
 * Smoked-gray glass address bar. On wide screens (tablets/foldables/TV) it docks Home, Shield,
 * and Video Explorer cleanly beside the address bar; diagnostic logs live inside Explorer's menu.
 */
@Composable
fun BrowserAddressBar(
    isCompact: Boolean,
    showStartPage: Boolean,
    currentUrl: String,
    addressText: String,
    isLoading: Boolean,
    adShieldEnabled: Boolean,
    totalBlocked: Int,
    mainStreamCount: Int,
    onAddressChange: (String) -> Unit,
    onGo: () -> Unit,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onReloadOrStop: () -> Unit,
    onToggleShield: () -> Unit,
    onOpenExplorer: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .liquidGlass(RoundedCornerShape(22.dp))
            .padding(horizontal = 4.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        IconButton(
            onClick = onBack,
            enabled = !showStartPage,
            modifier = Modifier
                .tvFocusHalo(CircleShape)
                .testTag("browser_back_button")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                contentDescription = stringResource(R.string.browser_cd_back),
                modifier = Modifier.size(20.dp)
            )
        }

        if (!isCompact) {
            IconButton(
                onClick = onHome,
                modifier = Modifier
                    .tvFocusHalo(CircleShape)
                    .testTag("browser_home_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Home,
                    contentDescription = stringResource(R.string.explorer_home_label),
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        OutlinedTextField(
            value = addressText,
            onValueChange = { onAddressChange(it.take(1000)) },
            placeholder = {
                Text(
                    text = stringResource(R.string.browser_address_hint),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = if (!showStartPage && currentUrl.startsWith("https://")) {
                {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = null,
                        tint = DiscordGreen,
                        modifier = Modifier.size(14.dp)
                    )
                }
            } else null,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
            shape = CircleShape,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { onGo() }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f),
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.65f)
            ),
            modifier = Modifier
                .weight(1f)
                .testTag("browser_url_input")
        )

        if (!isCompact) {
            Surface(
                color = if (adShieldEnabled) DiscordGreen.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = CircleShape,
                border = BorderStroke(
                    1.dp,
                    if (adShieldEnabled) DiscordGreen.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .clickable { onToggleShield() }
                    .tvFocusHalo(CircleShape)
                    .testTag("browser_shield_toggle")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Shield,
                        contentDescription = stringResource(if (adShieldEnabled) R.string.browser_shield_on else R.string.browser_shield_off),
                        tint = if (adShieldEnabled) DiscordGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    if (totalBlocked > 0) {
                        Text(
                            text = if (totalBlocked > 99) "99+" else "$totalBlocked",
                            style = MonoMicroLabel,
                            color = if (adShieldEnabled) DiscordGreen else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Surface(
                color = if (mainStreamCount > 0) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = CircleShape,
                border = BorderStroke(
                    1.dp,
                    if (mainStreamCount > 0) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .clickable { onOpenExplorer() }
                    .tvFocusHalo(CircleShape)
                    .testTag("browser_scan_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.VideoLibrary,
                        contentDescription = stringResource(R.string.explorer_title),
                        tint = if (mainStreamCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "$mainStreamCount",
                        style = MonoMicroLabel,
                        color = if (mainStreamCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        IconButton(
            onClick = onReloadOrStop,
            enabled = !showStartPage,
            modifier = Modifier
                .tvFocusHalo(CircleShape)
                .testTag("browser_reload_button")
        ) {
            Icon(
                imageVector = if (isLoading) Icons.Outlined.Close else Icons.Outlined.Refresh,
                contentDescription = stringResource(R.string.browser_cd_reload),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * Balanced 3-action thumb-zone bottom bar for compact phones (Home / Shield / Video Explorer).
 * Diagnostic log was moved inside Explorer's overflow menu to keep daily browsing clean.
 */
@Composable
fun BrowserCompactBottomBar(
    adShieldEnabled: Boolean,
    totalBlocked: Int,
    mainStreamCount: Int,
    onHome: () -> Unit,
    onToggleShield: () -> Unit,
    onOpenExplorer: () -> Unit,
    modifier: Modifier = Modifier
) {
    var pulseTrigger by remember { mutableStateOf(false) }
    LaunchedEffect(mainStreamCount) {
        if (mainStreamCount > 0) {
            pulseTrigger = true
            delay(280L)
            pulseTrigger = false
        }
    }
    val badgeScale by animateFloatAsState(
        targetValue = if (pulseTrigger) 1.07f else 1f,
        animationSpec = tween(durationMillis = 220),
        label = "explorer_badge_pulse"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .liquidGlass(RoundedCornerShape(24.dp), elevated = true)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(CircleShape)
                .clickable { onHome() }
                .padding(horizontal = 14.dp, vertical = 8.dp)
                .tvFocusHalo(CircleShape)
                .testTag("browser_home_button"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Home,
                contentDescription = stringResource(R.string.explorer_home_label),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp)
            )
            Text(
                text = stringResource(R.string.explorer_home_label),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }

        Surface(
            color = if (adShieldEnabled) DiscordGreen.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = CircleShape,
            border = BorderStroke(
                1.dp,
                if (adShieldEnabled) DiscordGreen.copy(alpha = 0.48f) else MaterialTheme.colorScheme.outlineVariant
            ),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(CircleShape)
                .clickable { onToggleShield() }
                .tvFocusHalo(CircleShape)
                .testTag("browser_shield_toggle")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Shield,
                    contentDescription = stringResource(if (adShieldEnabled) R.string.browser_shield_on else R.string.browser_shield_off),
                    tint = if (adShieldEnabled) DiscordGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(17.dp)
                )
                Text(
                    text = if (totalBlocked > 99) "99+" else "$totalBlocked",
                    style = MonoMicroLabel,
                    color = if (adShieldEnabled) DiscordGreen else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Surface(
            color = if (mainStreamCount > 0) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = CircleShape,
            border = BorderStroke(
                1.dp,
                if (mainStreamCount > 0) MaterialTheme.colorScheme.primary.copy(alpha = 0.58f) else MaterialTheme.colorScheme.outlineVariant
            ),
            modifier = Modifier
                .scale(badgeScale)
                .minimumInteractiveComponentSize()
                .clip(CircleShape)
                .clickable { onOpenExplorer() }
                .tvFocusHalo(CircleShape)
                .testTag("browser_scan_button")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.VideoLibrary,
                    contentDescription = stringResource(R.string.explorer_title),
                    tint = if (mainStreamCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(17.dp)
                )
                Text(
                    text = "${stringResource(R.string.explorer_tab_label)} · $mainStreamCount",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (mainStreamCount > 0) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (mainStreamCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Floating Smoked-Gray Liquid Glass pill announcing the top-ranked main video.
 */
@Composable
fun DetectedVideoFloatingPill(
    bestGroup: ExplorerVideoGroup,
    totalMainCount: Int,
    busy: Boolean,
    onOpenExplorer: () -> Unit,
    onPrimaryAction: (title: String, url: String, posterUrl: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val best = bestGroup.primary
    val posterUrl = when {
        best.posterUrl.isNotBlank() -> best.posterUrl
        best.media.type == MediaSourceType.YOUTUBE && best.media.youtubeId.isNotBlank() ->
            MediaUrlParser.youtubeThumbnailUrl(best.media.youtubeId).orEmpty()
        else -> ""
    }
    val topLabel = buildString {
        append(bestGroup.format.label)
        if (best.height > 0) append(" · ${best.height}p")
        if (best.durationSec > 0) append(" · ${formatExplorerDuration(best.durationSec)}")
    }
    val accent = if (best.isEmbedPage) DriftAmber else DiscordGreen

    Row(
        modifier = modifier
            .fillMaxWidth()
            .liquidGlass(RoundedCornerShape(24.dp), elevated = true)
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("browser_detected_banner"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            color = accent.copy(alpha = 0.16f),
            shape = CircleShape,
            border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(CircleShape)
                .clickable { onOpenExplorer() }
                .tvFocusHalo(CircleShape)
                .testTag("browser_streams_list_button")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.VideoLibrary,
                    contentDescription = stringResource(R.string.explorer_title),
                    tint = accent,
                    modifier = Modifier.size(16.dp)
                )
                Text(text = "$totalMainCount", style = MonoMicroLabel, color = accent)
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .clickable { onOpenExplorer() },
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Text(
                text = if (best.isEmbedPage) stringResource(R.string.explorer_badge_embed) else topLabel,
                style = MonoMicroLabel,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = best.media.suggestedTitle,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Button(
            onClick = { onPrimaryAction(best.media.suggestedTitle.take(80), best.media.normalizedUrl, posterUrl) },
            enabled = !busy,
            shape = CircleShape,
            colors = if (best.isEmbedPage) {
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
                .testTag("browser_watch_with_friends_button")
        ) {
            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    strokeWidth = 2.dp
                )
            } else {
                Icon(imageVector = Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (best.isEmbedPage) {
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
