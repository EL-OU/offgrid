package app.echostone.call

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.VibrationEffect
import android.os.Vibrator
import app.echostone.core.crypto.Crypto
import app.echostone.core.crypto.NodeId
import app.echostone.core.mesh.MeshEvent
import app.echostone.core.mesh.MeshNode
import app.echostone.core.mesh.TransportKind
import app.echostone.core.protocol.CallSignal
import app.echostone.core.protocol.CallSignalType
import app.echostone.core.protocol.MediaFrame
import app.echostone.core.protocol.MediaKind
import app.echostone.core.util.toHex
import app.echostone.data.db.EchoDatabase
import app.echostone.data.label
import app.echostone.service.Notifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream

enum class CallPhase { IDLE, OUTGOING, INCOMING, ACTIVE, ENDED }

enum class EndReason { HANG_UP, DECLINED, BUSY, NO_ANSWER, LINK_LOST, NOT_IN_RANGE }

data class CallState(
    val phase: CallPhase = CallPhase.IDLE,
    val peer: NodeId? = null,
    val peerName: String = "",
    val callId: String? = null,
    val videoCall: Boolean = false,
    val cameraOn: Boolean = false,
    val frontCamera: Boolean = true,
    val remoteVideoOn: Boolean = false,
    val muted: Boolean = false,
    val speaker: Boolean = false,
    val startedAt: Long? = null,
    val transport: TransportKind? = null,
    val endReason: EndReason? = null,
) {
    val inCall: Boolean get() = phase == CallPhase.OUTGOING || phase == CallPhase.INCOMING || phase == CallPhase.ACTIVE
}

/**
 * 1-to-1 voice/video calls between two phones that are directly linked (no relaying of live media).
 * Video = JPEG frames sized to the link (Wi-Fi ≈ 12 fps 320 px, Bluetooth ≈ 4 fps 240 px).
 * Audio = 20 ms PCM frames (16 kHz on Wi-Fi, 8 kHz on Bluetooth) with the platform echo canceller.
 * Everything rides the link's own authenticated, forward-secret encryption between the two callers.
 */
class CallManager(
    private val context: Context,
    private val mesh: MeshNode,
    private val db: EchoDatabase,
    private val notifier: Notifier,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(CallState())
    val state: StateFlow<CallState> = _state.asStateFlow()
    private val _remoteFrame = MutableStateFlow<Bitmap?>(null)
    val remoteFrame: StateFlow<Bitmap?> = _remoteFrame.asStateFlow()
    private val _localFrame = MutableStateFlow<Bitmap?>(null)
    val localFrame: StateFlow<Bitmap?> = _localFrame.asStateFlow()

    private val audio = AudioEngine(context) { pcm, rate -> sendAudio(pcm, rate) }
    private var timeoutJob: Job? = null
    private var linkWatch: Job? = null
    private var ringtone: Ringtone? = null
    @Volatile private var videoSeq = 0
    @Volatile private var lastVideoSentAt = 0L

    fun start() {
        scope.launch { mesh.events.collect { e -> if (e is MeshEvent.CallSignalReceived) onSignal(e) } }
        scope.launch(Dispatchers.Default) {
            mesh.media.collect { m ->
                val s = _state.value
                if (s.phase != CallPhase.ACTIVE || m.from != s.peer || m.frame.callIdHex != s.callId) return@collect
                when (m.frame.kind) {
                    MediaKind.AUDIO_PCM16 -> audio.play(m.frame.data, m.frame.meta * 10)
                    MediaKind.VIDEO_JPEG -> decodeVideo(m.frame)?.let { _remoteFrame.value = it }
                }
            }
        }
    }

    // ------------------------------------------------------------------ user actions

    /** Returns false if the person is not within direct radio range. */
    fun startCall(peer: NodeId, video: Boolean): Boolean {
        if (_state.value.inCall) return false
        val transport = mesh.callTransport(peer) ?: return false
        val callId = Crypto.random(CallSignal.ID_SIZE)
        _state.value = CallState(
            CallPhase.OUTGOING, peer, "", callId.toHex(), videoCall = video, cameraOn = video, speaker = video, transport = transport,
        )
        scope.launch { _state.update { it.copy(peerName = nameOf(peer)) } }
        scope.launch {
            if (!mesh.sendCallSignal(peer, CallSignal(callId, CallSignalType.INVITE, video))) end(EndReason.NOT_IN_RANGE, notify = false)
        }
        timeoutJob = scope.launch { delay(45_000); if (_state.value.phase == CallPhase.OUTGOING) scope.launch { end(EndReason.NO_ANSWER, notify = true) } }
        return true
    }

    fun accept() {
        val s = _state.value
        if (s.phase != CallPhase.INCOMING) return
        stopRinging()
        scope.launch { signal(CallSignalType.ACCEPT, s.videoCall) }
        becomeActive()
    }

    fun decline() {
        if (_state.value.phase != CallPhase.INCOMING) return
        scope.launch { end(EndReason.DECLINED, notify = true, signalType = CallSignalType.DECLINE) }
    }

    fun hangUp() {
        if (!_state.value.inCall) return
        scope.launch { end(EndReason.HANG_UP, notify = true) }
    }

    fun toggleMute() { _state.update { it.copy(muted = !it.muted) }; audio.muted = _state.value.muted }

    fun toggleSpeaker() { _state.update { it.copy(speaker = !it.speaker) }; audio.setSpeaker(_state.value.speaker) }

    fun toggleCamera() {
        _state.update { it.copy(cameraOn = !it.cameraOn) }
        if (!_state.value.cameraOn) _localFrame.value = null
        scope.launch { signal(if (_state.value.cameraOn) CallSignalType.VIDEO_ON else CallSignalType.VIDEO_OFF, _state.value.cameraOn) }
    }

    fun switchCamera() = _state.update { it.copy(frontCamera = !it.frontCamera) }

    /** Test hook: shows the call UI in a given state (used only by the screenshot tour). */
    @androidx.annotation.VisibleForTesting
    internal fun showForPreview(state: CallState) { _state.value = state }

    fun dismissEnded() { if (_state.value.phase == CallPhase.ENDED) reset() }

    // ------------------------------------------------------------------ media out

    /** Video quality chosen from the link the call actually uses. */
    val videoProfile: VideoProfile
        get() = if (_state.value.transport == TransportKind.BLE) VideoProfile(4, 240, 40) else VideoProfile(12, 320, 55)

    /** Called by the camera analyzer with each camera frame (already a Bitmap). */
    fun onCameraFrame(frame: Bitmap, rotationDegrees: Int) {
        val s = _state.value
        if (!s.cameraOn || s.phase != CallPhase.ACTIVE && s.phase != CallPhase.OUTGOING) return
        val p = videoProfile
        val now = System.currentTimeMillis()
        if (now - lastVideoSentAt < 1000L / p.fps) return
        lastVideoSentAt = now
        val scaled = scaleToWidth(frame, p.maxWidth)
        _localFrame.value = rotate(scaled, rotationDegrees, mirror = s.frontCamera)
        if (s.phase != CallPhase.ACTIVE) return
        val out = ByteArrayOutputStream(16 * 1024)
        scaled.compress(Bitmap.CompressFormat.JPEG, p.quality, out)
        val peer = s.peer ?: return
        val id = s.callId ?: return
        mesh.sendMedia(peer, MediaFrame(hexBytes(id), MediaKind.VIDEO_JPEG, videoSeq++, now, rotationDegrees, out.toByteArray()))
    }

    private fun sendAudio(pcm: ByteArray, sampleRate: Int) {
        val s = _state.value
        if (s.phase != CallPhase.ACTIVE || s.muted) return
        val peer = s.peer ?: return
        val id = s.callId ?: return
        mesh.sendMedia(peer, MediaFrame(hexBytes(id), MediaKind.AUDIO_PCM16, 0, System.currentTimeMillis(), sampleRate / 10, pcm))
    }

    // ------------------------------------------------------------------ signaling in

    private suspend fun onSignal(e: MeshEvent.CallSignalReceived) {
        val s = _state.value
        val id = e.signal.callIdHex
        when (e.signal.type) {
            CallSignalType.INVITE -> {
                val contact = db.contacts().get(e.from.hex)
                if (contact?.blocked == true) { mesh.sendCallSignal(e.from, CallSignal(e.signal.callId, CallSignalType.DECLINE, false)); return }
                if (s.inCall) { mesh.sendCallSignal(e.from, CallSignal(e.signal.callId, CallSignalType.BUSY, false)); return }
                val name = contact?.label() ?: "#${e.from.short}"
                _state.value = CallState(
                    CallPhase.INCOMING, e.from, name, id, videoCall = e.signal.video, cameraOn = e.signal.video,
                    remoteVideoOn = e.signal.video, speaker = e.signal.video, transport = mesh.callTransport(e.from),
                )
                mesh.sendCallSignal(e.from, CallSignal(e.signal.callId, CallSignalType.RINGING, e.signal.video))
                startRinging()
                notifier.showIncomingCall(name, e.signal.video)
                timeoutJob = scope.launch { delay(45_000); if (_state.value.phase == CallPhase.INCOMING) scope.launch { end(EndReason.NO_ANSWER, notify = false) } }
            }
            else -> {
                if (id != s.callId || e.from != s.peer) return
                when (e.signal.type) {
                    CallSignalType.RINGING -> Unit
                    CallSignalType.ACCEPT -> if (s.phase == CallPhase.OUTGOING) {
                        _state.update { it.copy(remoteVideoOn = e.signal.video) }
                        becomeActive()
                    }
                    CallSignalType.DECLINE -> end(EndReason.DECLINED, notify = false)
                    CallSignalType.BUSY -> end(EndReason.BUSY, notify = false)
                    CallSignalType.END -> end(EndReason.HANG_UP, notify = false)
                    CallSignalType.VIDEO_ON -> _state.update { it.copy(remoteVideoOn = true) }
                    CallSignalType.VIDEO_OFF -> { _state.update { it.copy(remoteVideoOn = false) }; _remoteFrame.value = null }
                    CallSignalType.INVITE -> Unit
                }
            }
        }
    }

    // ------------------------------------------------------------------ lifecycle

    private fun becomeActive() {
        timeoutJob?.cancel()
        _state.update { it.copy(phase = CallPhase.ACTIVE, startedAt = System.currentTimeMillis()) }
        val rate = if (_state.value.transport == TransportKind.BLE) 8_000 else 16_000
        audio.start(rate, _state.value.speaker)
        notifier.cancelIncomingCall()
        val peer = _state.value.peer
        linkWatch = scope.launch {
            var lostSince = 0L
            while (_state.value.phase == CallPhase.ACTIVE) {
                delay(1_000)
                if (peer == null || mesh.callTransport(peer) == null) {
                    if (lostSince == 0L) lostSince = System.currentTimeMillis()
                    if (System.currentTimeMillis() - lostSince > 6_000) { scope.launch { end(EndReason.LINK_LOST, notify = false) }; break }
                } else {
                    lostSince = 0L
                    _state.update { it.copy(transport = mesh.callTransport(peer)) }
                }
            }
        }
    }

    private suspend fun signal(type: CallSignalType, video: Boolean) {
        val s = _state.value
        val peer = s.peer ?: return
        val id = s.callId ?: return
        mesh.sendCallSignal(peer, CallSignal(hexBytes(id), type, video))
    }

    private suspend fun end(reason: EndReason, notify: Boolean, signalType: CallSignalType = CallSignalType.END) {
        if (_state.value.phase == CallPhase.IDLE || _state.value.phase == CallPhase.ENDED) return
        if (notify) signal(signalType, false)
        timeoutJob?.cancel(); linkWatch?.cancel()
        stopRinging()
        audio.stop()
        notifier.cancelIncomingCall()
        _state.update { it.copy(phase = CallPhase.ENDED, endReason = reason) }
        _remoteFrame.value = null; _localFrame.value = null
        delay(2_500)
        if (_state.value.phase == CallPhase.ENDED) reset()
    }

    private fun reset() { _state.value = CallState() }

    private fun startRinging() {
        runCatching {
            ringtone = RingtoneManager.getRingtone(context, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))?.apply { play() }
        }
        val am = context.getSystemService(AudioManager::class.java)
        if (am?.ringerMode != AudioManager.RINGER_MODE_SILENT) {
            context.getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 800, 600), 0))
        }
    }

    private fun stopRinging() {
        runCatching { ringtone?.stop() }; ringtone = null
        context.getSystemService(Vibrator::class.java)?.cancel()
    }

    private suspend fun nameOf(id: NodeId) = db.contacts().get(id.hex)?.label() ?: "#${id.short}"

    // ------------------------------------------------------------------ helpers

    private fun decodeVideo(f: MediaFrame): Bitmap? = runCatching {
        val bmp = BitmapFactory.decodeByteArray(f.data, 0, f.data.size) ?: return null
        rotate(bmp, f.meta, mirror = false)
    }.getOrNull()

    private fun scaleToWidth(b: Bitmap, maxW: Int): Bitmap {
        val longest = maxOf(b.width, b.height)
        if (longest <= maxW) return b
        val f = maxW.toFloat() / longest
        return Bitmap.createScaledBitmap(b, (b.width * f).toInt(), (b.height * f).toInt(), true)
    }

    private fun rotate(b: Bitmap, degrees: Int, mirror: Boolean): Bitmap {
        if (degrees % 360 == 0 && !mirror) return b
        val m = Matrix().apply { postRotate(degrees.toFloat()); if (mirror) postScale(-1f, 1f) }
        return Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true)
    }

    private fun hexBytes(hex: String) = ByteArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}

data class VideoProfile(val fps: Int, val maxWidth: Int, val quality: Int)
