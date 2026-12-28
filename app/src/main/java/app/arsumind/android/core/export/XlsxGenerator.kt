package app.arsumind.android.core.export

import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory

sealed interface XlsxCell {
    data class Text(val value: String, val bold: Boolean = false) : XlsxCell
    data class NumberCell(val value: Double, val currencyInr: Boolean = false, val percent: Boolean = false, val bold: Boolean = false) : XlsxCell
    data class FormulaCell(val formula: String, val cachedValue: Double? = null, val currencyInr: Boolean = false, val bold: Boolean = false) : XlsxCell
}

data class XlsxSheet(
    val name: String,
    val rows: List<List<XlsxCell>>,
    val freezeHeader: Boolean = true,
    val columnWidths: List<Double> = emptyList()
)

data class XlsxWorkbook(
    val sheets: List<XlsxSheet>
)

/**
 * Pure Kotlin spec-compliant OpenXML (.xlsx) generator & reader.
 * - Zero desktop java.awt or heavy Apache POI dependency (~0 KB overhead).
 * - Opens natively in Microsoft Excel, Google Sheets, and LibreOffice Calc.
 * - Supports multiple worksheets, real numeric cells, live formulas (SUM/AVERAGE/MIN/MAX/IF/etc.),
 *   bold coloured header rows, borders, Indian currency formatting ("₹"#,##0.00), freeze panes,
 *   formula-injection sanitization, and leading-zero string preservation.
 */
object XlsxGenerator {
    private val identifier = Regex("""\b(id|phone|mobile|sku|pincode|pin code|zip code|gstin|account number|invoice no)\b""")

    /**
     * Prevents spreadsheet formula injection (CSV/Excel DDE attacks) on untrusted text values.
     */
    fun sanitizeTextCell(raw: String): String {
        if (raw.isEmpty()) return ""
        val first = raw[0]
        return if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
            "'$raw"
        } else raw
    }

    /**
     * Smart cell parser preserving leading zeros (phone numbers, SKUs, invoice numbers, pincodes).
     */
    fun parseSmartCell(raw: String): XlsxCell {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return XlsxCell.Text("")
        val cleanNum = trimmed.replace("₹", "").replace("INR", "", ignoreCase = true).replace(",", "").trim()
        val hasLeadingZeroInt = Regex("^0\\d+$").matches(cleanNum)
        if (hasLeadingZeroInt) {
            return XlsxCell.Text(trimmed)
        }
        val isCurrency = trimmed.startsWith("INR", true) || trimmed.contains('₹') || trimmed.startsWith("Rs", ignoreCase = true)
        val numVal = cleanNum.toDoubleOrNull()?.takeIf { it.isFinite() }
        return if (numVal != null && cleanNum.length <= 15) {
            XlsxCell.NumberCell(numVal, currencyInr = isCurrency)
        } else {
            XlsxCell.Text(trimmed)
        }
    }

    fun colLetter(colIndex: Int): String {
        var n = colIndex + 1
        val sb = StringBuilder()
        while (n > 0) {
            val rem = (n - 1) % 26
            sb.append(('A'.code + rem).toChar())
            n = (n - 1) / 26
        }
        return sb.reverse().toString()
    }

    fun writeWorkbook(workbook: XlsxWorkbook, targetFile: File): File {
        require(workbook.sheets.isNotEmpty()) { "Workbook must contain at least one sheet." }
        targetFile.parentFile?.mkdirs()

        val safeSheets = workbook.sheets.mapIndexed { idx, s ->
            val sanitizedName = s.name
                .replace(Regex("[\\\\/?*\\[\\]:]"), " ")
                .trim()
                .take(31)
                .ifBlank { "Sheet${idx + 1}" }
            s.copy(name = sanitizedName)
        }

        FileOutputStream(targetFile).use { fos ->
            ZipOutputStream(fos).use { zip ->
                writeEntry(zip, "[Content_Types].xml", contentTypesXml(safeSheets.size))
                writeEntry(zip, "_rels/.rels", rootRelsXml())
                writeEntry(zip, "xl/workbook.xml", workbookXml(safeSheets))
                writeEntry(zip, "xl/_rels/workbook.xml.rels", workbookRelsXml(safeSheets.size))
                writeEntry(zip, "xl/styles.xml", stylesXml())
                safeSheets.forEachIndexed { idx, sheet ->
                    writeEntry(zip, "xl/worksheets/sheet${idx + 1}.xml", sheetXml(sheet))
                }
            }
        }
        return targetFile
    }

    /**
     * Converts structured table rows (e.g. from Markdown or Image-to-Excel extraction) into a formatted
     * XLSX workbook with automatic numeric detection and a live SUM total row when numeric columns exist.
     */
    fun buildFromTableRows(
        sheetName: String,
        tableRows: List<List<String>>,
        addTotalRow: Boolean = true,
        addGstPercent: Double? = null
    ): XlsxWorkbook {
        if (tableRows.isEmpty()) {
            return XlsxWorkbook(listOf(XlsxSheet(sheetName, listOf(listOf(XlsxCell.Text("No data", bold = true))))))
        }
        val headers = tableRows.first().toMutableList()
        val dataRows = tableRows.drop(1)
        val hasQtyAndPrice = headers.indexOfFirst { it.contains("qty", true) || it.contains("quant", true) }
            .let { qIdx ->
                val pIdx = headers.indexOfFirst { it.contains("price", true) || it.contains("rate", true) || it.contains("cost", true) }
                if (qIdx >= 0 && pIdx >= 0) qIdx to pIdx else null
            }
        val alreadyHasTotalCol = headers.any { it.contains("total", true) || it.contains("amount", true) }

        val addComputedTotalCol = hasQtyAndPrice != null && !alreadyHasTotalCol
        if (addComputedTotalCol) headers.add("Line Total")
        if (addGstPercent != null && addGstPercent > 0.0) headers.add("GST (${formatNum(addGstPercent)}%)")

        val outRows = mutableListOf<List<XlsxCell>>()
        outRows.add(headers.map { XlsxCell.Text(it, bold = true) })

        var grandTotal = BigDecimal.ZERO
        var grandGst = BigDecimal.ZERO
        val totalColIdx = if (addComputedTotalCol) headers.size - (if (addGstPercent != null && addGstPercent > 0.0) 2 else 1)
        else headers.indexOfFirst { it.contains("total", true) || it.contains("amount", true) }

        dataRows.forEachIndexed { rIdx, rawRow ->
            val excelRow = rIdx + 2
            val cells = mutableListOf<XlsxCell>()
            val baseCols = tableRows.first().size
            for (c in 0 until baseCols) {
                val value = rawRow.getOrNull(c).orEmpty()
                val label = headers[c].trim().lowercase()
                val cell = when {
                    identifier.containsMatchIn(label) -> XlsxCell.Text(value)
                    value.endsWith("%") -> value.dropLast(1).trim().toDoubleOrNull()?.takeIf { it.isFinite() }
                        ?.let { XlsxCell.NumberCell(it / 100, percent = true) } ?: XlsxCell.Text(value)
                    else -> parseSmartCell(value)
                }
                cells.add(cell)
            }
            var rowTotalVal: BigDecimal? = null
            if (addComputedTotalCol && hasQtyAndPrice != null) {
                val (qIdx, pIdx) = hasQtyAndPrice
                val q = (cells.getOrNull(qIdx) as? XlsxCell.NumberCell)?.value
                val p = (cells.getOrNull(pIdx) as? XlsxCell.NumberCell)?.value
                if (q != null && p != null) {
                    val bd = BigDecimal.valueOf(q).multiply(BigDecimal.valueOf(p)).setScale(2, RoundingMode.HALF_UP)
                    rowTotalVal = bd
                    grandTotal = grandTotal.add(bd)
                    val formula = "${colLetter(qIdx)}$excelRow*${colLetter(pIdx)}$excelRow"
                    cells.add(XlsxCell.FormulaCell(formula, cachedValue = bd.toDouble(), currencyInr = true))
                } else {
                    cells.add(XlsxCell.Text(""))
                }
            } else if (totalColIdx >= 0) {
                val existing = (cells.getOrNull(totalColIdx) as? XlsxCell.NumberCell)?.value
                if (existing != null) {
                    val bd = BigDecimal.valueOf(existing).setScale(2, RoundingMode.HALF_UP)
                    rowTotalVal = bd
                    grandTotal = grandTotal.add(bd)
                }
            }
            if (addGstPercent != null && addGstPercent > 0.0) {
                val refCol = totalColIdx.coerceAtLeast(0)
                if (rowTotalVal != null) {
                    val gstBd = rowTotalVal.multiply(BigDecimal.valueOf(addGstPercent))
                        .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP)
                    grandGst = grandGst.add(gstBd)
                    val formula = "${colLetter(refCol)}$excelRow*${formatNum(addGstPercent)}/100"
                    cells.add(XlsxCell.FormulaCell(formula, cachedValue = gstBd.toDouble(), currencyInr = true))
                } else {
                    cells.add(XlsxCell.Text(""))
                }
            }
            outRows.add(cells)
        }

        if (addTotalRow && dataRows.isNotEmpty() && totalColIdx >= 0) {
            val totalRow = MutableList<XlsxCell>(headers.size) { XlsxCell.Text("") }
            totalRow[0] = XlsxCell.Text("Grand Total", bold = true)
            val lastDataRow = dataRows.size + 1
            val letter = colLetter(totalColIdx)
            totalRow[totalColIdx] = XlsxCell.FormulaCell(
                formula = "SUM(${letter}2:${letter}$lastDataRow)",
                cachedValue = grandTotal.toDouble(),
                currencyInr = true,
                bold = true
            )
            if (addGstPercent != null && addGstPercent > 0.0) {
                val gCol = headers.lastIndex
                val gLetter = colLetter(gCol)
                totalRow[gCol] = XlsxCell.FormulaCell(
                    formula = "SUM(${gLetter}2:${gLetter}$lastDataRow)",
                    cachedValue = grandGst.toDouble(),
                    currencyInr = true,
                    bold = true
                )
            }
            outRows.add(totalRow)
        }

        return XlsxWorkbook(listOf(XlsxSheet(sheetName, outRows, freezeHeader = true)))
    }

    /**
     * Reads cell values from the first worksheet of a valid .xlsx file (for conversion & AI editing).
     */
    fun readFirstSheetRows(file: File): List<List<String>> {
        if (!file.exists()) return emptyList()
        ZipFile(file).use { zip ->
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = false
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            }
            val sharedStrings = mutableListOf<String>()
            zip.getEntry("xl/sharedStrings.xml")?.let { sstEntry ->
                val sstDoc = zip.getInputStream(sstEntry).use { factory.newDocumentBuilder().parse(it) }
                val siNodes = sstDoc.getElementsByTagName("si")
                for (i in 0 until siNodes.length) {
                    sharedStrings.add(siNodes.item(i).textContent.orEmpty())
                }
            }
            val entry = zip.getEntry("xl/worksheets/sheet1.xml") ?: return emptyList()
            val doc = zip.getInputStream(entry).use { factory.newDocumentBuilder().parse(it) }
            val rowNodes = doc.getElementsByTagName("row")
            val rows = mutableListOf<List<String>>()
            for (i in 0 until rowNodes.length) {
                val rowElem = rowNodes.item(i)
                val children = rowElem.childNodes
                val cells = mutableListOf<String>()
                for (j in 0 until children.length) {
                    val cell = children.item(j)
                    if (cell.nodeName != "c") continue
                    val cellType = cell.attributes?.getNamedItem("t")?.nodeValue
                    var textVal = ""
                    val cChildren = cell.childNodes
                    for (k in 0 until cChildren.length) {
                        val sub = cChildren.item(k)
                        when (sub.nodeName) {
                            "v" -> {
                                val raw = sub.textContent.orEmpty()
                                textVal = if (cellType == "s") {
                                    raw.toIntOrNull()?.let { idx -> sharedStrings.getOrNull(idx) } ?: raw
                                } else raw
                            }
                            "is" -> textVal = sub.textContent.orEmpty()
                        }
                    }
                    cells.add(textVal)
                }
                if (cells.isNotEmpty()) rows.add(cells)
            }
            return rows
        }
    }

    fun builtInTemplate(templateName: String): XlsxWorkbook {
        val lower = templateName.lowercase()
        val rows = when {
            lower.contains("inventory") || lower.contains("stock") -> listOf(
                listOf("SKU", "Product", "Quantity", "Unit Price", "Reorder Level"),
                listOf("00101", "Cotton Shirt", "10", "500", "5"),
                listOf("00102", "Slim Jeans", "15", "800", "5"),
                listOf("00103", "Basic T-Shirt", "20", "300", "10")
            )
            lower.contains("expense") || lower.contains("budget") -> listOf(
                listOf("Date", "Category", "Description", "Amount"),
                listOf("2026-12-01", "Rent", "Shop Rent", "15000"),
                listOf("2026-12-05", "Utilities", "Electricity Bill", "2400"),
                listOf("2026-12-10", "Supplies", "Packaging Material", "1250")
            )
            lower.contains("sales") || lower.contains("profit") -> listOf(
                listOf("Date", "Item", "Qty", "Cost", "Selling Price"),
                listOf("2026-12-01", "Jacket", "5", "900", "1499"),
                listOf("2026-12-02", "Hoodie", "8", "550", "999")
            )
            lower.contains("customer") || lower.contains("lead") -> listOf(
                listOf("Name", "Phone", "Email", "Status", "Notes"),
                listOf("Sample Client", "09876543210", "client@example.com", "New Lead", "Follow up")
            )
            else -> listOf(
                listOf("Item", "Quantity", "Price"),
                listOf("Sample Item", "1", "100")
            )
        }
        return buildFromTableRows(templateName.take(24).ifBlank { "Sheet1" }, rows, addTotalRow = true)
    }

    private fun writeEntry(zip: ZipOutputStream, name: String, content: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun xmlEsc(s: String): String = buildString(s.length) {
        for (ch in s) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> if (ch.code >= 0x20 || ch == '\n' || ch == '\r' || ch == '\t') append(ch)
            }
        }
    }

    private fun formatNum(d: Double): String =
        BigDecimal.valueOf(d).stripTrailingZeros().toPlainString()

    private fun contentTypesXml(sheetCount: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        append("""<Default Extension="xml" ContentType="application/xml"/>""")
        append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
        append("""<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""")
        for (i in 1..sheetCount) {
            append("""<Override PartName="/xl/worksheets/sheet$i.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
        }
        append("""</Types>""")
    }

    private fun rootRelsXml(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>""" +
            """</Relationships>"""

    private fun workbookXml(sheets: List<XlsxSheet>): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>""")
        sheets.forEachIndexed { idx, s ->
            append("""<sheet name="${xmlEsc(s.name)}" sheetId="${idx + 1}" r:id="rId${idx + 1}"/>""")
        }
        append("""</sheets></workbook>""")
    }

    private fun workbookRelsXml(sheetCount: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        for (i in 1..sheetCount) {
            append("""<Relationship Id="rId$i" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet$i.xml"/>""")
        }
        append("""<Relationship Id="rId${sheetCount + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
        append("""</Relationships>""")
    }

    // Style indices:
    // 0 = normal text/number + thin border
    // 1 = header bold white on #1E2237
    // 2 = bold text/number
    // 3 = INR currency ("₹"#,##0.00)
    // 4 = INR currency bold
    // 5 = percentage (0.00%)
    private fun stylesXml(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""" +
            """<numFmts count="2">""" +
            """<numFmt numFmtId="164" formatCode="&quot;₹&quot;#,##0.00"/>""" +
            """<numFmt numFmtId="165" formatCode="0.00%"/>""" +
            """</numFmts>""" +
            """<fonts count="3">""" +
            """<font><sz val="11"/><name val="Calibri"/><color rgb="FF0F172A"/></font>""" +
            """<font><b/><sz val="11"/><name val="Calibri"/><color rgb="FFF5F5FF"/></font>""" +
            """<font><b/><sz val="11"/><name val="Calibri"/><color rgb="FF0F172A"/></font>""" +
            """</fonts>""" +
            """<fills count="3">""" +
            """<fill><patternFill patternType="none"/></fill>""" +
            """<fill><patternFill patternType="gray125"/></fill>""" +
            """<fill><patternFill patternType="solid"><fgColor rgb="FF1E2237"/></patternFill></fill>""" +
            """</fills>""" +
            """<borders count="2">""" +
            """<border><left/><right/><top/><bottom/><diagonal/></border>""" +
            """<border><left style="thin"><color rgb="FFCBD5E1"/></left><right style="thin"><color rgb="FFCBD5E1"/></right><top style="thin"><color rgb="FFCBD5E1"/></top><bottom style="thin"><color rgb="FFCBD5E1"/></bottom><diagonal/></border>""" +
            """</borders>""" +
            """<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>""" +
            """<cellXfs count="6">""" +
            """<xf numFmtId="0" fontId="0" fillId="0" borderId="1" applyBorder="1" applyAlignment="1"><alignment wrapText="1" vertical="center"/></xf>""" +
            """<xf numFmtId="0" fontId="1" fillId="2" borderId="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>""" +
            """<xf numFmtId="0" fontId="2" fillId="0" borderId="1" applyFont="1" applyBorder="1"/>""" +
            """<xf numFmtId="164" fontId="0" fillId="0" borderId="1" applyNumberFormat="1" applyBorder="1"/>""" +
            """<xf numFmtId="164" fontId="2" fillId="0" borderId="1" applyNumberFormat="1" applyFont="1" applyBorder="1"/>""" +
            """<xf numFmtId="165" fontId="0" fillId="0" borderId="1" applyNumberFormat="1" applyBorder="1"/>""" +
            """</cellXfs>""" +
            """</styleSheet>"""

    private fun sheetXml(sheet: XlsxSheet): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        if (sheet.freezeHeader) {
            append("""<sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>""")
        }
        val maxCols = sheet.rows.maxOfOrNull { it.size } ?: 1
        append("""<cols>""")
        for (c in 0 until maxCols) {
            val width = sheet.columnWidths.getOrNull(c) ?: run {
                val maxLen = sheet.rows.maxOfOrNull { r ->
                    when (val cell = r.getOrNull(c)) {
                        is XlsxCell.Text -> cell.value.length
                        is XlsxCell.NumberCell -> formatNum(cell.value).length + 3
                        is XlsxCell.FormulaCell -> 12
                        null -> 4
                    }
                } ?: 10
                (maxLen + 4).coerceIn(10, 42).toDouble()
            }
            append("""<col min="${c + 1}" max="${c + 1}" width="$width" customWidth="1"/>""")
        }
        append("""</cols><sheetData>""")
        sheet.rows.forEachIndexed { rIdx, row ->
            val rNum = rIdx + 1
            val isHeader = rIdx == 0 && sheet.freezeHeader
            append(if (isHeader) """<row r="$rNum" ht="27" customHeight="1">""" else """<row r="$rNum">""")
            row.forEachIndexed { cIdx, cell ->
                val ref = "${colLetter(cIdx)}$rNum"
                when (cell) {
                    is XlsxCell.Text -> {
                        val sIdx = when {
                            isHeader -> 1
                            cell.bold -> 2
                            else -> 0
                        }
                        val safe = xmlEsc(sanitizeTextCell(cell.value))
                        append("""<c r="$ref" s="$sIdx" t="inlineStr"><is><t xml:space="preserve">$safe</t></is></c>""")
                    }
                    is XlsxCell.NumberCell -> {
                        val sIdx = when {
                            cell.currencyInr && cell.bold -> 4
                            cell.currencyInr -> 3
                            cell.percent -> 5
                            cell.bold -> 2
                            else -> 0
                        }
                        append("""<c r="$ref" s="$sIdx" t="n"><v>${formatNum(cell.value)}</v></c>""")
                    }
                    is XlsxCell.FormulaCell -> {
                        val sIdx = when {
                            cell.currencyInr && cell.bold -> 4
                            cell.currencyInr -> 3
                            cell.bold -> 2
                            else -> 0
                        }
                        val fEsc = xmlEsc(cell.formula.removePrefix("="))
                        append("""<c r="$ref" s="$sIdx"><f>$fEsc</f>""")
                        if (cell.cachedValue != null) {
                            append("""<v>${formatNum(cell.cachedValue)}</v>""")
                        }
                        append("""</c>""")
                    }
                }
            }
            append("""</row>""")
        }
        append("</sheetData>")
        if (sheet.freezeHeader && sheet.rows.size > 1 && maxCols > 0) {
            val end = if ((sheet.rows.last().firstOrNull() as? XlsxCell.Text)?.value == "Grand Total")
                sheet.rows.size - 1 else sheet.rows.size
            append("""<autoFilter ref="A1:${colLetter(maxCols - 1)}$end"/>""")
        }
        append("</worksheet>")
    }
}
