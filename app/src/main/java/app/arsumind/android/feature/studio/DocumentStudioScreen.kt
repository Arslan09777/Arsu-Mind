package app.arsumind.android.feature.studio

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.arsumind.android.app.AppContainer
import app.arsumind.android.core.design.AppLanguage
import app.arsumind.android.core.design.ArsuSpacing
import app.arsumind.android.core.design.ArsuTheme
import app.arsumind.android.core.design.ArsuType
import app.arsumind.android.core.export.DocFontFamily
import app.arsumind.android.core.export.DocOrientation
import app.arsumind.android.core.export.DocPageSize
import app.arsumind.android.core.export.DocThemePreset
import app.arsumind.android.core.export.DocumentDesignSpec
import app.arsumind.android.core.export.DocxGenerator
import app.arsumind.android.core.export.PptxGenerator
import app.arsumind.android.core.export.WebViewPdfExporter
import app.arsumind.android.core.export.XlsxGenerator
import app.arsumind.android.core.tools.KnowledgeEntry
import app.arsumind.android.core.tools.LocalKnowledgeIndex
import app.arsumind.android.core.tools.SpecialistOrchestrator
import app.arsumind.android.core.tools.SpecialistRole
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun DocumentStudioScreen(
    container: AppContainer,
    language: AppLanguage,
    onOpenFiles: () -> Unit,
    onBack: () -> Unit
) {
    val repo = container.repository
    val colors = ArsuTheme.colors
    val s = ArsuTheme.strings
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val isHl = language == AppLanguage.HINGLISH

    val candidates by (repo?.observeAllRouteCandidates()?.collectAsState(initial = emptyList()) ?: remember { mutableStateOf(emptyList()) })
    val policy by container.modelAccessPolicy.collectAsState()
    val savedFiles by (repo?.generatedFiles?.collectAsState(initial = emptyList()) ?: remember { mutableStateOf(emptyList()) })
    val savedChats by (repo?.activeChats?.collectAsState(initial = emptyList()) ?: remember { mutableStateOf(emptyList()) })

    val swarm = remember(candidates, policy) { SpecialistOrchestrator.assign(candidates, policy) }

    var spec by remember {
        mutableStateOf(
            DocumentDesignSpec(
                title = "Custom Report",
                subtitle = "Editable design • Custom colors, fonts & layout",
                author = ""
            )
        )
    }
    var content by rememberSaveable {
        mutableStateOf(
            "# Overview\nWrite or paste any AI-generated content here. Change colors, font, page size, cover page, header/footer and export directly.\n\n| Item | Qty | Price |\n| --- | --- | --- |\n| Item A | 2 | 500 |\n| Item B | 3 | 750 |"
        )
    }
    var rawHtmlMode by rememberSaveable { mutableStateOf(false) }
    var ragQuery by rememberSaveable { mutableStateOf("") }

    val colorSwatches = remember {
        listOf("#6C4DFF", "#0F2B5B", "#047857", "#C2410C", "#BE185D", "#1F2937", "#00838F", "#A78BFA")
    }

    val ragHits = remember(ragQuery, savedFiles, savedChats) {
        if (ragQuery.isBlank()) emptyList()
        else {
            val entries = savedFiles.map { KnowledgeEntry(it.id, it.name, "file", "${it.category} ${it.mimeType}") } +
                savedChats.map { KnowledgeEntry(it.id, it.title, "chat", it.title) }
            LocalKnowledgeIndex.search(ragQuery, entries, limit = 5)
        }
    }

    Scaffold(
        containerColor = colors.canvas,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = s.back, tint = colors.primaryText)
                }
                Icon(Icons.Rounded.Palette, contentDescription = null, tint = colors.cyanFocus, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (isHl) "Document Studio" else "Document Studio", style = ArsuType.screenTitle, color = colors.primaryText)
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = ArsuSpacing.horizontalMargin),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            // Multi-Model Specialist Swarm Card
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.45f))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = colors.cyanFocus, modifier = Modifier.size(18.dp))
                            Text(
                                text = if (isHl) "Specialist Model Swarm (${swarm.activeCount()} active)" else "Specialist Model Swarm (${swarm.activeCount()} active)",
                                style = ArsuType.button,
                                color = colors.primaryText
                            )
                        }
                        SpecialistRole.entries.forEach { role ->
                            val assigned = swarm.modelFor(role)
                            Text(
                                text = "${if (isHl) role.labelHl else role.labelEn}: ${assigned?.let { "${it.providerName} · ${it.modelDisplayName}" } ?: (if (isHl) "Koi working model nahi" else "None ready")}",
                                style = ArsuType.metadata,
                                color = if (assigned != null) colors.secondaryText else colors.limitedWarning,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Theme Presets & Colors
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.divider)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(if (isHl) "Theme & Colors (Live Customize)" else "Theme & Colors", style = ArsuType.button, color = colors.primaryText)
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            DocThemePreset.entries.forEach { preset ->
                                FilterChip(
                                    selected = spec.primaryColorHex.equals(preset.primaryHex, true),
                                    onClick = { spec = spec.withPreset(preset) },
                                    label = { Text(preset.label, style = ArsuType.metadata) }
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            colorSwatches.forEach { hex ->
                                val col = Color(android.graphics.Color.parseColor(hex))
                                val selected = spec.primaryColorHex.equals(hex, true)
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(col)
                                        .border(if (selected) 3.dp else 1.dp, if (selected) colors.cyanFocus else colors.divider, CircleShape)
                                        .clickable { spec = spec.copy(primaryColorHex = hex) }
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = spec.primaryColorHex,
                                onValueChange = { spec = spec.copy(primaryColorHex = it) },
                                label = { Text("Primary Hex") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = spec.accentColorHex,
                                onValueChange = { spec = spec.copy(accentColorHex = it) },
                                label = { Text("Accent Hex") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // Typography & Page Layout
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.divider)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(if (isHl) "Font & Page Format" else "Typography & Page Setup", style = ArsuType.button, color = colors.primaryText)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            DocFontFamily.entries.forEach { ff ->
                                FilterChip(selected = spec.fontFamily == ff, onClick = { spec = spec.copy(fontFamily = ff) }, label = { Text(ff.label) })
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            DocPageSize.entries.forEach { ps ->
                                FilterChip(selected = spec.pageSize == ps, onClick = { spec = spec.copy(pageSize = ps) }, label = { Text(ps.label) })
                            }
                            DocOrientation.entries.forEach { ori ->
                                FilterChip(selected = spec.orientation == ori, onClick = { spec = spec.copy(orientation = ori) }, label = { Text(ori.label) })
                            }
                        }
                        Text("Font size: ${spec.fontSizePt}pt", style = ArsuType.metadata, color = colors.secondaryText)
                        Slider(
                            value = spec.fontSizePt.toFloat(),
                            onValueChange = { spec = spec.copy(fontSizePt = it.toInt()) },
                            valueRange = 8f..20f
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Cover Page", style = ArsuType.metadata, color = colors.primaryText)
                            Switch(checked = spec.showCoverPage, onCheckedChange = { spec = spec.copy(showCoverPage = it) })
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Page Numbers", style = ArsuType.metadata, color = colors.primaryText)
                            Switch(checked = spec.showPageNumbers, onCheckedChange = { spec = spec.copy(showPageNumbers = it) })
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Raw HTML/CSS Mode", style = ArsuType.metadata, color = colors.primaryText)
                            Switch(checked = rawHtmlMode, onCheckedChange = { rawHtmlMode = it })
                        }
                    }
                }
            }

            // Document Details & Content Editor
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.divider)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(if (isHl) "Content & Header/Footer Editor" else "Content & Metadata", style = ArsuType.button, color = colors.primaryText)
                        OutlinedTextField(value = spec.title, onValueChange = { spec = spec.copy(title = it) }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = spec.subtitle, onValueChange = { spec = spec.copy(subtitle = it) }, label = { Text("Subtitle") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = spec.headerText, onValueChange = { spec = spec.copy(headerText = it) }, label = { Text("Header") }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = spec.watermarkText, onValueChange = { spec = spec.copy(watermarkText = it) }, label = { Text("Watermark") }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                        OutlinedTextField(value = spec.footerText, onValueChange = { spec = spec.copy(footerText = it) }, label = { Text("Footer") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(
                            value = content,
                            onValueChange = { content = it },
                            label = { Text(if (rawHtmlMode) "Custom HTML / CSS Body" else "Markdown / Tables Content") },
                            minLines = 6,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Real Code-Driven Exports
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    var autoPdfBusy by remember { mutableStateOf(false) }
                    Button(
                        enabled = !autoPdfBusy,
                        onClick = {
                            autoPdfBusy = true
                            scope.launch {
                                val fullHtml = app.arsumind.android.core.export.HtmlDocumentRenderer.render(spec, content, rawHtmlMode)
                                container.fileManager.saveAutoPdfFromHtml(
                                    title = spec.title,
                                    html = fullHtml,
                                    pageSize = spec.pageSize,
                                    orientation = spec.orientation
                                ).onSuccess { res ->
                                    snackbar.showSnackbar("Saved ${res.entity.name} (${res.pageCount} page(s), ${res.entity.sizeBytes / 1024} KB)")
                                    onOpenFiles()
                                }.onFailure { err ->
                                    snackbar.showSnackbar("Auto PDF failed: ${err.message ?: "error"}")
                                }
                                autoPdfBusy = false
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            when {
                                autoPdfBusy -> if (isHl) "PDF ban rahi hai..." else "Generating PDF..."
                                isHl -> "Auto PDF Banao (Direct Save)"
                                else -> "Create PDF Automatically"
                            }
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            WebViewPdfExporter.launchPrintToPdf(context, spec, content, rawHtmlMode) { msg ->
                                scope.launch { snackbar.showSnackbar(msg) }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isHl) "System Print Dialog (Vector PDF)" else "System Print Dialog")
                    }
                    var selfTestStatus by remember { mutableStateOf<String?>(null) }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                selfTestStatus = if (isHl) "Self-test chal raha hai..." else "Running self-test..."
                                val sampleReply = """
                                    ```htm
                                    <!DOCTYPE html>
                                    <html><head><title>Self Test Routine</title>
                                    <style>body{background:#fff;color:#000;font-family:sans-serif;padding:24px;}h1{color:#c62828;}</style>
                                    </head><body><h1>Healthy Morning Routine</h1><p>Self-test OK: Red, White & Black.</p>
                                """.trimIndent()
                                val doc = app.arsumind.android.core.export.HtmlBlockExtractor.detect(sampleReply)
                                if (doc == null) {
                                    selfTestStatus = "FAIL: HtmlBlockExtractor returned null"
                                    return@launch
                                }
                                val res = container.fileManager.saveAutoPdfFromHtml(doc.title, doc.html)
                                selfTestStatus = res.fold(
                                    onFailure = { "FAIL: ${it.message ?: "render error"}" },
                                    onSuccess = { out ->
                                        val check = app.arsumind.android.core.export.PdfVisualVerifier.verify(java.io.File(out.entity.filePath))
                                        if (check.isValid) "PASS: ${out.entity.name} · ${check.pageCount} page(s) · ${out.entity.sizeBytes / 1024} KB"
                                        else "FAIL: ${check.issue}"
                                    }
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (isHl) "Test Auto-PDF (Self-Test)" else "Run Auto-PDF Self-Test")
                    }
                    selfTestStatus?.let { status ->
                        Text(
                            text = status,
                            style = ArsuType.metadata,
                            color = if (status.startsWith("PASS")) colors.freeSuccess else if (status.startsWith("FAIL")) colors.errorBlocked else colors.cyanFocus
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    WebViewPdfExporter.saveHtmlArtifact(context, repo, spec, content, rawHtmlMode)
                                        .onSuccess { snackbar.showSnackbar("Saved ${it.name} to ARSU Files"); onOpenFiles() }
                                        .onFailure { snackbar.showSnackbar("Failed: ${it.message}") }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Save HTML", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    container.fileManager.saveXlsxFromMarkdown(spec.title, content)
                                        .onSuccess { snackbar.showSnackbar("Saved ${it.name} to ARSU Files") }
                                        .onFailure { snackbar.showSnackbar("Excel error: ${it.message}") }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.TableChart, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Excel (.xlsx)", maxLines = 1)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    container.fileManager.saveDocxFromMarkdown(spec.title, content)
                                        .onSuccess { snackbar.showSnackbar("Saved ${it.name} to ARSU Files") }
                                        .onFailure { snackbar.showSnackbar("Word error: ${it.message}") }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Word (.docx)", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    container.fileManager.savePptxFromMarkdown(spec.title, content)
                                        .onSuccess { snackbar.showSnackbar("Saved ${it.name} to ARSU Files") }
                                        .onFailure { snackbar.showSnackbar("PPT error: ${it.message}") }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Slideshow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Slides (.pptx)", maxLines = 1)
                        }
                    }
                }
            }

            // Offline Local Knowledge Search (RAG)
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.divider)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(if (isHl) "Local Knowledge Search (Offline RAG)" else "Local Knowledge Base Search", style = ArsuType.button, color = colors.primaryText)
                        OutlinedTextField(
                            value = ragQuery,
                            onValueChange = { ragQuery = it },
                            placeholder = { Text("Search saved chats & files offline...") },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        ragHits.forEach { hit ->
                            Text(
                                text = "• [${hit.entry.sourceType}] ${hit.entry.title}",
                                style = ArsuType.metadata,
                                color = colors.cyanFocus,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
