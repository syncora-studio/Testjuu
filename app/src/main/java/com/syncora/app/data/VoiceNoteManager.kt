package com.syncora.app.data

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class RecordedVoiceNote(
    val dataUri: String,
    val durationMs: Long
)

data class VoiceNotePlaybackState(
    val playingMessageId: String? = null,
    val progress: Float = 0f,
    val currentMs: Long = 0L,
    val isPlaying: Boolean = false
)

/**
 * Records compact cross-platform voice messages (MPEG-4 / AAC, max 25s, <= ~150KB)
 * and plays back both Android M4A and Web WebM/Opus base64 data URIs.
 */
class VoiceNoteManager(
    context: Context,
    private val scope: CoroutineScope
) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var playbackFocusRequest: AudioFocusRequest? = null

    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var recordStartMs: Long = 0L
    private var recordTimerJob: Job? = null

    private var player: MediaPlayer? = null
    private var playerTempFile: File? = null
    private var playbackJob: Job? = null
    @Volatile
    private var playbackToken: Long = 0L

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _recordElapsedMs = MutableStateFlow(0L)
    val recordElapsedMs: StateFlow<Long> = _recordElapsedMs.asStateFlow()

    private val _playback = MutableStateFlow(VoiceNotePlaybackState())
    val playback: StateFlow<VoiceNotePlaybackState> = _playback.asStateFlow()

    fun startRecording(onMaxReached: () -> Unit = {}): Result<Unit> {
        if (_isRecording.value) return Result.success(Unit)
        stopPlayback()
        return try {
            val file = File(appContext.cacheDir, "vn_rec_${System.currentTimeMillis()}.m4a")
            val r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(appContext)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioChannels(1)
            r.setAudioSamplingRate(22050)
            r.setAudioEncodingBitRate(24000)
            r.setMaxDuration(MAX_DURATION_MS.toInt())
            r.setOutputFile(file.absolutePath)
            r.prepare()
            r.start()

            recorder = r
            outputFile = file
            recordStartMs = System.currentTimeMillis()
            _recordElapsedMs.value = 0L
            _isRecording.value = true

            recordTimerJob?.cancel()
            recordTimerJob = scope.launch {
                while (isActive && _isRecording.value) {
                    val elapsed = System.currentTimeMillis() - recordStartMs
                    _recordElapsedMs.value = elapsed.coerceAtMost(MAX_DURATION_MS)
                    if (elapsed >= MAX_DURATION_MS) {
                        onMaxReached()
                        break
                    }
                    delay(120L)
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            cancelRecording()
            Result.failure(e)
        }
    }

    fun stopAndBuildNote(): Result<RecordedVoiceNote> {
        val file = outputFile
        val elapsed = (System.currentTimeMillis() - recordStartMs).coerceIn(0L, MAX_DURATION_MS)
        recordTimerJob?.cancel()
        recordTimerJob = null
        _isRecording.value = false
        _recordElapsedMs.value = 0L

        val r = recorder
        recorder = null
        outputFile = null

        return try {
            try {
                r?.stop()
            } catch (_: Exception) {
            }
            try {
                r?.release()
            } catch (_: Exception) {
            }

            if (file == null || !file.exists() || file.length() < 400L || elapsed < 500L) {
                file?.delete()
                return Result.failure(IllegalStateException("Voice message too short."))
            }

            val bytes = file.readBytes()
            file.delete()

            val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
            val dataUri = "data:audio/mp4;base64,$encoded"
            if (dataUri.length > MAX_DATA_URI_CHARS) {
                return Result.failure(IllegalStateException("Voice message exceeded size limit. Keep it shorter."))
            }
            Result.success(RecordedVoiceNote(dataUri = dataUri, durationMs = elapsed))
        } catch (e: Exception) {
            file?.delete()
            Result.failure(e)
        }
    }

    fun cancelRecording() {
        recordTimerJob?.cancel()
        recordTimerJob = null
        _isRecording.value = false
        _recordElapsedMs.value = 0L
        try {
            recorder?.stop()
        } catch (_: Exception) {
        }
        try {
            recorder?.release()
        } catch (_: Exception) {
        }
        recorder = null
        outputFile?.delete()
        outputFile = null
    }

    fun togglePlay(messageId: String, audioData: String, onError: (String) -> Unit = {}) {
        val current = _playback.value
        if (current.playingMessageId == messageId && current.isPlaying) {
            stopPlayback()
            return
        }
        stopPlayback()
        if (audioData.isBlank() || !audioData.startsWith("data:audio/")) {
            onError("Audio format unavailable.")
            return
        }
        val token = ++playbackToken
        scope.launch(Dispatchers.Main) {
            var tempFile: File? = null
            try {
                tempFile = withContext(Dispatchers.IO) {
                    val commaIdx = audioData.indexOf(',')
                    if (commaIdx <= 0) throw IllegalArgumentException("Invalid voice message header.")
                    val header = audioData.substring(0, commaIdx)
                    val ext = when {
                        header.contains("webm") -> "webm"
                        header.contains("ogg") -> "ogg"
                        else -> "m4a"
                    }
                    val b64 = audioData.substring(commaIdx + 1)
                    val bytes = Base64.decode(b64, Base64.DEFAULT)
                    File(appContext.cacheDir, "vn_play_${System.currentTimeMillis()}_$token.$ext").apply {
                        writeBytes(bytes)
                    }
                }
                if (token != playbackToken) {
                    tempFile.delete()
                    return@launch
                }
                playerTempFile = tempFile
                val speechAttrs = AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .build()
                requestTransientDuckFocus(speechAttrs)
                val mp = MediaPlayer().apply {
                    setAudioAttributes(speechAttrs)
                    setDataSource(tempFile.absolutePath)
                    setOnCompletionListener {
                        stopPlayback()
                    }
                    setOnErrorListener { _, _, _ ->
                        stopPlayback()
                        onError("Could not play voice message.")
                        true
                    }
                    prepare()
                    start()
                }
                player = mp
                _playback.value = VoiceNotePlaybackState(
                    playingMessageId = messageId,
                    progress = 0f,
                    currentMs = 0L,
                    isPlaying = true
                )
                playbackJob?.cancel()
                playbackJob = scope.launch {
                    while (isActive && player != null && token == playbackToken) {
                        val p = player ?: break
                        val state = runCatching {
                            val dur = p.duration.coerceAtLeast(1)
                            val pos = p.currentPosition.coerceAtLeast(0)
                            val playing = p.isPlaying
                            Triple(dur, pos, playing)
                        }.getOrNull() ?: break
                        _playback.value = VoiceNotePlaybackState(
                            playingMessageId = messageId,
                            progress = (state.second.toFloat() / state.first.toFloat()).coerceIn(0f, 1f),
                            currentMs = state.second.toLong(),
                            isPlaying = state.third
                        )
                        delay(80L)
                    }
                }
            } catch (e: CancellationException) {
                if (playerTempFile !== tempFile) tempFile?.delete()
                throw e
            } catch (e: Exception) {
                if (playerTempFile !== tempFile) tempFile?.delete()
                stopPlayback()
                onError(e.localizedMessage ?: "Audio playback failed.")
            }
        }
    }

    fun stopPlayback() {
        playbackToken++
        playbackJob?.cancel()
        playbackJob = null
        try {
            player?.stop()
        } catch (_: Exception) {
        }
        try {
            player?.release()
        } catch (_: Exception) {
        }
        player = null
        abandonTransientFocus()
        playerTempFile?.delete()
        playerTempFile = null
        _playback.value = VoiceNotePlaybackState()
    }

    @Suppress("DEPRECATION")
    private fun requestTransientDuckFocus(attrs: AudioAttributes) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(attrs)
                    .setAcceptsDelayedFocusGain(false)
                    .build()
                playbackFocusRequest = req
                audioManager.requestAudioFocus(req)
            } else {
                audioManager.requestAudioFocus(
                    null,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                )
            }
        } catch (_: Exception) {
        }
    }

    @Suppress("DEPRECATION")
    private fun abandonTransientFocus() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                playbackFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
                playbackFocusRequest = null
            } else {
                audioManager.abandonAudioFocus(null)
            }
        } catch (_: Exception) {
        }
    }

    fun release() {
        cancelRecording()
        stopPlayback()
    }

    companion object {
        const val MAX_DURATION_MS = 25_000L
        const val MAX_DATA_URI_CHARS = 255_000
    }
}
