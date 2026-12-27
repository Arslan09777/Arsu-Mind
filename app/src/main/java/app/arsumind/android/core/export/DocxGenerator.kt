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
        append(paragraphXml(title, bold = true, sizeHalfPts = 36))
        append(paragraphXml("Generated locally in ARSU Mind", colorHex = "64748B", sizeHalfPts = 18))

        val lines = markdown.lines()
        var i = 0
        while (i < lines.size) {
            val trimmed = lines[i].trim()
            if (trimmed.contains('|') && trimmed.count { it == '|' } >= 2 &&
                i + 1 < lines.size && lines[i + 1].trim().replace("|", "").replace("-", "").replace(":", "").isBlank()
            ) {
                val rows = mutableListOf<List<String>>()
                rows.add(trimmed.trim('|').split('|').map { it.trim().replace("**", "") })
                i += 2
                while (i < lines.size && lines[i].trim().contains('|') && lines[i].trim().count { it == '|' } >= 2) {
                    rows.add(lines[i].trim().trim('|').split('|').map { it.trim().replace("**", "") })
                    i++
                }
                append(tableXml(rows))
            } else if (trimmed.startsWith("#")) {
                val clean = trimmed.trimStart('#', ' ')
                append(paragraphXml(clean, bold = true, sizeHalfPts = 28))
                i++
            } else if (trimmed.isEmpty()) {
                append(paragraphXml(""))
                i++
            } else {
                append(paragraphXml(trimmed.replace("**", "").replace("`", "")))
                i++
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
        return """<w:p><w:r><w:rPr>$bTag<w:color w:val="$colorHex"/><w:sz w:val="$sizeHalfPts"/></w:rPr><w:t xml:space="preserve">${xmlEsc(text)}</w:t></w:r></w:p>"""
    }

    private fun tableXml(rows: List<List<String>>): String = buildString {
        append("""<w:tbl><w:tblPr><w:tblBorders>""")
        listOf("top", "left", "bottom", "right", "insideH", "insideV").forEach { side ->
            append("""<w:$side w:val="single" w:sz="4" w:color="CBD5E1"/>""")
        }
        append("""</w:tblBorders></w:tblPr>""")
        rows.forEachIndexed { rIdx, row ->
            append("""<w:tr>""")
            row.forEach { cell ->
                val isHeader = rIdx == 0
                val shd = if (isHeader) """<w:tcPr><w:shd w:val="clear" w:color="auto" w:fill="1E2237"/></w:tcPr>""" else ""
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
