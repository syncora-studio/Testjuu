package com.syncora.app.data

import android.content.Intent

data class IncomingMediaIntent(
    val url: String,
    val title: String,
    val sourceLabel: String,
    val isLocalContentOnly: Boolean = false,
    val errorMessage: String? = null,
    val tvPairCode: String = "",
    val roomCode: String = ""
)

sealed interface QrScanTarget {
    data class TvPair(val pairCode: String) : QrScanTarget
    data class RoomInvite(val roomCode: String) : QrScanTarget
    data class FriendCode(val friendCode: String) : QrScanTarget
    data class Unknown(val raw: String) : QrScanTarget
}

/**
 * Parses incoming Android Share (ACTION_SEND) and Open-With / External Player (ACTION_VIEW)
 * intents into validated media links suitable for Syncora watch rooms.
 */
object SharedMediaIntentParser {

    private val urlInTextRegex = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)
    private val pairCodeRegex = Regex("""^[A-Z0-9]{8}$""")

    fun parseQrPayload(raw: String): QrScanTarget {
        val text = raw.trim()
        if (text.isEmpty()) return QrScanTarget.Unknown(raw)

        if (text.startsWith("syncora:friend:", ignoreCase = true)) {
            val fCode = text.substringAfterLast(':').uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }
            if (fCode.length in 6..8) return QrScanTarget.FriendCode(fCode)
        }

        val friendParam = extractQueryParam(text, "friend")
            ?.uppercase()
            ?.filter { it in 'A'..'Z' || it in '0'..'9' }
            .orEmpty()
        if (friendParam.length in 6..8) {
            return QrScanTarget.FriendCode(friendParam)
        }

        val tvPair = extractQueryParam(text, "tv_pair")
            ?.uppercase()
            ?.filter { it in 'A'..'Z' || it in '0'..'9' }
            .orEmpty()
        if (pairCodeRegex.matches(tvPair)) {
            return QrScanTarget.TvPair(tvPair)
        }

        val room = parseRoomInvite(text)
        if (room.length == 6) {
            return QrScanTarget.RoomInvite(room)
        }

        val compact = text.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }
        if (pairCodeRegex.matches(compact)) {
            return QrScanTarget.TvPair(compact)
        }

        return QrScanTarget.Unknown(text)
    }

    private fun extractQueryParam(rawUrl: String, paramName: String): String? {
        if (!rawUrl.startsWith("http://", ignoreCase = true) &&
            !rawUrl.startsWith("https://", ignoreCase = true)
        ) {
            return null
        }
        val queryStart = rawUrl.indexOf('?')
        if (queryStart < 0) return null
        val fragmentStart = rawUrl.indexOf('#', startIndex = queryStart)
        val query = if (fragmentStart >= 0) {
            rawUrl.substring(queryStart + 1, fragmentStart)
        } else {
            rawUrl.substring(queryStart + 1)
        }
        return query.split('&')
            .map { it.split('=', limit = 2) }
            .firstOrNull { it.size == 2 && it[0].equals(paramName, ignoreCase = true) }
            ?.get(1)
    }

    fun parse(intent: Intent?): IncomingMediaIntent? {
        if (intent == null) return null
        return parseRaw(
            action = intent.action,
            extraText = intent.getStringExtra(Intent.EXTRA_TEXT),
            extraSubject = intent.getStringExtra(Intent.EXTRA_SUBJECT),
            dataUriString = intent.dataString,
            mimeType = intent.type
        )
    }

    fun parseRaw(
        action: String?,
        extraText: String?,
        extraSubject: String?,
        dataUriString: String?,
        mimeType: String?
    ): IncomingMediaIntent? {
        return when (action) {
            Intent.ACTION_SEND -> {
                val rawText = extraText?.trim().orEmpty()
                if (rawText.isEmpty()) return null
                val extractedUrl = extractFirstHttpUrl(rawText)
                    ?: return IncomingMediaIntent(
                        url = "",
                        title = "Shared link",
                        sourceLabel = "Shared to Syncora",
                        errorMessage = "No valid video URL found in the shared text."
                    )
                parseSyncoraDeepLink(extractedUrl)?.let { return it }
                val cleanTitle = cleanSubjectOrTextTitle(extraSubject, rawText, extractedUrl)
                buildFromCandidate(
                    candidateUrl = extractedUrl,
                    preferredTitle = cleanTitle,
                    sourceLabel = "Shared to Syncora"
                )
            }

            Intent.ACTION_VIEW -> {
                val rawUri = dataUriString?.trim().orEmpty()
                if (rawUri.isEmpty()) return null
                parseSyncoraDeepLink(rawUri)?.let { return it }
                if (rawUri.startsWith("content://", ignoreCase = true) ||
                    rawUri.startsWith("file://", ignoreCase = true)
                ) {
                    return IncomingMediaIntent(
                        url = "",
                        title = extraSubject?.trim().ifNullOrBlank("Local video"),
                        sourceLabel = "Opened in Syncora",
                        isLocalContentOnly = true,
                        errorMessage = "Synced rooms require a web stream link (http/https) so everyone can watch together."
                    )
                }
                buildFromCandidate(
                    candidateUrl = rawUri,
                    preferredTitle = extraSubject?.trim().orEmpty(),
                    sourceLabel = if (mimeType?.startsWith("video/", ignoreCase = true) == true) {
                        "External video stream"
                    } else {
                        "Opened in Syncora"
                    }
                )
            }

            else -> null
        }
    }

    private fun parseSyncoraDeepLink(rawUrl: String): IncomingMediaIntent? {
        val tvPair = extractQueryParam(rawUrl, "tv_pair")
            ?.uppercase()
            ?.filter { it in 'A'..'Z' || it in '0'..'9' }
            .orEmpty()
        if (pairCodeRegex.matches(tvPair)) {
            return IncomingMediaIntent(
                url = "",
                title = "Pair TV",
                sourceLabel = "QR",
                tvPairCode = tvPair
            )
        }
        if (rawUrl.contains("syncora-studio.github.io/syncora", ignoreCase = true) ||
            rawUrl.contains("?room=", ignoreCase = true) ||
            rawUrl.contains("&room=", ignoreCase = true)
        ) {
            val room = parseRoomInvite(rawUrl)
            if (room.length == 6) {
                return IncomingMediaIntent(
                    url = "",
                    title = room,
                    sourceLabel = "QR",
                    roomCode = room
                )
            }
        }
        return null
    }

    internal fun extractFirstHttpUrl(text: String): String? {
        val match = urlInTextRegex.find(text) ?: return null
        return match.value.trimEnd('.', ',', ';', ')', ']', '}')
    }

    private fun cleanSubjectOrTextTitle(subject: String?, fullText: String, url: String): String {
        val trimmedSubject = subject?.trim().orEmpty()
        if (trimmedSubject.isNotEmpty() && !trimmedSubject.startsWith("http", ignoreCase = true)) {
            return trimmedSubject.take(100)
        }
        val withoutUrl = fullText.replace(url, "").trim().trim('-', '|', ':', '—')
        return withoutUrl.lineSequence().firstOrNull()?.trim().orEmpty().take(100)
    }

    private fun buildFromCandidate(
        candidateUrl: String,
        preferredTitle: String,
        sourceLabel: String
    ): IncomingMediaIntent {
        val parsed = MediaUrlParser.parse(candidateUrl, preferredTitle)
        return parsed.fold(
            onSuccess = { media ->
                IncomingMediaIntent(
                    url = media.normalizedUrl,
                    title = media.suggestedTitle.ifBlank { "Shared video" },
                    sourceLabel = sourceLabel
                )
            },
            onFailure = { err ->
                IncomingMediaIntent(
                    url = "",
                    title = preferredTitle.ifBlank { "Blocked link" },
                    sourceLabel = sourceLabel,
                    errorMessage = err.message ?: "Unsupported or blocked video link."
                )
            }
        )
    }

    private fun String?.ifNullOrBlank(fallback: String): String =
        if (this.isNullOrBlank()) fallback else this
}
