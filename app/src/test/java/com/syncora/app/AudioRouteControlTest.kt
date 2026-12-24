package com.syncora.app

import com.syncora.app.data.AppSettings
import com.syncora.app.data.AudioRouteControl
import com.syncora.app.data.RoomMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioRouteControlTest {

    private fun msg(
        id: String,
        senderUid: String,
        text: String,
        kind: String = "SYSTEM"
    ) = RoomMessage(
        id = id,
        senderUid = senderUid,
        senderName = "Tester",
        text = text,
        kind = kind
    )

    @Test
    fun filtersAudioControlMessagesOutOfVisibleChat() {
        val list = listOf(
            msg("1", "u1", "Hello room", kind = "CHAT"),
            msg("2", "u1", AudioRouteControl.TARGET_PHONE),
            msg("3", "u2", "Nice video", kind = "CHAT"),
            msg("4", "u1", AudioRouteControl.TARGET_TV),
            msg("5", "u1", "Loaded [HLS] Movie")
        )

        val visible = AudioRouteControl.filterVisibleMessages(list)
        assertEquals(listOf("1", "3", "5"), visible.map { it.id })
    }

    @Test
    fun resolvesAudioRoutedToPhoneOnlyForSameAccountLatestMarker() {
        val messages = listOf(
            msg("1", "u1", AudioRouteControl.TARGET_PHONE),
            msg("2", "u2", AudioRouteControl.TARGET_TV)
        )
        assertTrue(AudioRouteControl.isAudioRoutedToPhone(messages, "u1"))
        assertFalse(AudioRouteControl.isAudioRoutedToPhone(messages, "u2"))
        assertFalse(AudioRouteControl.isAudioRoutedToPhone(messages, ""))

        val switchedBack = messages + msg("3", "u1", AudioRouteControl.TARGET_TV)
        assertFalse(AudioRouteControl.isAudioRoutedToPhone(switchedBack, "u1"))
    }

    @Test
    fun tvMuteChatOverlayDefaultsToTrue() {
        assertTrue(AppSettings().tvMuteChatOverlay)
    }
}
