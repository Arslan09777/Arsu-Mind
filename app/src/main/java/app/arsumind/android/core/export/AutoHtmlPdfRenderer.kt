package app.arsumind.android.core.export

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.WebView
import android.webkit.WebViewClient
import app.arsumind.android.data.ArsuRepository
import app.arsumind.android.data.GeneratedFileEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.coroutines.resume

data class AutoPdfResult(
    val entity: GeneratedFileEntity,
    val pageCount: Int
)

/**
 * Automatic, silent HTML/CSS → real multi-page .pdf renderer.
 * - Zero Android Print dialog.
 * - Zero manual copy-paste into external compilers.
 * - Zero Termux / zero external dependencies.
 * - Strict sandbox: javaScriptEnabled = false, allowFileAccess = false, HTML sanitized.
 * - Renders offscreen in WebView (preserving colors, gradients, CSS tables, SVG charts, Hindi/English fonts)
 *   and slices cleanly into A4/Letter pages written directly via Android's public PdfDocument API.
 */
object AutoHtmlPdfRenderer {

    private const val A4_WIDTH_PT = 595
    private const val A4_HEIGHT_PT = 842
    private const val LETTER_WIDTH_PT = 612
    private const val LETTER_HEIGHT_PT = 792
    private const val MAX_PAGES = 40

    suspend fun convertAndSave(
        context: Context,
        db: app.arsumind.android.data.ArsuDatabase?,
        title: String,
        html: String,
        pageSize: DocPageSize = DocPageSize.A4,
        orientation: DocOrientation = DocOrientation.PORTRAIT,
        chatId: String? = null,
        messageId: String? = null
    ): Result<AutoPdfResult> {
        val safeHtml = HtmlDocumentRenderer.sanitizeHtml(html)
        val baseW = if (pageSize == DocPageSize.LETTER) LETTER_WIDTH_PT else A4_WIDTH_PT
        val baseH = if (pageSize == DocPageSize.LETTER) LETTER_HEIGHT_PT else A4_HEIGHT_PT
        val pageW = if (orientation == DocOrientation.LANDSCAPE) baseH else baseW
        val pageH = if (orientation == DocOrientation.LANDSCAPE) baseW else baseH

        val renderResult = renderHtmlToTempPdf(context, safeHtml, pageW, pageH)
        return renderResult.fold(
            onFailure = { Result.failure(it) },
            onSuccess = { (tempFile, pageCount) ->
                withContext(Dispatchers.IO) {
                    runCatching {
                        val dir = File(context.filesDir, "arsu_files").apply { mkdirs() }
                        val safeName = title.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                            .trim('_')
                            .ifBlank { "ARSU_Document" }
                            .take(48)
                        val dest = File(dir, "${safeName}_${System.currentTimeMillis()}.pdf")
                        tempFile.copyTo(dest, overwrite = true)
                        tempFile.delete()

                        val now = System.currentTimeMillis()
                        val entity = GeneratedFileEntity(
                            id = "file_${UUID.randomUUID().toString().take(8)}",
                            chatId = chatId,
                            messageId = messageId,
                            version = 1,
                            name = "$safeName.pdf",
                            category = "PDF",
                            mimeType = "application/pdf",
                            filePath = dest.absolutePath,
                            sizeBytes = dest.length(),
                            createdAtMillis = now,
                            updatedAtMillis = now
                        )
                        db?.generatedFileDao()?.upsert(entity)
                        AutoPdfResult(entity = entity, pageCount = pageCount)
                    }
                }
            }
        )
    }

    private suspend fun renderHtmlToTempPdf(
        context: Context,
        sanitizedHtml: String,
        pageWidthPt: Int,
        pageHeightPt: Int
    ): Result<Pair<File, Int>> = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { cont ->
            val handler = Handler(Looper.getMainLooper())
            var finished = false
            var webView: WebView? = null

            fun finishOnce(result: Result<Pair<File, Int>>) {
                if (finished) return
                finished = true
                runCatching { webView?.stopLoading() }
                runCatching { webView?.destroy() }
                webView = null
                if (cont.isActive) cont.resume(result)
            }

            // Safety timeout so an unusual HTML snippet never hangs a coroutine forever
            val timeoutRunnable = Runnable {
                finishOnce(Result.failure(IllegalStateException("PDF rendering timed out.")))
            }
            handler.postDelayed(timeoutRunnable, 15_000L)

            cont.invokeOnCancellation {
                handler.removeCallbacks(timeoutRunnable)
                handler.post {
                    runCatching { webView?.stopLoading() }
                    runCatching { webView?.destroy() }
                    webView = null
                }
            }

            try {
                // Ensure WebView draws full offscreen height, not just the viewport
                runCatching { WebView.enableSlowWholeDocumentDraw() }

                val wv = WebView(context.applicationContext).apply {
                    settings.javaScriptEnabled = false
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.loadWithOverviewMode = true
                    settings.useWideViewPort = true
                    setBackgroundColor(Color.WHITE)
                }
                webView = wv

                // Render at 2x resolution for crisp typography, Hindi glyphs, tables & SVG charts
                val renderScale = 2
                val viewWidthPx = pageWidthPt * renderScale
                val pageHeightPx = pageHeightPt * renderScale

                wv.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String?) {
                        // Give Chromium layout pass a brief moment after DOM load to compute exact height
                        handler.postDelayed({
                            if (finished) return@postDelayed
                            handler.removeCallbacks(timeoutRunnable)
                            try {
                                view.measure(
                                    View.MeasureSpec.makeMeasureSpec(viewWidthPx, View.MeasureSpec.EXACTLY),
                                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
                                )
                                val contentHeightPx = view.measuredHeight.coerceAtLeast(pageHeightPx)
                                view.layout(0, 0, viewWidthPx, contentHeightPx)

                                val totalPages = ((contentHeightPx + pageHeightPx - 1) / pageHeightPx)
                                    .coerceIn(1, MAX_PAGES)

                                val pdf = PdfDocument()
                                val outFile = File.createTempFile("arsu_auto_", ".pdf", context.cacheDir)
                                try {
                                    for (pageIndex in 0 until totalPages) {
                                        val info = PdfDocument.PageInfo.Builder(pageWidthPt, pageHeightPt, pageIndex + 1).create()
                                        val page = pdf.startPage(info)
                                        try {
                                            val canvas: Canvas = page.canvas
                                            canvas.drawColor(Color.WHITE)
                                            canvas.save()
                                            val invScale = 1f / renderScale.toFloat()
                                            canvas.scale(invScale, invScale)
                                            canvas.translate(0f, -(pageIndex * pageHeightPx).toFloat())
                                            view.draw(canvas)
                                            canvas.restore()
                                        } finally {
                                            pdf.finishPage(page)
                                        }
                                    }
                                    FileOutputStream(outFile).use { fos -> pdf.writeTo(fos) }
                                } finally {
                                    pdf.close()
                                }
                                finishOnce(Result.success(outFile to totalPages))
                            } catch (e: Exception) {
                                finishOnce(Result.failure(e))
                            }
                        }, 350L)
                    }
                }

                wv.measure(
                    View.MeasureSpec.makeMeasureSpec(viewWidthPx, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(pageHeightPx, View.MeasureSpec.EXACTLY)
                )
                wv.layout(0, 0, viewWidthPx, pageHeightPx)
                wv.loadDataWithBaseURL("about:blank", sanitizedHtml, "text/html", "UTF-8", null)
            } catch (e: Exception) {
                handler.removeCallbacks(timeoutRunnable)
                finishOnce(Result.failure(e))
            }
        }
    }
}
