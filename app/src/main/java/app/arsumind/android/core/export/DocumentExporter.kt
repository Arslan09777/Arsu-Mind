package app.arsumind.android.core.export

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Pure on-device PDF and Excel-compatible CSV (.csv with UTF-8 BOM) exporter.
 * Uses Android's built-in PdfDocument API and FileProvider `share_tmp/` path.
 * Never performs network requests or leaves files outside app cache.
 */
object DocumentExporter {

    private const val PAGE_WIDTH = 595   // A4 @ 72 dpi
    private const val PAGE_HEIGHT = 842
    private const val MARGIN_X = 40f
    private const val MARGIN_TOP = 48f
    private const val MARGIN_BOTTOM = 48f

    /**
     * Detects and parses all Markdown tables in [markdown] into lists of rows (each row a list of cell strings).
     */
    fun extractMarkdownTables(markdown: String): List<List<List<String>>> {
        val lines = markdown.lines()
        val tables = mutableListOf<List<List<String>>>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i].trim()
            if (isTableRow(line) && i + 1 < lines.size && isSeparatorRow(lines[i + 1].trim())) {
                val rows = mutableListOf<List<String>>()
                rows.add(parseRowCells(line))
                i += 2
                while (i < lines.size && isTableRow(lines[i].trim())) {
                    rows.add(parseRowCells(lines[i].trim()))
                    i++
                }
                if (rows.size >= 2) tables.add(rows)
            } else {
                i++
            }
        }
        return tables
    }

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

            val doc = PdfDocument()
            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#0F172A")
                textSize = 15f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#1E293B")
                textSize = 10.5f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            }
            val headingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#0F172A")
                textSize = 12f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#64748B")
                textSize = 8.5f
            }

            var pageNum = 1
            var page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNum).create())
            var canvas = page.canvas
            var y = MARGIN_TOP

            fun finishPageAndStartNext() {
                canvas.drawText("ARSU Mind · Page $pageNum", MARGIN_X, PAGE_HEIGHT - 22f, footerPaint)
                doc.finishPage(page)
                pageNum++
                page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNum).create())
                canvas = page.canvas
                y = MARGIN_TOP
            }

            // Document header
            canvas.drawText(title.take(64), MARGIN_X, y, titlePaint)
            y += 22f
            canvas.drawText("Generated locally in ARSU Mind", MARGIN_X, y, footerPaint)
            y += 18f

            val maxY = PAGE_HEIGHT - MARGIN_BOTTOM
            content.lines().forEach { raw ->
                val trimmed = raw.trim()
                val isHeading = trimmed.startsWith("#")
                val paint = if (isHeading) headingPaint else bodyPaint
                val clean = if (isHeading) trimmed.trimStart('#', ' ') else cleanInlineMarkdown(raw)
                val lineHeight = if (isHeading) 17f else 14.5f
                val maxChars = if (isHeading) 68 else 82

                val wrapped = wrapTextLines(clean, maxChars)
                if (wrapped.isEmpty()) {
                    y += 8f
                } else {
                    wrapped.forEach { wLine ->
                        if (y + lineHeight > maxY) finishPageAndStartNext()
                        canvas.drawText(wLine, MARGIN_X, y, paint)
                        y += lineHeight
                    }
                }
                if (isHeading) y += 3f
            }

            canvas.drawText("ARSU Mind · Page $pageNum", MARGIN_X, PAGE_HEIGHT - 22f, footerPaint)
            doc.finishPage(page)

            FileOutputStream(file).use { doc.writeTo(it) }
            doc.close()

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

    private fun isTableRow(line: String): Boolean =
        line.contains('|') && line.count { it == '|' } >= 2

    private fun isSeparatorRow(line: String): Boolean =
        line.contains('|') && line.replace("|", "").replace(":", "").replace("-", "").trim().isEmpty()

    private fun parseRowCells(line: String): List<String> =
        line.trim().trim('|').split('|').map { cleanInlineMarkdown(it.trim()) }

    private fun escapeCsvCell(value: String): String {
        val v = value.replace("\"", "\"\"")
        return if (v.contains(',') || v.contains('"') || v.contains('\n') || v.contains('\r')) {
            "\"$v\""
        } else v
    }

    private fun cleanInlineMarkdown(text: String): String =
        text.replace("**", "").replace("__", "").replace("`", "")

    private fun sanitizeFilename(raw: String): String =
        raw.lowercase().replace(Regex("[^a-z0-9_-]+"), "_").trim('_').take(36)
}
