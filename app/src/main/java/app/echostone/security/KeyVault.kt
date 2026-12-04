package app.echostone.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import app.echostone.core.crypto.Crypto
import app.echostone.core.crypto.LocalIdentity
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Protects secrets at rest with a non-exportable AES-256-GCM key held in the Android Keystore
 * (hardware-backed / StrongBox where the phone supports it).
 *
 * Stored (wrapped) secrets:
 *  - the identity private keys (Ed25519 + X25519)
 *  - the SQLCipher database passphrase
 */
class KeyVault(context: Context) {
    private val prefs = context.getSharedPreferences("echostone_vault", Context.MODE_PRIVATE)

    private fun masterKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        gen.init(spec)
        return gen.generateKey()
    }

    private fun wrap(plain: ByteArray): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, masterKey())
        val out = c.iv + c.doFinal(plain)
        return Base64.encodeToString(out, Base64.NO_WRAP)
    }

    private fun unwrap(stored: String): ByteArray {
        val all = Base64.decode(stored, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, masterKey(), GCMParameterSpec(128, all, 0, 12))
        return c.doFinal(all, 12, all.size - 12)
    }

    @Synchronized
    fun loadOrCreateIdentity(): LocalIdentity {
        prefs.getString(K_IDENTITY, null)?.let { return LocalIdentity.importPrivate(unwrap(it)) }
        val id = LocalIdentity.generate()
        prefs.edit().putString(K_IDENTITY, wrap(id.exportPrivate())).commit()
        return id
    }

    @Synchronized
    fun databasePassphrase(): ByteArray {
        prefs.getString(K_DB, null)?.let { return unwrap(it) }
        val pass = Crypto.random(32)
        prefs.edit().putString(K_DB, wrap(pass)).commit()
        return pass
    }

    /** Irreversibly destroys the identity and the database key ("panic wipe"). */
    fun destroyAll() {
        prefs.edit().clear().commit()
        runCatching { KeyStore.getInstance(KEYSTORE).apply { load(null) }.deleteEntry(ALIAS) }
    }

    companion object {
        private const val KEYSTORE = "AndroidKeyStore"
        private const val ALIAS = "echostone_master_v1"
        private const val K_IDENTITY = "identity"
        private const val K_DB = "db"
    }
}
