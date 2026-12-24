package com.syncora.app.ui.room

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.syncora.app.R
import com.syncora.app.data.PhaseSyncSticker
import com.syncora.app.data.PhaseSyncStickers
import com.syncora.app.ui.components.tvFocusHalo

private enum class CustomKbLang { EN, AR, NUM }

private data class SplitRowSpec(
    val left: List<String>,
    val right: List<String>
)

@Composable
internal fun SplitFullscreenComposerOverlay(
    defaultKbLangCode: String = "en",
    onDismiss: () -> Unit,
    onSendText: (String) -> Unit,
    onSendSticker: (PhaseSyncSticker) -> Unit
) {
    var draft by remember { mutableStateOf("") }
    var showSplitKb by remember { mutableStateOf(true) }
    var kbLang by remember(defaultKbLangCode) {
        mutableStateOf(if (defaultKbLangCode == "ar") CustomKbLang.AR else CustomKbLang.EN)
    }
    var kbShift by remember { mutableStateOf(false) }
    val quickPhrases = listOf("Whoa", "Pause?", "Haha", "Wait", "10/10")
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(showSplitKb) {
        if (showSplitKb) {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }

    val glassPanelFill = remember {
        Brush.verticalGradient(listOf(Color(0x9A14141A), Color(0x780A0A0E)))
    }
    val glassSpecularBorder = remember {
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.08f)))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.08f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .then(if (!showSplitKb) Modifier.imePadding() else Modifier),
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 620.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(glassPanelFill)
                    .border(1.dp, glassSpecularBorder, RoundedCornerShape(18.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {}
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            items(PhaseSyncStickers.all.take(5)) { stk ->
                                Surface(
                                    color = Color.White.copy(alpha = 0.09f),
                                    shape = CircleShape,
                                    border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.18f)),
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable { onSendSticker(stk) }
                                ) {
                                    Text(
                                        text = stk.glyph,
                                        fontSize = 15.sp,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                    )
                                }
                            }
                            items(quickPhrases) { phrase ->
                                Surface(
                                    color = Color.White.copy(alpha = 0.09f),
                                    shape = CircleShape,
                                    border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.18f)),
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable { onSendText(phrase) }
                                ) {
                                    Text(
                                        text = phrase,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFFF5F4F0),
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { showSplitKb = !showSplitKb },
                                modifier = Modifier
                                    .tvFocusHalo(CircleShape)
                                    .testTag("fs_os_keyboard_toggle")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Keyboard,
                                    contentDescription = stringResource(R.string.cd_os_keyboard),
                                    tint = if (showSplitKb) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.78f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.tvFocusHalo(CircleShape)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = stringResource(R.string.cd_close_reply),
                                    tint = Color.White.copy(alpha = 0.9f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (showSplitKb) {
                            Surface(
                                color = Color(0x52060609),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("fullscreen_popup_chat_input")
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    Text(
                                        text = if (draft.isEmpty()) stringResource(R.string.fs_write_placeholder) else "$draft│",
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            color = if (draft.isEmpty()) Color.White.copy(alpha = 0.56f) else Color(0xFFF7F6F3),
                                            fontWeight = FontWeight.Medium
                                        ),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        } else {
                            OutlinedTextField(
                                value = draft,
                                onValueChange = { draft = it.take(500) },
                                placeholder = {
                                    Text(
                                        text = stringResource(R.string.fs_write_placeholder),
                                        color = Color.White.copy(alpha = 0.56f)
                                    )
                                },
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = Color(0xFFF7F6F3),
                                    fontWeight = FontWeight.Medium
                                ),
                                maxLines = 2,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(onSend = { if (draft.isNotBlank()) onSendText(draft) }),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = Color.White.copy(alpha = 0.42f),
                                    unfocusedBorderColor = Color.White.copy(alpha = 0.22f),
                                    focusedContainerColor = Color(0x52060609),
                                    unfocusedContainerColor = Color(0x52060609)
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("fullscreen_popup_chat_input")
                            )
                        }
                        Surface(
                            color = if (draft.isNotBlank()) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.14f),
                            shape = CircleShape,
                            modifier = Modifier
                                .size(48.dp)
                                .tvFocusHalo(CircleShape)
                        ) {
                            IconButton(
                                onClick = { if (draft.isNotBlank()) onSendText(draft) },
                                enabled = draft.isNotBlank(),
                                modifier = Modifier.testTag("fullscreen_popup_chat_send")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.Send,
                                    contentDescription = stringResource(R.string.cd_send_message),
                                    tint = if (draft.isNotBlank()) MaterialTheme.colorScheme.onPrimary else Color.White.copy(alpha = 0.65f)
                                )
                            }
                        }
                    }
                }
            }

            if (showSplitKb) {
                SplitLiquidGlassKeyboard(
                    lang = kbLang,
                    shift = kbShift,
                    onToggleShift = { kbShift = !kbShift },
                    onChangeLang = { kbLang = it },
                    onKey = { ch ->
                        if (draft.length < 500) draft += ch
                        if (kbLang == CustomKbLang.EN && kbShift) kbShift = false
                    },
                    onBackspace = { if (draft.isNotEmpty()) draft = draft.dropLast(1) },
                    onClear = { draft = "" },
                    onSend = { if (draft.isNotBlank()) onSendText(draft) }
                )
            }
        }
    }
}

@Composable
private fun SplitLiquidGlassKeyboard(
    lang: CustomKbLang,
    shift: Boolean,
    onToggleShift: () -> Unit,
    onChangeLang: (CustomKbLang) -> Unit,
    onKey: (String) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onSend: () -> Unit
) {
    val rows = remember(lang) {
        when (lang) {
            CustomKbLang.EN -> listOf(
                SplitRowSpec(listOf("q", "w", "e", "r", "t"), listOf("y", "u", "i", "o", "p")),
                SplitRowSpec(listOf("a", "s", "d", "f", "g"), listOf("h", "j", "k", "l")),
                SplitRowSpec(listOf("⇧", "z", "x", "c"), listOf("v", "b", "n", "m", "⌫"))
            )
            CustomKbLang.AR -> listOf(
                SplitRowSpec(listOf("ض", "ص", "ث", "ق", "ف", "غ"), listOf("ع", "ه", "خ", "ح", "ج", "د")),
                SplitRowSpec(listOf("ش", "س", "ي", "ب", "ل", "ا"), listOf("ت", "ن", "م", "ك", "ط")),
                SplitRowSpec(listOf("ئ", "ء", "ؤ", "ر", "لا"), listOf("ى", "ة", "و", "ز", "ظ", "⌫"))
            )
            CustomKbLang.NUM -> listOf(
                SplitRowSpec(listOf("1", "2", "3", "4", "5"), listOf("6", "7", "8", "9", "0")),
                SplitRowSpec(listOf("-", "/", ":", ";", "("), listOf(")", "$", "&", "@", "\"")),
                SplitRowSpec(listOf(".", ",", "?", "!", "'"), listOf("[", "]", "{", "}", "⌫"))
            )
        }
    }

    val wingFill = remember { Brush.verticalGradient(listOf(Color(0x6E121218), Color(0x4E0A0A0E))) }
    val wingBorder = remember { Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.24f), Color.White.copy(alpha = 0.08f))) }

    val renderKey: @Composable (String, Modifier) -> Unit = { token, mod ->
        when (token) {
            "⇧" -> SplitKbKey("⇧", mod, active = shift, isFunction = true, onClick = onToggleShift)
            "⌫" -> SplitKbKey("⌫", mod, isFunction = true, onClick = onBackspace)
            else -> {
                val out = if (lang == CustomKbLang.EN && shift) token.uppercase() else token
                SplitKbKey(out, mod, onClick = { onKey(out) })
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val gapWidth = if (maxWidth >= 560.dp) (maxWidth * 0.16f).coerceIn(48.dp, 180.dp) else 14.dp
        val wingMaxWidth = if (maxWidth >= 560.dp) 320.dp else 260.dp

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .widthIn(max = wingMaxWidth)
                    .clip(RoundedCornerShape(16.dp))
                    .background(wingFill)
                    .border(1.dp, wingBorder, RoundedCornerShape(16.dp))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                rows.forEach { rowSpec ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        rowSpec.left.forEach { token ->
                            renderKey(token, Modifier.weight(if (token == "⇧") 1.25f else 1f))
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    when (lang) {
                        CustomKbLang.EN -> {
                            SplitKbKey("AR", Modifier.weight(1f), isFunction = true) { onChangeLang(CustomKbLang.AR) }
                            SplitKbKey("123", Modifier.weight(1f), isFunction = true) { onChangeLang(CustomKbLang.NUM) }
                        }
                        CustomKbLang.AR -> {
                            SplitKbKey("EN", Modifier.weight(1f), isFunction = true) { onChangeLang(CustomKbLang.EN) }
                            SplitKbKey("123", Modifier.weight(1f), isFunction = true) { onChangeLang(CustomKbLang.NUM) }
                        }
                        CustomKbLang.NUM -> {
                            SplitKbKey("EN", Modifier.weight(1f), isFunction = true) { onChangeLang(CustomKbLang.EN) }
                            SplitKbKey("AR", Modifier.weight(1f), isFunction = true) { onChangeLang(CustomKbLang.AR) }
                        }
                    }
                    SplitKbKey(
                        label = stringResource(R.string.fs_space),
                        modifier = Modifier.weight(2.2f),
                        isFunction = true,
                        onClick = { onKey(" ") }
                    )
                }
            }

            Spacer(modifier = Modifier.width(gapWidth))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .widthIn(max = wingMaxWidth)
                    .clip(RoundedCornerShape(16.dp))
                    .background(wingFill)
                    .border(1.dp, wingBorder, RoundedCornerShape(16.dp))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                rows.forEach { rowSpec ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        rowSpec.right.forEach { token ->
                            renderKey(token, Modifier.weight(if (token == "⌫") 1.25f else 1f))
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    SplitKbKey(stringResource(R.string.fs_space), Modifier.weight(1.8f), isFunction = true) { onKey(" ") }
                    SplitKbKey(stringResource(R.string.fs_clear), Modifier.weight(1.1f), isFunction = true, onClick = onClear)
                    SplitKbKey(stringResource(R.string.fs_send), Modifier.weight(1.5f), isPrimary = true, onClick = onSend)
                }
            }
        }
    }
}

@Composable
private fun SplitKbKey(
    label: String,
    modifier: Modifier = Modifier,
    isFunction: Boolean = false,
    active: Boolean = false,
    isPrimary: Boolean = false,
    onClick: () -> Unit
) {
    val bg = when {
        isPrimary -> MaterialTheme.colorScheme.primary.copy(alpha = 0.94f)
        active -> Color(0xDDF4F3EF)
        isFunction -> Color.White.copy(alpha = 0.08f)
        else -> Color.White.copy(alpha = 0.16f)
    }
    val fg = when {
        active -> Color(0xFF101014)
        isPrimary -> MaterialTheme.colorScheme.onPrimary
        isFunction -> Color(0xFFE0DFDA)
        else -> Color(0xFFFAF9F6)
    }
    val shadow = remember {
        Shadow(color = Color.Black.copy(alpha = 0.7f), offset = Offset(0f, 1f), blurRadius = 3f)
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(9.dp),
        border = BorderStroke(
            0.75.dp,
            if (isPrimary) Color.White.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.16f)
        ),
        modifier = modifier
            .height(40.dp)
            .tvFocusHalo(RoundedCornerShape(9.dp))
            .clip(RoundedCornerShape(9.dp))
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 2.dp)) {
            Text(
                text = label,
                style = (if (isFunction || isPrimary) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodySmall).copy(
                    shadow = if (active || isPrimary) null else shadow
                ),
                fontWeight = if (isPrimary) FontWeight.Bold else FontWeight.Medium,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Clip
            )
        }
    }
}
