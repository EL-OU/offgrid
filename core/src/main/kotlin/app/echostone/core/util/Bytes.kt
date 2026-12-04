package app.echostone.core.util

import java.io.ByteArrayOutputStream

class MalformedDataException(message: String) : Exception(message)

/** Big-endian binary writer used by every wire format in Echo Stone. */
class ByteWriter(initialCapacity: Int = 256) {
    private val out = ByteArrayOutputStream(initialCapacity)

    fun u8(v: Int) = apply { out.write(v and 0xFF) }
    fun u16(v: Int) = apply {
        require(v in 0..0xFFFF) { "u16 out of range: $v" }
        out.write((v ushr 8) and 0xFF); out.write(v and 0xFF)
    }
    fun i32(v: Int) = apply { for (s in intArrayOf(24, 16, 8, 0)) out.write((v ushr s) and 0xFF) }
    fun i64(v: Long) = apply { for (i in 7 downTo 0) out.write(((v ushr (i * 8)) and 0xFF).toInt()) }
    fun f64(v: Double) = i64(java.lang.Double.doubleToRawLongBits(v))
    fun f32(v: Float) = i32(java.lang.Float.floatToRawIntBits(v))
    fun bool(v: Boolean) = u8(if (v) 1 else 0)
    fun raw(b: ByteArray) = apply { out.write(b) }
    /** Length-prefixed (i32) byte array. */
    fun bytes(b: ByteArray) = apply { i32(b.size); out.write(b) }
    fun string(s: String) = bytes(s.toByteArray(Charsets.UTF_8))
    fun nullableString(s: String?) = apply { bool(s != null); if (s != null) string(s) }
    fun toByteArray(): ByteArray = out.toByteArray()
}

class ByteReader(private val buf: ByteArray) {
    var position = 0
        private set
    val remaining: Int get() = buf.size - position

    private fun need(n: Int) {
        if (n < 0 || remaining < n) throw MalformedDataException("truncated input (need $n, have $remaining)")
    }

    fun u8(): Int { need(1); return buf[position++].toInt() and 0xFF }
    fun u16(): Int = (u8() shl 8) or u8()
    fun i32(): Int { var v = 0; repeat(4) { v = (v shl 8) or u8() }; return v }
    fun i64(): Long { var v = 0L; repeat(8) { v = (v shl 8) or u8().toLong() }; return v }
    fun f64(): Double = java.lang.Double.longBitsToDouble(i64())
    fun f32(): Float = java.lang.Float.intBitsToFloat(i32())
    fun bool(): Boolean = when (u8()) { 0 -> false; 1 -> true; else -> throw MalformedDataException("bad bool") }
    fun raw(n: Int): ByteArray { need(n); val r = buf.copyOfRange(position, position + n); position += n; return r }
    fun bytes(max: Int = MAX_FIELD): ByteArray {
        val n = i32()
        if (n < 0 || n > max) throw MalformedDataException("field length $n exceeds $max")
        return raw(n)
    }
    fun string(max: Int = 64 * 1024): String = String(bytes(max), Charsets.UTF_8)
    fun nullableString(max: Int = 64 * 1024): String? = if (bool()) string(max) else null
    fun expectEnd() { if (remaining != 0) throw MalformedDataException("$remaining trailing bytes") }

    companion object { const val MAX_FIELD = 1 shl 20 }
}

private val HEX = "0123456789abcdef".toCharArray()

fun ByteArray.toHex(): String {
    val sb = StringBuilder(size * 2)
    for (b in this) { val v = b.toInt() and 0xFF; sb.append(HEX[v ushr 4]).append(HEX[v and 0x0F]) }
    return sb.toString()
}

fun String.hexToBytes(): ByteArray {
    if (length % 2 != 0) throw MalformedDataException("odd hex length")
    return ByteArray(length / 2) { i ->
        val hi = Character.digit(this[i * 2], 16); val lo = Character.digit(this[i * 2 + 1], 16)
        if (hi < 0 || lo < 0) throw MalformedDataException("bad hex")
        ((hi shl 4) or lo).toByte()
    }
}

/** Constant-time comparison for secrets/MACs. */
fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean = java.security.MessageDigest.isEqual(a, b)
