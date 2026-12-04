package app.echostone.core.protocol

import app.echostone.core.crypto.Crypto
import app.echostone.core.crypto.LocalIdentity
import app.echostone.core.crypto.NodeId
import app.echostone.core.util.ByteReader
import app.echostone.core.util.ByteWriter
import app.echostone.core.util.MalformedDataException
import app.echostone.core.util.toHex

enum class PacketType(val code: Int) {
    ANNOUNCE(1), DIRECT(2), ACK(3), GROUP(4), SOS(5);
    companion object {
        fun of(code: Int) = entries.firstOrNull { it.code == code } ?: throw MalformedDataException("unknown packet type $code")
    }
}

object PacketFlags {
    const val PRIORITY = 0x01
    const val FILE_CHUNK = 0x02
}

/**
 * End-to-end mesh packet. Everything except [ttl] and [hops] is covered by the sender's
 * Ed25519 signature, so relays cannot alter content, addressing, or lifetime.
 */
class Packet(
    val type: PacketType,
    val flags: Int,
    val ttl: Int,
    val hops: Int,
    val id: ByteArray,
    val srcKey: ByteArray,
    val dst: NodeId,
    val createdAt: Long,
    val expiresAt: Long,
    val payload: ByteArray,
    val signature: ByteArray,
) {
    val src: NodeId by lazy { NodeId.fromSigningKey(srcKey) }
    val idHex: String by lazy { id.toHex() }
    val isPriority: Boolean get() = flags and PacketFlags.PRIORITY != 0
    val isFileChunk: Boolean get() = flags and PacketFlags.FILE_CHUNK != 0
    val isBroadcast: Boolean get() = dst.isBroadcast
    val encodedSize: Int get() = HEADER_SIZE + payload.size + Crypto.SIG_SIZE

    fun signedPortion(): ByteArray = signedPortion(type, flags, id, srcKey, dst, createdAt, expiresAt, payload)

    fun hasValidSignature(): Boolean = Crypto.verify(srcKey, signedPortion(), signature)

    /** The copy a relay sends onwards. */
    fun forwarded(): Packet = Packet(type, flags, ttl - 1, hops + 1, id, srcKey, dst, createdAt, expiresAt, payload, signature)

    fun encode(): ByteArray = ByteWriter(encodedSize + 8)
        .u8(VERSION).u8(type.code).u8(flags).u8(ttl).u8(hops)
        .raw(id).raw(srcKey).raw(dst.bytes).i64(createdAt).i64(expiresAt)
        .bytes(payload).raw(signature).toByteArray()

    /** Additional authenticated data that binds an encrypted payload to this packet's header. */
    fun payloadAad(): ByteArray = payloadAad(id, srcKey, dst)

    companion object {
        const val VERSION = 1
        const val ID_SIZE = 16
        const val MAX_TTL = 16
        const val MAX_HOPS = 32
        const val MAX_PAYLOAD = 64 * 1024
        const val MAX_LIFETIME_MS = 7L * 24 * 3600 * 1000
        const val MAX_CLOCK_SKEW_MS = 5L * 60 * 1000
        private const val HEADER_SIZE = 5 + ID_SIZE + 32 + NodeId.SIZE + 8 + 8 + 4

        fun payloadAad(id: ByteArray, srcKey: ByteArray, dst: NodeId) = "echostone/pkt/v1".toByteArray() + id + srcKey + dst.bytes

        fun signedPortion(
            type: PacketType, flags: Int, id: ByteArray, srcKey: ByteArray, dst: NodeId,
            createdAt: Long, expiresAt: Long, payload: ByteArray,
        ): ByteArray = ByteWriter(payload.size + 96)
            .raw("OGP1".toByteArray()).u8(type.code).u8(flags).raw(id).raw(srcKey).raw(dst.bytes)
            .i64(createdAt).i64(expiresAt).bytes(payload).toByteArray()

        fun newId(): ByteArray = Crypto.random(ID_SIZE)

        fun create(
            identity: LocalIdentity,
            type: PacketType,
            dst: NodeId,
            payload: ByteArray,
            ttl: Int,
            lifetimeMs: Long,
            now: Long,
            flags: Int = 0,
            id: ByteArray = newId(),
        ): Packet {
            require(payload.size <= MAX_PAYLOAD) { "payload too large: ${payload.size}" }
            require(ttl in 1..MAX_TTL) { "ttl out of range" }
            require(lifetimeMs in 1..MAX_LIFETIME_MS) { "lifetime out of range" }
            val srcKey = identity.public.signPub
            val expiresAt = now + lifetimeMs
            val sig = identity.sign(signedPortion(type, flags, id, srcKey, dst, now, expiresAt, payload))
            return Packet(type, flags, ttl, 0, id, srcKey, dst, now, expiresAt, payload, sig)
        }

        fun decode(bytes: ByteArray): Packet {
            val r = ByteReader(bytes)
            val version = r.u8()
            if (version != VERSION) throw MalformedDataException("unsupported packet version $version")
            val p = Packet(
                type = PacketType.of(r.u8()),
                flags = r.u8(),
                ttl = r.u8(),
                hops = r.u8(),
                id = r.raw(ID_SIZE),
                srcKey = r.raw(32),
                dst = NodeId.of(r.raw(NodeId.SIZE)),
                createdAt = r.i64(),
                expiresAt = r.i64(),
                payload = r.bytes(MAX_PAYLOAD),
                signature = r.raw(Crypto.SIG_SIZE),
            )
            r.expectEnd()
            return p
        }
    }
}

sealed class Validation {
    data object Ok : Validation()
    data class Rejected(val reason: String) : Validation()
}

object PacketValidator {
    fun validate(p: Packet, now: Long): Validation {
        if (p.ttl < 0 || p.ttl > Packet.MAX_TTL) return Validation.Rejected("ttl out of range")
        if (p.hops > Packet.MAX_HOPS) return Validation.Rejected("too many hops")
        if (p.expiresAt <= now) return Validation.Rejected("expired")
        if (p.createdAt > now + Packet.MAX_CLOCK_SKEW_MS) return Validation.Rejected("created in the future")
        if (p.expiresAt - p.createdAt > Packet.MAX_LIFETIME_MS || p.expiresAt <= p.createdAt) return Validation.Rejected("bad lifetime")
        when (p.type) {
            PacketType.ANNOUNCE, PacketType.SOS -> if (!p.isBroadcast) return Validation.Rejected("${p.type} must be broadcast")
            PacketType.DIRECT, PacketType.ACK -> if (p.isBroadcast) return Validation.Rejected("${p.type} must be unicast")
            PacketType.GROUP -> if (p.isBroadcast) return Validation.Rejected("group packet needs group id")
        }
        if (p.type == PacketType.ACK && p.payload.size != Packet.ID_SIZE) return Validation.Rejected("bad ack payload")
        if (!p.hasValidSignature()) return Validation.Rejected("bad signature")
        return Validation.Ok
    }
}
