package app.arsumind.android.core.export

object DocumentBrief {
    private val format = Regex("""(?i)\b(pdf|excel|xlsx|docx|word document|spreadsheet|invoice|quotation|price list|workbook|pptx|report|resume|proposal)\b""")
    private val advice = Regex("""(?i)\b(how (do|can|to)|kaise|explain|tutorial|difference|kya hai)\b""")
    fun instructions(text: String): String {
        if (!format.containsMatchIn(text) || advice.containsMatchIn(text)) return ""
        return """

            When the user wants a document, draft its actual contents for local export.
            If required data is missing ask one concise question first. Do not invent
            names, amounts, bank details or taxes. No placeholders unless requested.
            For a finished document begin with one descriptive # title. Use ## sections.
            Put tabular data into Markdown pipe tables with a separator row, one record
            per line, no code fences. Preserve identifiers. For Excel use a table for
            each sheet. For bills show quantity and unit price. Omit how-to advice,
            greetings, app branding, download links and follow-up questions in the draft.
            Do not claim that a file is saved. The app handles export separately.
        """.trimIndent().let { "\n" + it }
    }
}
