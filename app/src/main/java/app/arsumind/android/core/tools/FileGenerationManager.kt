package app.arsumind.android.core.tools

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import app.arsumind.android.core.export.DocumentExporter
import app.arsumind.android.core.export.DocxGenerator
import app.arsumind.android.core.export.PptxGenerator
import app.arsumind.android.core.export.XlsxGenerator
import app.arsumind.android.core.export.XlsxWorkbook
import app.arsumind.android.data.ArsuDatabase
import app.arsumind.android.data.GeneratedFileEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Manages persistent generated files in app-private storage (`filesDir/arsu_files/`),
 * registers them in Room (`generated_files`) with version history (`parentFileId`, `version`),
 * and exposes safe FileProvider sharing/preview URIs.
 */
class FileGenerationManager(
    private val context: Context,
    private val db: ArsuDatabase?
) {
    fun watchFiles(chat: String) = db?.generatedFileDao()?.observeForChat(chat)
        ?: kotlinx.coroutines.flow.flowOf(emptyList<GeneratedFileEntity>())

    suspend fun saveAutoPdfFromHtml(
        title: String,
        html: String,
        pageSize: app.arsumind.android.core.export.DocPageSize = app.arsumind.android.core.export.DocPageSize.A4,
        orientation: app.arsumind.android.core.export.DocOrientation = app.arsumind.android.core.export.DocOrientation.PORTRAIT,
        chatId: String? = null,
        messageId: String? = null
    ): Result<app.arsumind.android.core.export.AutoPdfResult> =
        app.arsumind.android.core.export.AutoHtmlPdfRenderer.convertAndSave(
            context = context,
            db = db,
            title = title,
            html = html,
            pageSize = pageSize,
            orientation = orientation,
            chatId = chatId,
            messageId = messageId
        )

    private suspend fun register(entity: GeneratedFileEntity) {
        try {
            AgentExecutor.verify(entity)
            requireNotNull(db).generatedFileDao().upsert(entity)
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (e: Exception) {
            File(entity.filePath).delete()
            throw e
        }
    }

    private val rootDir: File by lazy {
        File(context.filesDir, "arsu_files").apply { mkdirs() }
    }

    private fun shareCacheCopy(src: File): Uri {
        val shareDir = File(context.cacheDir, "share_tmp").apply { mkdirs() }
        val dst = File(shareDir, src.name)
        src.copyTo(dst, overwrite = true)
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", dst)
    }

    fun getShareUri(entity: GeneratedFileEntity): Result<Uri> = runCatching {
        val f = File(entity.filePath)
        require(f.exists()) { "File missing on device." }
        shareCacheCopy(f)
    }

    fun shareIntent(entity: GeneratedFileEntity): Result<Intent> = getShareUri(entity).map { uri ->
        Intent(Intent.ACTION_SEND).apply {
            type = entity.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun openIntent(entity: GeneratedFileEntity): Result<Intent> = getShareUri(entity).map { uri ->
        Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, entity.mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    suspend fun saveXlsxFromWorkbook(
        name: String,
        workbook: XlsxWorkbook,
        chatId: String? = null,
        messageId: String? = null,
        parentFile: GeneratedFileEntity? = null
    ): Result<GeneratedFileEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val id = UUID.randomUUID().toString()
            val version = (parentFile?.version ?: 0) + 1
            val base = sanitize(name).ifBlank { "ARSU_Workbook" }
            val fileName = if (version > 1) "${base}_v${version}.xlsx" else "${base}.xlsx"
            val target = File(rootDir, "${id.take(8)}_$fileName")
            XlsxGenerator.writeWorkbook(workbook, target)
            require(target.exists() && target.length() > 0L) { "Generated XLSX is empty." }

            val now = System.currentTimeMillis()
            val entity = GeneratedFileEntity(
                id = id,
                chatId = chatId,
                messageId = messageId,
                parentFileId = parentFile?.parentFileId ?: parentFile?.id,
                version = version,
                name = fileName,
                category = "EXCEL",
                mimeType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                filePath = target.absolutePath,
                sizeBytes = target.length(),
                createdAtMillis = now,
                updatedAtMillis = now
            )
            register(entity)
            entity
        }
    }

    suspend fun saveXlsxFromMarkdown(
        title: String,
        markdown: String,
        chatId: String? = null,
        messageId: String? = null,
        addGstPercent: Double? = null,
        parentFile: GeneratedFileEntity? = null
    ): Result<GeneratedFileEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val wb = app.arsumind.android.core.export.DocumentLayout.workbook(title, markdown, addGstPercent)
            saveXlsxFromWorkbook(title, wb, chatId, messageId, parentFile).getOrThrow()
        }
    }

    suspend fun saveCsvFromMarkdown(
        title: String,
        markdown: String,
        chatId: String? = null,
        messageId: String? = null
    ): Result<GeneratedFileEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val id = UUID.randomUUID().toString()
            val fileName = "${sanitize(title).ifBlank { "ARSU_Data" }}.csv"
            val target = File(rootDir, "${id.take(8)}_$fileName")
            target.writeText(DocumentExporter.toExcelCsv(markdown), Charsets.UTF_8)
            val now = System.currentTimeMillis()
            val entity = GeneratedFileEntity(
                id = id,
                chatId = chatId,
                messageId = messageId,
                name = fileName,
                category = "CSV",
                mimeType = "text/csv",
                filePath = target.absolutePath,
                sizeBytes = target.length(),
                createdAtMillis = now,
                updatedAtMillis = now
            )
            register(entity)
            entity
        }
    }

    suspend fun savePdfFromMarkdown(
        title: String,
        markdown: String,
        chatId: String? = null,
        messageId: String? = null
    ): Result<GeneratedFileEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val id = UUID.randomUUID().toString()
            val fileName = "${sanitize(title).ifBlank { "ARSU_Report" }}.pdf"
            val target = File(rootDir, "${id.take(8)}_$fileName")
            app.arsumind.android.core.export.ReportPdf().write(title, markdown, target)
            require(target.length() > 0L)
            val now = System.currentTimeMillis()
            val entity = GeneratedFileEntity(
                id = id,
                chatId = chatId,
                messageId = messageId,
                name = fileName,
                category = "PDF",
                mimeType = "application/pdf",
                filePath = target.absolutePath,
                sizeBytes = target.length(),
                createdAtMillis = now,
                updatedAtMillis = now
            )
            register(entity)
            entity
        }
    }

    suspend fun saveDocxFromMarkdown(
        title: String,
        markdown: String,
        chatId: String? = null,
        messageId: String? = null
    ): Result<GeneratedFileEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val id = UUID.randomUUID().toString()
            val fileName = "${sanitize(title).ifBlank { "ARSU_Document" }}.docx"
            val target = File(rootDir, "${id.take(8)}_$fileName")
            DocxGenerator.writeDocument(title, markdown, target)
            val now = System.currentTimeMillis()
            val entity = GeneratedFileEntity(
                id = id,
                chatId = chatId,
                messageId = messageId,
                name = fileName,
                category = "WORD",
                mimeType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                filePath = target.absolutePath,
                sizeBytes = target.length(),
                createdAtMillis = now,
                updatedAtMillis = now
            )
            register(entity)
            entity
        }
    }

    suspend fun savePptxFromMarkdown(
        title: String,
        markdown: String,
        accentHex: String = "A99BFF",
        chatId: String? = null,
        messageId: String? = null
    ): Result<GeneratedFileEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val id = UUID.randomUUID().toString()
            val fileName = "${sanitize(title).ifBlank { "ARSU_Deck" }}.pptx"
            val target = File(rootDir, "${id.take(8)}_$fileName")
            val slides = PptxGenerator.buildSlidesFromMarkdown(title, markdown)
            PptxGenerator.writePresentation(slides, target, accentHex)
            val now = System.currentTimeMillis()
            val entity = GeneratedFileEntity(
                id = id,
                chatId = chatId,
                messageId = messageId,
                name = fileName,
                category = "PRESENTATION",
                mimeType = "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                filePath = target.absolutePath,
                sizeBytes = target.length(),
                createdAtMillis = now,
                updatedAtMillis = now
            )
            register(entity)
            entity
        }
    }

    private fun sanitize(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9_-]+"), "_").trim('_').take(36)
}
