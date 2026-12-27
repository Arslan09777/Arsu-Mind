package app.arsumind.android.core.export

import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Pure Kotlin spec-compliant OpenXML (.docx) document generator.
 * Supports headings, formatted paragraphs, and bordered tables.
 * Opens natively in Microsoft Word, Google Docs, and LibreOffice Writer.
 */
object DocxGenerator {

    fun writeDocument(title: String, markdownContent: String, targetFile: File): File {
        targetFile.parentFile?.mkdirs()
        FileOutputStream(targetFile).use { fos ->
            ZipOutputStream(fos).use { zip ->
                writeEntry(zip, "[Content_Types].xml", contentTypesXml())
                writeEntry(zip, "_rels/.rels", rootRelsXml())
                writeEntry(zip, "word/_rels/document.xml.rels", documentRelsXml())
                writeEntry(zip, "word/styles.xml", stylesXml())
                writeEntry(zip, "word/document.xml", documentXml(title, markdownContent))
            }
        }
        return targetFile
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

    private fun documentXml(title: String, markdown: String): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>""")
        append(paragraphXml(title, bold = true, colorHex = "4338A0", sizeHalfPts = 44))
        DocumentLayout.parse(markdown).forEachIndexed { index, block ->
            when (block) {
                is DocumentLayout.Table -> append(tableXml(block.rows))
                is DocumentLayout.Paragraph -> if (index != 0 || block.value != title) {
                    if (block.heading) append(paragraphXml(block.value, true, "4338A0", 28))
                    else append(paragraphXml(block.value))
                }
            }
        }
        append("""<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1080" w:right="1080" w:bottom="1080" w:left="1080"/></w:sectPr>""")
        append("""</w:body></w:document>""")
    }

    private fun paragraphXml(
        text: String,
        bold: Boolean = false,
        colorHex: String = "0F172A",
        sizeHalfPts: Int = 22
    ): String {
        val bTag = if (bold) "<w:b/>" else ""
        return """<w:p><w:pPr><w:spacing w:before="60" w:after="100" w:line="290" w:lineRule="auto"/></w:pPr><w:r><w:rPr>$bTag<w:color w:val="$colorHex"/><w:sz w:val="$sizeHalfPts"/></w:rPr><w:t xml:space="preserve">${xmlEsc(text)}</w:t></w:r></w:p>"""
    }

    private fun tableXml(rows: List<List<String>>): String = buildString {
        append("""<w:tbl><w:tblPr><w:tblW w:w="5000" w:type="pct"/><w:tblBorders>""")
        listOf("top", "left", "bottom", "right", "insideH", "insideV").forEach { side ->
            append("""<w:$side w:val="single" w:sz="4" w:color="CBD5E1"/>""")
        }
        append("""</w:tblBorders><w:tblCellMar><w:left w:w="110" w:type="dxa"/><w:right w:w="110" w:type="dxa"/></w:tblCellMar></w:tblPr><w:tblGrid>""")
        repeat(rows.first().size) { append("""<w:gridCol w:w="${9746 / rows.first().size}"/>""") }
        append("</w:tblGrid>")
        rows.forEachIndexed { rIdx, row ->
            append(if (rIdx == 0) "<w:tr><w:trPr><w:tblHeader/></w:trPr>" else "<w:tr>")
            row.forEach { cell ->
                val isHeader = rIdx == 0
                val shd = if (isHeader) """<w:tcPr><w:shd w:val="clear" w:color="auto" w:fill="1E2237"/></w:tcPr>""" else if (rIdx % 2 == 1) """<w:tcPr><w:shd w:val="clear" w:fill="F1F4FA"/></w:tcPr>""" else ""
                val textColor = if (isHeader) "F5F5FF" else "0F172A"
                append("""<w:tc>$shd${paragraphXml(cell, bold = isHeader, colorHex = textColor, sizeHalfPts = 20)}</w:tc>""")
            }
            append("""</w:tr>""")
        }
        append("""</w:tbl>""")
    }

    private fun contentTypesXml(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""" +
            """<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""" +
            """<Default Extension="xml" ContentType="application/xml"/>""" +
            """<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>""" +
            """<Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>""" +
            """</Types>"""

    private fun rootRelsXml(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>""" +
            """</Relationships>"""

    private fun documentRelsXml(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""" +
            """</Relationships>"""

    private fun stylesXml(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">""" +
            """<w:style w:type="paragraph" w:default="1" w:styleId="Normal"><w:name w:val="Normal"/></w:style>""" +
            """</w:styles>"""
}
