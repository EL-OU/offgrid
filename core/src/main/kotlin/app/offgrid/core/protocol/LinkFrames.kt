package app.offgrid.core.protocol

import app.offgrid.core.util.ByteReader
import app.offgrid.core.util.ByteWriter
import app.offgrid.core.util.MalformedDataException
import app.offgrid.core.util.hexToBytes
import app.offgrid.core.util.toHex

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

    fun encode(): ByteArray = when (this) {
        is Pkt -> ByteWriter(packet.encodedSize + 8).u8(1).raw(packet.encode()).toByteArray()
        is Inventory -> idList(2, ids)
        is Request -> idList(3, ids)
        is Ping -> ByteWriter().u8(4).i64(nonce).toByteArray()
        is Pong -> ByteWriter().u8(5).i64(nonce).toByteArray()
        Bye -> byteArrayOf(6)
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
                else -> throw MalformedDataException("unknown frame $tag")
            }
        }
    }
}
