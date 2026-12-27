package app.arsumind.android.feature.tools

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.arsumind.android.app.AppContainer
import app.arsumind.android.core.design.AppLanguage
import app.arsumind.android.core.design.ArsuSpacing
import app.arsumind.android.core.design.ArsuTheme
import app.arsumind.android.core.design.ArsuType
import app.arsumind.android.core.export.XlsxGenerator
import app.arsumind.android.core.tools.ArsuToolId
import app.arsumind.android.core.tools.FinanceCalculator
import app.arsumind.android.core.tools.ToolRegistry
import kotlinx.coroutines.launch
import java.math.BigDecimal

@Composable
fun ToolsScreen(
    container: AppContainer,
    language: AppLanguage,
    onOpenFiles: () -> Unit,
    onStartChatWithPrompt: (String) -> Unit,
    onBack: () -> Unit
) {
    val colors = ArsuTheme.colors
    val s = ArsuTheme.strings
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val isHl = language == AppLanguage.HINGLISH

    var showCalculator by remember { mutableStateOf(false) }
    var showTemplatePicker by remember { mutableStateOf(false) }
    var billKind by remember { mutableStateOf<String?>(null) }
    var showQuickDoc by remember { mutableStateOf<String?>(null) }

    Scaffold(
        containerColor = colors.canvas,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = s.back, tint = colors.primaryText)
                    }
                    Text("ARSU Tools", style = ArsuType.screenTitle, color = colors.primaryText)
                }
                TextButton(onClick = onOpenFiles) {
                    Text("ARSU Files", color = colors.cyanFocus)
                }
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = ArsuSpacing.horizontalMargin),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 28.dp)
        ) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = colors.primary.copy(alpha = .10f),
                    shape = RoundedCornerShape(24.dp)
                ) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(if (isHl) "Nayi file" else "New document", style = ArsuType.screenTitle, color = colors.primaryText)
                        Text(if (isHl) "Format chuno aur phone par file banao." else "Choose a format to start on this device.", color = colors.secondaryText, style = ArsuType.metadata)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("PDF", "XLSX", "DOCX", "PPTX").forEach { kind ->
                                Surface(
                                    modifier = Modifier.clickable { showQuickDoc = kind },
                                    color = colors.surface, shape = RoundedCornerShape(14.dp)
                                ) { Text(kind, Modifier.padding(14.dp), color = colors.primary, style = ArsuType.button) }
                            }
                        }
                    }
                }
            }
            ToolRegistry.all.forEach { tool ->
                item(key = tool.id.name) {
                    val icon = when (tool.id) {
                        ArsuToolId.IMAGE_TO_EXCEL, ArsuToolId.EXCEL_GENERATOR, ArsuToolId.CSV_EXPORT -> Icons.Rounded.TableChart
                        ArsuToolId.PDF_GENERATOR, ArsuToolId.INVOICE_GENERATOR, ArsuToolId.QUOTATION_GENERATOR -> Icons.Rounded.PictureAsPdf
                        ArsuToolId.PPTX_GENERATOR -> Icons.Rounded.Slideshow
                        ArsuToolId.CALCULATOR -> Icons.Rounded.Calculate
                        else -> Icons.Rounded.Description
                    }
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                when (tool.id) {
                                    ArsuToolId.CALCULATOR -> showCalculator = true
                                    ArsuToolId.EXCEL_GENERATOR -> showTemplatePicker = true
                                    ArsuToolId.PDF_GENERATOR -> showQuickDoc = "PDF"
                                    ArsuToolId.DOCX_GENERATOR -> showQuickDoc = "DOCX"
                                    ArsuToolId.PPTX_GENERATOR -> showQuickDoc = "PPTX"
                                    ArsuToolId.IMAGE_TO_EXCEL -> onStartChatWithPrompt(
                                        if (isHl) "Main photo attach kar raha hoon. Is bill/table ko clean Markdown table mein nikalo taaki main Excel (.xlsx) download kar sakoon."
                                        else "Extract the attached photo/bill into a clean Markdown table with Product, Quantity, and Price columns so I can export it as an Excel (.xlsx) file."
                                    )
                                    ArsuToolId.INVOICE_GENERATOR -> billKind = "Invoice"
                                    ArsuToolId.QUOTATION_GENERATOR -> billKind = "Quotation"
                                    ArsuToolId.WEBSITE_AUDIT -> onStartChatWithPrompt(
                                        if (isHl) "Meri website ka honest checklist-based SEO & UX audit report format banao (fake scores mat daalna)."
                                        else "Prepare an honest website SEO & UX audit checklist template without fabricated scores."
                                    )
                                    ArsuToolId.AGENT_MODE -> onStartChatWithPrompt(
                                        if (isHl) "Is task ko step-by-step plan karo aur final output table/report mein do:"
                                        else "Plan this task step by step and produce a structured final report:"
                                    )
                                    ArsuToolId.CSV_EXPORT -> showQuickDoc = "CSV"
                                    ArsuToolId.FILE_CONVERTER -> showQuickDoc = "Convert"
                                }
                            },
                        shape = RoundedCornerShape(16.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.divider)
                    ) {
                        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Surface(shape = RoundedCornerShape(14.dp), color = colors.cyanFocus.copy(alpha = .09f)) {
                                Icon(icon, contentDescription = null, tint = colors.cyanFocus, modifier = Modifier.padding(11.dp).size(22.dp))
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(if (isHl) tool.titleHl else tool.titleEn, style = ArsuType.button, color = colors.primaryText)
                                Text(if (isHl) tool.descriptionHl else tool.descriptionEn, style = ArsuType.metadata, color = colors.secondaryText)
                            }
                        }
                    }
                }
            }
        }
    }

    billKind?.let { kind ->
        var seller by remember { mutableStateOf("") }
        var client by remember { mutableStateOf("") }
        var reference by remember { mutableStateOf("") }
        var date by remember { mutableStateOf(java.time.LocalDate.now().toString()) }
        var lines by remember { mutableStateOf("") }
        var gst by remember { mutableStateOf("") }
        var format by remember { mutableStateOf("PDF") }
        var busy by remember { mutableStateOf(false) }
        var failure by remember { mutableStateOf<String?>(null) }
        val draft = remember(seller, client, reference, date, lines, gst, isHl) {
            runCatching {
                app.arsumind.android.core.export.BillDraft(seller, client, reference, date, lines, gst).render(isHl)
            }.getOrNull()
        }
        AlertDialog(
            containerColor = colors.raisedSheet,
            onDismissRequest = { if (!busy) billKind = null },
            title = { Text(kind, color = colors.primaryText) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(seller, { seller = it }, label = { Text(if (isHl) "Business ka naam" else "Business name") }, singleLine = true)
                    OutlinedTextField(client, { client = it }, label = { Text("Client") }, singleLine = true)
                    OutlinedTextField(reference, { reference = it }, label = { Text("$kind no.") }, singleLine = true)
                    OutlinedTextField(date, { date = it }, label = { Text(if (isHl) "Tareekh" else "Date") }, singleLine = true)
                    Text(if (isHl) "Har item nayi line par. Jaise Shirt | 10 | 500" else "One item per line, e.g. Shirt | 10 | 500", color = colors.secondaryText)
                    OutlinedTextField(lines, { lines = it }, label = { Text("Item | Qty | Rate (₹)") }, minLines = 2, maxLines = 5)
                    OutlinedTextField(gst, { gst = it }, label = { Text("GST % (optional)") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf("PDF", "DOCX").forEach { ext ->
                            FilterChip(selected = format == ext, onClick = { format = ext }, label = { Text(ext) })
                        }
                    }
                    if (draft != null) Text(draft.substringAfterLast("## "), color = colors.freeSuccess, style = ArsuType.button)
                    else Text(if (isHl) "Details aur item format check karo." else "Complete the fields and check the item format.", color = colors.secondaryText)
                    failure?.let { Text(it, color = colors.errorBlocked) }
                }
            },
            confirmButton = {
                TextButton(enabled = !busy && draft != null, onClick = {
                    if (draft != null) {
                        busy = true
                        scope.launch {
                            val result = if (format == "PDF") container.fileManager.savePdfFromMarkdown(kind, draft)
                                else container.fileManager.saveDocxFromMarkdown(kind, draft)
                            busy = false
                            result.onSuccess { billKind = null; onOpenFiles() }
                                .onFailure { failure = if (isHl) "Save nahi hua" else "Could not save file" }
                        }
                    }
                }) { Text(if (busy) "…" else if (isHl) "Save karo" else "Save to Files") }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { billKind = null }) { Text(s.cancel) }
            }
        )
    }

    if (showCalculator) {
        var amount by remember { mutableStateOf("23000") }
        var gstRate by remember { mutableStateOf("18") }
        var discount by remember { mutableStateOf("0") }
        val amtBd = amount.toBigDecimalOrNull() ?: BigDecimal.ZERO
        val discBd = discount.toBigDecimalOrNull() ?: BigDecimal.ZERO
        val gstBd = gstRate.toBigDecimalOrNull() ?: BigDecimal.ZERO
        val afterDisc = FinanceCalculator.applyDiscount(amtBd, discBd)
        val breakdown = FinanceCalculator.calculateGst(afterDisc, gstBd)

        AlertDialog(
            onDismissRequest = { showCalculator = false },
            containerColor = colors.raisedSheet,
            title = { Text("GST & Discount Calculator", color = colors.primaryText) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(amount, { amount = it }, label = { Text("Base Amount (₹)") }, singleLine = true)
                    OutlinedTextField(discount, { discount = it }, label = { Text("Discount (%)") }, singleLine = true)
                    OutlinedTextField(gstRate, { gstRate = it }, label = { Text("GST Rate (%)") }, singleLine = true)
                    Text("Taxable: ${FinanceCalculator.formatInr(breakdown.taxableAmount)}", style = ArsuType.metadata, color = colors.primaryText)
                    Text("CGST: ${FinanceCalculator.formatInr(breakdown.cgst)} · SGST: ${FinanceCalculator.formatInr(breakdown.sgst)}", style = ArsuType.metadata, color = colors.secondaryText)
                    Text("Grand Total: ${FinanceCalculator.formatInr(breakdown.grandTotal)}", style = ArsuType.button, color = colors.freeSuccess)
                }
            },
            confirmButton = {
                TextButton(onClick = { showCalculator = false }) { Text(s.close, color = colors.cyanFocus) }
            }
        )
    }

    if (showTemplatePicker) {
        val templates = listOf("Inventory", "Sales Tracker", "Monthly Expenses", "Customer Leads", "Product Price List")
        var selected by remember { mutableStateOf(templates.first()) }
        AlertDialog(
            onDismissRequest = { showTemplatePicker = false },
            containerColor = colors.raisedSheet,
            title = { Text("Create Excel (.xlsx) Template", color = colors.primaryText) },
            text = {
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    templates.forEach { t ->
                        FilterChip(selected = selected == t, onClick = { selected = t }, label = { Text(t, style = ArsuType.metadata) })
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showTemplatePicker = false
                    scope.launch {
                        val wb = XlsxGenerator.builtInTemplate(selected)
                        container.fileManager.saveXlsxFromWorkbook(selected, wb)
                            .onSuccess { file ->
                                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                container.fileManager.shareIntent(file)
                            }.onSuccess {
                                    runCatching { context.startActivity(Intent.createChooser(it, file.name)) }
                                    .onFailure { snackbar.showSnackbar("ARSU Files · ${file.name}") }
                                }.onFailure { snackbar.showSnackbar("ARSU Files · ${file.name}") }
                            }
                            .onFailure { snackbar.showSnackbar(it.message ?: "Export failed") }
                    }
                }) { Text("Create & Share", color = colors.freeSuccess) }
            },
            dismissButton = {
                TextButton(onClick = { showTemplatePicker = false }) { Text(s.cancel, color = colors.secondaryText) }
            }
        )
    }

    showQuickDoc?.let { kind ->
        var format by remember(kind) { mutableStateOf(if (kind == "Convert") "PDF" else kind) }
        var title by remember { mutableStateOf("") }
        var body by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        var failure by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { if (!busy) showQuickDoc = null },
            containerColor = colors.raisedSheet,
            title = { Text(if (isHl) "$format banao" else "Create $format", color = colors.primaryText) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (kind == "Convert") {
                        Row(Modifier.horizontalScroll(rememberScrollState())) {
                            listOf("PDF","XLSX","DOCX","CSV","PPTX").forEach { ext ->
                                FilterChip(selected = ext == format, onClick = { format = ext }, label = { Text(ext) })
                            }
                        }
                    }
                    failure?.let { Text(it, color = colors.errorBlocked) }
                    OutlinedTextField(title, { title = it.take(80) }, label = { Text(if (isHl) "Title likho" else "Title") }, singleLine = true)
                    OutlinedTextField(body, { body = it }, label = { Text(if (isHl) "Text ya Markdown table paste karo" else "Paste text or a Markdown table") }, minLines = 4, maxLines = 8)
                }
            },
            confirmButton = {
                TextButton(enabled = !busy && title.isNotBlank() && body.isNotBlank(), onClick = {
                    busy = true
                    scope.launch {
                        val res = when (format) {
                            "CSV" -> container.fileManager.saveCsvFromMarkdown(title, body)
                            "XLSX" -> container.fileManager.saveXlsxFromMarkdown(title, body)
                            "PDF" -> container.fileManager.savePdfFromMarkdown(title, body)
                            "DOCX" -> container.fileManager.saveDocxFromMarkdown(title, body)
                            else -> container.fileManager.savePptxFromMarkdown(title, body)
                        }
                        busy = false
                        res.onSuccess { file ->
                            showQuickDoc = null
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                container.fileManager.shareIntent(file)
                            }.onSuccess {
                                runCatching { context.startActivity(Intent.createChooser(it, file.name)) }
                                    .onFailure { snackbar.showSnackbar("ARSU Files · ${file.name}") }
                            }.onFailure { snackbar.showSnackbar("ARSU Files · ${file.name}") }
                        }.onFailure { failure = it.message ?: "Export failed" }
                    }
                }) { Text(if (busy) "…" else if (isHl) "Banao aur share karo" else "Create & share", color = colors.cyanFocus) }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { showQuickDoc = null }) { Text(s.cancel, color = colors.secondaryText) }
            }
        )
    }
}
