package app.echostone.media

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import java.io.File

/** Records AAC voice messages (~24 kbps mono, ~180 KB/min — small enough for Bluetooth meshes). */
class VoiceRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var file: File? = null
    private var startedAt = 0L

    val isRecording: Boolean get() = recorder != null

    fun start(): Boolean {
        stopAndDiscard()
        val out = File(context.cacheDir, "rec_${System.currentTimeMillis()}.m4a")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
        return try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioChannels(1)
            r.setAudioSamplingRate(22_050)
            r.setAudioEncodingBitRate(24_000)
            r.setMaxDuration(5 * 60_000)
            r.setOutputFile(out.absolutePath)
            r.prepare(); r.start()
            recorder = r; file = out; startedAt = System.currentTimeMillis()
            true
        } catch (e: Exception) {
            r.release(); out.delete(); false
        }
    }

    /** Returns the recorded file, or null if too short / failed. */
    fun stop(): File? {
        val r = recorder ?: return null
        recorder = null
        val ok = runCatching { r.stop() }.isSuccess
        r.release()
        val f = file
        file = null
        return if (ok && f != null && System.currentTimeMillis() - startedAt > 700) f else { f?.delete(); null }
    }

    fun stopAndDiscard() { stop()?.delete() }
}

/** Minimal single-instance audio player for voice messages. */
object VoicePlayer {
    private var player: MediaPlayer? = null
    var playingPath: String? = null
        private set

    fun toggle(path: String, onDone: () -> Unit) {
        if (playingPath == path) { stop(); onDone(); return }
        stop()
        val p = MediaPlayer()
        try {
            p.setDataSource(path); p.prepare(); p.start()
            p.setOnCompletionListener { stop(); onDone() }
            player = p; playingPath = path
        } catch (e: Exception) { p.release(); onDone() }
    }

    fun stop() { player?.runCatching { stop(); release() }; player = null; playingPath = null }
}
