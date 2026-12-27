package app.arsumind.android

import app.arsumind.android.core.tools.ChatAgent
import app.arsumind.android.core.tools.ChatAgent.Format
import app.arsumind.android.core.export.DocumentLayout
import org.junit.Assert.*
import org.junit.Test

class ChatAgentTest {
    @Test fun sampleBillsAndCorrectionWorkOffline() {
        val prompt = "ek pdf banao with sample bills"
        val plan = requireNotNull(ChatAgent.resolve(prompt, emptyList(), null, false))
        val fixed = requireNotNull(ChatAgent.resolve("nahi only pdf", listOf(prompt),
            "Details chahiye · document · PDF\n\nExcel?", false))
        for (p in listOf(plan, fixed)) {
            assertEquals(listOf(Format.PDF), p.formats)
            val demo = requireNotNull(ChatAgent.localSample(p, true))
            assertTrue(demo.body.contains("SAMPLE-001"))
            assertTrue(demo.body.contains("SAMPLE-002"))
            assertFalse(ChatAgent.isIncomplete(demo.body))
        }
        assertNull(ChatAgent.resolve("pdf nahi", listOf(prompt), null, false))
    }

    @Test fun sampleFilesAndIncompleteResponse() {
        for (prompt in listOf("create a excel file with a one dummy deta",
            "Dummy data ki Excel banao", "Sample Word file banao", "Create a sample PPT")) {
            val p = requireNotNull(ChatAgent.resolve(prompt, emptyList(), null, false))
            assertNotNull(prompt, ChatAgent.localSample(p, false))
        }
        assertTrue(ChatAgent.isIncomplete("# Sample Bill PDF Draft\n## Required Details\nPlease specify:"))
        val p = requireNotNull(ChatAgent.plan("sample invoice for 12 chairs PDF", emptyList(), false))
        assertNull(ChatAgent.localSample(p, false))
        val real = requireNotNull(ChatAgent.plan("invoice PDF banao", emptyList(), false))
        assertNull(ChatAgent.localSample(real, true))
    }

    @Test fun followUpWithNoFormatUsesLocalInvoice() {
        val task = requireNotNull(ChatAgent.resolve("ok test bana do",
            listOf("Ek sales invoice PDF banao"), "Share details or sample?", false))
        assertEquals(listOf(Format.PDF), task.formats)
        val draft = requireNotNull(ChatAgent.sampleBill(task, true))
        assertEquals("Sample Invoice", draft.title)
        assertTrue(draft.body.contains("₹64900.00"))
        val workbook = DocumentLayout.workbook("Bill", ChatAgent.tableBody(draft))
        assertEquals(2, workbook.sheets.size)
    }

    @Test fun pendingRequestKeepsFormatAndDoesNotInventData() {
        val p = requireNotNull(ChatAgent.plan("quotation docx banao", emptyList(), false))
        val ask = ChatAgent.question(p, "Client?", true)
        val next = requireNotNull(ChatAgent.resolve("ABC Studio", emptyList(), ask, false))
        assertEquals("quotation", next.kind)
        assertEquals(listOf(Format.DOCX), next.formats)
        assertNull(ChatAgent.sampleBill(next, true))
        assertNull(ChatAgent.resolve("cancel", emptyList(), ask, false))
    }

    @Test fun doNotInvokeForOrdinaryChat() {
        assertNull(ChatAgent.plan("PDF kaise banaun?", emptyList(), false))
        assertNull(ChatAgent.plan("hello", listOf("invoice banao"), false))
        assertNull(ChatAgent.plan("ok test bana do", emptyList(), false))
        assertNull(ChatAgent.plan("write HTML code for invoice", emptyList(), false))
    }

    @Test fun explicitFormatsAndInvalidCalls() {
        val plan = requireNotNull(ChatAgent.plan("Create PDF and Word report", emptyList(), false))
        assertEquals(listOf(Format.PDF, Format.DOCX), plan.formats)
        listOf("<!DOCTYPE HTML>", """{"tool":"exec"}""", """{"tool":"document","title":"x","body":"<html>"}""")
            .forEach { assertTrue(runCatching { ChatAgent.decode(plan, it, false) }.isFailure) }
    }

    @Test fun photoToSheetAndConversion() {
        val plan = requireNotNull(ChatAgent.plan("Bill ko Excel bana do", emptyList(), true))
        assertEquals("table", plan.kind)
        val response = """{"tool":"table","title":"Stock","headers":["Item","Qty","Price"],"rows":[["A","10","500"]]}"""
        val result = ChatAgent.decode(plan,response,false) as ChatAgent.Reply.Ready
        assertTrue(result.draft.body.contains("| A | 10 | 500 |"))
        assertTrue(requireNotNull(ChatAgent.plan("Isko PDF bana do",listOf("Excel banao"),false)).reuse)
        assertTrue(runCatching { ChatAgent.decode(plan, response.replace(",\"500\"", ""), false) }.isFailure)
    }

    @Test fun calculationsCannotCallOtherTools() {
        assertTrue(ChatAgent.localCalculation("/agent gst 500 18")!!.contains("590.00"))
        assertNull(ChatAgent.localCalculation("divide 2 0"))
        val task = requireNotNull(ChatAgent.resolve("/agent calculate 6 times 7", emptyList(), null, false))
        val response = ChatAgent.decode(task, """{"tool":"calculate","operation":"multiply","a":6,"b":7}""", false)
        assertTrue((response as ChatAgent.Reply.Answer).text.endsWith("42"))
        assertTrue(runCatching { ChatAgent.decode(task, """{"tool":"document","title":"x","body":"x"}""", false) }.isFailure)
    }
}
