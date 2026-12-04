package app.echostone.core.protocol

import app.echostone.core.util.ByteReader
import app.echostone.core.util.ByteWriter
import app.echostone.core.util.MalformedDataException
import app.echostone.core.util.hexToBytes
import app.echostone.core.util.toHex

/** Frames exchanged between two directly connected neighbours inside the encrypted link. */
sealed class LinkFrame {
    class Pkt(val packet: Packet) : LinkFrame()
    /** "I hold these packet ids." */
    class Inventory(val ids: List<String>) : LinkFrame()
    /** "Please send me these packet ids." */
    class Request(val ids: List<String>) : LinkFrame()
    class Ping(val nonce: Long) : LinkFrame()
    class Pong(val nonce: Long) : LinkFrame()
    data object Bye : LinkFrame()
    /** Real-time call control between two directly linked phones. */
    class Call(val signal: CallSignal) : LinkFrame()
    /** Lossy real-time media (audio/video). Never stored, never relayed. */
    class Media(val media: MediaFrame) : LinkFrame()

    fun encode(): ByteArray = when (this) {
        is Pkt -> ByteWriter(packet.encodedSize + 8).u8(1).raw(packet.encode()).toByteArray()
        is Inventory -> idList(2, ids)
        is Request -> idList(3, ids)
        is Ping -> ByteWriter().u8(4).i64(nonce).toByteArray()
        is Pong -> ByteWriter().u8(5).i64(nonce).toByteArray()
        Bye -> byteArrayOf(6)
        is Call -> ByteWriter(24).u8(7).raw(signal.callId).u8(signal.type.code).bool(signal.video).toByteArray()
        is Media -> ByteWriter(media.data.size + 40).u8(8).raw(media.callId).u8(media.kind.code).i32(media.seq)
            .i64(media.timestamp).u16(media.meta).bytes(media.data).toByteArray()
    }

    companion object {
        const val MAX_IDS = 4000

        private fun idList(tag: Int, ids: List<String>): ByteArray {
            require(ids.size <= MAX_IDS)
            val w = ByteWriter(3 + ids.size * Packet.ID_SIZE).u8(tag).u16(ids.size)
            ids.forEach { w.raw(it.hexToBytes()) }
            return w.toByteArray()
        }

        fun decode(bytes: ByteArray): LinkFrame {
            if (bytes.isEmpty()) throw MalformedDataException("empty frame")
            val r = ByteReader(bytes)
            return when (val tag = r.u8()) {
                1 -> Pkt(Packet.decode(r.raw(r.remaining)))
                2, 3 -> {
                    val n = r.u16()
                    if (n > MAX_IDS) throw MalformedDataException("too many ids")
                    val ids = List(n) { r.raw(Packet.ID_SIZE).toHex() }
                    r.expectEnd()
                    if (tag == 2) Inventory(ids) else Request(ids)
                }
                4 -> Ping(r.i64()).also { r.expectEnd() }
                5 -> Pong(r.i64()).also { r.expectEnd() }
                6 -> Bye
                7 -> Call(CallSignal(r.raw(CallSignal.ID_SIZE), CallSignalType.of(r.u8()), r.bool())).also { r.expectEnd() }
                8 -> Media(
                    MediaFrame(r.raw(CallSignal.ID_SIZE), MediaKind.of(r.u8()), r.i32(), r.i64(), r.u16(), r.bytes(MediaFrame.MAX_DATA)),
                ).also { r.expectEnd() }
                else -> throw MalformedDataException("unknown frame $tag")
            }
        }
    }
}

enum class CallSignalType(val code: Int) {
    INVITE(1), RINGING(2), ACCEPT(3), DECLINE(4), END(5), BUSY(6), VIDEO_ON(7), VIDEO_OFF(8);
    companion object { fun of(c: Int) = entries.firstOrNull { it.code == c } ?: throw MalformedDataException("bad call signal $c") }
}

class CallSignal(val callId: ByteArray, val type: CallSignalType, val video: Boolean) {
    val callIdHex: String get() = callId.toHex()
    companion object { const val ID_SIZE = 16 }
}

enum class MediaKind(val code: Int) {
    AUDIO_PCM16(1), VIDEO_JPEG(2);
    companion object { fun of(c: Int) = entries.firstOrNull { it.code == c } ?: throw MalformedDataException("bad media kind $c") }
}

/** One audio buffer or one compressed video frame. [meta]: video = degrees to rotate for display; audio = sample rate in Hz / 10. */
class MediaFrame(
    val callId: ByteArray,
    val kind: MediaKind,
    val seq: Int,
    val timestamp: Long,
    val meta: Int,
    val data: ByteArray,
) {
    val callIdHex: String get() = callId.toHex()
    companion object { const val MAX_DATA = 64 * 1024 }
}
