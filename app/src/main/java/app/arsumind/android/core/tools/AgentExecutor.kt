package app.arsumind.android.core.tools

import app.arsumind.android.core.tools.ChatAgent.Format
import app.arsumind.android.data.GeneratedFileEntity
import kotlinx.coroutines.*
import java.io.File
import java.util.zip.ZipFile

/** Only app-owned generators are callable. No paths, credentials or recipients come from AI. */
class AgentExecutor(private val files: FileGenerationManager) {
    suspend fun execute(
        plan: ChatAgent.Plan, draft: ChatAgent.Draft, chat: String, message: String,
        onStep: (String) -> Unit
    ): List<Format> {
        val failed = mutableListOf<Format>()
        for (format in plan.formats.distinct()) {
            currentCoroutineContext().ensureActive()
            onStep(format.name)
            try {
                val (title, body) = draft
                when (format) {
                    Format.PDF -> files.savePdfFromMarkdown(title, body, chat, message)
                    Format.DOCX -> files.saveDocxFromMarkdown(title, body, chat, message)
                    Format.PPTX -> files.savePptxFromMarkdown(title, body, chatId = chat, messageId = message)
                    Format.XLSX -> files.saveXlsxFromMarkdown(title, withContext(Dispatchers.Default) {
                        ChatAgent.tableBody(draft)
                    }, chat, message)
                    Format.CSV -> files.saveCsvFromMarkdown(title, withContext(Dispatchers.Default) {
                        ChatAgent.tableBody(draft)
                    }, chat, message)
                }.getOrThrow()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                failed.add(format)
            }
        }
        return failed
    }

    companion object {
        fun verify(entity: GeneratedFileEntity) {
            val file = File(entity.filePath)
            require(file.isFile && file.length() > 0L)
            when (entity.category) {
                "PDF" -> {
                    android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                        val pdf = android.graphics.pdf.PdfRenderer(fd)
                        try { require(pdf.pageCount > 0) } finally { pdf.close() }
                    }
                }
                "CSV" -> require(file.length() > 3)
                else -> ZipFile(file).use { zip ->
                    val part = when (entity.category) {
                        "WORD" -> "word/document.xml"
                        "PRESENTATION" -> "ppt/slides/slide1.xml"
                        "EXCEL" -> "xl/worksheets/sheet1.xml"
                        else -> error("Unsupported type")
                    }
                    require(zip.getEntry("[Content_Types].xml") != null)
                    require((zip.getEntry(part)?.size ?: 0L) > 0L)
                }
            }
        }
    }
}
