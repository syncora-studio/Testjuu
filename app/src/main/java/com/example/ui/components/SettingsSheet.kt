package com.example.ui.components

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.example.BuildConfig
import com.example.R
import com.example.data.AppSettings
import com.example.data.AppSettingsStore
import com.example.data.AppUpdateChecker
import com.example.data.AppUpdateInfo
import com.example.ui.theme.MonoMicroLabel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsSheet(
    settings: AppSettings,
    settingsStore: AppSettingsStore,
    onDismiss: () -> Unit,
    onSignOut: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var checkingUpdate by remember { mutableStateOf(false) }
    var updateResult by remember { mutableStateOf<AppUpdateInfo?>(null) }
    var updateStatusText by remember { mutableStateOf<String?>(null) }

    val upToDateText = stringResource(R.string.settings_up_to_date)
    val updateFoundTemplate = stringResource(R.string.settings_update_found, "__VER__")

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.testTag("settings_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .align(Alignment.CenterHorizontally)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.settings_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Section 1: General (Language + Theme)
            SettingsSectionCard(title = stringResource(R.string.settings_section_general)) {
                SettingsChipGroup(
                    label = stringResource(R.string.settings_language),
                    options = listOf(
                        AppSettings.LANG_SYSTEM to stringResource(R.string.settings_lang_system),
                        AppSettings.LANG_EN to "EN",
                        AppSettings.LANG_AR to "العربية",
                        AppSettings.LANG_FR to "FR",
                        AppSettings.LANG_ES to "ES"
                    ),
                    selected = settings.language,
                    tagPrefix = "settings_lang",
                    onSelect = settingsStore::setLanguage
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SettingsChipGroup(
                    label = stringResource(R.string.settings_theme),
                    options = listOf(
                        AppSettings.THEME_DARK to stringResource(R.string.settings_theme_dark),
                        AppSettings.THEME_LIGHT to stringResource(R.string.settings_theme_light),
                        AppSettings.THEME_SYSTEM to stringResource(R.string.settings_theme_system)
                    ),
                    selected = settings.themeMode,
                    tagPrefix = "settings_theme",
                    onSelect = settingsStore::setThemeMode
                )
            }

            // Section 2: Playback & Stage
            SettingsSectionCard(title = stringResource(R.string.settings_section_playback)) {
                SettingsChipGroup(
                    label = stringResource(R.string.settings_quality),
                    options = listOf(
                        AppSettings.QUALITY_AUTO to stringResource(R.string.settings_quality_auto),
                        AppSettings.QUALITY_1080 to "1080p",
                        AppSettings.QUALITY_720 to "720p",
                        AppSettings.QUALITY_480 to "480p"
                    ),
                    selected = settings.preferredQuality,
                    tagPrefix = "settings_quality",
                    onSelect = settingsStore::setPreferredQuality
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SettingsChipGroup(
                    label = stringResource(R.string.settings_framing),
                    options = listOf(
                        "fit" to stringResource(R.string.settings_framing_fit),
                        "cover" to stringResource(R.string.settings_framing_cover)
                    ),
                    selected = if (settings.fitModeCover) "cover" else "fit",
                    tagPrefix = "settings_framing",
                    onSelect = { settingsStore.setFitModeCover(it == "cover") }
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SettingsToggleRow(
                    title = stringResource(R.string.settings_auto_sync),
                    subtitle = stringResource(R.string.settings_auto_sync_sub),
                    checked = settings.autoSyncDefault,
                    tag = "settings_toggle_autosync",
                    onCheckedChange = settingsStore::setAutoSyncDefault
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SettingsToggleRow(
                    title = stringResource(R.string.settings_ad_shield),
                    subtitle = stringResource(R.string.settings_ad_shield_sub),
                    checked = settings.adShieldEnabled,
                    tag = "settings_toggle_adshield",
                    onCheckedChange = settingsStore::setAdShieldEnabled
                )
            }

            // Section 3: Fullscreen & Chat
            SettingsSectionCard(title = stringResource(R.string.settings_section_fullscreen)) {
                SettingsToggleRow(
                    title = stringResource(R.string.settings_fs_chat),
                    subtitle = stringResource(R.string.settings_fs_chat_sub),
                    checked = settings.fullscreenLiveChatDefault,
                    tag = "settings_toggle_fschat",
                    onCheckedChange = settingsStore::setFullscreenLiveChatDefault
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SettingsChipGroup(
                    label = stringResource(R.string.settings_hud_delay),
                    options = listOf(
                        AppSettings.HUD_DELAY_FAST_MS.toString() to stringResource(R.string.settings_hud_fast),
                        AppSettings.HUD_DELAY_MED_MS.toString() to stringResource(R.string.settings_hud_med),
                        AppSettings.HUD_DELAY_SLOW_MS.toString() to stringResource(R.string.settings_hud_slow)
                    ),
                    selected = settings.hudAutoHideMs.toString(),
                    tagPrefix = "settings_hud",
                    onSelect = { raw -> raw.toLongOrNull()?.let(settingsStore::setHudAutoHideMs) }
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SettingsChipGroup(
                    label = stringResource(R.string.settings_kb_lang),
                    options = listOf(
                        AppSettings.KB_EN to "EN",
                        AppSettings.KB_AR to "AR"
                    ),
                    selected = settings.defaultKbLang,
                    tagPrefix = "settings_kb",
                    onSelect = settingsStore::setDefaultKbLang
                )
            }

            // Section 4: Updates & Account
            SettingsSectionCard(title = stringResource(R.string.settings_section_updates)) {
                Text(
                    text = stringResource(
                        R.string.settings_version_fmt,
                        BuildConfig.VERSION_NAME,
                        BuildConfig.APP_BUILD_NUMBER
                    ),
                    style = MonoMicroLabel,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            if (checkingUpdate) return@OutlinedButton
                            checkingUpdate = true
                            updateStatusText = null
                            scope.launch {
                                val found = AppUpdateChecker.checkForUpdate(forceManualCheck = true)
                                checkingUpdate = false
                                updateResult = found
                                updateStatusText = if (found != null) {
                                    updateFoundTemplate.replace("__VER__", found.version)
                                } else {
                                    upToDateText
                                }
                            }
                        },
                        enabled = !checkingUpdate,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("settings_check_updates_button")
                    ) {
                        if (checkingUpdate) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.settings_checking_updates),
                                maxLines = 1
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.SystemUpdate,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.settings_check_updates),
                                maxLines = 1
                            )
                        }
                    }

                    val foundUpdate = updateResult
                    if (foundUpdate != null) {
                        Button(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, foundUpdate.downloadUrl.toUri())
                                    )
                                }
                            },
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("settings_download_update_button")
                        ) {
                            Text(
                                text = stringResource(R.string.update_open_release),
                                maxLines = 1
                            )
                        }
                    }
                }

                updateStatusText?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (updateResult != null) MaterialTheme.colorScheme.secondary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (onSignOut != null) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onSignOut()
                        },
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_sign_out_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ExitToApp,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.sign_out),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }

            Button(
                onClick = onDismiss,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("settings_done_button")
            ) {
                Text(
                    text = stringResource(R.string.action_done),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MonoMicroLabel,
            color = MaterialTheme.colorScheme.primary
        )
        Surface(
            color = androidx.compose.ui.graphics.Color.Transparent,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier
                .fillMaxWidth()
                .liquidGlass(shape = MaterialTheme.shapes.medium, elevated = false)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                content()
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsChipGroup(
    label: String,
    options: List<Pair<String, String>>,
    selected: String,
    tagPrefix: String,
    onSelect: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            options.forEach { (key, title) ->
                FilterChip(
                    selected = selected == key,
                    onClick = { onSelect(key) },
                    label = {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier
                        .height(48.dp)
                        .tvFocusHalo(RoundedCornerShape(10.dp))
                        .testTag("${tagPrefix}_$key")
                )
            }
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    tag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag)
        )
    }
}
