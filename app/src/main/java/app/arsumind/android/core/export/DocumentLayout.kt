package app.arsumind.android.core.export

/** Shared document blocks. Export keeps the original prose, including explicit chat exports. */
object DocumentLayout {
    sealed interface Block
    data class Paragraph(val value: String, val heading: Boolean = false) : Block
    data class Table(val rows: List<List<String>>) : Block
    private val separator = Regex(":?-{2,}:?")
    private val rule = Regex("[-_*]{3,}")
    private val bullet = Regex("^[-*+]\\s+")
    private val pipe = Regex("(?<!\\\\)\\|")

    fun clean(s: String) = s.trim().replace("**", "").replace("__", "").replace("\u0060", "")
    private fun cells(line: String) = line.trim().removePrefix("|").removeSuffix("|")
        .split(pipe).map { clean(it).replace("\\|", "|") }

    fun title(content: String): String {
        val heading = content.lineSequence().take(6).map { it.trim() }
            .firstOrNull { it.startsWith("# ") }?.removePrefix("# ")
        return heading?.let(::clean)?.take(80)?.ifBlank { null }
            ?: if (content.contains('|')) "Data report" else "Notes"
    }

    fun parse(content: String): List<Block> = buildList {
        val lines = content.lines()
        var i = 0
        var code = false
        while (i < lines.size) {
            val raw = lines[i++]
            val line = raw.trim()
            if (line.startsWith("\u0060\u0060\u0060")) { code = !code; continue }
            if (code) { add(Paragraph(raw)); continue }
            if (line.isBlank() || rule.matches(line)) continue
            if ('|' in line && i < lines.size && '|' in lines[i]) {
                val head = cells(line)
                val div = cells(lines[i])
                if (head.size >= 2 && head.size == div.size && div.all { separator.matches(it) }) {
                    i++
                    val rows = mutableListOf(head)
                    while (i < lines.size && '|' in lines[i]) {
                        if (i + 1 < lines.size && '|' in lines[i+1] &&
                            cells(lines[i+1]).all { separator.matches(it) }) break
                        rows.add(cells(lines[i++]))
                    }
                    val width = rows.maxOf { it.size }
                    add(Table(rows.map { it + List(width - it.size) { "" } }))
                    continue
                }
            }
            val heading = line.startsWith('#') || (line.startsWith("**") && line.endsWith("**"))
            add(Paragraph(clean(line.trimStart('#')).replaceFirst(bullet, "• "), heading))
        }
    }

    fun workbook(title: String, content: String, gst: Double? = null): XlsxWorkbook {
        val tables = parse(content).filterIsInstance<Table>()
        require(tables.isNotEmpty()) { "Excel requires a table. Add column headers and data rows." }
        return XlsxWorkbook(tables.mapIndexed { index, table ->
            val rows = table.rows
            require(rows.size >= 2 && rows.first().size <= 16384 && rows.size < 1048576)
            val summary = rows.drop(1).any { row ->
                row.any { it.trim().trimEnd(':').lowercase() in
                    setOf("subtotal", "sub total", "total", "grand total", "net total") }
            }
            XlsxGenerator.buildFromTableRows(
                title.take(23).ifBlank { "Sheet" } + " " + (index + 1),
                rows, addTotalRow = !summary, addGstPercent = gst
            ).sheets.single()
        })
    }
}
