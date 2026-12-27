package app.arsumind.android.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Hardware-backed (when available) Android Keystore AES-256-GCM vault.
 * - Non-exportable wrapping key stays strictly inside AndroidKeyStore.
 * - Every secret encryption generates a fresh 12-byte GCM IV.
 * - Wraps the random 32-byte SQLCipher database passphrase.
 * - Never silently wipes data on Keystore invalidation; exposes [KeystoreHealthState].
 */
sealed interface KeystoreHealthState {
    data object Healthy : KeystoreHealthState
    data class CorruptedOrInvalidated(val reason: String) : KeystoreHealthState
}

class KeystoreVault(private val context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val random = SecureRandom()

    var healthState: KeystoreHealthState = KeystoreHealthState.Healthy
        private set

    private fun getOrCreateMasterKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    fun getOrCreateDatabasePassphrase(): ByteArray {
        val stored = prefs.getString(KEY_WRAPPED_DB_SECRET, null)
        if (stored != null) {
            return try {
                decryptBytes(stored)
            } catch (e: Exception) {
                healthState = KeystoreHealthState.CorruptedOrInvalidated(
                    "Unable to unwrap database key: ${e.javaClass.simpleName}"
                )
                throw IllegalStateException("Keystore database secret cannot be decrypted", e)
            }
        }
        val secret = ByteArray(32).also { random.nextBytes(it) }
        val wrapped = encryptBytes(secret)
        prefs.edit().putString(KEY_WRAPPED_DB_SECRET, wrapped).apply()
        return secret
    }

    fun storeSecret(refId: String, plaintext: String) {
        val encoded = encryptBytes(plaintext.toByteArray(Charsets.UTF_8))
        prefs.edit().putString("$SECRET_PREFIX$refId", encoded).apply()
    }

    fun readSecret(refId: String): String? {
        val encoded = prefs.getString("$SECRET_PREFIX$refId", null) ?: return null
        return try {
            String(decryptBytes(encoded), Charsets.UTF_8)
        } catch (e: Exception) {
            healthState = KeystoreHealthState.CorruptedOrInvalidated(
                "Secret decryption failed: ${e.javaClass.simpleName}"
            )
            null
        }
    }

    fun deleteSecret(refId: String) {
        prefs.edit().remove("$SECRET_PREFIX$refId").apply()
    }

    fun encryptBytes(plain: ByteArray): String {
        val key = getOrCreateMasterKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plain)
        val packed = ByteArray(1 + iv.size + ciphertext.size)
        packed[0] = iv.size.toByte()
        System.arraycopy(iv, 0, packed, 1, iv.size)
        System.arraycopy(ciphertext, 0, packed, 1 + iv.size, ciphertext.size)
        return Base64.encodeToString(packed, Base64.NO_WRAP)
    }

    fun decryptBytes(encoded: String): ByteArray {
        val packed = Base64.decode(encoded, Base64.NO_WRAP)
        val ivLen = packed[0].toInt() and 0xFF
        require(ivLen in 12..16 && packed.size > 1 + ivLen + 16) { "Invalid sealed payload" }
        val iv = packed.copyOfRange(1, 1 + ivLen)
        val ciphertext = packed.copyOfRange(1 + ivLen, packed.size)
        val key = getOrCreateMasterKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        return cipher.doFinal(ciphertext)
    }

    /**
     * Explicit user-confirmed vault reset after Keystore invalidation.
     */
    fun resetVaultExplicitly() {
        prefs.edit().clear().apply()
        runCatching {
            val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            if (ks.containsAlias(KEY_ALIAS)) {
                ks.deleteEntry(KEY_ALIAS)
            }
        }
        healthState = KeystoreHealthState.Healthy
    }

    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "arsu_mind_master_wrap_v1"
        private const val PREFS_NAME = "arsu_mind_vault_sealed"
        private const val KEY_WRAPPED_DB_SECRET = "wrapped_db_secret"
        private const val SECRET_PREFIX = "cred_"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
