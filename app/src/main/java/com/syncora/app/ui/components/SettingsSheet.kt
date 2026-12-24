package com.syncora.app.ui.components

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import coil.compose.AsyncImage
import com.syncora.app.BuildConfig
import com.syncora.app.R
import com.syncora.app.data.AppSettings
import com.syncora.app.data.AppSettingsStore
import com.syncora.app.data.AppUpdateChecker
import com.syncora.app.data.AppUpdateInfo
import com.syncora.app.ui.theme.DiscordGreen
import com.syncora.app.ui.theme.DriftAmber
import com.syncora.app.ui.theme.MonoMicroLabel
import com.syncora.app.ui.theme.MonoReadoutSmall
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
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

    val currentUser = remember {
        runCatching { Firebase.auth.currentUser }.getOrNull()
    }
    val userName = currentUser?.displayName?.ifBlank { null }
        ?: currentUser?.email?.substringBefore('@')
        ?: stringResource(R.string.app_name)
    val userPhoto = currentUser?.photoUrl?.toString()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.92f),
        shape = MaterialTheme.shapes.extraLarge,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .width(40.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.outline)
            )
        },
        modifier = Modifier.testTag("settings_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .align(Alignment.CenterHorizontally)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Frosted Inside-App Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .liquidGlass(shape = RoundedCornerShape(12.dp), elevated = true),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(R.drawable.ic_syncora_mark),
                            contentDescription = stringResource(R.string.cd_app_logo),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.settings_title),
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.settings_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .tvFocusHalo(CircleShape)
                        .testTag("settings_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.cd_close_settings),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Account / Sync Identity Glass Strip
            Surface(
                color = Color.Transparent,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlass(shape = MaterialTheme.shapes.medium, elevated = true)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (!userPhoto.isNullOrBlank()) {
                        AsyncImage(
                            model = userPhoto,
                            contentDescription = userName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .border(1.5.dp, DiscordGreen.copy(alpha = 0.65f), CircleShape)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (currentUser != null) {
                                Text(
                                    text = userName.take(1).uppercase(),
                                    style = MonoReadoutSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.PersonOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = userName,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (currentUser != null) {
                                stringResource(R.string.settings_account_signed_in)
                            } else {
                                stringResource(R.string.settings_guest_preview)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    StatusPill(
                        label = "v${BuildConfig.VERSION_NAME}",
                        color = if (currentUser != null) DiscordGreen else MaterialTheme.colorScheme.primary,
                        containerColor = if (currentUser != null) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        },
                        dotActive = currentUser != null
                    )
                }
            }

            // Section 1: General (Language + Theme)
            SettingsSectionCard(title = stringResource(R.string.settings_section_general)) {
                SettingsGlassOptionGroup(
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

                SettingsGlassOptionGroup(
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
                SettingsGlassOptionGroup(
                    label = stringResource(R.string.settings_quality),
                    options = listOf(
                        AppSettings.QUALITY_AUTO to stringResource(R.string.settings_quality_auto),
                        AppSettings.QUALITY_360 to "360p",
                        AppSettings.QUALITY_480 to "480p",
                        AppSettings.QUALITY_720 to "720p",
                        AppSettings.QUALITY_1080 to "1080p"
                    ),
                    selected = settings.preferredQuality,
                    tagPrefix = "settings_quality",
                    onSelect = settingsStore::setPreferredQuality
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SettingsGlassOptionGroup(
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
                    icon = Icons.Outlined.Sync,
                    accent = MaterialTheme.colorScheme.primary,
                    title = stringResource(R.string.settings_auto_sync),
                    subtitle = stringResource(R.string.settings_auto_sync_sub),
                    checked = settings.autoSyncDefault,
                    tag = "settings_toggle_autosync",
                    onCheckedChange = settingsStore::setAutoSyncDefault
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SettingsToggleRow(
                    icon = Icons.Outlined.Shield,
                    accent = DiscordGreen,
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
                    icon = Icons.Outlined.ChatBubbleOutline,
                    accent = MaterialTheme.colorScheme.primary,
                    title = stringResource(R.string.settings_fs_chat),
                    subtitle = stringResource(R.string.settings_fs_chat_sub),
                    checked = settings.fullscreenLiveChatDefault,
                    tag = "settings_toggle_fschat",
                    onCheckedChange = settingsStore::setFullscreenLiveChatDefault
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SettingsToggleRow(
                    icon = Icons.Outlined.Tv,
                    accent = MaterialTheme.colorScheme.primary,
                    title = stringResource(R.string.settings_tv_mute_chat),
                    subtitle = stringResource(R.string.settings_tv_mute_chat_sub),
                    checked = settings.tvMuteChatOverlay,
                    tag = "tv_mute_chat_toggle",
                    onCheckedChange = settingsStore::setTvMuteChatOverlay
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SettingsGlassOptionGroup(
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

                SettingsGlassOptionGroup(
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(
                            R.string.settings_version_fmt,
                            BuildConfig.VERSION_NAME,
                            BuildConfig.APP_BUILD_NUMBER
                        ),
                        style = MonoMicroLabel,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (updateResult != null) {
                        StatusPill(
                            label = "v${updateResult?.version}",
                            color = DiscordGreen,
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            dotActive = true
                        )
                    }
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            if (checkingUpdate) return@OutlinedButton
                            checkingUpdate = true
                            updateStatusText = null
                            scope.launch {
                                val found = AppUpdateChecker.checkForUpdate(
                                    context = context,
                                    forceManualCheck = true
                                )
                                checkingUpdate = false
                                updateResult = found
                                updateStatusText = if (found != null) {
                                    val sizeLabel = AppUpdateChecker.formatApkSize(found.apkSizeBytes)
                                    val base = updateFoundTemplate.replace("__VER__", found.version)
                                    if (sizeLabel.isNotBlank()) "$base ($sizeLabel)" else base
                                } else {
                                    upToDateText
                                }
                            }
                        },
                        enabled = !checkingUpdate,
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .tvFocusHalo(MaterialTheme.shapes.small)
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
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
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
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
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
                            colors = ButtonDefaults.buttonColors(
                                containerColor = DiscordGreen,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .tvFocusHalo(MaterialTheme.shapes.small, DiscordGreen)
                                .testTag("settings_download_update_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Download,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.update_open_release),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = updateStatusText != null,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    val hasUpdate = updateResult != null
                    Surface(
                        color = if (hasUpdate) {
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f)
                        },
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(
                            1.dp,
                            if (hasUpdate) DiscordGreen.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant
                        )
                    ) {
                        Text(
                            text = updateStatusText.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (hasUpdate) DiscordGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 9.dp)
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                var turnUrlsInput by remember(settings.turnUrls) { mutableStateOf(settings.turnUrls) }
                var turnUserInput by remember(settings.turnUsername) { mutableStateOf(settings.turnUsername) }
                var turnPassInput by remember(settings.turnCredential) { mutableStateOf(settings.turnCredential) }
                var turnSaved by remember { mutableStateOf(false) }
                var showTurnConfig by remember { mutableStateOf(settings.turnUrls.isNotBlank()) }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(12.dp))
                            .tvFocusHalo(RoundedCornerShape(12.dp))
                            .clickable { showTurnConfig = !showTurnConfig }
                            .padding(vertical = 6.dp, horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Call,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.settings_voice_turn_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.settings_voice_turn_sub),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = if (showTurnConfig) 3 else 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        StatusPill(
                            label = if (showTurnConfig) "−" else "+",
                            color = MaterialTheme.colorScheme.primary,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.65f),
                            dotActive = false
                        )
                    }
                    AnimatedVisibility(visible = showTurnConfig) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = turnUrlsInput,
                        onValueChange = {
                            turnUrlsInput = it
                            turnSaved = false
                        },
                        label = { Text(stringResource(R.string.settings_turn_url_label)) },
                        placeholder = { Text("turn:host:3478,turns:host:5349") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_turn_url_input")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = turnUserInput,
                            onValueChange = {
                                turnUserInput = it
                                turnSaved = false
                            },
                            label = { Text(stringResource(R.string.settings_turn_user_label)) },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_turn_user_input")
                        )
                        OutlinedTextField(
                            value = turnPassInput,
                            onValueChange = {
                                turnPassInput = it
                                turnSaved = false
                            },
                            label = { Text(stringResource(R.string.settings_turn_pass_label)) },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_turn_pass_input")
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                settingsStore.setTurnConfig(turnUrlsInput, turnUserInput, turnPassInput)
                                turnSaved = true
                            },
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("settings_turn_save_button")
                        ) {
                            Text(
                                text = if (turnSaved) {
                                    stringResource(R.string.settings_turn_saved)
                                } else {
                                    stringResource(R.string.settings_turn_save)
                                }
                            )
                        }
                        if (turnUrlsInput.isNotBlank() || settings.turnUrls.isNotBlank()) {
                            OutlinedButton(
                                onClick = {
                                    turnUrlsInput = ""
                                    turnUserInput = ""
                                    turnPassInput = ""
                                    settingsStore.setTurnConfig("", "", "")
                                    turnSaved = false
                                },
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("settings_turn_clear_button")
                            ) {
                                Text(stringResource(R.string.settings_turn_clear))
                            }
                        }
                    }
                        }
                    }
                }

                if (onSignOut != null) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onSignOut()
                        },
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.58f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .tvFocusHalo(MaterialTheme.shapes.small, MaterialTheme.colorScheme.error)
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
                shape = MaterialTheme.shapes.medium,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.onBackground,
                    contentColor = MaterialTheme.colorScheme.background
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .tvFocusHalo(MaterialTheme.shapes.medium)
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
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Surface(
            color = Color.Transparent,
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
private fun SettingsGlassOptionGroup(
    label: String,
    options: List<Pair<String, String>>,
    selected: String,
    tagPrefix: String,
    onSelect: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEach { (key, title) ->
                val isSelected = selected == key
                val pillShape = CircleShape
                val container = if (isSelected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.72f)
                }
                val border = if (isSelected) {
                    BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                } else {
                    BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                }
                Surface(
                    color = container,
                    shape = pillShape,
                    border = border,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .heightIn(min = 48.dp)
                        .tvFocusHalo(pillShape)
                        .clip(pillShape)
                        .clickable { onSelect(key) }
                        .testTag("${tagPrefix}_$key")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsToggleRow(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    tag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    val rowShape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .tvFocusHalo(rowShape)
            .clip(rowShape)
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp, horizontal = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(accent.copy(alpha = 0.14f))
                .border(1.dp, accent.copy(alpha = 0.34f), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(18.dp)
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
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
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = DiscordGreen,
                uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            ),
            modifier = Modifier.testTag(tag)
        )
    }
}
