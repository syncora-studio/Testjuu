package com.syncora.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.util.Base64
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.syncora.app.ui.theme.LockEmerald
import com.syncora.app.ui.theme.MonoReadoutSmall
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

data class AvatarPreset(
    val id: String,
    val label: String,
    val startColor: Color,
    val endColor: Color
)

val AVATAR_PRESETS = listOf(
    AvatarPreset("preset:silver", "Silver", Color(0xFFCFD6E0), Color(0xFF5D6674)),
    AvatarPreset("preset:aurora", "Aurora", Color(0xFF67E8F9), Color(0xFF4F46E5)),
    AvatarPreset("preset:cobalt", "Cobalt", Color(0xFF60A5FA), Color(0xFF1E3A8A)),
    AvatarPreset("preset:emerald", "Emerald", Color(0xFF6EE7B7), Color(0xFF065F46)),
    AvatarPreset("preset:amber", "Amber", Color(0xFFFCD34D), Color(0xFFB45309)),
    AvatarPreset("preset:slate", "Slate", Color(0xFF94A3B8), Color(0xFF1E293B))
)

/**
 * In-memory cache so base64 avatars decode once instead of repeatedly on recomposition or scroll.
 */
private object AvatarBitmapCache {
    private val cache = object : LruCache<String, ImageBitmap>(48) {}

    fun getOrDecode(dataUrl: String): ImageBitmap? {
        if (dataUrl.isEmpty()) return null
        val key = dataUrl.hashCode().toString() + ":" + dataUrl.length
        cache.get(key)?.let { return it }
        return runCatching {
            val b64 = dataUrl.substringAfter("base64,", "")
            if (b64.isEmpty()) return null
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()?.also { decoded ->
            cache.put(key, decoded)
        }
    }
}

@Composable
fun UserAvatar(
    photoUrl: String?,
    displayName: String,
    size: Dp = 44.dp,
    presenceState: String? = null,
    modifier: Modifier = Modifier
) {
    val cleanUrl = photoUrl.orEmpty().trim()
    val preset = remember(cleanUrl) { AVATAR_PRESETS.firstOrNull { it.id == cleanUrl } }
    val decodedBitmap = remember(cleanUrl) {
        if (cleanUrl.startsWith("data:image/")) {
            AvatarBitmapCache.getOrDecode(cleanUrl)
        } else null
    }
    val initial = remember(displayName) {
        displayName.trim().take(1).uppercase().ifEmpty { "S" }
    }
    val ringColor = when (presenceState) {
        "online" -> LockEmerald.copy(alpha = 0.65f)
        else -> MaterialTheme.colorScheme.outlineVariant
    }

    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(
                    if (preset != null) {
                        Brush.linearGradient(listOf(preset.startColor, preset.endColor))
                    } else {
                        Brush.linearGradient(
                            listOf(
                                MaterialTheme.colorScheme.surfaceContainerHigh,
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            )
                        )
                    }
                )
                .border(if (presenceState == "online") 1.5.dp else 1.dp, ringColor, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            when {
                decodedBitmap != null -> {
                    Image(
                        bitmap = decodedBitmap,
                        contentDescription = displayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                cleanUrl.startsWith("http://", ignoreCase = true) ||
                    cleanUrl.startsWith("https://", ignoreCase = true) -> {
                    AsyncImage(
                        model = cleanUrl,
                        contentDescription = displayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                else -> {
                    Text(
                        text = initial,
                        style = MonoReadoutSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (preset != null) Color.White else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        if (presenceState == "online" || presenceState == "afk") {
            val dotSize = (size * 0.28f).coerceIn(9.dp, 14.dp)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 1.dp, y = 1.dp)
                    .size(dotSize)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.background)
                    .padding(1.5.dp)
                    .clip(CircleShape)
                    .background(
                        if (presenceState == "online") LockEmerald
                        else MaterialTheme.colorScheme.tertiary
                    )
            )
        }
    }
}

/**
 * Compresses selected profile images into compact 96x96 WebP data URLs (~2-5 KB)
 * to keep Firestore reads fast and save user bandwidth.
 */
suspend fun compressAvatarUriToDataUrl(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
    runCatching {
        val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            val bytes = stream.readBytes()
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
            val sample = generateSequence(1) { it * 2 }
                .takeWhile { maxDim / (it * 2) >= 96 }
                .lastOrNull() ?: 1
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
        } ?: return@runCatching null

        val targetSize = 96
        val minDim = minOf(raw.width, raw.height).coerceAtLeast(1)
        val xOffset = (raw.width - minDim) / 2
        val yOffset = (raw.height - minDim) / 2
        val squared = Bitmap.createBitmap(raw, xOffset, yOffset, minDim, minDim)
        val scaled = Bitmap.createScaledBitmap(squared, targetSize, targetSize, true)

        val out = ByteArrayOutputStream()
        val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            @Suppress("DEPRECATION")
            Bitmap.CompressFormat.WEBP
        }
        val compressed = scaled.compress(format, 70, out)
        val mime = if (compressed) {
            "webp"
        } else {
            out.reset()
            scaled.compress(Bitmap.CompressFormat.JPEG, 72, out)
            "jpeg"
        }
        val bytes = out.toByteArray()

        if (scaled !== squared) scaled.recycle()
        if (squared !== raw) squared.recycle()
        raw.recycle()

        val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
        val dataUrl = "data:image/$mime;base64,$encoded"
        if (dataUrl.length <= 45_000) dataUrl else null
    }.getOrNull()
}

fun buildSocialUrl(platform: String, raw: String): String? {
    val clean = raw.trim()
    if (clean.isEmpty()) return null
    if (clean.startsWith("https://", ignoreCase = true) || clean.startsWith("http://", ignoreCase = true)) {
        return clean
    }
    val handle = clean.removePrefix("@").trim()
    if (handle.isEmpty()) return null
    return when (platform) {
        "tiktok" -> "https://www.tiktok.com/@$handle"
        "youtube" -> "https://www.youtube.com/@$handle"
        "instagram" -> "https://www.instagram.com/$handle"
        else -> null
    }
}
