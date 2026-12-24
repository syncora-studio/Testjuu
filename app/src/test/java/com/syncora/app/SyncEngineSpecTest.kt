package com.syncora.app

import com.syncora.app.data.MediaSourceType
import com.syncora.app.data.PlaybackSyncEngine
import com.syncora.app.data.SyncDiagnosticsRecorder
import com.syncora.app.data.SyncLockStatus
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SyncEngineSpecTest {

    private fun loadSharedSpec(): JSONObject {
        val candidates = listOf(
            File("../shared/sync-spec.json"),
            File("shared/sync-spec.json"),
            File("../../shared/sync-spec.json")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: error("Could not locate shared/sync-spec.json from ${File(".").absolutePath}")
        return JSONObject(file.readText(Charsets.UTF_8))
    }

    @Test
    fun constants_match_shared_json_spec() {
        val c = loadSharedSpec().getJSONObject("constants")
        assertEquals(c.getLong("lockedThresholdMs"), PlaybackSyncEngine.LOCKED_THRESHOLD_MS)
        assertEquals(c.getLong("pausedSeekThresholdMs"), PlaybackSyncEngine.PAUSED_SEEK_THRESHOLD_MS)
        assertEquals(c.getLong("hardSeekThresholdMs"), PlaybackSyncEngine.HARD_SEEK_THRESHOLD_MS)
        assertEquals(c.getDouble("softNudgeSlowFactor"), PlaybackSyncEngine.SOFT_NUDGE_SLOW_FACTOR, 1e-6)
        assertEquals(c.getDouble("softNudgeFastFactor"), PlaybackSyncEngine.SOFT_NUDGE_FAST_FACTOR, 1e-6)
        assertEquals(c.getLong("softNudgeCooldownMs"), PlaybackSyncEngine.SOFT_NUDGE_COOLDOWN_MS)
        assertEquals(c.getLong("hardSeekCooldownMs"), PlaybackSyncEngine.HARD_SEEK_COOLDOWN_MS)
    }

    @Test
    fun expectedPositionCases_match_shared_json_spec() {
        val cases = loadSharedSpec().getJSONArray("expectedPositionCases")
        assertTrue(cases.length() >= 4)
        for (i in 0 until cases.length()) {
            val tc = cases.getJSONObject(i)
            val name = tc.getString("name")
            val input = tc.getJSONObject("input")
            val actual = PlaybackSyncEngine.computeExpectedPositionMs(
                playing = input.getBoolean("playing"),
                positionMs = input.getLong("positionMs"),
                playbackRate = input.getDouble("playbackRate"),
                anchorServerMs = input.getLong("anchorServerMs"),
                nowLocalMs = input.getLong("nowLocalMs"),
                serverClockOffsetMs = input.getLong("serverClockOffsetMs")
            )
            assertEquals("Failed case $name", tc.getLong("expectedMs"), actual)
        }
    }

    @Test
    fun evaluateTickCases_match_shared_json_spec() {
        val cases = loadSharedSpec().getJSONArray("evaluateTickCases")
        assertTrue(cases.length() >= 10)
        for (i in 0 until cases.length()) {
            val tc = cases.getJSONObject(i)
            val name = tc.getString("name")
            val inp = tc.getJSONObject("input")
            val exp = tc.getJSONObject("expected")
            val decision = PlaybackSyncEngine.evaluateTick(
                PlaybackSyncEngine.SyncTickInput(
                    syncLockEnabled = inp.getBoolean("syncLockEnabled"),
                    mediaType = MediaSourceType.fromWire(inp.getString("mediaType")),
                    roomPlaying = inp.getBoolean("roomPlaying"),
                    roomRate = inp.getDouble("roomRate"),
                    expectedPositionMs = inp.getLong("expectedPositionMs"),
                    localPositionMs = inp.getLong("localPositionMs"),
                    localPlaying = inp.getBoolean("localPlaying"),
                    localReady = inp.getBoolean("localReady"),
                    localBuffering = inp.getBoolean("localBuffering"),
                    currentlyNudging = inp.getBoolean("currentlyNudging"),
                    nowMs = inp.getLong("nowMs"),
                    lastAutoCorrectAtMs = inp.getLong("lastAutoCorrectAtMs")
                )
            )
            assertEquals("status in $name", exp.getString("status"), decision.status.name)
            assertEquals("driftMs in $name", exp.getLong("driftMs"), decision.driftMs)
            assertEquals("action in $name", exp.getString("action"), decision.action.name)
            assertEquals("targetPositionMs in $name", exp.getLong("targetPositionMs"), decision.targetPositionMs)
            assertEquals("targetRate in $name", exp.getDouble("targetRate"), decision.targetRate, 1e-6)
            assertEquals("nextNudging in $name", exp.getBoolean("nextNudging"), decision.nextNudging)
            assertEquals("nextLastAutoCorrectAtMs in $name", exp.getLong("nextLastAutoCorrectAtMs"), decision.nextLastAutoCorrectAtMs)
        }
    }

    @Test
    fun syncDiagnosticsRecorder_tracks_jumps_nudges_and_stalls() {
        val rec = SyncDiagnosticsRecorder()
        rec.recordAction(PlaybackSyncEngine.CorrectionAction.SET_RATE)
        rec.recordAction(PlaybackSyncEngine.CorrectionAction.PLAY_AT)
        rec.recordTelemetry(driftMs = -500L, buffering = true, expectingPlayback = true, nowMs = 1000L)
        rec.recordTelemetry(driftMs = -50L, buffering = false, expectingPlayback = true, nowMs = 2400L)

        val snap = rec.snapshot(
            status = SyncLockStatus.LOCKED,
            driftMs = -50L,
            clockOffsetMs = 30L,
            effectiveRate = 1.0,
            mediaType = MediaSourceType.HLS,
            nowMs = 3000L
        )
        assertEquals(1, snap.nudgeCount)
        assertEquals(1, snap.jumpCount)
        assertEquals(1, snap.stallCount)
        assertEquals(1400L, snap.totalStallMs)
        assertEquals(500L, snap.maxAbsDriftMs)
        assertEquals(30L, snap.clockOffsetMs)
        assertTrue(snap.softCorrectionSupported)
    }
}
