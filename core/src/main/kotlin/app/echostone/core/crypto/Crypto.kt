package app.echostone.core.crypto

import org.bouncycastle.crypto.agreement.X25519Agreement
import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.generators.HKDFBytesGenerator
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import org.bouncycastle.crypto.params.HKDFParameters
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters
import org.bouncycastle.crypto.params.X25519PublicKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class CryptoException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * All cryptographic primitives used by Echo Stone.
 *  - Ed25519 signatures (BouncyCastle lightweight API)
 *  - X25519 key agreement (BouncyCastle)
 *  - HKDF-SHA256 (BouncyCastle)
 *  - AES-256-GCM (platform JCA; available on every Android version and JVM)
 */
object Crypto {
    const val KEY_SIZE = 32
    const val SIG_SIZE = 64
    const val NONCE_SIZE = 12
    const val TAG_SIZE = 16

    private val rng = SecureRandom()

    fun random(n: Int): ByteArray = ByteArray(n).also { rng.nextBytes(it) }

    fun sha256(vararg parts: ByteArray): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        parts.forEach { md.update(it) }
        return md.digest()
    }

    fun hkdf(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
        val gen = HKDFBytesGenerator(SHA256Digest())
        gen.init(HKDFParameters(ikm, salt, info))
        return ByteArray(length).also { gen.generateBytes(it, 0, length) }
    }

    // ---- Ed25519 ----
    fun newSigningKey(): ByteArray = Ed25519PrivateKeyParameters(rng).encoded
    fun signingPublicKey(priv: ByteArray): ByteArray = Ed25519PrivateKeyParameters(priv, 0).generatePublicKey().encoded

    fun sign(priv: ByteArray, message: ByteArray): ByteArray {
        val s = Ed25519Signer()
        s.init(true, Ed25519PrivateKeyParameters(priv, 0))
        s.update(message, 0, message.size)
        return s.generateSignature()
    }

    fun verify(pub: ByteArray, message: ByteArray, signature: ByteArray): Boolean {
        if (pub.size != KEY_SIZE || signature.size != SIG_SIZE) return false
        return try {
            val s = Ed25519Signer()
            s.init(false, Ed25519PublicKeyParameters(pub, 0))
            s.update(message, 0, message.size)
            s.verifySignature(signature)
        } catch (e: Exception) {
            false
        }
    }

    // ---- X25519 ----
    fun newAgreementKey(): ByteArray = X25519PrivateKeyParameters(rng).encoded
    fun agreementPublicKey(priv: ByteArray): ByteArray = X25519PrivateKeyParameters(priv, 0).generatePublicKey().encoded

    fun x25519(priv: ByteArray, peerPub: ByteArray): ByteArray {
        if (peerPub.size != KEY_SIZE) throw CryptoException("bad X25519 public key length")
        try {
            val a = X25519Agreement()
            a.init(X25519PrivateKeyParameters(priv, 0))
            val out = ByteArray(a.agreementSize)
            a.calculateAgreement(X25519PublicKeyParameters(peerPub, 0), out, 0)
            if (out.all { it == 0.toByte() }) throw CryptoException("low-order X25519 point")
            return out
        } catch (e: CryptoException) {
            throw e
        } catch (e: Exception) {
            throw CryptoException("X25519 agreement failed", e)
        }
    }

    // ---- AES-256-GCM ----
    fun aesGcmEncrypt(key: ByteArray, nonce: ByteArray, plaintext: ByteArray, aad: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_SIZE * 8, nonce))
        c.updateAAD(aad)
        return c.doFinal(plaintext)
    }

    fun aesGcmDecrypt(key: ByteArray, nonce: ByteArray, ciphertext: ByteArray, aad: ByteArray): ByteArray {
        try {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_SIZE * 8, nonce))
            c.updateAAD(aad)
            return c.doFinal(ciphertext)
        } catch (e: Exception) {
            throw CryptoException("authentication failed", e)
        }
    }

    // ---- Sealed box (anonymous-sender public-key encryption) ----
    private val SEAL_INFO = "echostone/seal/v1".toByteArray()

    /** Encrypts [plaintext] so only the holder of the private key for [recipientDhPub] can read it. */
    fun seal(recipientDhPub: ByteArray, plaintext: ByteArray, aad: ByteArray): ByteArray {
        val eph = newAgreementKey()
        val ephPub = agreementPublicKey(eph)
        val key = hkdf(x25519(eph, recipientDhPub), ephPub + recipientDhPub, SEAL_INFO, KEY_SIZE)
        val nonce = random(NONCE_SIZE)
        return ephPub + nonce + aesGcmEncrypt(key, nonce, plaintext, aad)
    }

    fun open(myDhPriv: ByteArray, sealed: ByteArray, aad: ByteArray): ByteArray {
        if (sealed.size < KEY_SIZE + NONCE_SIZE + TAG_SIZE) throw CryptoException("sealed box too short")
        val ephPub = sealed.copyOfRange(0, KEY_SIZE)
        val nonce = sealed.copyOfRange(KEY_SIZE, KEY_SIZE + NONCE_SIZE)
        val ct = sealed.copyOfRange(KEY_SIZE + NONCE_SIZE, sealed.size)
        val myPub = agreementPublicKey(myDhPriv)
        val key = hkdf(x25519(myDhPriv, ephPub), ephPub + myPub, SEAL_INFO, KEY_SIZE)
        return aesGcmDecrypt(key, nonce, ct, aad)
    }

    // ---- Symmetric box (group messages, local key wrapping) ----
    fun secretBoxSeal(key: ByteArray, plaintext: ByteArray, aad: ByteArray): ByteArray {
        val nonce = random(NONCE_SIZE)
        return nonce + aesGcmEncrypt(key, nonce, plaintext, aad)
    }

    fun secretBoxOpen(key: ByteArray, box: ByteArray, aad: ByteArray): ByteArray {
        if (box.size < NONCE_SIZE + TAG_SIZE) throw CryptoException("box too short")
        return aesGcmDecrypt(key, box.copyOfRange(0, NONCE_SIZE), box.copyOfRange(NONCE_SIZE, box.size), aad)
    }
}
