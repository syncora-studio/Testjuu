package com.syncora.app.ui.components

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PersonAddAlt1
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import coil.compose.AsyncImage
import com.syncora.app.R
import com.syncora.app.data.FriendPresence
import com.syncora.app.data.FriendRecord
import com.syncora.app.data.UserProfile
import com.syncora.app.data.WatchHistoryEntry
import com.syncora.app.data.formatTimecode
import com.syncora.app.ui.theme.MonoMicroLabel
import com.syncora.app.ui.theme.MonoReadoutLarge
import com.syncora.app.ui.theme.MonoReadoutSmall
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ProfileDialog(
    profile: UserProfile?,
    fallbackName: String,
    fallbackPhotoUrl: String?,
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
        onDone: (Result<Unit>) -> Unit
    ) -> Unit
) {
    BackHandler(onBack = onDismiss)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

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
    var showSocialAccounts by remember { mutableStateOf(false) }

    val friendCode = profile?.friendCode?.ifBlank { null } ?: "------"

    // Zero-permission Android Photo Picker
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
                    photoError = "Could not load image. Try a smaller photo."
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.large,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                UserAvatar(
                    photoUrl = selectedPhoto,
                    displayName = nameInput,
                    size = 48.dp
                )
                Column {
                    Text(
                        text = if (isOnboardingMode) "Set up your profile" else stringResource(R.string.profile_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (isOnboardingMode) {
                            "Choose a photo, name, username & optional socials."
                        } else {
                            stringResource(R.string.profile_subtitle)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Avatar presets + Upload Photo (zero-permission Photo Picker)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "AVATAR",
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
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("profile_upload_photo_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PhotoCamera,
                            contentDescription = "Upload photo",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (uploadingPhoto) "Loading..." else "Upload photo")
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
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(listOf(preset.startColor, preset.endColor)))
                                .border(
                                    width = if (isSelected) 2.5.dp else 1.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                    shape = CircleShape
                                )
                                .clickable { selectedPhoto = preset.id }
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

                if (!isOnboardingMode) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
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
                            IconButton(
                                onClick = {
                                    if (friendCode != "------") {
                                        clipboard.setText(AnnotatedString(friendCode))
                                        codeCopied = true
                                    }
                                },
                                modifier = Modifier
                                    .tvFocusHalo(CircleShape)
                                    .testTag("profile_copy_code_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ContentCopy,
                                    contentDescription = stringResource(R.string.profile_copy_friend_code),
                                    tint = if (codeCopied) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it.take(60) },
                    label = { Text(stringResource(R.string.profile_display_name_label)) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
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
                    label = { Text("Username") },
                    placeholder = { Text("your.handle") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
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
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_bio_input")
                )

                TextButton(onClick = { showSocialAccounts = !showSocialAccounts }) {
                    Text(stringResource(R.string.social_accounts_optional) + if (showSocialAccounts) "  −" else "  +")
                }
                if (showSocialAccounts) {
                OutlinedTextField(
                    value = tiktokInput,
                    onValueChange = { tiktokInput = it.take(120) },
                    label = { Text("TikTok") },
                    placeholder = { Text("@handle or URL") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_tiktok_input")
                )
                OutlinedTextField(
                    value = youtubeInput,
                    onValueChange = { youtubeInput = it.take(120) },
                    label = { Text("YouTube") },
                    placeholder = { Text("@channel or URL") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_youtube_input")
                )
                OutlinedTextField(
                    value = instagramInput,
                    onValueChange = { instagramInput = it.take(120) },
                    label = { Text("Instagram") },
                    placeholder = { Text("@handle or URL") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_instagram_input")
                )
                }
            }
        },
        confirmButton = {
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
                        true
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
                    .tvFocusHalo(CircleShape)
                    .testTag("profile_save_button")
            ) {
                Text(
                    text = if (isOnboardingMode) "Save & continue" else stringResource(R.string.profile_save),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isOnboardingMode) "Skip" else stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
fun FriendsPanel(
    myFriendCode: String,
    friends: List<FriendRecord>,
    presence: Map<String, FriendPresence> = emptyMap(),
    onAddFriendByCode: (code: String, onDone: (Result<FriendRecord>) -> Unit) -> Unit,
    onRemoveFriend: (friendUid: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    var codeInput by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var search by remember { mutableStateOf("") }
    var removingFriend by remember { mutableStateOf<FriendRecord?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(presence.isNotEmpty()) {
        if (presence.isNotEmpty()) {
            while (true) {
                delay(60_000)
                now = System.currentTimeMillis()
            }
        }
    }
    val visibleFriends = remember(friends, search) {
        val query = search.trim()
        friends.filter {
            query.isEmpty() || it.displayName.contains(query, ignoreCase = true) ||
                it.username.contains(query, ignoreCase = true) || it.friendCode.contains(query, ignoreCase = true)
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Surface(
                color = Color.Transparent,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlass(shape = RoundedCornerShape(16.dp), elevated = false)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.friends_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.friends_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (myFriendCode.isNotBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = CircleShape,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(start = 10.dp, end = 2.dp)
                                ) {
                                    Text(
                                        text = myFriendCode,
                                        style = MonoReadoutSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    IconButton(
                                        onClick = { clipboard.setText(AnnotatedString(myFriendCode)) },
                                        modifier = Modifier.testTag("friends_copy_my_code_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.ContentCopy,
                                            contentDescription = stringResource(R.string.profile_copy_friend_code),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = codeInput,
                            onValueChange = {
                                codeInput = it.uppercase().filter { ch -> ch.isLetterOrDigit() }.take(8)
                                feedback = null
                            },
                            placeholder = {
                                Text(
                                    text = stringResource(R.string.friends_code_hint),
                                    style = MonoReadoutSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            textStyle = MonoReadoutLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Characters,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    if (codeInput.length >= 6 && !busy) {
                                        busy = true
                                        onAddFriendByCode(codeInput) { res ->
                                            busy = false
                                            res.onSuccess { added ->
                                                codeInput = ""
                                                feedback = added.displayName
                                            }
                                        }
                                    }
                                }
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                            ),
                            shape = CircleShape,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("friend_code_input")
                        )

                        Button(
                            onClick = {
                                if (codeInput.length < 6 || busy) return@Button
                                busy = true
                                onAddFriendByCode(codeInput) { res ->
                                    busy = false
                                    res.onSuccess { added ->
                                        codeInput = ""
                                        feedback = added.displayName
                                    }
                                }
                            },
                            enabled = codeInput.length >= 6 && !busy,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .height(52.dp)
                                .tvFocusHalo(CircleShape)
                                .testTag("add_friend_code_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PersonAddAlt1,
                                contentDescription = stringResource(R.string.friends_add_cta),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.friends_add_cta),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }

                    if (feedback != null) {
                        Text(
                            text = stringResource(R.string.friends_added_fmt, feedback ?: ""),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }
        }

        if (friends.isNotEmpty()) {
            item {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it.take(80) },
                    label = { Text(stringResource(R.string.friends_search_label)) },
                    singleLine = true,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        if (friends.isEmpty()) {
            item {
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
                            .padding(horizontal = 24.dp, vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Group,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(32.dp)
                        )
                        Text(
                            text = stringResource(R.string.friends_empty_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.friends_empty_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else if (visibleFriends.isEmpty()) {
            item { Text(stringResource(R.string.friends_no_matches), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            items(visibleFriends, key = { it.friendUid }) { friend ->
                Surface(
                    color = Color.Transparent,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .liquidGlass(shape = RoundedCornerShape(14.dp), elevated = false)
                        .testTag("friend_card_${friend.friendUid}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        val friendContext = LocalContext.current
                        UserAvatar(
                            photoUrl = friend.photoUrl,
                            displayName = friend.displayName,
                            size = 40.dp
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = friend.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val sub = buildString {
                                if (friend.username.isNotBlank()) append("@${friend.username}")
                                val rest = friend.bio.ifBlank {
                                    if (friend.friendCode.isNotBlank()) friend.friendCode else ""
                                }
                                if (rest.isNotBlank()) {
                                    if (isNotEmpty()) append(" · ")
                                    append(rest)
                                }
                                if (isEmpty()) append(stringResource(R.string.friends_in_network))
                            }
                            Text(
                                text = sub,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val state = presence[friend.friendCode]?.effectiveState(now) ?: "unknown"
                            Text(
                                text = stringResource(when (state) {
                                    "online" -> R.string.presence_online
                                    "afk" -> R.string.presence_away
                                    "offline" -> R.string.presence_offline
                                    else -> R.string.presence_unknown
                                }),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (state == "online") MaterialTheme.colorScheme.secondary
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            val socials = listOfNotNull(
                                buildSocialUrl("tiktok", friend.tiktok)?.let { "TikTok" to it },
                                buildSocialUrl("youtube", friend.youtube)?.let { "YouTube" to it },
                                buildSocialUrl("instagram", friend.instagram)?.let { "IG" to it }
                            )
                            if (socials.isNotEmpty()) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    socials.forEach { (label, url) ->
                                        Surface(
                                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            shape = CircleShape,
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .clip(CircleShape)
                                                .clickable {
                                                    runCatching {
                                                        friendContext.startActivity(
                                                            Intent(Intent.ACTION_VIEW, url.toUri())
                                                        )
                                                    }
                                                }
                                        ) {
                                            Text(
                                                text = label,
                                                style = MonoMicroLabel,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        IconButton(
                            onClick = { removingFriend = friend },
                            modifier = Modifier
                                .tvFocusHalo(CircleShape)
                                .testTag("remove_friend_${friend.friendUid}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = stringResource(R.string.friends_remove_cd),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
    removingFriend?.let { friend ->
        AlertDialog(
            onDismissRequest = { removingFriend = null },
            title = { Text(stringResource(R.string.friends_remove_cd)) },
            text = { Text(stringResource(R.string.friends_remove_confirm, friend.displayName)) },
            confirmButton = {
                TextButton(onClick = {
                    removingFriend = null
                    onRemoveFriend(friend.friendUid)
                }) { Text(stringResource(R.string.action_remove)) }
            },
            dismissButton = {
                TextButton(onClick = { removingFriend = null }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

}

@Composable
fun HistoryPanel(
    entries: List<WatchHistoryEntry>,
    onWatchAgain: (WatchHistoryEntry) -> Unit,
    onDeleteEntry: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.history_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = stringResource(R.string.history_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (entries.isEmpty()) {
            item {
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
                            .padding(horizontal = 24.dp, vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(32.dp)
                        )
                        Text(
                            text = stringResource(R.string.history_empty_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.history_empty_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(entries, key = { it.id }) { entry ->
                Surface(
                    color = Color.Transparent,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .liquidGlass(shape = RoundedCornerShape(14.dp), elevated = false)
                        .testTag("history_card_${entry.id}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        val poster = entry.resolvedPosterUrl
                        Box(
                            modifier = Modifier
                                .width(92.dp)
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                            contentAlignment = Alignment.Center
                        ) {
                            if (poster.isNotBlank()) {
                                AsyncImage(
                                    model = poster,
                                    contentDescription = entry.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Text(
                                    text = entry.mediaType,
                                    style = MonoMicroLabel,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = entry.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val meta = buildString {
                                append(entry.mediaType)
                                if (entry.positionMs > 0L) {
                                    append(" · ")
                                    append(formatTimecode(entry.positionMs))
                                }
                                if (entry.roomCode.isNotBlank()) {
                                    append(" · ")
                                    append(entry.roomCode)
                                }
                            }
                            Text(
                                text = meta,
                                style = MonoMicroLabel,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        IconButton(
                            onClick = { onWatchAgain(entry) },
                            modifier = Modifier
                                .tvFocusHalo(CircleShape)
                                .testTag("watch_history_${entry.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PlayArrow,
                                contentDescription = stringResource(R.string.lobby_watch_action),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }

                        IconButton(
                            onClick = { onDeleteEntry(entry.id) },
                            modifier = Modifier
                                .tvFocusHalo(CircleShape)
                                .testTag("delete_history_${entry.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = stringResource(R.string.history_delete_cd),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
