package com.syncora.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.syncora.app.R
import com.syncora.app.data.UserProfile
import com.syncora.app.ui.theme.DriftAmber
import com.syncora.app.ui.theme.LockEmerald
import com.syncora.app.ui.theme.MonoMicroLabel
import com.syncora.app.ui.theme.MonoReadoutLarge
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class MoodOption(
    val value: String,
    val labelRes: Int,
    val dotColor: Color
)

@Composable
fun ProfileSheet(
    profile: UserProfile?,
    fallbackName: String,
    fallbackPhotoUrl: String?,
    friendsCount: Int = 0,
    roomsCount: Int = 0,
    historyCount: Int = 0,
    isOnboardingMode: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (
        displayName: String,
        bio: String,
        username: String,
        photoUrl: String?,
        tiktok: String,
        youtube: String,
        instagram: String,
        profileCompleted: Boolean,
        statusMood: String,
        onDone: (Result<Unit>) -> Unit
    ) -> Unit
) {
    BackHandler(onBack = onDismiss)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var nameInput by remember(profile?.displayName, fallbackName) {
        mutableStateOf(profile?.displayName?.ifBlank { null } ?: fallbackName)
    }
    var usernameInput by remember(profile?.username) {
        mutableStateOf(profile?.username.orEmpty())
    }
    var bioInput by remember(profile?.bio) {
        mutableStateOf(profile?.bio.orEmpty())
    }
    var selectedPhoto by remember(profile?.photoUrl, fallbackPhotoUrl) {
        mutableStateOf(profile?.photoUrl?.ifBlank { null } ?: fallbackPhotoUrl.orEmpty())
    }
    var selectedMood by remember(profile?.statusMood) {
        mutableStateOf(profile?.statusMood.orEmpty())
    }
    var tiktokInput by remember(profile?.tiktok) {
        mutableStateOf(profile?.tiktok.orEmpty())
    }
    var youtubeInput by remember(profile?.youtube) {
        mutableStateOf(profile?.youtube.orEmpty())
    }
    var instagramInput by remember(profile?.instagram) {
        mutableStateOf(profile?.instagram.orEmpty())
    }
    var uploadingPhoto by remember { mutableStateOf(false) }
    var photoError by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var codeCopied by remember { mutableStateOf(false) }
    var showQr by remember { mutableStateOf(false) }
    var showSocialAccounts by remember {
        mutableStateOf(
            tiktokInput.isNotBlank() || youtubeInput.isNotBlank() || instagramInput.isNotBlank()
        )
    }

    LaunchedEffect(codeCopied) {
        if (codeCopied) {
            delay(2000)
            codeCopied = false
        }
    }

    val friendCode = profile?.friendCode?.ifBlank { null }.orEmpty()
    val moodOptions = listOf(
        MoodOption("", R.string.profile_mood_none, MaterialTheme.colorScheme.onSurfaceVariant),
        MoodOption("AVAILABLE", R.string.profile_mood_available, LockEmerald),
        MoodOption("WATCHING", R.string.profile_mood_watching, MaterialTheme.colorScheme.primary),
        MoodOption("BUSY", R.string.profile_mood_busy, DriftAmber)
    )
    val photoErrText = stringResource(R.string.profile_photo_load_error)

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            uploadingPhoto = true
            photoError = null
            scope.launch {
                val dataUrl = compressAvatarUriToDataUrl(context, uri)
                uploadingPhoto = false
                if (dataUrl != null) {
                    selectedPhoto = dataUrl
                } else {
                    photoError = photoErrText
                }
            }
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp)
                .widthIn(max = 540.dp)
                .heightIn(max = 760.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 8.dp, top = 14.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(
                                if (isOnboardingMode) R.string.profile_onboarding_title
                                else R.string.profile_title
                            ),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(
                                if (isOnboardingMode) R.string.profile_onboarding_subtitle
                                else R.string.profile_subtitle
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.tvFocusHalo(CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.action_cancel),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Live identity preview card
                    Surface(
                        color = Color.Transparent,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .matteSurface(RoundedCornerShape(18.dp), elevated = true)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                UserAvatar(
                                    photoUrl = selectedPhoto,
                                    displayName = nameInput.ifBlank { fallbackName },
                                    size = 64.dp,
                                    presenceState = if (selectedMood == "BUSY") "afk" else "online"
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        text = nameInput.trim().ifBlank { fallbackName },
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (usernameInput.isNotBlank()) {
                                        Text(
                                            text = "@${usernameInput.trim()}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (bioInput.isNotBlank()) {
                                        Text(
                                            text = bioInput.trim(),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    val activeMood = moodOptions.firstOrNull { it.value == selectedMood && it.value.isNotEmpty() }
                                    if (activeMood != null) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.padding(top = 2.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(7.dp)
                                                    .clip(CircleShape)
                                                    .background(activeMood.dotColor)
                                            )
                                            Text(
                                                text = stringResource(activeMood.labelRes),
                                                style = MonoMicroLabel,
                                                color = activeMood.dotColor
                                            )
                                        }
                                    }
                                }
                            }

                            if (!isOnboardingMode) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceEvenly
                                ) {
                                    ProfileStatChip(label = stringResource(R.string.profile_stat_friends), value = friendsCount)
                                    ProfileStatChip(label = stringResource(R.string.profile_stat_rooms), value = roomsCount)
                                    ProfileStatChip(label = stringResource(R.string.profile_stat_history), value = historyCount)
                                }
                            }
                        }
                    }

                    // Friend Code & Personal QR Card
                    if (!isOnboardingMode && friendCode.isNotBlank()) {
                        Surface(
                            color = Color.Transparent,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .matteSurface(RoundedCornerShape(16.dp), elevated = false)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column {
                                        Text(
                                            text = stringResource(R.string.profile_friend_code_label),
                                            style = MonoMicroLabel,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = friendCode,
                                            style = MonoReadoutLarge,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = { showQr = !showQr },
                                            modifier = Modifier
                                                .tvFocusHalo(CircleShape)
                                                .testTag("profile_toggle_qr_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.QrCode2,
                                                contentDescription = stringResource(R.string.profile_show_qr),
                                                tint = if (showQr) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                copyTextToClipboard(context, "Syncora Friend Code", friendCode)
                                                codeCopied = true
                                            },
                                            modifier = Modifier
                                                .tvFocusHalo(CircleShape)
                                                .testTag("profile_copy_code_button")
                                        ) {
                                            Icon(
                                                imageVector = if (codeCopied) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
                                                contentDescription = stringResource(R.string.profile_copy_friend_code),
                                                tint = if (codeCopied) LockEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                                AnimatedVisibility(visible = showQr) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(bottom = 6.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        QrCodeCard(content = "syncora:friend:$friendCode", size = 168.dp)
                                        Text(
                                            text = stringResource(R.string.profile_qr_hint),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Status mood selector
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.profile_mood_label),
                            style = MonoMicroLabel,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            moodOptions.forEach { mood ->
                                val selected = selectedMood == mood.value
                                Surface(
                                    color = if (selected) mood.dotColor.copy(alpha = 0.16f)
                                    else MaterialTheme.colorScheme.surfaceContainerLowest,
                                    shape = CircleShape,
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) mood.dotColor.copy(alpha = 0.65f)
                                        else MaterialTheme.colorScheme.outlineVariant
                                    ),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .heightIn(min = 48.dp)
                                        .clip(CircleShape)
                                        .clickable { selectedMood = mood.value }
                                        .tvFocusHalo(CircleShape)
                                        .testTag("profile_mood_${mood.value.ifEmpty { "none" }}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (mood.value.isNotEmpty()) {
                                            Box(
                                                modifier = Modifier
                                                    .size(7.dp)
                                                    .clip(CircleShape)
                                                    .background(mood.dotColor)
                                            )
                                        }
                                        Text(
                                            text = stringResource(mood.labelRes),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                            color = if (selected) MaterialTheme.colorScheme.onSurface
                                            else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Avatar picker
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.profile_avatar_label),
                                style = MonoMicroLabel,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(
                                onClick = {
                                    photoPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                enabled = !uploadingPhoto,
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .tvFocusHalo(CircleShape)
                                    .testTag("profile_upload_photo_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.PhotoCamera,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    stringResource(
                                        if (uploadingPhoto) R.string.profile_loading_photo
                                        else R.string.profile_upload_photo
                                    )
                                )
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AVATAR_PRESETS.forEach { preset ->
                                val isSelected = selectedPhoto == preset.id
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(Brush.linearGradient(listOf(preset.startColor, preset.endColor)))
                                        .border(
                                            width = if (isSelected) 2.5.dp else 1.dp,
                                            color = if (isSelected) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.outlineVariant,
                                            shape = CircleShape
                                        )
                                        .clickable { selectedPhoto = preset.id }
                                        .tvFocusHalo(CircleShape)
                                        .testTag("avatar_${preset.id}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Outlined.Check,
                                            contentDescription = preset.label,
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                        if (photoError != null) {
                            Text(
                                text = photoError.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }

                    // Identity text inputs
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it.take(60) },
                        label = { Text(stringResource(R.string.profile_display_name_label)) },
                        singleLine = true,
                        colors = fieldColors,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("profile_name_input")
                    )

                    OutlinedTextField(
                        value = usernameInput,
                        onValueChange = { raw ->
                            usernameInput = raw.lowercase()
                                .removePrefix("@")
                                .filter { it in 'a'..'z' || it in '0'..'9' || it == '.' || it == '_' }
                                .take(30)
                        },
                        prefix = { Text("@") },
                        label = { Text(stringResource(R.string.profile_username_label)) },
                        placeholder = { Text(stringResource(R.string.profile_username_hint)) },
                        singleLine = true,
                        colors = fieldColors,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("profile_username_input")
                    )

                    OutlinedTextField(
                        value = bioInput,
                        onValueChange = { bioInput = it.take(160) },
                        label = { Text(stringResource(R.string.profile_bio_label)) },
                        placeholder = { Text(stringResource(R.string.profile_bio_hint)) },
                        maxLines = 2,
                        colors = fieldColors,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("profile_bio_input")
                    )

                    // Collapsible optional socials
                    TextButton(
                        onClick = { showSocialAccounts = !showSocialAccounts },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .tvFocusHalo(CircleShape)
                    ) {
                        Text(stringResource(R.string.social_accounts_optional))
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = if (showSocialAccounts) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    AnimatedVisibility(visible = showSocialAccounts) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = tiktokInput,
                                onValueChange = { tiktokInput = it.take(120) },
                                label = { Text(stringResource(R.string.profile_social_tiktok)) },
                                placeholder = { Text(stringResource(R.string.profile_social_hint)) },
                                singleLine = true,
                                colors = fieldColors,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("profile_tiktok_input")
                            )
                            OutlinedTextField(
                                value = youtubeInput,
                                onValueChange = { youtubeInput = it.take(120) },
                                label = { Text(stringResource(R.string.profile_social_youtube)) },
                                placeholder = { Text(stringResource(R.string.profile_social_hint)) },
                                singleLine = true,
                                colors = fieldColors,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("profile_youtube_input")
                            )
                            OutlinedTextField(
                                value = instagramInput,
                                onValueChange = { instagramInput = it.take(120) },
                                label = { Text(stringResource(R.string.profile_social_instagram)) },
                                placeholder = { Text(stringResource(R.string.profile_social_hint)) },
                                singleLine = true,
                                colors = fieldColors,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("profile_instagram_input")
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Footer Actions
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .tvFocusHalo(CircleShape)
                    ) {
                        Text(
                            stringResource(
                                if (isOnboardingMode) R.string.action_skip
                                else R.string.action_cancel
                            )
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (saving || nameInput.trim().isEmpty()) return@Button
                            saving = true
                            onSave(
                                nameInput,
                                bioInput,
                                usernameInput,
                                selectedPhoto.ifBlank { null },
                                tiktokInput,
                                youtubeInput,
                                instagramInput,
                                true,
                                selectedMood
                            ) { res ->
                                saving = false
                                if (res.isSuccess) onDismiss()
                            }
                        },
                        enabled = !saving && !uploadingPhoto && nameInput.trim().isNotEmpty(),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .tvFocusHalo(CircleShape)
                            .testTag("profile_save_button")
                    ) {
                        Text(
                            text = stringResource(
                                if (isOnboardingMode) R.string.profile_save_continue
                                else R.string.profile_save
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileStatChip(label: String, value: Int) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value.toString(),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = label,
            style = MonoMicroLabel,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

internal fun copyTextToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    cm?.setPrimaryClip(ClipData.newPlainText(label, text))
}
