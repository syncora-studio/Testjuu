package com.syncora.app.data

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Single cross-platform synchronization specification shared 1:1 with web/scripts/sync-core.js
 * and verified against /shared/sync-spec.json.
 */
object PlaybackSyncEngine {
    const val LOCKED_THRESHOLD_MS = 350L
    const val PAUSED_SEEK_THRESHOLD_MS = 500L
    const val HARD_SEEK_THRESHOLD_MS = 1800L
    const val SOFT_NUDGE_SLOW_FACTOR = 0.97
    const val SOFT_NUDGE_FAST_FACTOR = 1.03
    const val SOFT_NUDGE_COOLDOWN_MS = 1200L
    const val HARD_SEEK_COOLDOWN_MS = 2400L
    const val MIN_PLAYBACK_RATE = 0.25
    const val MAX_PLAYBACK_RATE = 4.0
    const val MIN_NUDGE_RATE = 0.5
    const val MAX_NUDGE_RATE = 2.0
    const val MAX_POSITION_MS = 86_400_000L

    enum class CorrectionAction {
        NONE,
        SET_RATE,
        PLAY_AT,
        PAUSE_AT
    }

    data class SyncTickInput(
        val syncLockEnabled: Boolean,
        val mediaType: MediaSourceType,
        val roomPlaying: Boolean,
        val roomRate: Double,
        val expectedPositionMs: Long,
        val localPositionMs: Long,
        val localPlaying: Boolean,
        val localReady: Boolean,
        val localBuffering: Boolean,
        val currentlyNudging: Boolean,
        val nowMs: Long,
        val lastAutoCorrectAtMs: Long
    )

    data class SyncTickDecision(
        val status: SyncLockStatus,
        val driftMs: Long,
        val action: CorrectionAction,
        val targetPositionMs: Long,
        val targetRate: Double,
        val nextNudging: Boolean,
        val nextLastAutoCorrectAtMs: Long
    )

    fun clampPlaybackRate(rate: Double): Double =
        if (rate.isNaN() || rate.isInfinite()) 1.0 else rate.coerceIn(MIN_PLAYBACK_RATE, MAX_PLAYBACK_RATE)

    fun computeExpectedPositionMs(
        playing: Boolean,
        positionMs: Long,
        playbackRate: Double,
        anchorServerMs: Long,
        nowLocalMs: Long,
        serverClockOffsetMs: Long
    ): Long {
        val basePos = positionMs.coerceIn(0L, MAX_POSITION_MS)
        if (!playing) return basePos
        val estNowMs = nowLocalMs + serverClockOffsetMs
        val anchor = if (anchorServerMs > 0L) anchorServerMs else estNowMs
        val elapsedMs = (estNowMs - anchor).coerceAtLeast(0L)
        val scaled = (elapsedMs * clampPlaybackRate(playbackRate)).toLong()
        return (basePos + scaled).coerceIn(0L, MAX_POSITION_MS)
    }

    fun evaluateTick(input: SyncTickInput): SyncTickDecision {
        val nominalRate = clampPlaybackRate(input.roomRate)
        val expectedPos = input.expectedPositionMs.coerceIn(0L, MAX_POSITION_MS)
        val localPos = input.localPositionMs.coerceAtLeast(0L)

        if (input.mediaType == MediaSourceType.NONE) {
            return SyncTickDecision(
                status = SyncLockStatus.STANDBY,
                driftMs = 0L,
                action = CorrectionAction.NONE,
                targetPositionMs = 0L,
                targetRate = nominalRate,
                nextNudging = false,
                nextLastAutoCorrectAtMs = input.lastAutoCorrectAtMs
            )
        }

        val driftMs = localPos - expectedPos

        if (!input.syncLockEnabled) {
            return SyncTickDecision(
                status = SyncLockStatus.DECOUPLED,
                driftMs = driftMs,
                action = if (input.currentlyNudging) CorrectionAction.SET_RATE else CorrectionAction.NONE,
                targetPositionMs = expectedPos,
                targetRate = nominalRate,
                nextNudging = false,
                nextLastAutoCorrectAtMs = input.lastAutoCorrectAtMs
            )
        }

        if (input.localBuffering) {
            return SyncTickDecision(
                status = SyncLockStatus.SYNCING,
                driftMs = driftMs,
                action = CorrectionAction.NONE,
                targetPositionMs = expectedPos,
                targetRate = nominalRate,
                nextNudging = false,
                nextLastAutoCorrectAtMs = input.lastAutoCorrectAtMs
            )
        }

        val absDrift = abs(driftMs)
        val playStateMismatch = input.roomPlaying != input.localPlaying
        val pausedDrift = !input.roomPlaying && absDrift > PAUSED_SEEK_THRESHOLD_MS

        if (playStateMismatch || pausedDrift || absDrift > HARD_SEEK_THRESHOLD_MS) {
            val canHardSeek = input.localReady && (input.nowMs - input.lastAutoCorrectAtMs > HARD_SEEK_COOLDOWN_MS)
            val action = if (canHardSeek) {
                if (input.roomPlaying) CorrectionAction.PLAY_AT else CorrectionAction.PAUSE_AT
            } else {
                CorrectionAction.NONE
            }
            return SyncTickDecision(
                status = SyncLockStatus.DRIFT,
                driftMs = driftMs,
                action = action,
                targetPositionMs = expectedPos,
                targetRate = nominalRate,
                nextNudging = false,
                nextLastAutoCorrectAtMs = if (canHardSeek) input.nowMs else input.lastAutoCorrectAtMs
            )
        }

        if (input.roomPlaying && absDrift > LOCKED_THRESHOLD_MS) {
            val supportsSoftNudge = input.mediaType != MediaSourceType.YOUTUBE && input.mediaType != MediaSourceType.NONE
            val canNudge = input.localReady && supportsSoftNudge &&
                (input.nowMs - input.lastAutoCorrectAtMs > SOFT_NUDGE_COOLDOWN_MS)
            if (canNudge) {
                val factor = if (driftMs < 0L) SOFT_NUDGE_FAST_FACTOR else SOFT_NUDGE_SLOW_FACTOR
                val rawNudge = (nominalRate * factor).coerceIn(MIN_NUDGE_RATE, MAX_NUDGE_RATE)
                val nudgeRate = (rawNudge * 100.0).roundToInt() / 100.0
                return SyncTickDecision(
                    status = SyncLockStatus.NUDGING,
                    driftMs = driftMs,
                    action = CorrectionAction.SET_RATE,
                    targetPositionMs = expectedPos,
                    targetRate = nudgeRate,
                    nextNudging = true,
                    nextLastAutoCorrectAtMs = input.nowMs
                )
            }
            return SyncTickDecision(
                status = SyncLockStatus.NUDGING,
                driftMs = driftMs,
                action = CorrectionAction.NONE,
                targetPositionMs = expectedPos,
                targetRate = nominalRate,
                nextNudging = input.currentlyNudging && supportsSoftNudge,
                nextLastAutoCorrectAtMs = input.lastAutoCorrectAtMs
            )
        }

        return SyncTickDecision(
            status = SyncLockStatus.LOCKED,
            driftMs = driftMs,
            action = if (input.currentlyNudging) CorrectionAction.SET_RATE else CorrectionAction.NONE,
            targetPositionMs = expectedPos,
            targetRate = nominalRate,
            nextNudging = false,
            nextLastAutoCorrectAtMs = input.lastAutoCorrectAtMs
        )
    }
}

data class SyncDiagnosticsSnapshot(
    val status: SyncLockStatus = SyncLockStatus.STANDBY,
    val driftMs: Long = 0L,
    val maxAbsDriftMs: Long = 0L,
    val jumpCount: Int = 0,
    val nudgeCount: Int = 0,
    val stallCount: Int = 0,
    val totalStallMs: Long = 0L,
    val isStalled: Boolean = false,
    val clockOffsetMs: Long = 0L,
    val effectiveRate: Double = 1.0,
    val mediaType: MediaSourceType = MediaSourceType.NONE
) {
    val softCorrectionSupported: Boolean
        get() = mediaType != MediaSourceType.YOUTUBE && mediaType != MediaSourceType.NONE
}

class SyncDiagnosticsRecorder {
    private var jumpCount = 0
    private var nudgeCount = 0
    private var stallCount = 0
    private var totalStallMs = 0L
    private var lastStallStartMs = 0L
    private var isStalled = false
    private var maxAbsDriftMs = 0L

    fun recordAction(action: PlaybackSyncEngine.CorrectionAction) {
        when (action) {
            PlaybackSyncEngine.CorrectionAction.PLAY_AT,
            PlaybackSyncEngine.CorrectionAction.PAUSE_AT -> jumpCount += 1
            PlaybackSyncEngine.CorrectionAction.SET_RATE -> nudgeCount += 1
            PlaybackSyncEngine.CorrectionAction.NONE -> Unit
        }
    }

    fun recordManualJump() {
        jumpCount += 1
    }

    fun recordTelemetry(driftMs: Long, buffering: Boolean, expectingPlayback: Boolean, nowMs: Long) {
        val absDrift = abs(driftMs)
        if (absDrift > maxAbsDriftMs) maxAbsDriftMs = absDrift
        val stalledNow = buffering && expectingPlayback
        if (stalledNow && !isStalled) {
            isStalled = true
            stallCount += 1
            lastStallStartMs = nowMs
        } else if (!stalledNow && isStalled) {
            totalStallMs += (nowMs - lastStallStartMs).coerceAtLeast(0L)
            isStalled = false
            lastStallStartMs = 0L
        }
    }

    fun reset() {
        jumpCount = 0
        nudgeCount = 0
        stallCount = 0
        totalStallMs = 0L
        lastStallStartMs = 0L
        isStalled = false
        maxAbsDriftMs = 0L
    }

    fun snapshot(
        status: SyncLockStatus,
        driftMs: Long,
        clockOffsetMs: Long,
        effectiveRate: Double,
        mediaType: MediaSourceType,
        nowMs: Long
    ): SyncDiagnosticsSnapshot {
        val activeStallMs = if (isStalled && lastStallStartMs > 0L) {
            (nowMs - lastStallStartMs).coerceAtLeast(0L)
        } else {
            0L
        }
        return SyncDiagnosticsSnapshot(
            status = status,
            driftMs = driftMs,
            maxAbsDriftMs = maxAbsDriftMs,
            jumpCount = jumpCount,
            nudgeCount = nudgeCount,
            stallCount = stallCount,
            totalStallMs = totalStallMs + activeStallMs,
            isStalled = isStalled,
            clockOffsetMs = clockOffsetMs,
            effectiveRate = effectiveRate,
            mediaType = mediaType
        )
    }
}
