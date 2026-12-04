package app.echostone.core.mesh

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicBoolean

enum class TransportKind(val label: String, val speedRank: Int) {
    BLE("Bluetooth LE", 1),
    WIFI_DIRECT("Wi-Fi Direct", 3),
    WIFI_AWARE("Wi-Fi Aware", 3),
    MEMORY("In-memory", 2),
}

/** A raw, ordered, reliable frame pipe to one neighbour (one radio connection). */
interface FrameLink {
    val transport: TransportKind
    val description: String
    /** Last measured signal strength (dBm) if the transport knows it. */
    val rssi: Int? get() = null
    /** True if this device initiated the connection. */
    val outbound: Boolean get() = false
    /** Called by the router once the peer's identity is cryptographically verified. */
    fun onAuthenticated(peer: app.echostone.core.crypto.NodeId) {}
    suspend fun send(frame: ByteArray)
    /** Suspends until a frame arrives. Throws [IOException] when the link is closed. */
    suspend fun receive(): ByteArray
    fun close()
}

const val MAX_FRAME_SIZE = 96 * 1024

/**
 * FrameLink over any byte stream (Bluetooth L2CAP socket, TCP socket...).
 * Frame format: 4-byte big-endian length + payload.
 */
open class StreamFrameLink(
    input: InputStream,
    output: OutputStream,
    override val transport: TransportKind,
    override val description: String,
    override val outbound: Boolean,
    private val onClose: () -> Unit = {},
) : FrameLink {
    private val inp = DataInputStream(input.buffered(64 * 1024))
    private val out = DataOutputStream(output.buffered(64 * 1024))
    private val writeLock = Mutex()
    private val closed = AtomicBoolean(false)
    @Volatile override var rssi: Int? = null
    @Volatile var authenticatedPeer: app.echostone.core.crypto.NodeId? = null
        private set
    @Volatile var authListener: ((app.echostone.core.crypto.NodeId) -> Unit)? = null

    override fun onAuthenticated(peer: app.echostone.core.crypto.NodeId) { authenticatedPeer = peer; authListener?.invoke(peer) }

    override suspend fun send(frame: ByteArray) {
        if (frame.size > MAX_FRAME_SIZE) throw IOException("frame too large")
        writeLock.withLock {
            withContext(Dispatchers.IO) {
                if (closed.get()) throw IOException("link closed")
                out.writeInt(frame.size); out.write(frame); out.flush()
            }
        }
    }

    override suspend fun receive(): ByteArray = withContext(Dispatchers.IO) {
        if (closed.get()) throw IOException("link closed")
        try {
            val len = inp.readInt()
            if (len < 0 || len > MAX_FRAME_SIZE) throw IOException("bad frame length $len")
            ByteArray(len).also { inp.readFully(it) }
        } catch (e: EOFException) {
            throw IOException("link closed by peer", e)
        }
    }

    override fun close() {
        if (closed.compareAndSet(false, true)) {
            runCatching { out.close() }; runCatching { inp.close() }; runCatching(onClose)
        }
    }
}

/** In-memory link pair used by unit tests and the in-app self test. */
class MemoryLink private constructor(
    private val inbox: Channel<ByteArray>,
    private val outbox: Channel<ByteArray>,
    override val description: String,
    private val bytesPerSecond: Long,
    override val outbound: Boolean,
) : FrameLink {
    override val transport = TransportKind.MEMORY

    override suspend fun send(frame: ByteArray) {
        if (bytesPerSecond > 0) kotlinx.coroutines.delay((frame.size * 1000L / bytesPerSecond).coerceAtLeast(1))
        try { outbox.send(frame) } catch (e: Exception) { throw IOException("link closed", e) }
    }

    override suspend fun receive(): ByteArray =
        inbox.receiveCatching().getOrNull() ?: throw IOException("link closed")

    override fun close() { inbox.close(); outbox.close() }

    companion object {
        /** [bytesPerSecond] > 0 simulates a radio's limited bandwidth (e.g. ~200_000 for BLE L2CAP). */
        fun pair(name: String = "mem", capacity: Int = 16, bytesPerSecond: Long = 0): Pair<MemoryLink, MemoryLink> {
            val ab = Channel<ByteArray>(capacity); val ba = Channel<ByteArray>(capacity)
            val a = MemoryLink(ba, ab, "$name-a", bytesPerSecond, true); val b = MemoryLink(ab, ba, "$name-b", bytesPerSecond, false)
            return a to b
        }
    }
}
