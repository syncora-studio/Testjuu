package com.syncora.app

import com.syncora.app.data.FriendPresence
import com.syncora.app.data.parseRoomInvite
import org.junit.Assert.assertEquals
import org.junit.Test

class SocialUiTest {
    @Test
    fun `room invitations accept codes and links`() {
        assertEquals("ABC123", parseRoomInvite("ab-c123"))
        assertEquals("ABC123", parseRoomInvite("https://syncora.example/?room=abc123"))
        assertEquals("ABC123", parseRoomInvite("https://syncora.example/room/abc123"))
        assertEquals("", parseRoomInvite("https://syncora.example/?room=bad"))
    }

    @Test
    fun `presence expires and missing values remain unknown`() {
        assertEquals("unknown", FriendPresence().effectiveState(100))
        assertEquals("afk", FriendPresence("afk", 100).effectiveState(200))
        assertEquals("offline", FriendPresence("online", 100).effectiveState(720_101))
    }
}
