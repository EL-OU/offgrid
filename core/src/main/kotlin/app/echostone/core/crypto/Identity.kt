package app.echostone.core.crypto

import app.echostone.core.util.ByteReader
import app.echostone.core.util.ByteWriter
import app.echostone.core.util.MalformedDataException
import app.echostone.core.util.hexToBytes
import app.echostone.core.util.toHex
import java.util.Base64

/** 128-bit node identifier = first 16 bytes of SHA-256(Ed25519 public key). */
@JvmInline
value class NodeId(val hex: String) : Comparable<NodeId> {
    init { require(hex.length == SIZE * 2) { "NodeId must be ${SIZE * 2} hex chars" } }

    val bytes: ByteArray get() = hex.hexToBytes()
    val short: String get() = hex.take(8)
    val isBroadcast: Boolean get() = this == BROADCAST

    override fun compareTo(other: NodeId): Int = hex.compareTo(other.hex)
    override fun toString(): String = hex

    companion object {
        const val SIZE = 16
        val BROADCAST = NodeId("0".repeat(SIZE * 2))
        fun of(bytes: ByteArray): NodeId {
            if (bytes.size != SIZE) throw MalformedDataException("NodeId must be $SIZE bytes")
            return NodeId(bytes.toHex())
        }
        fun fromSigningKey(signPub: ByteArray): NodeId = of(Crypto.sha256(signPub).copyOfRange(0, SIZE))
    }
}

/** Public part of a user's identity. The [binding] proves the X25519 key belongs to the Ed25519 key. */
class PublicIdentity(val signPub: ByteArray, val dhPub: ByteArray, val binding: ByteArray) {
    val nodeId: NodeId = NodeId.fromSigningKey(signPub)

    fun isValid(): Boolean =
        signPub.size == Crypto.KEY_SIZE && dhPub.size == Crypto.KEY_SIZE &&
            Crypto.verify(signPub, bindingMessage(dhPub), binding)

    fun encode(): ByteArray = ByteWriter(140).raw(signPub).raw(dhPub).raw(binding).toByteArray()

    /** Shareable text form, e.g. for copy/paste or QR: "echostone:<base64url>". */
    fun toContactCode(): String = PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(encode())

    override fun equals(other: Any?): Boolean =
        other is PublicIdentity && signPub.contentEquals(other.signPub) && dhPub.contentEquals(other.dhPub)

    override fun hashCode(): Int = signPub.contentHashCode() * 31 + dhPub.contentHashCode()
    override fun toString(): String = "PublicIdentity(${nodeId.short})"

    companion object {
        const val ENCODED_SIZE = 32 + 32 + 64
        private const val PREFIX = "echostone:"
        fun bindingMessage(dhPub: ByteArray) = "echostone/id/v1".toByteArray() + dhPub

        fun read(r: ByteReader): PublicIdentity = PublicIdentity(r.raw(32), r.raw(32), r.raw(64))

        fun decode(bytes: ByteArray): PublicIdentity {
            val r = ByteReader(bytes); val id = read(r); r.expectEnd(); return id
        }

        /** Parses and validates a contact code. Returns null if malformed or forged. */
        fun fromContactCode(code: String): PublicIdentity? = try {
            val trimmed = code.trim()
            if (!trimmed.startsWith(PREFIX)) null
            else decode(Base64.getUrlDecoder().decode(trimmed.removePrefix(PREFIX))).takeIf { it.isValid() }
        } catch (e: Exception) { null }
    }
}

/** A device's own identity including private keys. Never serialized to the network. */
class LocalIdentity(val signPriv: ByteArray, val dhPriv: ByteArray) {
    val public: PublicIdentity
    init {
        val signPub = Crypto.signingPublicKey(signPriv)
        val dhPub = Crypto.agreementPublicKey(dhPriv)
        public = PublicIdentity(signPub, dhPub, Crypto.sign(signPriv, PublicIdentity.bindingMessage(dhPub)))
    }
    val nodeId: NodeId get() = public.nodeId

    fun sign(message: ByteArray): ByteArray = Crypto.sign(signPriv, message)

    /** Private key material for wrapping by the platform keystore. */
    fun exportPrivate(): ByteArray = signPriv + dhPriv

    companion object {
        fun generate() = LocalIdentity(Crypto.newSigningKey(), Crypto.newAgreementKey())
        fun importPrivate(bytes: ByteArray): LocalIdentity {
            require(bytes.size == 64) { "bad private key blob" }
            return LocalIdentity(bytes.copyOfRange(0, 32), bytes.copyOfRange(32, 64))
        }
    }
}

object SafetyNumber {
    /** 40-digit number (8 groups of 5) identical on both devices; compare in person to verify. */
    fun compute(a: PublicIdentity, b: PublicIdentity): String {
        val (lo, hi) = if (a.nodeId <= b.nodeId) a to b else b to a
        val digest = Crypto.sha256("echostone/safety/v1".toByteArray(), lo.signPub, hi.signPub)
        return (0 until 8).joinToString(" ") { g ->
            var v = 0L
            for (i in 0 until 4) v = (v shl 8) or (digest[g * 4 + i].toLong() and 0xFF)
            (v % 100_000).toString().padStart(5, '0')
        }
    }
}
