package app.arsumind.android.core.export

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

data class PdfVerificationResult(
    val isValid: Boolean,
    val pageCount: Int,
    val hasVisibleContent: Boolean,
    val previewPngBytes: ByteArray? = null,
    val issue: String = ""
)

/**
 * Uses Android's built-in PdfRenderer to inspect generated PDFs safely off the main thread.
 * Renders a downsampled thumbnail of page 1 to check for blank output and support Vision self-repair.
 */
object PdfVisualVerifier {

    suspend fun verify(file: File, maxPreviewWidth: Int = 720): PdfVerificationResult = withContext(Dispatchers.IO) {
        if (!file.exists() || file.length() < 100L) {
            return@withContext PdfVerificationResult(false, 0, false, null, "PDF file is missing or empty.")
        }
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        var bitmap: Bitmap? = null
        try {
            pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(pfd)
            val count = renderer.pageCount
            if (count <= 0) {
                return@withContext PdfVerificationResult(false, 0, false, null, "PDF has zero pages.")
            }
            val page = renderer.openPage(0)
            try {
                val scale = (maxPreviewWidth.toFloat() / page.width.coerceAtLeast(1)).coerceIn(0.25f, 1.5f)
                val w = (page.width * scale).toInt().coerceAtLeast(1)
                val h = (page.height * scale).toInt().coerceAtLeast(1)
                bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                val visible = hasNonUniformPixels(bitmap)
                val png = ByteArrayOutputStream().use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 85, out)
                    out.toByteArray()
                }
                PdfVerificationResult(
                    isValid = visible,
                    pageCount = count,
                    hasVisibleContent = visible,
                    previewPngBytes = png,
                    issue = if (visible) "" else "First page appears completely blank."
                )
            } finally {
                page.close()
            }
        } catch (e: Exception) {
            PdfVerificationResult(false, 0, false, null, "Could not render PDF: ${e.message ?: "invalid format"}")
        } finally {
            bitmap?.recycle()
            runCatching { renderer?.close() }
            runCatching { pfd?.close() }
        }
    }

    private fun hasNonUniformPixels(bmp: Bitmap): Boolean {
        val base = bmp.getPixel(0, 0)
        val stepX = (bmp.width / 20).coerceAtLeast(1)
        val stepY = (bmp.height / 20).coerceAtLeast(1)
        var diffCount = 0
        var y = 0
        while (y < bmp.height) {
            var x = 0
            while (x < bmp.width) {
                if (bmp.getPixel(x, y) != base) {
                    diffCount++
                    if (diffCount >= 12) return true
                }
                x += stepX
            }
            y += stepY
        }
        return false
    }
}
