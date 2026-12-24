package com.syncora.app.data

import androidx.compose.ui.graphics.Color

data class PhaseSyncSticker(
    val id: String,
    val glyph: String,
    val label: String,
    val accentHex: Long
) {
    val accentColor: Color
        get() = Color(accentHex)
}

/**
 * Built-in scientific-cinema sticker pack synced identically between Android and Desktop Web.
 */
object PhaseSyncStickers {
    val all: List<PhaseSyncSticker> = listOf(
        PhaseSyncSticker("fire", "🔥", "HYPE", 0xFFF97316),
        PhaseSyncSticker("heart", "❤️", "LOVE", 0xFFEF4444),
        PhaseSyncSticker("laugh", "😂", "LOL", 0xFFF59E0B),
        PhaseSyncSticker("mindblown", "🤯", "WHOA", 0xFFA855F7),
        PhaseSyncSticker("clap", "👏", "GG", 0xFF10B981),
        PhaseSyncSticker("cry", "😭", "FEELS", 0xFF38BDF8),
        PhaseSyncSticker("popcorn", "🍿", "MOVIE", 0xFFEAB308),
        PhaseSyncSticker("eyes", "👀", "WATCH", 0xFF00D4FF),
        PhaseSyncSticker("rocket", "🚀", "LAUNCH", 0xFF06B6D4),
        PhaseSyncSticker("star", "⭐", "10/10", 0xFFFBBF24),
        PhaseSyncSticker("skull", "💀", "DEAD", 0xFF94A3B8),
        PhaseSyncSticker("party", "🎉", "VIBE", 0xFFEC4899),
        PhaseSyncSticker("sync", "🔒", "LOCKED", 0xFF10B981),
        PhaseSyncSticker("alien", "🛸", "SCI-FI", 0xFF22D3EE),
        PhaseSyncSticker("warning", "⚠️", "SPOILER", 0xFFF59E0B),
        PhaseSyncSticker("coffee", "☕", "CHILL", 0xFFD97706)
    )

    fun find(id: String?): PhaseSyncSticker? =
        if (id.isNullOrBlank()) null else all.firstOrNull { it.id == id }
}
