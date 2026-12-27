package app.arsumind.android.core.tools

enum class ArsuToolId {
    IMAGE_TO_EXCEL,
    EXCEL_GENERATOR,
    PDF_GENERATOR,
    DOCX_GENERATOR,
    PPTX_GENERATOR,
    CSV_EXPORT,
    CALCULATOR,
    INVOICE_GENERATOR,
    QUOTATION_GENERATOR,
    WEBSITE_AUDIT,
    FILE_CONVERTER,
    AGENT_MODE
}

data class ToolDefinition(
    val id: ArsuToolId,
    val titleEn: String,
    val titleHl: String,
    val descriptionEn: String,
    val descriptionHl: String,
    val requiresVision: Boolean = false
)

/**
 * Safe registered ARSU Tools catalog & English/Hinglish intent router.
 * Never executes arbitrary AI-generated code or shell commands.
 */
object ToolRegistry {
    val all: List<ToolDefinition> = listOf(
        ToolDefinition(
            ArsuToolId.IMAGE_TO_EXCEL,
            "Image to Excel", "Photo se Excel",
            "Extract bills, receipts, or tables from photos into real .xlsx workbooks.",
            "Bills, receipts ya tables ki photo se asli .xlsx file banao.",
            requiresVision = true
        ),
        ToolDefinition(
            ArsuToolId.EXCEL_GENERATOR,
            "Excel Generator", "Excel Generator",
            "Create formatted .xlsx spreadsheets with live formulas and totals.",
            "Live formulas aur totals ke saath formatted .xlsx sheet banao."
        ),
        ToolDefinition(
            ArsuToolId.PDF_GENERATOR,
            "PDF Generator", "PDF Generator",
            "Export reports, invoices, tables, or chats to multi-page A4 PDF.",
            "Reports, invoices, tables ya chat ko A4 PDF mein export karo."
        ),
        ToolDefinition(
            ArsuToolId.DOCX_GENERATOR,
            "Word Document (.docx)", "Word Document (.docx)",
            "Generate editable Word documents for proposals, letters, and notes.",
            "Proposals, letters aur notes ke liye editable .docx file banao."
        ),
        ToolDefinition(
            ArsuToolId.PPTX_GENERATOR,
            "Presentation (.pptx)", "Presentation (.pptx)",
            "Create dark-themed PowerPoint slide decks locally.",
            "Apne phone par PowerPoint (.pptx) slides banao."
        ),
        ToolDefinition(
            ArsuToolId.CSV_EXPORT,
            "Excel CSV (.csv)", "Excel CSV (.csv)",
            "UTF-8 BOM CSV export compatible with Excel & Google Sheets.",
            "Hindi/₹ support ke saath Excel/Sheets CSV export."
        ),
        ToolDefinition(
            ArsuToolId.CALCULATOR,
            "GST & Profit Calculator", "GST aur Profit Calculator",
            "Exact decimal calculations for GST, discounts, totals, and margins.",
            "Exact decimal GST, discount, total aur profit margin calculate karo."
        ),
        ToolDefinition(
            ArsuToolId.INVOICE_GENERATOR,
            "Invoice Generator", "Invoice Generator",
            "Build clean GST-ready business invoices from your Business Profile.",
            "Apne Business Profile se clean invoice aur PDF/Excel banao."
        ),
        ToolDefinition(
            ArsuToolId.QUOTATION_GENERATOR,
            "Quotation Generator", "Quotation Generator",
            "Prepare professional client quotations in PDF/DOCX.",
            "Clients ke liye professional quotation PDF/DOCX banao."
        ),
        ToolDefinition(
            ArsuToolId.WEBSITE_AUDIT,
            "Website Audit Prompt", "Website Audit",
            "Analyze public websites honestly without fabricated scores.",
            "Public websites ka honest audit report banao."
        ),
        ToolDefinition(
            ArsuToolId.FILE_CONVERTER,
            "File Converter", "File Converter",
            "Convert tables/notes between XLSX, CSV, PDF, DOCX, and PPTX.",
            "Tables aur notes ko XLSX, CSV, PDF, DOCX, PPTX mein convert karo."
        ),
        ToolDefinition(
            ArsuToolId.AGENT_MODE,
            "Agent Mode", "Agent Mode",
            "Controlled step-by-step workflow planner with cancellation.",
            "Step-by-step controlled task execution cancellation ke saath."
        )
    )
}

object ToolRouter {
    fun detectSuggestedTool(prompt: String, hasImages: Boolean): ArsuToolId? {
        val lower = prompt.lowercase()
        return when {
            hasImages && listOf("excel", "xlsx", "sheet", "table", "bill", "receipt", "csv").any { lower.contains(it) } ->
                ArsuToolId.IMAGE_TO_EXCEL
            listOf("invoice", "bill banao", "receipt banao").any { lower.contains(it) } ->
                ArsuToolId.INVOICE_GENERATOR
            listOf("quotation", "quote").any { lower.contains(it) } ->
                ArsuToolId.QUOTATION_GENERATOR
            listOf("excel", "xlsx", "spreadsheet", "inventory", "price list", "profit column", "gst column").any { lower.contains(it) } ->
                ArsuToolId.EXCEL_GENERATOR
            listOf("word", "docx").any { lower.contains(it) } ->
                ArsuToolId.DOCX_GENERATOR
            listOf("ppt", "pptx", "presentation", "slides").any { lower.contains(it) } ->
                ArsuToolId.PPTX_GENERATOR
            listOf("pdf").any { lower.contains(it) } ->
                ArsuToolId.PDF_GENERATOR
            listOf("gst", "calculate", "total", "profit margin", "discount").any { lower.contains(it) } ->
                ArsuToolId.CALCULATOR
            listOf("website audit", "seo audit", "audit this site").any { lower.contains(it) } ->
                ArsuToolId.WEBSITE_AUDIT
            else -> null
        }
    }
}
