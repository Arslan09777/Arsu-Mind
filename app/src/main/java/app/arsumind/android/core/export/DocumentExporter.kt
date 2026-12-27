package app.arsumind.android.core.export

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Pure on-device PDF and Excel-compatible CSV (.csv with UTF-8 BOM) exporter.
 * Uses Android's built-in PdfDocument API and FileProvider `share_tmp/` path.
 * Never performs network requests or leaves files outside app cache.
 */
object DocumentExporter {

    /**
     * Detects and parses all Markdown tables in [markdown] into lists of rows (each row a list of cell strings).
     */
    fun extractMarkdownTables(markdown: String): List<List<List<String>>> =
        DocumentLayout.parse(markdown).filterIsInstance<DocumentLayout.Table>().map { it.rows }

    fun hasMarkdownTable(markdown: String): Boolean = extractMarkdownTables(markdown).isNotEmpty()

    /**
     * Converts tabular rows (or fallback plain-text lines) into RFC-4180 CSV with UTF-8 BOM
     * so Microsoft Excel & Google Sheets open Hindi/Hinglish/₹ characters properly.
     */
    fun toExcelCsv(markdown: String): String {
        val tables = extractMarkdownTables(markdown)
        val rows: List<List<String>> = if (tables.isNotEmpty()) {
            val combined = mutableListOf<List<String>>()
            tables.forEachIndexed { idx, table ->
                if (idx > 0) combined.add(listOf(""))
                combined.addAll(table)
            }
            combined
        } else {
            val out = mutableListOf(listOf("Line", "Content"))
            markdown.lines()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .forEachIndexed { idx, line ->
                    out.add(listOf((idx + 1).toString(), cleanInlineMarkdown(line)))
                }
            out
        }
        val sb = StringBuilder("\uFEFF")
        rows.forEach { row ->
            sb.append(row.joinToString(",") { escapeCsvCell(it) }).append("\r\n")
        }
        return sb.toString()
    }

    fun wrapTextLines(text: String, maxCharsPerLine: Int): List<String> {
        val out = mutableListOf<String>()
        val limit = maxCharsPerLine.coerceAtLeast(16)
        text.lines().forEach { rawLine ->
            if (rawLine.isEmpty()) {
                out.add("")
                return@forEach
            }
            val words = rawLine.split(" ")
            val current = StringBuilder()
            for (word in words) {
                if (word.length > limit) {
                    if (current.isNotEmpty()) {
                        out.add(current.toString())
                        current.setLength(0)
                    }
                    word.chunked(limit).forEach { chunk -> out.add(chunk) }
                } else if (current.isEmpty()) {
                    current.append(word)
                } else if (current.length + 1 + word.length <= limit) {
                    current.append(' ').append(word)
                } else {
                    out.add(current.toString())
                    current.setLength(0)
                    current.append(word)
                }
            }
            if (current.isNotEmpty()) out.add(current.toString())
        }
        return out
    }

    suspend fun exportPdfToShareUri(
        context: Context,
        title: String,
        content: String
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val shareDir = File(context.cacheDir, "share_tmp").apply { mkdirs() }
            val safeName = sanitizeFilename(title).ifBlank { "arsu_mind_document" }
            val file = File(shareDir, "${safeName}_${System.currentTimeMillis()}.pdf")

            ReportPdf().write(title, content, file)

            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }
    }

    suspend fun exportCsvToShareUri(
        context: Context,
        title: String,
        markdown: String
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val shareDir = File(context.cacheDir, "share_tmp").apply { mkdirs() }
            val safeName = sanitizeFilename(title).ifBlank { "arsu_mind_table" }
            val file = File(shareDir, "${safeName}_${System.currentTimeMillis()}.csv")
            val csv = toExcelCsv(markdown)
            file.writeText(csv, Charsets.UTF_8)
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }
    }

    private fun escapeCsvCell(value: String): String {
        val input = value.trimStart()
        val safe = if (input.isNotEmpty() && input.first() in listOf('=', '+', '-', '@') && input.toBigDecimalOrNull() == null)
            "'" + value else value
        val v = safe.replace("\"", "\"\"")
        return if (v.contains(',') || v.contains('"') || v.contains('\n') || v.contains('\r')) {
            "\"$v\""
        } else v
    }

    private fun cleanInlineMarkdown(text: String): String =
        text.replace("**", "").replace("__", "").replace("`", "")

    private fun sanitizeFilename(raw: String): String =
        raw.lowercase().replace(Regex("[^a-z0-9_-]+"), "_").trim('_').take(36)
}
