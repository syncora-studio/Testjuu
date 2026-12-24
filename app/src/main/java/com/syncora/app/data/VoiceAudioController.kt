package com.syncora.app.data

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.util.Log

internal class VoiceAudioController(context: Context) {
    private val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var previousAudioMode = AudioManager.MODE_NORMAL
    private var previousSpeakerOn = false
    private var audioFocusRequest: AudioFocusRequest? = null

    @Suppress("DEPRECATION")
    fun configureForVoice(speakerOn: Boolean) {
        previousAudioMode = audioManager.mode
        previousSpeakerOn = audioManager.isSpeakerphoneOn
        requestVoiceAudioFocus()
        audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
        applySpeakerphone(speakerOn)
    }

    private fun hasExternalAudioHeadset(): Boolean {
        return try {
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { dev ->
                dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    dev.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    dev.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    dev.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        (dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                            dev.type == AudioDeviceInfo.TYPE_BLE_SPEAKER))
            }
        } catch (_: Exception) {
            false
        }
    }

    @Suppress("DEPRECATION")
    fun applySpeakerphone(speakerOn: Boolean) {
        try {
            val useSpeaker = speakerOn && !hasExternalAudioHeadset()
            var routedModern = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val outputs = audioManager.availableCommunicationDevices
                val targetDevice = if (useSpeaker) {
                    outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                } else {
                    outputs.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                            it.type == AudioDeviceInfo.TYPE_USB_HEADSET
                    } ?: outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
                }
                if (targetDevice != null) {
                    routedModern = audioManager.setCommunicationDevice(targetDevice)
                }
            }
            if (!routedModern) {
                audioManager.isSpeakerphoneOn = useSpeaker
            }
            val currentVol = audioManager.getStreamVolume(AudioManager.STREAM_VOICE_CALL)
            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL)
            if (currentVol == 0 && maxVol > 0) {
                Log.w(TAG, "STREAM_VOICE_CALL volume is 0 — user may not hear remote peer")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to toggle speakerphone", e)
        }
    }

    @Suppress("DEPRECATION")
    private fun requestVoiceAudioFocus() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setAcceptsDelayedFocusGain(true)
                    .setOnAudioFocusChangeListener { }
                    .build()
                audioFocusRequest = req
                audioManager.requestAudioFocus(req)
            } else {
                audioManager.requestAudioFocus(
                    null,
                    AudioManager.STREAM_VOICE_CALL,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to request voice audio focus", e)
        }
    }

    @Suppress("DEPRECATION")
    fun restore() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
                audioFocusRequest = null
            } else {
                audioManager.abandonAudioFocus(null)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice()
            }
            audioManager.isSpeakerphoneOn = previousSpeakerOn
            audioManager.mode = previousAudioMode
        } catch (_: Exception) {
        }
    }

    private companion object {
        const val TAG = "VoiceAudioController"
    }
}
