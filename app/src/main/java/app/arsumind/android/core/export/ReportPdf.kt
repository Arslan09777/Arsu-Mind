package app.arsumind.android.core.export

import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.File

/** Draw measured paragraphs and table rows at print resolution, one page at a time. */
internal class ReportPdf {
    private val ink = Color.rgb(22, 32, 58)
    private val accent = Color.rgb(83, 63, 183)
    private val muted = Color.rgb(78, 91, 113)
    private val stripe = Color.rgb(242, 245, 251)
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG)
    private lateinit var doc: PdfDocument
    private lateinit var page: PdfDocument.Page
    private var number = 0
    private var y = 0f
    private var wide = false
    private val width get() = if (wide) 842 else 595
    private val height get() = if (wide) 595 else 842
    private val space get() = width - 80
    private val bottom get() = height - 54f

    private fun layout(s: String, w: Int, size: Float, color: Int, bold: Boolean = false,
                       end: Boolean = false): StaticLayout {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = size
            typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
        }
        return StaticLayout.Builder.obtain(s, 0, s.length, paint, w)
            .setAlignment(if (end) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL)
            .setIncludePad(false).setLineSpacing(2f, 1f).build()
    }

    private fun draw(block: StaticLayout, x: Float, top: Float) {
        val c = page.canvas
        c.save()
        c.translate(x, top)
        block.draw(c)
        c.restore()
    }

    private fun nextPage() {
        if (number > 0) doc.finishPage(page)
        number++
        page = doc.startPage(PdfDocument.PageInfo.Builder(width, height, number).create())
        brush.color = accent
        page.canvas.drawRoundRect(40f, 30f, 84f, 34f, 2f, 2f, brush)
        brush.color = Color.rgb(218, 223, 235)
        page.canvas.drawRect(40f, bottom + 12, width - 40f, bottom + 13, brush)
        draw(layout(number.toString(), space, 9f, muted, end = true), 40f, bottom + 18)
        y = 45f
    }

    private fun paragraph(value: String, size: Float = 11f, bold: Boolean = false, color: Int = ink) {
        val block = layout(value, space, size, color, bold)
        if (bold && y + block.height + 36 > bottom && y > 45f) nextPage()
        if (bold && y > 45f) y += 7f
        var start = 0
        while (start < block.lineCount) {
            val offset = block.getLineTop(start)
            var end = start
            while (end < block.lineCount && block.getLineBottom(end) - offset <= bottom - y) end++
            if (end == start) { nextPage(); continue }
            val h = block.getLineBottom(end - 1) - offset
            val c = page.canvas
            c.save()
            c.clipRect(40f, y, width - 40f, y + h)
            draw(block, 40f, y - offset)
            c.restore()
            y += h + 6f
            start = end
            if (start < block.lineCount) nextPage()
        }
    }

    private fun table(rows: List<List<String>>) {
        val head = rows.first()
        val count = head.size
        val weights = head.indices.map { col ->
            rows.take(30).maxOf { it[col].length }.coerceIn(9, 27)
        }
        val sum = weights.sum()
        val widths = weights.map { space * it / sum }.toMutableList()
        widths[count-1] += space - widths.sum()
        fun vertical(row: List<String>) {
            row.forEachIndexed { i, s -> paragraph(head[i] + "  ·  " + s) }
            y += 6f
        }
        if (count > 10 || widths.minOrNull()!! < 44) {
            rows.drop(1).forEach { vertical(it) }
            return
        }
        fun cells(row: List<String>, header: Boolean) = row.mapIndexed { i, v ->
            val numeric = i > 0 && rows.asSequence().drop(1).take(4).any { it[i].any(Char::isDigit) }
            layout(v, widths[i]-12, if (count > 6) 9f else 10f,
                if (header) Color.WHITE else ink, header, numeric)
        }
        fun heightOf(row: List<StaticLayout>) = row.maxOf { it.height } + 14f
        fun paintRow(row: List<StaticLayout>, bg: Int) {
            val h = heightOf(row)
            brush.color = bg
            page.canvas.drawRect(40f, y, width - 40f, y + h, brush)
            var x = 40f
            row.forEachIndexed { i, cell ->
                draw(cell, x + 6f, y + 7f)
                x += widths[i]
            }
            y += h
        }
        val header = cells(head, true)
        var needsHeader = true
        for (i in 1 until rows.size) {
            val row = cells(rows[i], false)
            val combined = heightOf(header) + heightOf(row)
            if (combined > bottom - 45f) {
                vertical(rows[i])
                needsHeader = true
                continue
            }
            if (y + (if (needsHeader) combined else heightOf(row)) > bottom) {
                nextPage()
                needsHeader = true
            }
            if (needsHeader) paintRow(header, ink)
            needsHeader = false
            paintRow(row, if (i % 2 == 1) stripe else Color.WHITE)
        }
        y += 12f
    }

    fun write(title: String, content: String, file: File) {
        val blocks = DocumentLayout.parse(content)
        require(blocks.isNotEmpty()) { "Empty document" }
        wide = blocks.any { it is DocumentLayout.Table && it.rows.first().size > 5 }
        val pdf = PdfDocument()
        doc = pdf
        try {
            nextPage()
            try {
                paragraph(title, 24f, true)
                for ((index, b) in blocks.withIndex()) when (b) {
                    is DocumentLayout.Paragraph -> if (index != 0 || b.value != title) {
                        if (b.heading && b.value == "Next sample bill" && title == "Sample Invoice") {
                            nextPage()
                            paragraph(title, 24f, true)
                        } else if (b.heading) paragraph(b.value, 14f, true, accent) else paragraph(b.value)
                    }
                    is DocumentLayout.Table -> table(b.rows)
                }
            } finally {
                if (::page.isInitialized) doc.finishPage(page)
            }
            file.outputStream().buffered().use { out -> doc.writeTo(out) }
        } finally {
            pdf.close()
        }
    }
}
