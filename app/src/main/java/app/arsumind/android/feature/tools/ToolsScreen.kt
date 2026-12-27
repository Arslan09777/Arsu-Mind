package app.arsumind.android.feature.tools

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
                Text(
                    text = if (isHl) "Asli Excel (.xlsx), PDF, Word (.docx), Slides (.pptx) aur GST calculator — sab phone par locally."
                    else "Real local Excel (.xlsx), PDF, Word (.docx), Slides (.pptx), and deterministic GST/profit tools.",
                    style = ArsuType.metadata,
                    color = colors.secondaryText
                )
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
                                    ArsuToolId.INVOICE_GENERATOR -> onStartChatWithPrompt(
                                        if (isHl) "Ek professional business invoice table banao (Item, Qty, Unit Price, Total) with sample lines."
                                        else "Create a professional business invoice in Markdown table format (Item, Qty, Unit Price, Total)."
                                    )
                                    ArsuToolId.QUOTATION_GENERATOR -> onStartChatWithPrompt(
                                        if (isHl) "Client ke liye professional quotation banao headings aur pricing table ke saath."
                                        else "Draft a professional client quotation with headings and a pricing table."
                                    )
                                    ArsuToolId.WEBSITE_AUDIT -> onStartChatWithPrompt(
                                        if (isHl) "Meri website ka honest checklist-based SEO & UX audit report format banao (fake scores mat daalna)."
                                        else "Prepare an honest website SEO & UX audit checklist template without fabricated scores."
                                    )
                                    ArsuToolId.AGENT_MODE -> onStartChatWithPrompt(
                                        if (isHl) "Is task ko step-by-step plan karo aur final output table/report mein do:"
                                        else "Plan this task step by step and produce a structured final report:"
                                    )
                                    else -> onOpenFiles()
                                }
                            },
                        shape = RoundedCornerShape(16.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.divider)
                    ) {
                        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(icon, contentDescription = null, tint = colors.cyanFocus, modifier = Modifier.size(24.dp))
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
                                snackbar.showSnackbar("Created ${file.name}")
                                container.fileManager.shareIntent(file).onSuccess {
                                    context.startActivity(Intent.createChooser(it, file.name))
                                }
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
        var title by remember { mutableStateOf("ARSU Mind $kind") }
        var body by remember { mutableStateOf("# Heading\n- Point 1\n- Point 2") }
        AlertDialog(
            onDismissRequest = { showQuickDoc = null },
            containerColor = colors.raisedSheet,
            title = { Text("Create $kind", color = colors.primaryText) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true)
                    OutlinedTextField(body, { body = it }, label = { Text("Content (Markdown supported)") }, minLines = 4, maxLines = 8)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showQuickDoc = null
                    scope.launch {
                        val res = when (kind) {
                            "PDF" -> container.fileManager.savePdfFromMarkdown(title, body)
                            "DOCX" -> container.fileManager.saveDocxFromMarkdown(title, body)
                            else -> container.fileManager.savePptxFromMarkdown(title, body)
                        }
                        res.onSuccess { file ->
                            snackbar.showSnackbar("Created ${file.name}")
                            container.fileManager.shareIntent(file).onSuccess {
                                context.startActivity(Intent.createChooser(it, file.name))
                            }
                        }.onFailure { snackbar.showSnackbar(it.message ?: "Export failed") }
                    }
                }) { Text("Generate & Share", color = colors.cyanFocus) }
            },
            dismissButton = {
                TextButton(onClick = { showQuickDoc = null }) { Text(s.cancel, color = colors.secondaryText) }
            }
        )
    }
}
