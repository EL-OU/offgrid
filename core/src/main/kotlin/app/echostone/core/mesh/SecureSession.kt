package app.echostone.core.mesh

import app.echostone.core.crypto.Crypto
import app.echostone.core.crypto.CryptoException
import app.echostone.core.crypto.LocalIdentity
import app.echostone.core.crypto.PublicIdentity
import app.echostone.core.util.ByteReader
import app.echostone.core.util.ByteWriter
import app.echostone.core.util.constantTimeEquals
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import java.io.IOException

class HandshakeException(message: String, cause: Throwable? = null) : IOException(message, cause)

/** Signed handshake hello: binds a fresh ephemeral X25519 key to a long-term identity. */
class Hello(val identity: PublicIdentity, val ephPub: ByteArray, val nonce: ByteArray, val signature: ByteArray) {
    fun encode(): ByteArray = ByteWriter(260).raw(MAGIC).u8(VERSION).raw(identity.encode()).raw(ephPub).raw(nonce).raw(signature).toByteArray()

    fun isValid(): Boolean = identity.isValid() && Crypto.verify(identity.signPub, signedPart(ephPub, nonce), signature)

    companion object {
        private val MAGIC = "OGH1".toByteArray()
        const val VERSION = 1
        fun signedPart(ephPub: ByteArray, nonce: ByteArray) = "echostone/hello/v1".toByteArray() + ephPub + nonce

        fun create(me: LocalIdentity, ephPub: ByteArray): Hello {
            val nonce = Crypto.random(16)
            return Hello(me.public, ephPub, nonce, me.sign(signedPart(ephPub, nonce)))
        }

        fun decode(bytes: ByteArray): Hello {
            val r = ByteReader(bytes)
            if (!r.raw(4).contentEquals(MAGIC)) throw HandshakeException("not an Echo Stone peer")
            val v = r.u8()
            if (v != VERSION) throw HandshakeException("unsupported protocol version $v")
            val h = Hello(PublicIdentity.read(r), r.raw(32), r.raw(16), r.raw(64))
            r.expectEnd()
            return h
        }
    }
}

/**
 * An authenticated, encrypted, replay-protected channel to one neighbour.
 * Created by [SecureSession.establish].
 */
class SecureChannel internal constructor(
    val link: FrameLink,
    val peer: PublicIdentity,
    private val sendKey: ByteArray,
    private val recvKey: ByteArray,
    val transcriptHash: ByteArray,
) {
    private val sendLock = Mutex()
    private var sendCounter = 0L
    private var lastRecvCounter = -1L

    suspend fun send(plaintext: ByteArray) {
        sendLock.withLock {
            val counter = sendCounter++
            val header = ByteWriter(8).i64(counter).toByteArray()
            val ct = Crypto.aesGcmEncrypt(sendKey, nonceFor(counter), plaintext, header)
            link.send(header + ct)
        }
    }

    /** Receives and decrypts the next frame. Rejects tampered, replayed or reordered frames. */
    suspend fun receive(): ByteArray {
        val frame = link.receive()
        if (frame.size < 8 + Crypto.TAG_SIZE) throw IOException("short secure frame")
        val counter = ByteReader(frame.copyOfRange(0, 8)).i64()
        if (counter <= lastRecvCounter) throw IOException("replayed or reordered frame ($counter <= $lastRecvCounter)")
        val pt = try {
            Crypto.aesGcmDecrypt(recvKey, nonceFor(counter), frame.copyOfRange(8, frame.size), frame.copyOfRange(0, 8))
        } catch (e: CryptoException) {
            throw IOException("frame authentication failed", e)
        }
        lastRecvCounter = counter
        return pt
    }

    private fun nonceFor(counter: Long): ByteArray = ByteWriter(12).i32(0).i64(counter).toByteArray()
}

object SecureSession {
    private val INFO = "echostone/link/v1".toByteArray()
    private val CONFIRM = "echostone/confirm/v1".toByteArray()

    /**
     * Mutual authentication + key agreement (both sides run the same code).
     * After this returns, both parties proved possession of their long-term signing key
     * (signature over a fresh ephemeral key) and of the derived session keys (CONFIRM).
     */
    suspend fun establish(link: FrameLink, me: LocalIdentity, timeoutMs: Long = 15_000): SecureChannel =
        withTimeout(timeoutMs) {
            val eph = Crypto.newAgreementKey()
            val myHello = Hello.create(me, Crypto.agreementPublicKey(eph))
            val myHelloBytes = myHello.encode()
            link.send(myHelloBytes)

            val peerHelloBytes = link.receive()
            val peerHello = try { Hello.decode(peerHelloBytes) } catch (e: Exception) {
                throw HandshakeException("malformed hello", e)
            }
            if (!peerHello.isValid()) throw HandshakeException("invalid hello signature")
            if (peerHello.identity.nodeId == me.nodeId) throw HandshakeException("connected to self")

            val iAmLow = me.nodeId < peerHello.identity.nodeId
            val transcript = if (iAmLow) Crypto.sha256(myHelloBytes, peerHelloBytes) else Crypto.sha256(peerHelloBytes, myHelloBytes)
            val okm = Crypto.hkdf(Crypto.x25519(eph, peerHello.ephPub), transcript, INFO, 64)
            val k1 = okm.copyOfRange(0, 32); val k2 = okm.copyOfRange(32, 64)
            val channel = SecureChannel(
                link, peerHello.identity,
                sendKey = if (iAmLow) k1 else k2,
                recvKey = if (iAmLow) k2 else k1,
                transcriptHash = transcript,
            )
            channel.send(CONFIRM + transcript)
            val confirm = channel.receive()
            if (!constantTimeEquals(confirm, CONFIRM + transcript)) throw HandshakeException("key confirmation failed")
            channel
        }
}
