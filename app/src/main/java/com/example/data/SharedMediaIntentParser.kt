package com.example.data

import android.content.Intent

data class IncomingMediaIntent(
    val url: String,
    val title: String,
    val sourceLabel: String,
    val isLocalContentOnly: Boolean = false,
    val errorMessage: String? = null
)

/**
 * Parses incoming Android Share (ACTION_SEND) and Open-With / External Player (ACTION_VIEW)
 * intents into validated media links suitable for PhaseSync watch rooms.
 */
object SharedMediaIntentParser {

    private val urlInTextRegex = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)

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
                        sourceLabel = "Shared to PhaseSync",
                        errorMessage = "No valid video URL found in the shared text."
                    )
                val cleanTitle = cleanSubjectOrTextTitle(extraSubject, rawText, extractedUrl)
                buildFromCandidate(
                    candidateUrl = extractedUrl,
                    preferredTitle = cleanTitle,
                    sourceLabel = "Shared to PhaseSync"
                )
            }

            Intent.ACTION_VIEW -> {
                val rawUri = dataUriString?.trim().orEmpty()
                if (rawUri.isEmpty()) return null
                if (rawUri.startsWith("content://", ignoreCase = true) ||
                    rawUri.startsWith("file://", ignoreCase = true)
                ) {
                    return IncomingMediaIntent(
                        url = "",
                        title = extraSubject?.trim().ifNullOrBlank("Local video"),
                        sourceLabel = "Opened in PhaseSync",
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
                        "Opened in PhaseSync"
                    }
                )
            }

            else -> null
        }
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
