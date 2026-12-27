package app.arsumind.android

import app.arsumind.android.core.export.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory

class StudioTest {
    private val invoice = """
        # Invoice
        Item | Qty | Price
        --- | ---: | ---:
        Shirt | 10 | ₹500
        Jeans | 15 | ₹800
        T-Shirt | 20 | ₹300
    """.trimIndent()

    @Test fun allSheetsAndTotals() {
        val book = DocumentLayout.workbook("April", invoice + "\n\n|Phone|Rate|\n|--|--|\n|0987654321|12%|")
        assertEquals(2, book.sheets.size)
        val total = book.sheets.first().rows.last().last() as XlsxCell.FormulaCell
        assertEquals(23000.0, total.cachedValue!!, 0.001)
        val other = book.sheets.last().rows[1]
        assertEquals("0987654321", (other[0] as XlsxCell.Text).value)
        assertTrue((other[1] as XlsxCell.NumberCell).percent)
    }

    @Test fun noDuplicateTotal() {
        val rows = DocumentLayout.workbook("Order", "Item|Amount\n---|---\nA|400\nTotal|400")
            .sheets.single().rows
        assertEquals(3, rows.size)
    }

    @Test fun noInstructionDump() {
        assertTrue(runCatching { DocumentLayout.workbook("File", "Try Canva") }.isFailure)
        assertEquals("Invoice", DocumentLayout.title(invoice))
        assertTrue(DocumentBrief.instructions("PDF kaise banaun").isEmpty())
        assertTrue(DocumentBrief.instructions("invoice PDF banao").isNotEmpty())
    }

    @Test fun invoiceMath() {
        val bill = BillDraft("Studio", "Client", "INV-1", "2026-12-27",
            "Website | 1 | 50000\nHosting | 1 | 5000", "18")
        assertTrue(bill.render(false).contains("₹64900.00"))
        assertTrue(runCatching { bill.copy(lines = "Item | ? | 500").render(true) }.isFailure)
    }

    @Test fun paginateLongSlidesWithoutDroppingWords() {
        val paragraph = List(300) { "sales" }.joinToString(" ")
        val slides = PptxGenerator.buildSlidesFromMarkdown("Sales", paragraph)
        assertTrue(slides.size > 1)
        assertEquals(paragraph, slides.flatMap { it.bullets }.joinToString(" "))
    }

    @Test fun tablesAreEditable() {
        val file = File.createTempFile("studio",".docx")
        try {
            DocxGenerator.writeDocument("Invoice", invoice, file)
            ZipFile(file).use { zip ->
                val doc = zip.getInputStream(zip.getEntry("word/document.xml")).use {
                    DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it)
                }
                assertEquals(12, doc.getElementsByTagName("w:tc").length)
                assertFalse(doc.documentElement.textContent.contains("Generated locally"))
            }
        } finally { file.delete() }
    }
}
