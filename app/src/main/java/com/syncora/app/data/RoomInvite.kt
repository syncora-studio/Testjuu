package com.syncora.app.data

import java.net.URI
import java.util.Locale

/** Accept a room code or the room parameter of an invitation link. */
fun parseRoomInvite(raw: String): String {
    val text = raw.trim()
    val code = if (text.startsWith("https://", true) || text.startsWith("http://", true)) {
        val uri = runCatching { URI(text) }.getOrNull() ?: return ""
        val queryCode = uri.rawQuery.orEmpty().split('&')
            .map { it.split('=', limit = 2) }
            .firstOrNull { it.size == 2 && (it[0] == "room" || it[0] == "code") }
            ?.get(1)
        queryCode ?: Regex("/room/([a-zA-Z0-9]{6})/?$").find(uri.path.orEmpty())?.groupValues?.get(1).orEmpty()
    } else {
        text.filterNot { it.isWhitespace() || it == '-' }
    }
    return code.takeIf { it.matches(Regex("[a-zA-Z0-9]{6}")) }?.uppercase(Locale.ROOT).orEmpty()
}
