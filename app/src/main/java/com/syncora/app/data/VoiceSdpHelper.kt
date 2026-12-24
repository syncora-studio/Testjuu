package com.syncora.app.data

import android.content.Context
import android.util.Log
import com.syncora.app.BuildConfig
import org.webrtc.PeerConnection
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription

internal object VoiceSdpHelper {
    private const val TAG = "VoiceSdpHelper"

    fun buildActiveIceServers(
        context: Context,
        extraIceServers: List<PeerConnection.IceServer>
    ): List<PeerConnection.IceServer> = listOf(
        PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
        PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer(),
        PeerConnection.IceServer.builder("stun:stun2.l.google.com:19302").createIceServer(),
        PeerConnection.IceServer.builder("stun:stun3.l.google.com:19302").createIceServer(),
        PeerConnection.IceServer.builder("stun:stun4.l.google.com:19302").createIceServer(),
        PeerConnection.IceServer.builder("stun:stun.cloudflare.com:3478").createIceServer()
    ) + activeTurnIceServers(context) + extraIceServers

    fun activeTurnIceServers(context: Context): List<PeerConnection.IceServer> {
        val prefs = context.getSharedPreferences("phasesync_settings", Context.MODE_PRIVATE)
        val userUrls = prefs.getString("turn_urls", "").orEmpty().trim()
        val userName = prefs.getString("turn_username", "").orEmpty().trim()
        val userCred = prefs.getString("turn_credential", "").orEmpty().trim()
        val customTurn = if (userUrls.isNotBlank()) {
            configuredTurnIceServers(userUrls, userName, userCred)
        } else emptyList()
        return if (customTurn.isNotEmpty()) customTurn else configuredTurnIceServers()
    }

    fun tuneOpusForLowBandwidth(sdp: String): String {
        if (sdp.isBlank()) return sdp
        val lines = sdp.split("\r\n").toMutableList()
        val opusPayload = Regex("""^a=rtpmap:(\d+)\s+opus/48000""", RegexOption.IGNORE_CASE)
            .let { rx -> lines.firstNotNullOfOrNull { rx.find(it)?.groupValues?.getOrNull(1) } }
        var hasBandwidth = false
        var audioLineIdx = -1
        for (i in lines.indices) {
            val line = lines[i]
            if (line.startsWith("m=audio ")) audioLineIdx = i
            if (audioLineIdx >= 0 && line.startsWith("b=AS:")) hasBandwidth = true
            if (opusPayload != null && line.startsWith("a=fmtp:$opusPayload ")) {
                var updated = line
                if (!updated.contains("maxaveragebitrate=")) updated += ";maxaveragebitrate=24000"
                if (!updated.contains("usedtx=")) updated += ";usedtx=1"
                if (!updated.contains("useinbandfec=")) updated += ";useinbandfec=1"
                if (!updated.contains("stereo=")) updated += ";stereo=0"
                lines[i] = updated
            }
        }
        if (audioLineIdx >= 0 && !hasBandwidth) {
            lines.add(audioLineIdx + 1, "b=AS:24")
        }
        return lines.joinToString("\r\n")
    }

    fun parseTurnUrls(rawCsv: String): List<String> =
        rawCsv.split(',')
            .map { it.trim() }
            .filter { url ->
                url.startsWith("turn:", ignoreCase = true) ||
                    url.startsWith("turns:", ignoreCase = true)
            }
            .distinct()

    fun configuredTurnIceServers(
        rawUrls: String = BuildConfig.TURN_URLS,
        username: String = BuildConfig.TURN_USERNAME,
        credential: String = BuildConfig.TURN_CREDENTIAL
    ): List<PeerConnection.IceServer> {
        val urls = parseTurnUrls(rawUrls)
        if (urls.isEmpty()) return emptyList()
        val builder = PeerConnection.IceServer.builder(urls)
        if (username.isNotBlank()) builder.setUsername(username)
        if (credential.isNotBlank()) builder.setPassword(credential)
        return listOf(builder.createIceServer())
    }

    open class SimpleSdpObserver(private val label: String) : SdpObserver {
        override fun onCreateSuccess(sdp: SessionDescription?) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(error: String?) {
            Log.w(TAG, "$label create failure: $error")
        }
        override fun onSetFailure(error: String?) {
            Log.w(TAG, "$label set failure: $error")
        }
    }
}
