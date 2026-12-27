package app.arsumind.android.core.security

import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Portable password-based authenticated encryption format for manual backups (.arsubak).
 * Format:
 *   MAGIC (8 bytes): "ARSUBAK1"
 *   VERSION (2 bytes): uint16 big-endian = 1
 *   KDF_ITERATIONS (4 bytes): uint32 big-endian (default 210_000)
 *   SALT (16 bytes): random salt
 *   IV (12 bytes): random AES-GCM nonce
 *   CIPHERTEXT + GCM_TAG (variable, 16-byte tag)
 *
 * The entire header (MAGIC..IV) is passed as GCM Associated Data (AAD) so any header tampering fails authentication.
 */
object BackupCrypto {
    private val MAGIC = "ARSUBAK1".toByteArray(StandardCharsets.US_ASCII)
    const val FORMAT_VERSION: Int = 1
    const val DEFAULT_ITERATIONS: Int = 210_000
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val KEY_BITS = 256
    private const val TAG_BITS = 128
    private const val HEADER_SIZE = 8 + 2 + 4 + SALT_BYTES + IV_BYTES

    private val random = SecureRandom()

    fun encrypt(
        plaintext: ByteArray,
        passphrase: String,
        iterations: Int = DEFAULT_ITERATIONS
    ): ByteArray {
        require(passphrase.length >= 8) { "Passphrase must be at least 8 characters" }
        require(iterations >= 10_000) { "KDF iterations too low" }

        val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { random.nextBytes(it) }
        val key = deriveKey(passphrase, salt, iterations)

        val header = ByteBuffer.allocate(HEADER_SIZE).apply {
            put(MAGIC)
            putShort(FORMAT_VERSION.toShort())
            putInt(iterations)
            put(salt)
            put(iv)
        }.array()

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(header)
        val ciphertext = cipher.doFinal(plaintext)

        return ByteArray(header.size + ciphertext.size).also { out ->
            System.arraycopy(header, 0, out, 0, header.size)
            System.arraycopy(ciphertext, 0, out, header.size, ciphertext.size)
        }
    }

    fun decrypt(container: ByteArray, passphrase: String): ByteArray {
        if (container.size <= HEADER_SIZE + 16) {
            throw SecurityException("Corrupted or truncated backup file")
        }
        val header = container.copyOfRange(0, HEADER_SIZE)
        val buf = ByteBuffer.wrap(header)
        val magic = ByteArray(MAGIC.size)
        buf.get(magic)
        if (!magic.contentEquals(MAGIC)) {
            throw SecurityException("Invalid backup format header")
        }
        val version = buf.short.toInt() and 0xFFFF
        if (version != FORMAT_VERSION) {
            throw SecurityException("Unsupported backup format version: $version")
        }
        val iterations = buf.int
        if (iterations < 10_000 || iterations > 2_000_000) {
            throw SecurityException("Invalid KDF parameter")
        }
        val salt = ByteArray(SALT_BYTES).also { buf.get(it) }
        val iv = ByteArray(IV_BYTES).also { buf.get(it) }
        val ciphertext = container.copyOfRange(HEADER_SIZE, container.size)

        val key = deriveKey(passphrase, salt, iterations)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(header)
        return try {
            cipher.doFinal(ciphertext)
        } catch (e: Exception) {
            throw SecurityException("Wrong passphrase or tampered backup", e)
        }
    }

    private fun deriveKey(passphrase: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val chars = passphrase.toCharArray()
        val spec = PBEKeySpec(chars, salt, iterations, KEY_BITS)
        return try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            val bytes = factory.generateSecret(spec).encoded
            SecretKeySpec(bytes, "AES")
        } finally {
            spec.clearPassword()
            chars.fill('\u0000')
        }
    }
}
