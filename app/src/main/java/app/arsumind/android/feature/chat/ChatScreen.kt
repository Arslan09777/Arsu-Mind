package app.arsumind.android.feature.chat

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ForkRight
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import app.arsumind.android.core.design.AppLanguage
import app.arsumind.android.core.design.ArsuMark
import app.arsumind.android.core.design.ArsuSpacing
import app.arsumind.android.core.design.ArsuTheme
import app.arsumind.android.core.design.ArsuType
import app.arsumind.android.core.design.CostStatusBadge
import app.arsumind.android.core.design.MarkdownText
import app.arsumind.android.core.design.StatusPill
import app.arsumind.android.core.export.DocumentExporter
import app.arsumind.android.core.security.HostValidator
import app.arsumind.android.data.AttachmentEntity
import app.arsumind.android.data.AttachmentStore
import app.arsumind.android.data.MessageEntity
import app.arsumind.android.domain.ChatAttachmentInput
import app.arsumind.android.domain.CostStatus
import app.arsumind.android.domain.MessageRole
import app.arsumind.android.domain.TurnState
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import app.arsumind.android.core.export.DocumentLayout
import java.io.File
import java.util.UUID

@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    attachmentStore: AttachmentStore,
    language: AppLanguage,
    showMenuButton: Boolean,
    onOpenDrawer: () -> Unit,
    onOpenModelsManager: () -> Unit,
    onOpenModelTesting: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenApiKeys: () -> Unit,
    onOpenSearch: () -> Unit = {},
    fileManager: app.arsumind.android.core.tools.FileGenerationManager? = null
) {
    val state by viewModel.uiState.collectAsState()
    val strictFree by viewModel.strictFreeEnabled.collectAsState()
    val candidates by viewModel.candidates.collectAsState()

    val colors = ArsuTheme.colors
    val s = ArsuTheme.strings
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val listState = rememberLazyListState()

    val fileFlow = remember(fileManager, state.chatId, state.isTemporary, state.isOfflineDemo) {
        val id = state.chatId
        if (fileManager != null && id != null && !state.isTemporary && !state.isOfflineDemo)
            fileManager.watchFiles(id)
        else kotlinx.coroutines.flow.flowOf(emptyList<app.arsumind.android.data.GeneratedFileEntity>())
    }
    val documents by fileFlow.collectAsState(initial = emptyList())
    val linked = remember(documents, state.chatId) {
        documents.filter { it.chatId == state.chatId }.groupBy { it.messageId }
    }
    var export by remember(state.chatId) { mutableStateOf<Pair<MessageEntity, String>?>(null) }
    var exporting by remember { mutableStateOf(false) }
    val hl = language == AppLanguage.HINGLISH
    export?.let { (msg, kind) ->
        var title by remember(msg.id) { mutableStateOf(DocumentLayout.title(msg.content)) }
        var draft by remember(msg.id) { mutableStateOf(msg.content) }
        var error by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { if (!exporting) export = null },
            containerColor = colors.raisedSheet,
            title = { Text(if (hl) "$kind banao" else "Create $kind", color = colors.primaryText) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    androidx.compose.material3.OutlinedTextField(
                        title, { title = it.take(80) }, label = { Text(if (hl) "File ka naam" else "Title") },
                        enabled = !exporting, singleLine = true
                    )
                    androidx.compose.material3.OutlinedTextField(
                        draft, { draft = it; error = null }, label = { Text(if (hl) "Content check karo" else "Review content") },
                        enabled = !exporting, minLines = 4, maxLines = 10
                    )
                    if (kind == "XLSX") Text(if (hl) "Har table alag sheet mein aayegi." else "Each table becomes a worksheet.", color = colors.secondaryText)
                    if (state.isTemporary) Text(if (hl) "Yeh copy ARSU Files mein rahegi." else "This copy will stay in ARSU Files.", color = colors.limitedWarning)
                    error?.let { Text(it, color = colors.errorBlocked) }
                }
            },
            confirmButton = {
                TextButton(enabled = !exporting && title.isNotBlank() && draft.isNotBlank(), onClick = {
                    exporting = true
                    scope.launch {
                        try {
                            val manager = requireNotNull(fileManager)
                            val chat = state.chatId.takeUnless { state.isTemporary }
                            val messageId = msg.id.takeUnless { state.isTemporary }
                            val file = when (kind) {
                                "PDF" -> manager.savePdfFromMarkdown(title.trim(), draft, chat, messageId)
                                "XLSX" -> manager.saveXlsxFromMarkdown(title.trim(), draft, chat, messageId)
                                "CSV" -> manager.saveCsvFromMarkdown(title.trim(), draft, chat, messageId)
                                else -> manager.saveDocxFromMarkdown(title.trim(), draft, chat, messageId)
                            }.getOrThrow()
                            export = null
                            val intent = withContext(Dispatchers.IO) { manager.shareIntent(file) }
                            val shared = runCatching {
                                context.startActivity(Intent.createChooser(intent.getOrThrow(), file.name))
                            }.isSuccess
                            if (!shared) snackbar.showSnackbar(if (hl) "ARSU Files mein save hua" else "Saved in ARSU Files")
                        } catch (cancel: kotlinx.coroutines.CancellationException) {
                            throw cancel
                        } catch (e: Exception) {
                            error = if (kind == "XLSX" && e is IllegalArgumentException)
                                if (hl) "Excel ke liye headings aur rows wali table chahiye." else "Add a table with headers and at least one row."
                            else if (hl) "File save nahi hui. Storage check karo." else "Could not save file. Check device storage."
                        } finally { exporting = false }
                    }
                }) { Text(if (exporting) "…" else if (hl) "Save aur share" else "Save & share") }
            },
            dismissButton = { TextButton(enabled = !exporting, onClick = { export = null }) { Text(s.cancel) } }
        )
    }

    var showAttachMenu by remember { mutableStateOf(false) }
    var editingMessage by remember { mutableStateOf<MessageEntity?>(null) }
    var editingText by remember { mutableStateOf("") }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri -> uri?.let { viewModel.attachImage(it) } }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        if (success) pendingCameraUri?.let { viewModel.attachImage(it) }
        pendingCameraUri = null
    }

    LaunchedEffect(state.toastMessage) {
        state.toastMessage?.let {
            snackbar.showSnackbar(it)
            viewModel.clearToast()
        }
    }

    val isAtBottom by remember {
        derivedStateOf {
            val layout = listState.layoutInfo
            val total = layout.totalItemsCount
            if (total == 0) true
            else (layout.visibleItemsInfo.lastOrNull()?.index ?: 0) >= total - 2
        }
    }

    LaunchedEffect(state.messages.size) {
        if (isAtBottom && state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.lastIndex)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = ArsuSpacing.tabletChatMaxWidth)
                .align(Alignment.TopCenter)
        ) {
            // A. Top bar (64dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 64.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (showMenuButton) {
                    IconButton(onClick = onOpenDrawer, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Menu, contentDescription = "Menu", tint = colors.primaryText)
                    }
                } else {
                    Spacer(Modifier.width(12.dp))
                }

                // Model dropdown pill
                Surface(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .padding(horizontal = 4.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { viewModel.showModelPicker(true) },
                    shape = RoundedCornerShape(999.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.divider)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = when {
                                state.isOfflineDemo -> "Offline Demo"
                                state.pinnedCandidate != null -> state.pinnedCandidate!!.modelDisplayName
                                else -> s.smartAuto
                            },
                            style = ArsuType.button,
                            color = colors.primaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = colors.secondaryText, modifier = Modifier.size(18.dp))
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onOpenSearch,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = s.navSearch,
                            tint = colors.secondaryText,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = { viewModel.startTemporaryChat() },
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VisibilityOff,
                            contentDescription = s.tempChat,
                            tint = if (state.isTemporary) colors.cyanFocus else colors.secondaryText,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = { viewModel.startNewChat() },
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(Icons.Rounded.AddComment, contentDescription = s.newChat, tint = colors.primaryText)
                    }
                }
            }

            // Compact status row: Free only badge (tap opens details, NOT direct toggle!) + provider
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = ArsuSpacing.horizontalMargin, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatusPill(
                    label = if (strictFree) s.freeOnly else s.paidAllowed,
                    icon = if (strictFree) Icons.Rounded.Shield else Icons.Rounded.Warning,
                    tint = if (strictFree) colors.freeSuccess else colors.errorBlocked,
                    onClick = { viewModel.showPricingSheet(true) }
                )
                if (!state.isOfflineDemo && !state.isTemporary) {
                    StatusPill(
                        label = if (state.agentEnabled) "Agent ON" else "Agent OFF",
                        icon = Icons.Rounded.ForkRight,
                        tint = if (state.agentEnabled) colors.cyanFocus else colors.secondaryText,
                        onClick = { viewModel.toggleAgent() }
                    )
                }
                if (!state.isOfflineDemo) {
                    val wsMode = state.webSearchMode
                    val wsLabel = when (wsMode) {
                        app.arsumind.android.core.tools.WebSearchMode.AUTO -> "Web: Auto"
                        app.arsumind.android.core.tools.WebSearchMode.ON -> "Web: ON"
                        app.arsumind.android.core.tools.WebSearchMode.OFF -> "Web: OFF"
                    }
                    val wsTint = when (wsMode) {
                        app.arsumind.android.core.tools.WebSearchMode.ON -> colors.freeSuccess
                        app.arsumind.android.core.tools.WebSearchMode.AUTO -> colors.cyanFocus
                        app.arsumind.android.core.tools.WebSearchMode.OFF -> colors.secondaryText
                    }
                    StatusPill(
                        label = wsLabel,
                        icon = Icons.Rounded.Search,
                        tint = wsTint,
                        onClick = { viewModel.cycleWebSearchMode() }
                    )
                }
                if (state.isOfflineDemo) {
                    StatusPill(
                        label = s.offlineDemoLabel,
                        icon = Icons.Rounded.Lock,
                        tint = colors.cyanFocus
                    )
                } else if (state.activeProviderLabel.isNotBlank()) {
                    Text(
                        text = state.activeProviderLabel,
                        style = ArsuType.metadata,
                        color = colors.secondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Temporary chat persistent privacy banner
            if (state.isTemporary) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ArsuSpacing.horizontalMargin, vertical = 6.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = colors.cyanFocus.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, colors.cyanFocus.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.VisibilityOff, contentDescription = null, tint = colors.cyanFocus, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(s.tempChatBanner, style = ArsuType.metadata, color = colors.cyanFocus)
                    }
                }
            }

            // B. Empty state vs C. Conversation
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (state.messages.isEmpty()) {
                    EmptyChatView(
                        isOfflineDemo = state.isOfflineDemo,
                        showAgentSamples = state.agentEnabled && !state.isTemporary,
                        hasKeys = candidates.isNotEmpty(),
                        onPickSuggestion = { viewModel.updateDraft(it) },
                        onOpenApiKeys = onOpenApiKeys
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = ArsuSpacing.horizontalMargin, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        items(state.messages, key = { it.id }) { rawMsg ->
                            val liveStreamText = state.streamingContent
                            val msg = if (rawMsg.id == state.streamingMessageId && liveStreamText != null) {
                                rawMsg.copy(content = liveStreamText, state = TurnState.STREAMING.name)
                            } else rawMsg
                            val detectedHtml = remember(msg.id, msg.content, msg.state) {
                                if (msg.role == MessageRole.ASSISTANT.name && msg.state != TurnState.STREAMING.name) {
                                    app.arsumind.android.core.export.HtmlBlockExtractor.detect(msg.content)
                                } else null
                            }
                            var autoConverting by remember(msg.id) { mutableStateOf(false) }
                            var autoError by remember(msg.id) { mutableStateOf<String?>(null) }
                            val runAutoConvert: () -> Unit = {
                                if (detectedHtml != null && fileManager != null && !autoConverting) {
                                    scope.launch {
                                        autoConverting = true
                                        autoError = null
                                        fileManager.saveAutoPdfFromHtml(
                                            title = detectedHtml.title,
                                            html = detectedHtml.html,
                                            chatId = state.chatId,
                                            messageId = msg.id
                                        ).onSuccess { res ->
                                            snackbar.showSnackbar(
                                                if (hl) "${res.entity.name} PDF ban gayi (${res.pageCount} page)"
                                                else "Saved ${res.entity.name} (${res.pageCount} page(s))"
                                            )
                                        }.onFailure { err ->
                                            autoError = err.message ?: "PDF conversion failed."
                                        }
                                        autoConverting = false
                                    }
                                }
                            }
                            if (detectedHtml != null && fileManager != null && linked[msg.id].isNullOrEmpty()) {
                                LaunchedEffect(msg.id, msg.state) {
                                    runAutoConvert()
                                }
                            }
                            MessageItemView(
                                message = msg,
                                hasFiles = !linked[msg.id].isNullOrEmpty(),
                                attachments = state.attachmentsByMessage[msg.id].orEmpty(),
                                onCopy = {
                                    clipboard.setText(AnnotatedString(msg.content))
                                    scope.launch { snackbar.showSnackbar(s.copied) }
                                },
                                onRetry = { viewModel.retryMessage(msg, language) },
                                onContinue = { viewModel.continueInterruptedReply(msg, language) },
                                onToggleBookmark = { viewModel.toggleBookmark(msg) },
                                onEditUser = {
                                    editingMessage = msg
                                    editingText = msg.content
                                },
                                onBranch = { viewModel.branchFromMessage(msg) },
                                onShare = {
                                    val send = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, msg.content)
                                    }
                                    context.startActivity(Intent.createChooser(send, s.share))
                                },
                                onExport = { kind -> export = msg to kind },
                                onDelete = { viewModel.deleteMessage(msg) },
                                onLinkClick = { url -> viewModel.requestOpenLink(url) },
                                onCopiedCode = { scope.launch { snackbar.showSnackbar(s.copied) } }
                            )
                            val citations = state.citationsByMessage[msg.id].orEmpty()
                            if (citations.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                        .padding(top = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    citations.forEachIndexed { idx, src ->
                                        val host = app.arsumind.android.core.tools.WebSearchEngine.hostOf(src.url)
                                        StatusPill(
                                            label = "[${idx + 1}] $host",
                                            icon = Icons.Rounded.Search,
                                            tint = colors.cyanFocus,
                                            onClick = { viewModel.requestOpenLink(src.url) }
                                        )
                                    }
                                }
                            }
                            if (autoConverting) {
                                Text(
                                    text = if (hl) "HTML se PDF automatically ban rahi hai..." else "Converting HTML to PDF automatically...",
                                    style = ArsuType.metadata,
                                    color = colors.cyanFocus,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            } else if (detectedHtml != null && fileManager != null && linked[msg.id].isNullOrEmpty()) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (autoError != null) {
                                        Text(
                                            text = autoError.orEmpty(),
                                            style = ArsuType.metadata,
                                            color = colors.errorBlocked,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    TextButton(onClick = runAutoConvert) {
                                        Text(if (hl) "PDF Banao" else "Convert to PDF", color = colors.cyanFocus)
                                    }
                                }
                            }
                            if (fileManager != null) {
                                linked[msg.id].orEmpty().forEach { file ->
                                    androidx.compose.runtime.key(file.id) {
                                        DocumentCard(file, fileManager, hl, snackbar)
                                    }
                                }
                            }
                        }
                    }

                    if (!isAtBottom && state.messages.isNotEmpty()) {
                        Surface(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 8.dp)
                                .clickable {
                                    scope.launch { listState.animateScrollToItem(state.messages.lastIndex) }
                                },
                            shape = RoundedCornerShape(999.dp),
                            color = colors.raisedSheet,
                            border = BorderStroke(1.dp, colors.cyanFocus.copy(alpha = 0.5f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = colors.cyanFocus, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(s.jumpToLatest, style = ArsuType.metadata, color = colors.primaryText)
                            }
                        }
                    }
                }
            }

            // Status / notice bar (polite accessibility announcement ONLY on status transitions)
            val turnBanner = when (state.turnState) {
                TurnState.CHECKING -> s.stateChecking
                TurnState.CONNECTING -> s.stateConnecting
                TurnState.WAITING_FOR_CONSENT -> s.stateWaitingConsent
                else -> state.statusNotice
            }
            if (!turnBanner.isNullOrBlank()) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ArsuSpacing.horizontalMargin, vertical = 4.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    shape = RoundedCornerShape(12.dp),
                    color = if (state.turnState == TurnState.BLOCKED) colors.errorBlocked.copy(alpha = 0.14f) else colors.surface,
                    border = BorderStroke(1.dp, if (state.turnState == TurnState.BLOCKED) colors.errorBlocked.copy(alpha = 0.5f) else colors.divider)
                ) {
                    Text(
                        text = turnBanner,
                        style = ArsuType.metadata,
                        color = if (state.turnState == TurnState.BLOCKED) colors.errorBlocked else colors.secondaryText,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            // D. Composer (min 56dp, radius 24dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ArsuSpacing.horizontalMargin, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (state.agentEnabled && state.draft.trim() == "/agent" && !state.isTemporary && !state.isOfflineDemo) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            "Invoice · PDF + Excel" to "Sample invoice PDF and Excel bana do",
                            "GST" to "/agent gst 500 18",
                            "Word" to "/agent Create a Word document about ",
                            "Slides" to "/agent Create a presentation about "
                        ).forEach { (label, value) ->
                            TextButton(onClick = {
                                viewModel.updateDraft(if (!hl && label.startsWith("Invoice")) "Create a sample invoice in PDF and Excel" else value)
                            }) { Text(label, color = colors.cyanFocus) }
                        }
                    }
                }
                if (state.pendingAttachments.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(state.pendingAttachments, key = { it.id }) { att ->
                            PendingAttachmentChip(att) { viewModel.removePendingAttachment(att.id) }
                        }
                    }
                }

                Surface(
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp),
                    shape = RoundedCornerShape(ArsuSpacing.composerRadius),
                    color = colors.surface,
                    border = BorderStroke(1.dp, if (state.draft.isEmpty()) colors.divider else colors.primary.copy(alpha = .6f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 6.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Box {
                            IconButton(
                                onClick = { showAttachMenu = true },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = s.attachPhoto, tint = colors.primaryText)
                            }
                            DropdownMenu(
                                expanded = showAttachMenu,
                                onDismissRequest = { showAttachMenu = false },
                                containerColor = colors.raisedSheet
                            ) {
                                if (state.agentEnabled && !state.isTemporary && !state.isOfflineDemo) {
                                    DropdownMenuItem(
                                        text = { Text(if (hl) "Agent se kaam karao" else "Ask Agent", color = colors.primaryText) },
                                        leadingIcon = { Icon(Icons.Rounded.ForkRight, null, tint = colors.cyanFocus) },
                                        onClick = {
                                            showAttachMenu = false
                                            viewModel.prepareAgent()
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(s.pickFromGallery, color = colors.primaryText) },
                                    leadingIcon = { Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, tint = colors.cyanFocus) },
                                    onClick = {
                                        showAttachMenu = false
                                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(s.takePhoto, color = colors.primaryText) },
                                    leadingIcon = { Icon(Icons.Rounded.CameraAlt, contentDescription = null, tint = colors.cyanFocus) },
                                    onClick = {
                                        showAttachMenu = false
                                        val file = File(attachmentStore.cameraDir, "cap_${UUID.randomUUID()}.jpg")
                                        val uri = FileProvider.getUriForFile(
                                            context,
                                            "${context.packageName}.fileprovider",
                                            file
                                        )
                                        pendingCameraUri = uri
                                        cameraLauncher.launch(uri)
                                    }
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 4.dp, vertical = 12.dp)
                        ) {
                            if (state.draft.isEmpty()) {
                                Text(s.askArsu, style = ArsuType.messageBody, color = colors.secondaryText.copy(alpha = 0.7f))
                            }
                            BasicTextField(
                                value = state.draft,
                                onValueChange = { viewModel.updateDraft(it) },
                                textStyle = ArsuType.messageBody.copy(color = colors.primaryText),
                                maxLines = 6,
                                cursorBrush = SolidColor(colors.cyanFocus),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        val canSend = state.draft.isNotBlank() || state.pendingAttachments.isNotEmpty()
                        Surface(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable(enabled = state.isStreaming || canSend) {
                                    if (state.isStreaming) {
                                        viewModel.stopGeneration()
                                    } else {
                                        viewModel.sendCurrentDraft(language)
                                    }
                                }
                                .semantics {
                                    contentDescription = if (state.isStreaming) s.stopGenerating else s.send
                                },
                            shape = CircleShape,
                            color = when {
                                state.isStreaming -> colors.errorBlocked
                                canSend -> colors.primary
                                else -> colors.raisedSheet
                            }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (state.isStreaming) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = null,
                                    tint = when {
                                        state.isStreaming -> colors.canvas
                                        canSend -> colors.onPrimary
                                        else -> colors.secondaryText.copy(alpha = 0.5f)
                                    },
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 84.dp)
        )
    }

    // Bottom sheets
    if (state.showModelPicker) {
        ModelPickerBottomSheet(
            candidates = candidates,
            selectedCandidate = state.pinnedCandidate,
            isAutoMode = state.pinnedCandidate == null,
            strictFreeEnabled = strictFree,
            hasPendingImages = state.pendingAttachments.isNotEmpty(),
            onSelectAuto = { viewModel.selectAutoMode() },
            onSelectManual = { viewModel.selectManualModel(it) },
            policy = viewModel.pickerPolicy.collectAsState().value,
            onOpenKeys = onOpenApiKeys,
            onOpenTesting = onOpenModelTesting,
            onOpenModelsManager = onOpenModelsManager,
            onDismiss = { viewModel.showModelPicker(false) }
        )
    }

    if (state.showPricingSheet) {
        PricingPolicyBottomSheet(
            strictFreeEnabled = strictFree,
            activeProviderName = state.activeProviderLabel,
            activeModelName = state.activeModelLabel,
            onOpenSettings = onOpenSettings,
            onDismiss = { viewModel.showPricingSheet(false) }
        )
    }

    // Image / Context / Text / Paid explicit confirmation dialog
    state.pendingConsent?.let { prompt ->
        val titleText = when {
            prompt.isPaidConfirmation -> s.paidConfirmTitle
            prompt.isContextConsent -> s.allowContextTitle
            prompt.isTextConsent -> s.allowTextTitle
            else -> s.sharePhotoWith(prompt.candidate.providerName)
        }
        val bodyText = when {
            prompt.isPaidConfirmation -> "${s.paidConfirmBody}\n\n${prompt.candidate.providerName} · ${prompt.candidate.modelDisplayName}"
            prompt.isContextConsent -> "${s.allowContextBody}\n\n${prompt.candidate.providerName}"
            prompt.isTextConsent -> "${s.allowTextBody}\n\n${prompt.candidate.providerName}"
            else -> "${s.consentImages}: ${prompt.candidate.providerName} (${prompt.candidate.modelDisplayName})"
        }
        val confirmLabel = when {
            prompt.isPaidConfirmation -> s.allowPaidOnce
            prompt.isContextConsent || prompt.isTextConsent -> s.allowAndSend
            else -> s.confirm
        }
        AlertDialog(
            onDismissRequest = { viewModel.dismissConsentPrompt() },
            containerColor = colors.raisedSheet,
            title = {
                Text(
                    text = titleText,
                    style = ArsuType.screenTitle,
                    color = colors.primaryText
                )
            },
            text = {
                Text(
                    text = bodyText,
                    style = ArsuType.metadata.copy(fontSize = 14.sp),
                    color = colors.secondaryText
                )
            },
            confirmButton = {
                TextButton(onClick = { viewModel.approvePendingConsentAndSend(language) }) {
                    Text(
                        text = confirmLabel,
                        color = if (prompt.isPaidConfirmation) colors.errorBlocked else colors.cyanFocus
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissConsentPrompt() }) {
                    Text(s.cancel, color = colors.secondaryText)
                }
            }
        )
    }

    // External link domain confirmation dialog
    state.pendingExternalUrl?.let { url ->
        val domain = remember(url) { HostValidator.extractHostOrFallback(url) }
        AlertDialog(
            onDismissRequest = { viewModel.dismissExternalLink() },
            containerColor = colors.raisedSheet,
            title = { Text(s.openExternalLinkTitle, style = ArsuType.screenTitle, color = colors.primaryText) },
            text = { Text(s.openExternalLinkBody(domain), style = ArsuType.metadata.copy(fontSize = 14.sp), color = colors.secondaryText) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.dismissExternalLink()
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                }) {
                    Text(s.continueBtn, color = colors.cyanFocus)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissExternalLink() }) {
                    Text(s.cancel, color = colors.secondaryText)
                }
            }
        )
    }

    // Temporary chat discard prompt
    if (state.showDiscardTempDialog) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissDiscardTempDialog() },
            containerColor = colors.raisedSheet,
            title = { Text(s.tempChatDiscardTitle, style = ArsuType.screenTitle, color = colors.primaryText) },
            text = { Text(s.tempChatDiscardBody, style = ArsuType.metadata.copy(fontSize = 14.sp), color = colors.secondaryText) },
            confirmButton = {
                TextButton(onClick = { viewModel.confirmDiscardTemporaryChat() }) {
                    Text(s.discard, color = colors.errorBlocked)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissDiscardTempDialog() }) {
                    Text(s.stay, color = colors.primaryText)
                }
            }
        )
    }

    // Edit user turn dialog (preserves previous branch)
    editingMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = { editingMessage = null },
            containerColor = colors.raisedSheet,
            title = { Text(s.editTurn, style = ArsuType.button, color = colors.primaryText) },
            text = {
                OutlinedTextField(
                    value = editingText,
                    onValueChange = { editingText = it },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    editingMessage = null
                    viewModel.editUserTurnAndResend(msg, editingText, language)
                }) {
                    Text(s.send, color = colors.cyanFocus)
                }
            },
            dismissButton = {
                TextButton(onClick = { editingMessage = null }) {
                    Text(s.cancel, color = colors.secondaryText)
                }
            }
        )
    }
}

@Composable
private fun EmptyChatView(
    isOfflineDemo: Boolean,
    showAgentSamples: Boolean,
    hasKeys: Boolean,
    onPickSuggestion: (String) -> Unit,
    onOpenApiKeys: () -> Unit
) {
    val colors = ArsuTheme.colors
    val s = ArsuTheme.strings

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = ArsuSpacing.sectionGap),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.size(84.dp).background(
                androidx.compose.ui.graphics.Brush.radialGradient(
                    listOf(colors.primary.copy(alpha = .22f), colors.canvas)
                ), CircleShape
            ), contentAlignment = Alignment.Center
        ) { ArsuMark(size = 52.dp, knockoutColor = colors.canvas) }
        Spacer(Modifier.height(16.dp))
        Text(
            text = s.emptyHeading,
            style = ArsuType.screenTitle,
            color = colors.primaryText,
            textAlign = TextAlign.Center
        )
        if (isOfflineDemo && !hasKeys) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = s.offlineDemoHint,
                style = ArsuType.metadata,
                color = colors.secondaryText,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(10.dp))
            TextButton(onClick = onOpenApiKeys) {
                Text(s.addApiKey, color = colors.cyanFocus)
            }
        }
        Spacer(Modifier.height(24.dp))

        val hinglish = s.language == AppLanguage.HINGLISH
        val actions = if (isOfflineDemo || !showAgentSamples) listOf(s.suggestion1, s.suggestion2, s.suggestion3)
            else listOf(if (hinglish) "Ek PDF banao with sample bills" else "Create a PDF with sample bills",
                if (hinglish) "Dummy data ki Excel banao" else "Create Excel with dummy data",
                if (hinglish) "Sample Word file banao" else "Create a sample Word file", s.suggestion1)
        actions.forEachIndexed { index, chip ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 5.dp)
                    .clickable { onPickSuggestion(chip) },
                shape = RoundedCornerShape(16.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, colors.divider)
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("0${index+1}", style = ArsuType.metadata, color = colors.cyanFocus)
                    Text(chip, style = ArsuType.button, color = colors.primaryText, modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
                    Text("↗", color = colors.primary)
                }
            }
        }
    }
}

@Composable
private fun PendingAttachmentChip(att: ChatAttachmentInput, onRemove: () -> Unit) {
    val colors = ArsuTheme.colors
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.raisedSheet,
        border = BorderStroke(1.dp, colors.cyanFocus.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Image, contentDescription = null, tint = colors.cyanFocus, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                text = "${att.sizeBytes / 1024} KB",
                style = ArsuType.metadata,
                color = colors.primaryText
            )
            IconButton(onClick = onRemove, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = "Remove", tint = colors.secondaryText, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun MessageItemView(
    message: MessageEntity,
    hasFiles: Boolean,
    attachments: List<AttachmentEntity>,
    onCopy: () -> Unit,
    onRetry: () -> Unit,
    onContinue: () -> Unit,
    onToggleBookmark: () -> Unit,
    onEditUser: () -> Unit,
    onBranch: () -> Unit,
    onShare: () -> Unit,
    onExport: (String) -> Unit,
    onDelete: () -> Unit,
    onLinkClick: (String) -> Unit,
    onCopiedCode: () -> Unit
) {
    val colors = ArsuTheme.colors
    val s = ArsuTheme.strings
    val isUser = message.role == MessageRole.USER.name
    var showMore by remember { mutableStateOf(false) }

    if (isUser) {
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            Surface(
                modifier = Modifier.widthIn(max = 310.dp),
                shape = RoundedCornerShape(
                    topStart = ArsuSpacing.bubbleRadius,
                    topEnd = ArsuSpacing.bubbleRadius,
                    bottomStart = ArsuSpacing.bubbleRadius,
                    bottomEnd = 6.dp
                ),
                color = colors.userBubble
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    if (attachments.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                            attachments.forEach { att ->
                                StatusPill(
                                    label = "${att.sizeBytes / 1024} KB",
                                    icon = Icons.Rounded.Image,
                                    tint = colors.cyanFocus
                                )
                            }
                        }
                    }
                    Text(message.content, style = ArsuType.messageBody, color = colors.primaryText)
                    Row(
                        modifier = Modifier.align(Alignment.End).padding(top = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        IconButton(onClick = onEditUser, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Rounded.Edit, contentDescription = s.editTurn, tint = colors.secondaryText, modifier = Modifier.size(15.dp))
                        }
                        IconButton(onClick = onCopy, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = s.copy, tint = colors.secondaryText, modifier = Modifier.size(15.dp))
                        }
                    }
                }
            }
        }
    } else {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // Actual provider & model header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    modifier = Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    text = message.modelId?.ifBlank { null } ?: message.providerName ?: "Arsu",
                    style = ArsuType.metadata.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.primary
                )
                message.costStatus?.let { raw ->
                    runCatching { CostStatus.valueOf(raw) }.getOrNull()?.let { st ->
                        CostStatusBadge(st, compact = true)
                    }
                }
            }

            if (message.omittedContextCount > 0) {
                Text(
                    text = s.contextOmittedCount(message.omittedContextCount),
                    style = ArsuType.metadata,
                    color = colors.limitedWarning
                )
            }

            var preview by remember(message.id) { mutableStateOf(false) }
            val htmlDoc = remember(message.id, message.content, message.state) {
                if (message.state == TurnState.COMPLETE.name) app.arsumind.android.core.export.HtmlBlockExtractor.detect(message.content) else null
            }
            val fold = (hasFiles && message.content.startsWith("# ") && message.state == TurnState.COMPLETE.name &&
                !message.content.contains("Save nahi hua") && !message.content.contains("Could not save")) ||
                htmlDoc != null
            if (fold) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = htmlDoc?.title ?: message.content.substringBefore('\n').removePrefix("# "),
                        modifier = Modifier.weight(1f),
                        style = ArsuType.button,
                        color = colors.primaryText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    TextButton(onClick = { preview = !preview }) {
                        Text(
                            text = if (preview) s.close else if (htmlDoc != null) "View HTML" else "Preview",
                            color = colors.cyanFocus
                        )
                    }
                }
                val noteOutside = remember(htmlDoc, message.content) {
                    if (htmlDoc != null) app.arsumind.android.core.export.HtmlBlockExtractor.textOutsideHtml(message.content) else ""
                }
                if (noteOutside.isNotBlank() && !preview) {
                    Text(noteOutside.take(280), style = ArsuType.metadata, color = colors.secondaryText)
                }
            }
            if ((!fold || preview) && message.content.isNotBlank()) {
                if (message.state == TurnState.STREAMING.name) {
                    Text(message.content, style = ArsuType.messageBody, color = colors.primaryText)
                } else MarkdownText(
                    markdown = message.content,
                    onLinkClick = onLinkClick,
                    onCopied = onCopiedCode
                )
            }

            if (message.state == TurnState.INTERRUPTED.name || message.state == TurnState.STOPPED.name || message.state == TurnState.BLOCKED.name) {
                val label = when (message.state) {
                    TurnState.INTERRUPTED.name -> s.stateInterrupted
                    TurnState.STOPPED.name -> s.stateStopped
                    else -> s.stateBlocked
                }
                val tint = if (message.state == TurnState.BLOCKED.name) colors.errorBlocked else colors.limitedWarning
                Text(
                    text = buildString {
                        append(label)
                        if (!message.errorSummary.isNullOrBlank()) append(" · ${message.errorSummary}")
                    },
                    style = ArsuType.metadata,
                    color = tint
                )
                if ((message.state == TurnState.INTERRUPTED.name || message.state == TurnState.STOPPED.name) && message.content.isNotBlank()) {
                    TextButton(onClick = onContinue, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                        Text(s.continueReply, style = ArsuType.metadata, color = colors.cyanFocus)
                    }
                }
            }

            // Footer: "Groq · <model> · 2.3 s" (omit unknown details)
            val footerParts = buildList {
                message.providerName?.takeIf { it.isNotBlank() }?.let { add(it) }

                message.latencyMs?.let { add(String.format("%.1f s", it / 1000.0)) }

            }
            if (footerParts.isNotEmpty()) {
                Text(
                    text = footerParts.joinToString(" · "),
                    style = ArsuType.metadata,
                    color = colors.secondaryText
                )
            }

            val ready = (!fold || preview) && message.content.isNotBlank() && message.state == TurnState.COMPLETE.name &&
                !app.arsumind.android.core.tools.ChatAgent.isIncomplete(message.content)
            val hasTable = remember(ready, message.content) {
                ready && '|' in message.content && DocumentExporter.hasMarkdownTable(message.content)
            }
            if (ready) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusPill(label = "PDF", icon = Icons.Rounded.PictureAsPdf, tint = colors.cyanFocus, onClick = { onExport("PDF") })
                    StatusPill(label = "Word", icon = Icons.Rounded.TableChart, tint = colors.primary, onClick = { onExport("DOCX") })
                    if (hasTable) StatusPill(label = "Excel", icon = Icons.Rounded.TableChart, tint = colors.freeSuccess, onClick = { onExport("XLSX") })
                }
            }

            // Action bar
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onCopy, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = s.copy, tint = colors.secondaryText, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onRetry, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Rounded.Refresh, contentDescription = s.retry, tint = colors.secondaryText, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onToggleBookmark, modifier = Modifier.size(40.dp)) {
                    Icon(
                        imageVector = if (message.isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        contentDescription = s.bookmark,
                        tint = if (message.isBookmarked) colors.cyanFocus else colors.secondaryText,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Box {
                    IconButton(onClick = { showMore = true }, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = s.more, tint = colors.secondaryText, modifier = Modifier.size(18.dp))
                    }
                    DropdownMenu(
                        expanded = showMore,
                        onDismissRequest = { showMore = false },
                        containerColor = colors.raisedSheet
                    ) {
                        if (ready) {
                            DropdownMenuItem(
                                text = { Text(s.exportPdf, color = colors.primaryText) },
                                leadingIcon = { Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, tint = colors.cyanFocus) },
                                onClick = { showMore = false; onExport("PDF") }
                            )
                            DropdownMenuItem(
                                text = { Text("CSV", color = colors.primaryText) },
                                leadingIcon = { Icon(Icons.Rounded.TableChart, contentDescription = null, tint = colors.freeSuccess) },
                                onClick = { showMore = false; onExport("CSV") }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(s.alternateReply, color = colors.primaryText) },
                            leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null, tint = colors.cyanFocus) },
                            onClick = { showMore = false; onRetry() }
                        )
                        DropdownMenuItem(
                            text = { Text(s.branchChat, color = colors.primaryText) },
                            leadingIcon = { Icon(Icons.Rounded.ForkRight, contentDescription = null, tint = colors.primary) },
                            onClick = { showMore = false; onBranch() }
                        )
                        DropdownMenuItem(
                            text = { Text(s.share, color = colors.primaryText) },
                            leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null, tint = colors.secondaryText) },
                            onClick = { showMore = false; onShare() }
                        )
                        DropdownMenuItem(
                            text = { Text(s.delete, color = colors.errorBlocked) },
                            leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = colors.errorBlocked) },
                            onClick = { showMore = false; onDelete() }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DocumentCard(
    file: app.arsumind.android.data.GeneratedFileEntity,
    manager: app.arsumind.android.core.tools.FileGenerationManager,
    hl: Boolean,
    snackbar: SnackbarHostState
) {
    val colors = ArsuTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val failed = if (hl) "File ya compatible app nahi mili." else "File or compatible viewer unavailable."
    var busy by remember { mutableStateOf(false) }
    val download = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(file.mimeType)) { uri ->
        if (uri != null) scope.launch {
            busy = true
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    File(file.filePath).inputStream().use { input ->
                        requireNotNull(context.contentResolver.openOutputStream(uri, "w")).use { out ->
                            check(input.copyTo(out) == file.sizeBytes)
                        }
                    }
                }.isSuccess
            }
            busy = false
            snackbar.showSnackbar(if (!ok) failed else if (hl) "File save ho gayi" else "File saved")
        }
    }
    fun launchFile(share: Boolean) {
        scope.launch {
            busy = true
            val intent = withContext(Dispatchers.IO) {
                if (share) manager.shareIntent(file) else manager.openIntent(file)
            }
            busy = false
            intent.mapCatching { context.startActivity(Intent.createChooser(it, file.name)) }
                .onFailure { snackbar.showSnackbar(failed) }
        }
    }
    Surface(
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        shape = RoundedCornerShape(20.dp), color = colors.surface,
        border = BorderStroke(1.dp, colors.primary.copy(alpha = .35f))
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(file.name, color = colors.primaryText, style = ArsuType.button)
            Text(file.category + "  ·  " + ((file.sizeBytes + 1023) / 1024) + " KB  ·  ARSU Files",
                style = ArsuType.metadata, color = colors.secondaryText)
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                TextButton(enabled = !busy, onClick = { launchFile(false) }) { Text(if (hl) "Kholo" else "Open", color = colors.primary) }
                TextButton(enabled = !busy, onClick = {
                    runCatching { download.launch(file.name) }.onFailure { scope.launch { snackbar.showSnackbar(failed) } }
                }) { Text("Download", color = colors.cyanFocus) }
                TextButton(enabled = !busy, onClick = { launchFile(true) }) { Text("Share", color = colors.primary) }
            }
        }
    }
}
