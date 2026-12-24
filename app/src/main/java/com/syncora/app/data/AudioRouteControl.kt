package com.syncora.app.data

object AudioRouteControl {
    const val PREFIX = "SYNCORA_AUDIO:"
    const val TARGET_PHONE = "SYNCORA_AUDIO:PHONE"
    const val TARGET_TV = "SYNCORA_AUDIO:TV"

    fun isControlMessage(text: String): Boolean = text.trim().startsWith(PREFIX)

    fun isControlMessage(message: RoomMessage): Boolean = isControlMessage(message.text)

    fun filterVisibleMessages(messages: List<RoomMessage>): List<RoomMessage> =
        messages.filterNot(::isControlMessage)

    /**
     * Returns true when the latest audio-route control message authored by [userId]
     * routes room audio to the phone (causing TVs signed into the same account to auto-mute).
     */
    fun isAudioRoutedToPhone(messages: List<RoomMessage>, userId: String): Boolean {
        if (userId.isBlank()) return false
        val latest = messages.lastOrNull { it.senderUid == userId && isControlMessage(it) }
            ?: return false
        return latest.text.trim() == TARGET_PHONE
    }
}
