package app.echostone.call

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/** Microphone → 20 ms PCM frames, and network PCM → speaker. */
class AudioEngine(private val context: Context, private val onFrame: (ByteArray, Int) -> Unit) {
    @Volatile var muted = false
    @Volatile private var running = false
    private var record: AudioRecord? = null
    private var track: AudioTrack? = null
    private var trackRate = 0
    private var aec: AcousticEchoCanceler? = null
    private var ns: NoiseSuppressor? = null
    private val am = context.getSystemService(AudioManager::class.java)

    @SuppressLint("MissingPermission")
    fun start(sampleRate: Int, speaker: Boolean) {
        if (running) return
        running = true
        am.mode = AudioManager.MODE_IN_COMMUNICATION
        setSpeaker(speaker)
        val frameBytes = sampleRate / 50 * 2 // 20 ms of 16-bit mono
        val min = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = try {
            AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, sampleRate, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, maxOf(min, frameBytes * 4))
        } catch (e: Exception) { null }
        if (rec == null || rec.state != AudioRecord.STATE_INITIALIZED) { rec?.release(); return } // no mic permission: listen-only
        record = rec
        if (AcousticEchoCanceler.isAvailable()) aec = AcousticEchoCanceler.create(rec.audioSessionId)?.apply { enabled = true }
        if (NoiseSuppressor.isAvailable()) ns = NoiseSuppressor.create(rec.audioSessionId)?.apply { enabled = true }
        rec.startRecording()
        thread(name = "echo-mic", priority = Thread.MAX_PRIORITY) {
            val buf = ByteArray(frameBytes)
            while (running) {
                var read = 0
                while (read < frameBytes && running) {
                    val n = rec.read(buf, read, frameBytes - read)
                    if (n <= 0) break
                    read += n
                }
                if (read == frameBytes && !muted) onFrame(buf.copyOf(), sampleRate)
            }
        }
    }

    @Synchronized
    fun play(pcm: ByteArray, sampleRate: Int) {
        if (!running || sampleRate !in 8_000..48_000) return
        if (track == null || trackRate != sampleRate) {
            track?.release()
            val min = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
            track = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(sampleRate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setBufferSizeInBytes(maxOf(min, sampleRate / 5)) // ≈ 100 ms jitter buffer
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build().apply { play() }
            trackRate = sampleRate
        }
        track?.write(pcm, 0, pcm.size, AudioTrack.WRITE_NON_BLOCKING)
    }

    @Suppress("DEPRECATION")
    fun setSpeaker(on: Boolean) { runCatching { am.isSpeakerphoneOn = on } }

    @Synchronized
    fun stop() {
        running = false
        runCatching { record?.stop() }; record?.release(); record = null
        aec?.release(); ns?.release(); aec = null; ns = null
        runCatching { track?.stop() }; track?.release(); track = null; trackRate = 0
        runCatching { am.mode = AudioManager.MODE_NORMAL }
        setSpeaker(false)
    }
}

/** CameraX analysis stream bound to the call screen's lifecycle. Frames go to [CallManager.onCameraFrame]. */
class CameraCapture(private val context: Context) {
    private var provider: ProcessCameraProvider? = null
    private val executor = Executors.newSingleThreadExecutor()

    fun start(owner: LifecycleOwner, front: Boolean, onFrame: (Bitmap, Int) -> Unit) {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            val p = runCatching { future.get() }.getOrNull() ?: return@addListener
            provider = p
            val analysis = ImageAnalysis.Builder()
                .setResolutionSelector(
                    ResolutionSelector.Builder().setResolutionStrategy(
                        ResolutionStrategy(Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER),
                    ).build(),
                )
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .build()
            analysis.setAnalyzer(executor) { image ->
                try { onFrame(image.toBitmap(), image.imageInfo.rotationDegrees) } catch (_: Exception) {} finally { image.close() }
            }
            val selector = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
            runCatching { p.unbindAll(); p.bindToLifecycle(owner, selector, analysis) }
        }, ContextCompat.getMainExecutor(context))
    }

    fun stop() { runCatching { provider?.unbindAll() } }
}
