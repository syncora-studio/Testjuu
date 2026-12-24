package com.syncora.app.ui.components

sealed class PlayerCommand(val id: Long) {
    data class PlayAt(val cmdId: Long, val positionMs: Long, val playbackRate: Double) : PlayerCommand(cmdId)
    data class PauseAt(val cmdId: Long, val positionMs: Long, val playbackRate: Double) : PlayerCommand(cmdId)
    data class SeekTo(val cmdId: Long, val positionMs: Long) : PlayerCommand(cmdId)
    data class SetRate(val cmdId: Long, val playbackRate: Double) : PlayerCommand(cmdId)
}
