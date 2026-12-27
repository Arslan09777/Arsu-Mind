package app.arsumind.android.core.export

import android.content.Context
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebView
import android.webkit.WebViewClient
import app.arsumind.android.data.ArsuRepository
import app.arsumind.android.data.GeneratedFileEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Exports dynamic HTML/CSS documents produced by HtmlDocumentRenderer:
 * 1. Via Android's native WebView PrintManager ("Save as PDF") for pixel-perfect CSS Grid,
 *    Flexbox, gradients, custom fonts, SVG charts, and Hindi/English Unicode shaping.
 * 2. Saves portable styled .html artifacts inside ARSU Files for offline viewing & re-editing.
 */
object WebViewPdfExporter {

    private var retainedWebView: WebView? = null

    /** Opens Android's native Print / Save-as-PDF dialog backed by WebView. Must run on Main thread. */
    fun launchPrintToPdf(
        context: Context,
        spec: DocumentDesignSpec,
        bodyContent: String,
        isRawHtml: Boolean = false,
        onError: (String) -> Unit = {}
    ) {
        try {
            val html = HtmlDocumentRenderer.render(spec, bodyContent, isRawHtml)
            val webView = WebView(context).apply {
                settings.javaScriptEnabled = false // Strict sandbox: zero arbitrary JS execution
                settings.allowFileAccess = false
                settings.allowContentAccess = false
            }
            retainedWebView = webView
            webView.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String?) {
                    val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                    if (printManager == null) {
                        onError("Print service unavailable on this device.")
                        retainedWebView = null
                        return
                    }
                    val jobName = spec.title.replace(Regex("[^a-zA-Z0-9._ -]"), "_").ifBlank { "ARSU_Document" }
                    val mediaSize = if (spec.pageSize == DocPageSize.LETTER) {
                        PrintAttributes.MediaSize.NA_LETTER
                    } else {
                        PrintAttributes.MediaSize.ISO_A4
                    }
                    val oriented = if (spec.orientation == DocOrientation.LANDSCAPE) {
                        mediaSize.asLandscape()
                    } else {
                        mediaSize.asPortrait()
                    }
                    val attrs = PrintAttributes.Builder()
                        .setMediaSize(oriented)
                        .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
                        .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                        .build()
                    val adapter = view.createPrintDocumentAdapter(jobName)
                    printManager.print(jobName, adapter, attrs)
                }
            }
            webView.loadDataWithBaseURL("about:blank", html, "text/html", "UTF-8", null)
        } catch (e: Exception) {
            onError(e.message ?: "Failed to prepare Designer PDF.")
        }
    }

    /** Persists a styled portable .html document inside filesDir/arsu_files and Room generated_files. */
    suspend fun saveHtmlArtifact(
        context: Context,
        repo: ArsuRepository?,
        spec: DocumentDesignSpec,
        bodyContent: String,
        isRawHtml: Boolean = false
    ): Result<GeneratedFileEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val html = HtmlDocumentRenderer.render(spec, bodyContent, isRawHtml)
            val dir = File(context.filesDir, "arsu_files").apply { mkdirs() }
            val safe = spec.title.replace(Regex("[^a-zA-Z0-9._-]"), "_").trim('_').ifBlank { "ARSU_Document" }.take(40)
            val file = File(dir, "${safe}_${System.currentTimeMillis()}.html")
            file.writeText(html, Charsets.UTF_8)
            val now = System.currentTimeMillis()
            val entity = GeneratedFileEntity(
                id = "file_${UUID.randomUUID().toString().take(8)}",
                name = "${safe}.html",
                category = "DOCUMENT",
                mimeType = "text/html",
                filePath = file.absolutePath,
                sizeBytes = file.length(),
                version = 1,
                createdAtMillis = now,
                updatedAtMillis = now
            )
            repo?.db?.generatedFileDao()?.upsert(entity)
            entity
        }
    }
}
