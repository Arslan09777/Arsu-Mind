package app.arsumind.android.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import app.arsumind.android.core.security.KeystoreVault
import app.arsumind.android.domain.ChatAttachmentInput
import app.arsumind.android.domain.Constants
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

/**
 * Private encrypted attachment store backed by [KeystoreVault].
 * - Resizes oversized images cleanly on-device before encrypting & storing.
 * - Supports temporary-chat ephemeral files that are deleted immediately on exit/clear.
 * - Cleans up orphaned files not referenced in Room.
 */
class AttachmentStore(
    private val context: Context,
    private val vault: KeystoreVault
) {
    private val storeDir by lazy { File(context.filesDir, "attachments_enc").apply { mkdirs() } }
    private val tempDir by lazy { File(context.cacheDir, "temp_attachments").apply { mkdirs() } }
    val cameraDir by lazy { File(context.cacheDir, "camera_tmp").apply { mkdirs() } }

    fun importAndEncryptImage(uri: Uri, temporary: Boolean): Result<ChatAttachmentInput> {
        return runCatching {
            val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("Unable to read selected image")
            val (processed, width, height, mime) = downscaleIfNeeded(rawBytes)
            if (processed.size > Constants.MAX_IMAGE_BYTES) {
                error("IMAGE_TOO_LARGE")
            }
            val id = UUID.randomUUID().toString()
            val ref = "${if (temporary) "tmp_" else "att_"}$id.enc"
            val dir = if (temporary) tempDir else storeDir
            val file = File(dir, ref)
            val sealed = vault.encryptBytes(processed)
            file.writeText(sealed, Charsets.UTF_8)

            val estTokens = ((width.coerceAtLeast(512) * height.coerceAtLeast(512)) / (750 * 750) * 170)
                .coerceIn(258, 1600)
            ChatAttachmentInput(
                id = id,
                privateRef = ref,
                mimeType = mime,
                sizeBytes = processed.size.toLong(),
                estimatedTokens = estTokens,
                width = width,
                height = height
            )
        }
    }

    fun readDecryptedBytes(ref: String): ByteArray? {
        val file = resolveFile(ref) ?: return null
        if (!file.exists()) return null
        return runCatching {
            val sealed = file.readText(Charsets.UTF_8)
            vault.decryptBytes(sealed)
        }.getOrNull()
    }

    fun readBase64ForBackup(ref: String): String? =
        readDecryptedBytes(ref)?.let { Base64.encodeToString(it, Base64.NO_WRAP) }

    fun restoreFromBackup(ref: String, base64Plain: String) {
        val file = resolveFile(ref) ?: throw IllegalArgumentException("Invalid attachment reference")
        require(!file.name.startsWith("tmp_")) { "Temporary attachments cannot be restored" }
        val plain = Base64.decode(base64Plain, Base64.NO_WRAP)
        val sealed = vault.encryptBytes(plain)
        file.writeText(sealed, Charsets.UTF_8)
    }

    fun deleteRef(ref: String) {
        resolveFile(ref)?.delete()
    }

    fun clearTempAttachments(olderThanMillis: Long? = null) {
        val cutoff = olderThanMillis?.let { System.currentTimeMillis() - it }
        tempDir.listFiles()?.forEach { f ->
            if (cutoff == null || f.lastModified() < cutoff) f.delete()
        }
        cameraDir.listFiles()?.forEach { f ->
            if (cutoff == null || f.lastModified() < cutoff) f.delete()
        }
    }

    fun cleanupOrphans(validRefs: Set<String>): Int {
        var removed = 0
        storeDir.listFiles()?.forEach { f ->
            if (f.name !in validRefs) {
                if (f.delete()) removed++
            }
        }
        return removed
    }

    fun totalEncryptedBytes(): Long =
        (storeDir.listFiles()?.sumOf { it.length() } ?: 0L) +
            (tempDir.listFiles()?.sumOf { it.length() } ?: 0L)

    private fun resolveFile(ref: String): File? {
        // Strict filename sanitization to prevent path traversal
        val safeName = File(ref).name
        if (safeName != ref || safeName.isBlank()) return null
        return if (safeName.startsWith("tmp_")) File(tempDir, safeName) else File(storeDir, safeName)
    }

    private data class ProcessedImage(
        val bytes: ByteArray,
        val width: Int,
        val height: Int,
        val mime: String
    )

    private fun downscaleIfNeeded(raw: ByteArray): ProcessedImage {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(raw, 0, raw.size, opts)
        val maxDim = 1600
        var sample = 1
        while (opts.outWidth / sample > maxDim || opts.outHeight / sample > maxDim) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size, decodeOpts)
            ?: return ProcessedImage(raw, opts.outWidth, opts.outHeight, "image/jpeg")

        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 86, out)
        val w = bmp.width
        val h = bmp.height
        bmp.recycle()
        return ProcessedImage(out.toByteArray(), w, h, "image/jpeg")
    }
}
