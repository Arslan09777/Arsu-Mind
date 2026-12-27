package app.arsumind.android.feature.chat

import android.net.Uri
import app.arsumind.android.core.tools.ChatAgent
import app.arsumind.android.core.tools.AgentExecutor
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.arsumind.android.app.AppContainer
import app.arsumind.android.core.design.AppLanguage
import app.arsumind.android.data.AttachmentEntity
import app.arsumind.android.data.AttemptEntity
import app.arsumind.android.data.ChatEntity
import app.arsumind.android.data.MessageEntity
import app.arsumind.android.data.RateLimitEntity
import app.arsumind.android.domain.ApiErrorKind
import app.arsumind.android.domain.ChatAttachmentInput
import app.arsumind.android.domain.ChatMode
import app.arsumind.android.domain.ChatTurnMessage
import app.arsumind.android.domain.ConsentScope
import app.arsumind.android.domain.Constants
import app.arsumind.android.domain.ContextBudgeter
import app.arsumind.android.domain.CostPolicyGate
import app.arsumind.android.domain.CostStatus
import app.arsumind.android.domain.DenyReason
import app.arsumind.android.domain.GateDecision
import app.arsumind.android.domain.GateRequestContext
import app.arsumind.android.domain.MessageRole
import app.arsumind.android.domain.ModelCapabilities
import app.arsumind.android.domain.ProviderType
import app.arsumind.android.domain.RetryPolicy
import app.arsumind.android.domain.RouteCandidate
import app.arsumind.android.domain.SmartAutoRouter
import app.arsumind.android.domain.StreamEvent
import app.arsumind.android.domain.TurnState
import app.arsumind.android.domain.UsageSource
import app.arsumind.android.core.network.ErrorNormalizer
import app.arsumind.android.providers.AdapterConfig
import app.arsumind.android.providers.StreamChatRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

data class PendingConsentPrompt(
    val candidate: RouteCandidate,
    val isPaidConfirmation: Boolean,
    val isImageConsent: Boolean,
    val isContextConsent: Boolean = false,
    val isTextConsent: Boolean = false,
    val userText: String,
    val attachments: List<ChatAttachmentInput>,
    val parentId: String?
)

data class ChatUiState(
    val chatId: String? = null,
    val chatTitle: String = "",
    val mode: ChatMode = ChatMode.AUTO,
    val pinnedCandidate: RouteCandidate? = null,
    val messages: List<MessageEntity> = emptyList(),
    val attachmentsByMessage: Map<String, List<AttachmentEntity>> = emptyMap(),
    val draft: String = "",
    val agentEnabled: Boolean = true,
    val pendingAttachments: List<ChatAttachmentInput> = emptyList(),
    val turnState: TurnState? = null,
    val activeProviderLabel: String = "",
    val activeModelLabel: String = "",
    val statusNotice: String? = null,
    val isStreaming: Boolean = false,
    val isTemporary: Boolean = false,
    val isOfflineDemo: Boolean = false,
    val pendingConsent: PendingConsentPrompt? = null,
    val pendingExternalUrl: String? = null,
    val showDiscardTempDialog: Boolean = false,
    val showModelPicker: Boolean = false,
    val showPricingSheet: Boolean = false,
    val toastMessage: String? = null,
    val lastOmittedContextCount: Int = 0,
    val webSearchMode: app.arsumind.android.core.tools.WebSearchMode = app.arsumind.android.core.tools.WebSearchMode.AUTO,
    val citationsByMessage: Map<String, List<app.arsumind.android.core.tools.WebSearchResult>> = emptyMap(),
    val streamingMessageId: String? = null,
    val streamingContent: String? = null
)

class ChatViewModel(private val container: AppContainer) : ViewModel() {
    private val repo = container.repository

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    val pickerPolicy = container.modelAccessPolicy
    val strictFreeEnabled: StateFlow<Boolean> = container.strictFreeEnabled

    val candidates: StateFlow<List<RouteCandidate>> = repo
        ?.observeAllRouteCandidates()
        ?.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
        ?: MutableStateFlow(emptyList())

    val activeChats: StateFlow<List<ChatEntity>> = repo
        ?.activeChats
        ?.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
        ?: MutableStateFlow(emptyList())

    private var chatObserveJob: Job? = null
    private var attachObserveJob: Job? = null
    private var activeStreamJob: Job? = null
    private var currentAttemptId: String? = null
    private var currentTurnId: String? = null
    private var chatLoadSeq: Long = 0L
    private var stoppedByUser = false

    // Temporary chat messages stay strictly in RAM — never persisted to SQLCipher or Trash!
    private val tempMessages = mutableListOf<MessageEntity>()
    private val tempAttachments = mutableMapOf<String, List<AttachmentEntity>>()

    init {
        viewModelScope.launch {
            val prefs = container.preferencesStore.preferencesFlow.first()
            val wsCfg = container.webSearchSettings.config.value
            _uiState.update { it.copy(webSearchMode = wsCfg.defaultMode) }
            if (prefs.offlineDemoMode) {
                startOfflineDemoChat()
            }
        }
    }

    fun updateDraft(text: String) {
        _uiState.update { it.copy(draft = text, statusNotice = null) }
    }

    fun prepareAgent() {
        _uiState.update { state ->
            if (state.isStreaming || state.isTemporary || state.isOfflineDemo) state
            else state.copy(agentEnabled = true, draft = "/agent " + state.draft.removePrefix("/agent "))
        }
    }

    fun toggleAgent() {
        _uiState.update { if (it.isStreaming) it else it.copy(agentEnabled = !it.agentEnabled) }
    }

    fun cycleWebSearchMode() {
        _uiState.update { state ->
            if (state.isStreaming) state
            else {
                val next = state.webSearchMode.next()
                container.webSearchSettings.setDefaultMode(next)
                state.copy(webSearchMode = next)
            }
        }
    }

    fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    fun showModelPicker(show: Boolean) {
        _uiState.update { it.copy(showModelPicker = show) }
    }

    fun showPricingSheet(show: Boolean) {
        _uiState.update { it.copy(showPricingSheet = show) }
    }

    fun requestOpenLink(url: String) {
        _uiState.update { it.copy(pendingExternalUrl = url) }
    }

    fun dismissExternalLink() {
        _uiState.update { it.copy(pendingExternalUrl = null) }
    }

    fun dismissConsentPrompt() {
        _uiState.update { it.copy(pendingConsent = null, turnState = null) }
    }

    fun dismissDiscardTempDialog() {
        _uiState.update { it.copy(showDiscardTempDialog = false) }
    }

    fun selectAutoMode() {
        _uiState.update {
            it.copy(
                mode = if (it.isTemporary) ChatMode.TEMPORARY else ChatMode.AUTO,
                pinnedCandidate = null,
                activeProviderLabel = "",
                activeModelLabel = "",
                statusNotice = null,
                showModelPicker = false
            )
        }
        persistChatRoute(null)
    }

    fun selectManualModel(candidate: RouteCandidate) {
        _uiState.update {
            it.copy(
                mode = if (it.isTemporary) ChatMode.TEMPORARY else ChatMode.MANUAL,
                pinnedCandidate = candidate,
                activeProviderLabel = candidate.providerName,
                activeModelLabel = candidate.modelDisplayName,
                showModelPicker = false,
                statusNotice = null
            )
        }
        persistChatRoute(candidate)
    }

    private fun persistChatRoute(candidate: RouteCandidate?) {
        val state = _uiState.value
        val chatId = state.chatId ?: return
        if (state.isTemporary || state.isOfflineDemo) return
        val db = repo?.db ?: return
        viewModelScope.launch {
            db.chatDao().updateRoute(
                chatId = chatId,
                mode = if (candidate == null) ChatMode.AUTO.name else ChatMode.MANUAL.name,
                providerId = candidate?.providerId,
                credentialId = candidate?.credentialId,
                modelId = candidate?.modelId
            )
        }
    }

    fun startNewChat() {
        val state = _uiState.value
        if (state.isTemporary && state.messages.isNotEmpty()) {
            _uiState.update { it.copy(showDiscardTempDialog = true) }
            return
        }
        stopGeneration()
        chatLoadSeq++
        clearTempState()
        chatObserveJob?.cancel()
        attachObserveJob?.cancel()
        _uiState.update {
            ChatUiState(
                mode = ChatMode.AUTO,
                isTemporary = false,
                isOfflineDemo = false
            )
        }
    }

    fun startTemporaryChat() {
        stopGeneration()
        clearTempState()
        chatObserveJob?.cancel()
        attachObserveJob?.cancel()
        _uiState.update {
            ChatUiState(
                chatId = "temp_${UUID.randomUUID()}",
                chatTitle = "Temporary chat",
                mode = ChatMode.TEMPORARY,
                isTemporary = true,
                isOfflineDemo = false
            )
        }
    }

    fun confirmDiscardTemporaryChat() {
        clearTempState()
        _uiState.update {
            ChatUiState(mode = ChatMode.AUTO, isTemporary = false, isOfflineDemo = false)
        }
    }

    private fun clearTempState() {
        tempMessages.clear()
        tempAttachments.clear()
        container.scope.launch(Dispatchers.IO) {
            container.attachmentStore.clearTempAttachments()
        }
    }

    fun startOfflineDemoChat() {
        chatObserveJob?.cancel()
        attachObserveJob?.cancel()
        val demoCandidate = RouteCandidate(
            providerId = ProviderType.FAKE.id,
            providerType = ProviderType.FAKE,
            providerName = "Local Demo",
            baseUrl = "local://demo",
            credentialId = "demo_cred",
            credentialAlias = "Local",
            vaultRef = "",
            quotaGroup = "local",
            modelId = "local-demo-preview",
            modelDisplayName = "Offline Demo (Not AI)",
            capabilities = ModelCapabilities(supportsText = true, supportsVision = false),
            contextLimit = 32_768,
            costEvidence = null,
            consent = ConsentScope(allowInAuto = true, allowText = true, allowContext = true),
            providerEnabled = true,
            credentialEnabled = true
        )
        _uiState.update {
            ChatUiState(
                chatId = "offline_demo",
                chatTitle = "Offline demo",
                mode = ChatMode.OFFLINE_DEMO,
                pinnedCandidate = demoCandidate,
                activeProviderLabel = "Local Demo",
                activeModelLabel = "Offline Demo (Not AI)",
                isOfflineDemo = true
            )
        }
    }

    fun openChat(chatId: String) {
        val database = repo?.db ?: return
        stopGeneration()
        chatObserveJob?.cancel()
        attachObserveJob?.cancel()
        clearTempState()
        val seq = ++chatLoadSeq

        viewModelScope.launch {
            val chat = database.chatDao().getChat(chatId) ?: return@launch
            val cands = repo.getRouteCandidatesSnapshot()
            if (seq != chatLoadSeq) return@launch
            val pinned = if (chat.mode == ChatMode.MANUAL.name && chat.pinnedModelId != null) {
                cands.firstOrNull {
                    it.providerId == chat.pinnedProviderId && it.modelId == chat.pinnedModelId
                }
            } else null

            _uiState.update {
                ChatUiState(
                    chatId = chat.id,
                    chatTitle = chat.title,
                    mode = runCatching { ChatMode.valueOf(chat.mode) }.getOrDefault(ChatMode.AUTO),
                    pinnedCandidate = pinned,
                    activeProviderLabel = pinned?.providerName.orEmpty(),
                    activeModelLabel = pinned?.modelDisplayName.orEmpty(),
                    isTemporary = false,
                    isOfflineDemo = false
                )
            }

            chatObserveJob = viewModelScope.launch {
                database.messageDao().observeActiveMessages(chatId).collect { msgs ->
                    if (seq == chatLoadSeq) _uiState.update { it.copy(messages = msgs) }
                }
            }
            attachObserveJob = viewModelScope.launch {
                database.attachmentDao().observeForChat(chatId).collect { atts ->
                    if (seq == chatLoadSeq) _uiState.update { it.copy(attachmentsByMessage = atts.groupBy { a -> a.messageId }) }
                }
            }
        }
    }

    fun attachImage(uri: Uri) {
        val isTemp = _uiState.value.isTemporary || _uiState.value.isOfflineDemo
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                container.attachmentStore.importAndEncryptImage(uri, temporary = isTemp)
            }
            res.onSuccess { att ->
                _uiState.update { it.copy(pendingAttachments = it.pendingAttachments + att) }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        toastMessage = if (err.message == "IMAGE_TOO_LARGE") "Image is too large" else "Could not attach image"
                    )
                }
            }
        }
    }

    fun removePendingAttachment(id: String) {
        val target = _uiState.value.pendingAttachments.firstOrNull { it.id == id } ?: return
        _uiState.update { it.copy(pendingAttachments = it.pendingAttachments.filterNot { a -> a.id == id }) }
        viewModelScope.launch(Dispatchers.IO) {
            container.attachmentStore.deleteRef(target.privateRef)
        }
    }

    fun sendCurrentDraft(language: AppLanguage, paidConfirmedOnce: Boolean = false) {
        val state = _uiState.value
        val text = state.draft.trim()
        val atts = state.pendingAttachments
        if (text.equals("/agent", true) && state.agentEnabled) {
            _uiState.update { it.copy(toastMessage = if (language == AppLanguage.HINGLISH)
                "Kaam likho ya shortcut chuno." else "Describe a task or choose a shortcut.") }
            return
        }
        if (text.isEmpty() && atts.isEmpty()) return
        if (state.isStreaming) return

        sendMessageInternal(
            text = text,
            attachments = atts,
            parentId = state.messages.lastOrNull()?.id,
            language = language,
            paidConfirmedOnce = paidConfirmedOnce,
            clearComposer = true
        )
    }

    fun approvePendingConsentAndSend(language: AppLanguage) {
        val prompt = _uiState.value.pendingConsent ?: return
        _uiState.update { it.copy(pendingConsent = null) }
        viewModelScope.launch {
            if (prompt.isImageConsent || prompt.isContextConsent || prompt.isTextConsent) {
                repo?.updateProviderConsent(
                    prompt.candidate.providerId,
                    prompt.candidate.consent.copy(
                        allowImages = prompt.candidate.consent.allowImages || prompt.isImageConsent,
                        allowContext = prompt.candidate.consent.allowContext || prompt.isContextConsent,
                        allowText = prompt.candidate.consent.allowText || prompt.isTextConsent
                    )
                )
            }
            sendMessageInternal(
                text = prompt.userText,
                attachments = prompt.attachments,
                parentId = prompt.parentId,
                language = language,
                paidConfirmedOnce = prompt.isPaidConfirmation,
                clearComposer = true
            )
        }
    }

    fun retryMessage(assistantMessage: MessageEntity, language: AppLanguage) {
        if (_uiState.value.isStreaming) return
        val msgs = _uiState.value.messages
        val idx = msgs.indexOfFirst { it.id == assistantMessage.id }
        val userMsg = if (idx > 0) msgs.subList(0, idx).lastOrNull { it.role == MessageRole.USER.name } else null
        if (userMsg == null) return
        val atts = _uiState.value.attachmentsByMessage[userMsg.id].orEmpty().map {
            ChatAttachmentInput(it.id, it.privateRef, it.mimeType, it.sizeBytes, width = it.width, height = it.height)
        }
        sendMessageInternal(
            text = userMsg.content,
            attachments = atts,
            parentId = userMsg.parentId,
            language = language,
            paidConfirmedOnce = false,
            clearComposer = false,
            reuseUserMessageId = userMsg.id,
            replaceAssistantMessageId = assistantMessage.id,
            replaceAssistantCreatedAtMillis = assistantMessage.createdAtMillis
        )
    }

    fun editUserTurnAndResend(originalMsg: MessageEntity, newText: String, language: AppLanguage) {
        val clean = newText.trim()
        if (clean.isEmpty()) return
        val state = _uiState.value
        val chatId = state.chatId ?: return
        if (state.isStreaming) return
        viewModelScope.launch {
            // Check route availability BEFORE deactivating the existing branch so blocked edits never hide history!
            if (!state.isOfflineDemo) {
                val allCandidates = repo?.getRouteCandidatesSnapshot().orEmpty()
                val isAuto = state.pinnedCandidate == null
                val gateCtx = GateRequestContext(
                    strictFreeEnabled = container.strictFreeEnabled.value,
                    isAutoMode = isAuto,
                    includesContextHistory = true,
                    hasAttachments = false
                )
                val canProceed = if (isAuto) {
                    withContext(Dispatchers.Default) {
                        SmartAutoRouter.rank(
                        allCandidates, clean, false, ContextBudgeter.estimateTokens(clean), null, emptySet(), gateCtx
                        ).isNotEmpty()
                    }
                } else {
                    val pinned = state.pinnedCandidate!!
                    val fresh = allCandidates.firstOrNull {
                        it.providerId == pinned.providerId && it.credentialId == pinned.credentialId && it.modelId == pinned.modelId
                    } ?: pinned
                    CostPolicyGate.evaluate(fresh, gateCtx) is GateDecision.Allow
                }
                if (!canProceed) {
                    _uiState.update {
                        it.copy(
                            turnState = TurnState.BLOCKED,
                            statusNotice = "No eligible model available for edited message. Existing chat preserved."
                        )
                    }
                    return@launch
                }
            }
            if (!state.isTemporary && !state.isOfflineDemo) {
                repo?.db?.messageDao()?.deactivateBranchFrom(chatId, originalMsg.createdAtMillis)
            } else {
                tempMessages.removeAll { it.createdAtMillis >= originalMsg.createdAtMillis }
                _uiState.update { it.copy(messages = tempMessages.toList()) }
            }
            sendMessageInternal(
                text = clean,
                attachments = emptyList(),
                parentId = originalMsg.parentId,
                language = language,
                paidConfirmedOnce = false,
                clearComposer = false
            )
        }
    }

    fun branchFromMessage(message: MessageEntity) {
        val state = _uiState.value
        if (state.isTemporary || state.isOfflineDemo) return
        val database = repo?.db ?: return
        viewModelScope.launch {
            val newChatId = UUID.randomUUID().toString()
            val now = System.currentTimeMillis()
            val newChat = ChatEntity(
                id = newChatId,
                title = "${state.chatTitle} (branch)",
                mode = state.mode.name,
                pinnedProviderId = state.pinnedCandidate?.providerId,
                pinnedCredentialId = state.pinnedCandidate?.credentialId,
                pinnedModelId = state.pinnedCandidate?.modelId,
                createdAtMillis = now,
                updatedAtMillis = now
            )
            database.chatDao().upsert(newChat)
            val prefix = state.messages.filter { it.createdAtMillis <= message.createdAtMillis }
            val cloned = prefix.map { it.copy(id = UUID.randomUUID().toString(), chatId = newChatId) }
            database.messageDao().upsertAll(cloned)
            openChat(newChatId)
        }
    }

    fun toggleBookmark(msg: MessageEntity) {
        val next = !msg.isBookmarked
        if (_uiState.value.isTemporary || _uiState.value.isOfflineDemo) {
            val idx = tempMessages.indexOfFirst { it.id == msg.id }
            if (idx >= 0) {
                tempMessages[idx] = tempMessages[idx].copy(isBookmarked = next)
                _uiState.update { it.copy(messages = tempMessages.toList()) }
            }
            return
        }
        viewModelScope.launch {
            repo?.db?.messageDao()?.setBookmarked(msg.id, next)
        }
    }

    fun deleteMessage(msg: MessageEntity) {
        if (_uiState.value.isTemporary || _uiState.value.isOfflineDemo) {
            tempMessages.removeAll { it.id == msg.id }
            _uiState.update { it.copy(messages = tempMessages.toList()) }
            return
        }
        viewModelScope.launch {
            repo?.db?.messageDao()?.deleteById(msg.id)
        }
    }

    fun continueInterruptedReply(assistantMsg: MessageEntity, language: AppLanguage) {
        val prompt = "Continue your previous reply cleanly from where it stopped. Do not repeat earlier paragraphs."
        sendMessageInternal(
            text = prompt,
            attachments = emptyList(),
            parentId = assistantMsg.id,
            language = language,
            paidConfirmedOnce = false,
            clearComposer = false
        )
    }

    fun stopGeneration() {
        stoppedByUser = true
        currentAttemptId?.let { container.providerRegistry.cancelAllForAttempt(it) }
        activeStreamJob?.cancel()
        activeStreamJob = null
        _uiState.update { it.copy(isStreaming = false, turnState = TurnState.STOPPED, statusNotice = null) }
    }

    private suspend fun generate(
        plan: ChatAgent.Plan, draft: ChatAgent.Draft, chat: String, message: String, hl: Boolean
    ): String {
        val failed = AgentExecutor(container.fileManager).execute(plan, draft, chat, message) { ext ->
            _uiState.update { it.copy(turnState = TurnState.STREAMING, statusNotice = if (hl) "$ext ban raha hai…" else "Creating $ext…") }
        }
        if (failed.isNotEmpty() && failed.size == plan.formats.distinct().size) {
            throw java.io.IOException("Could not create " + failed.joinToString())
        }
        val notice = if (failed.isEmpty()) "" else if (hl)
            "\n\nSave nahi hua · ${failed.joinToString()}. Data aur storage check karo."
            else "\n\nCould not save ${failed.joinToString()}. Check the data and available storage."
        return draft.preview() + notice
    }

    private fun sendMessageInternal(
        text: String,
        attachments: List<ChatAttachmentInput>,
        parentId: String?,
        language: AppLanguage,
        paidConfirmedOnce: Boolean,
        clearComposer: Boolean,
        reuseUserMessageId: String? = null,
        replaceAssistantMessageId: String? = null,
        replaceAssistantCreatedAtMillis: Long? = null
    ) {
        stoppedByUser = false
        val turnId = UUID.randomUUID().toString()
        currentTurnId = turnId

        activeStreamJob?.cancel()
        activeStreamJob = viewModelScope.launch {
            var chatId: String? = null
            var assistantMsg: MessageEntity? = null
            val state = _uiState.value
            val ephemeral = state.isTemporary || state.isOfflineDemo
            try {
                _uiState.update {
                    it.copy(
                        turnState = TurnState.CHECKING,
                        statusNotice = null,
                        isStreaming = true
                    )
                }

                val isAuto = state.pinnedCandidate == null && !state.isOfflineDemo
                val strictFree = container.strictFreeEnabled.value
                val now = System.currentTimeMillis()
                val hl = language == AppLanguage.HINGLISH
                val prior = if (reuseUserMessageId == null) state.messages else
                    state.messages.takeWhile { it.id != reuseUserMessageId }
                val recent = prior.asReversed().asSequence().filter { it.role == MessageRole.USER.name }
                    .take(4).map { it.content.take(1500) }.toList().asReversed()
                val previous = prior.lastOrNull { it.role == MessageRole.ASSISTANT.name && it.state == TurnState.COMPLETE.name }
                val plan = if (ephemeral || !state.agentEnabled) null else withContext(Dispatchers.Default) {
                    ChatAgent.resolve(text, recent, previous?.content, attachments.isNotEmpty())
                }
                if (plan != null && attachments.isEmpty()) {
                    // A sample or a direct re-export needs no provider, API key or paid request.
                    val source = previous?.content.orEmpty()
                    val calculation = if (plan.kind == "assistant") ChatAgent.localCalculation(text) else null
                    val local = calculation?.let { ChatAgent.Draft(if (hl) "Hisaab" else "Calculation", it) }
                        ?: ChatAgent.localSample(plan, hl) ?: if (
                        plan.reuse && source.startsWith("# ") && source.contains('\n') &&
                        previous != null && container.fileManager.watchFiles(previous.chatId).first().any { it.messageId == previous.id }
                    ) ChatAgent.Draft(source.substringBefore('\n').removePrefix("# ").take(80),
                        source.substringAfter('\n').trim()) else null
                    if (local != null) {
                        val chat = ensureChatId(text, state)
                        chatId = chat
                        val user = reuseUserMessageId ?: UUID.randomUUID().toString()
                        if (reuseUserMessageId == null) saveMessage(chat, MessageEntity(
                            id = user, chatId = chat, parentId = parentId, role = MessageRole.USER.name,
                            content = text, state = TurnState.COMPLETE.name, createdAtMillis = now
                        ), false)
                        val result = MessageEntity(
                            id = replaceAssistantMessageId ?: UUID.randomUUID().toString(),
                            chatId = chat, parentId = user, role = MessageRole.ASSISTANT.name,
                            content = local.preview(), state = TurnState.CONNECTING.name,
                            providerName = "ARSU Tools", createdAtMillis = replaceAssistantCreatedAtMillis ?: now + 1
                        )
                        assistantMsg = result
                        saveMessage(chat, result, false)
                        if (clearComposer) _uiState.update { it.copy(draft = "") }
                        val rendered = generate(plan, local, chat, result.id, hl)
                        saveMessage(chat, result.copy(content = rendered, state = TurnState.COMPLETE.name), false)
                        if (turnId == currentTurnId) _uiState.update {
                            it.copy(isStreaming = false, turnState = TurnState.COMPLETE, statusNotice = null)
                        }
                        return@launch
                    }
                }
                val allCandidates = if (state.isOfflineDemo) {
                    listOfNotNull(state.pinnedCandidate)
                } else {
                    repo?.getRouteCandidatesSnapshot().orEmpty()
                }

                val excludedIds = setOfNotNull(reuseUserMessageId, replaceAssistantMessageId)
                // Skip blank/failed turns so strict alternating-role APIs never receive empty assistant content.
                val historyMessages = state.messages.filter {
                    it.id !in excludedIds &&
                        it.content.isNotBlank() &&
                        (it.role == MessageRole.USER.name || it.role == MessageRole.ASSISTANT.name)
                }
                val lastAssistant = historyMessages.lastOrNull { it.role == MessageRole.ASSISTANT.name }
                val stickyRouteKey = lastAssistant?.let { prev ->
                    allCandidates.firstOrNull {
                        it.providerId == prev.providerId && it.modelId == prev.modelId
                    }?.let { SmartAutoRouter.routeKey(it) }
                }
                val gateCtx = GateRequestContext(
                    strictFreeEnabled = strictFree,
                    isAutoMode = isAuto,
                    includesContextHistory = historyMessages.isNotEmpty(),
                    hasAttachments = attachments.isNotEmpty(),
                    paidConfirmedByUserOnce = paidConfirmedOnce,
                    policy = container.modelAccessPolicy.value,
                    nowMillis = now
                )

                // Resolve candidate route(s) via CostPolicyGate + SmartAutoRouter BEFORE touching DB or secrets!
                val rankedRoutes: List<Pair<RouteCandidate, String>> = if (state.isOfflineDemo && state.pinnedCandidate != null) {
                    listOf(state.pinnedCandidate to "Offline demo")
                } else if (isAuto) {
                    val estPromptTokens = ContextBudgeter.estimateTokens(text) + attachments.sumOf { it.estimatedTokens }
                    withContext(Dispatchers.Default) {
                        SmartAutoRouter.rank(
                        candidates = allCandidates,
                        prompt = text,
                        hasImages = attachments.isNotEmpty(),
                        estimatedPromptTokens = estPromptTokens,
                        currentRouteKey = stickyRouteKey,
                        gateContext = gateCtx
                        ).map { it.candidate to it.reason }
                    }
                } else {
                    val pinned = state.pinnedCandidate
                    if (pinned == null) {
                        emptyList()
                    } else {
                        val fresh = allCandidates.firstOrNull {
                            it.providerId == pinned.providerId &&
                                it.credentialId == pinned.credentialId &&
                                it.modelId == pinned.modelId
                        } ?: pinned
                        when (val decision = CostPolicyGate.evaluate(fresh, gateCtx)) {
                            is GateDecision.Allow -> listOf(fresh to "Pinned model")
                            is GateDecision.Deny -> {
                                handleGateDenied(decision, fresh, text, attachments, parentId)
                                return@launch
                            }
                        }
                    }
                }

                if (rankedRoutes.isEmpty()) {
                    // Inspect exact denial reasons instead of always saying "No free model available"!
                    val denials = allCandidates.mapNotNull { c ->
                        val autoEval = CostPolicyGate.evaluate(c, gateCtx.copy(strictFreeEnabled = true, isAutoMode = isAuto))
                        if (autoEval is GateDecision.Deny) c to autoEval else null
                    }
                    val missingContextCandidate = denials.firstOrNull { (c, d) ->
                        d.reason == DenyReason.MISSING_CONTEXT_CONSENT &&
                            CostPolicyGate.evaluate(
                                c.copy(consent = c.consent.copy(allowContext = true)),
                                gateCtx.copy(strictFreeEnabled = true, isAutoMode = isAuto)
                            ) is GateDecision.Allow
                    }?.first
                    val missingTextCandidate = denials.firstOrNull { (c, d) ->
                        d.reason == DenyReason.MISSING_TEXT_CONSENT &&
                            CostPolicyGate.evaluate(
                                c.copy(consent = c.consent.copy(allowText = true)),
                                gateCtx.copy(strictFreeEnabled = true, isAutoMode = isAuto)
                            ) is GateDecision.Allow
                    }?.first
                    if (missingContextCandidate != null) {
                        _uiState.update {
                            it.copy(
                                isStreaming = false,
                                turnState = TurnState.WAITING_FOR_CONSENT,
                                pendingConsent = PendingConsentPrompt(
                                    candidate = missingContextCandidate,
                                    isPaidConfirmation = false,
                                    isImageConsent = false,
                                    isContextConsent = true,
                                    userText = text,
                                    attachments = attachments,
                                    parentId = parentId
                                )
                            )
                        }
                        return@launch
                    }
                    if (missingTextCandidate != null) {
                        _uiState.update {
                            it.copy(
                                isStreaming = false,
                                turnState = TurnState.WAITING_FOR_CONSENT,
                                pendingConsent = PendingConsentPrompt(
                                    candidate = missingTextCandidate,
                                    isPaidConfirmation = false,
                                    isImageConsent = false,
                                    isTextConsent = true,
                                    userText = text,
                                    attachments = attachments,
                                    parentId = parentId
                                )
                            )
                        }
                        return@launch
                    }

                    val isHl = language == AppLanguage.HINGLISH
                    val detailedNotice = when {
                        allCandidates.isEmpty() ->
                            if (isHl) "Abhi koi model nahi hai. API Keys add karo ya Models refresh karo."
                            else "No models synced yet. Add an API key or tap Refresh in Models."
                        denials.any { it.second.reason == DenyReason.COOLDOWN_ACTIVE } &&
                            denials.all { it.second.reason == DenyReason.COOLDOWN_ACTIVE || it.second.reason == DenyReason.PAID_BLOCKED_STRICT_FREE || it.second.reason == DenyReason.UNKNOWN_COST_BLOCKED || it.second.reason == DenyReason.PAID_EXTRAS_RISK } ->
                            if (isHl) "Provider ki temporary limit khatam ho gayi hai. Thodi der baad try karo."
                            else denials.first { it.second.reason == DenyReason.COOLDOWN_ACTIVE }.second.detail
                        denials.any { it.second.reason == DenyReason.STALE_OR_MISSING_EVIDENCE } ->
                            if (isHl) "Pricing check purana ho gaya (>24h). Models mein jakar Refresh dabao."
                            else "Pricing check expired (>24h). Open Models and tap Refresh."
                        denials.any { it.second.reason == DenyReason.NOT_ALLOWED_IN_AUTO } ->
                            if (isHl) "Koi verified working model ready nahi hai. Drawer se 'Model Testing' kholo aur Start Testing dabao."
                            else "No verified working model ready yet. Open 'Model Testing' from the menu and tap Start Testing."
                        denials.any { it.second.reason == DenyReason.LIMITED_FREE_WITHOUT_HARD_STOP } ->
                            if (isHl) "Is model ka free quota limited hai. Models mein 'Review Access' check karo."
                            else "This model has a limited free quota. Open Models and tap Review Access."
                        attachments.isNotEmpty() ->
                            if (isHl) "Image support wala free working model available nahi hai."
                            else "No vision-capable working free model available. Check API keys or image consent."
                        else ->
                            if (isHl) "Koi working free model available nahi hai. Model Testing run karo."
                            else "No working free model available. Run Model Testing from the menu."
                    }

                    _uiState.update {
                        it.copy(
                            isStreaming = false,
                            turnState = TurnState.BLOCKED,
                            statusNotice = detailedNotice
                        )
                    }
                    return@launch
                }

                // Ensure chat record exists for persistent chats
                val resolvedChatId = ensureChatId(text, state)
                chatId = resolvedChatId
                val userMsgId = reuseUserMessageId ?: UUID.randomUUID().toString()
                if (reuseUserMessageId == null) {
                    val userMsgEntity = MessageEntity(
                        id = userMsgId,
                        chatId = resolvedChatId,
                        parentId = parentId,
                        role = MessageRole.USER.name,
                        content = text,
                        state = TurnState.COMPLETE.name,
                        createdAtMillis = now
                    )
                    saveMessage(resolvedChatId, userMsgEntity, ephemeral)
                    if (attachments.isNotEmpty()) {
                        val attEntities = attachments.map {
                            AttachmentEntity(
                                id = it.id,
                                messageId = userMsgId,
                                privateRef = it.privateRef,
                                mimeType = it.mimeType,
                                sizeBytes = it.sizeBytes,
                                width = it.width,
                                height = it.height,
                                consentScope = rankedRoutes.first().first.providerId
                            )
                        }
                        saveAttachments(userMsgId, attEntities, ephemeral)
                    }
                }

                if (clearComposer) {
                    _uiState.update { it.copy(draft = "", pendingAttachments = emptyList()) }
                }

                val assistantMsgId = replaceAssistantMessageId ?: UUID.randomUUID().toString()
                var currentAssistantMsg = MessageEntity(
                    id = assistantMsgId,
                    chatId = resolvedChatId,
                    parentId = userMsgId,
                    role = MessageRole.ASSISTANT.name,
                    content = "",
                    state = TurnState.CONNECTING.name,
                    errorSummary = null,
                    createdAtMillis = replaceAssistantCreatedAtMillis ?: (now + 1)
                )
                assistantMsg = currentAssistantMsg
                saveMessage(resolvedChatId, currentAssistantMsg, ephemeral)

                val historyTurns = historyMessages.map {
                    ChatTurnMessage(
                        role = runCatching { MessageRole.valueOf(it.role) }.getOrDefault(MessageRole.USER),
                        content = it.content
                    )
                }
                val currentTurn = ChatTurnMessage(MessageRole.USER, text, attachments)

                // Web Search & Research Pack (runs once per turn, strictly on Dispatchers.IO)
                var webSearchContextBlock = ""
                val wsMode = _uiState.value.webSearchMode
                val shouldSearchWeb = plan == null &&
                    !_uiState.value.isOfflineDemo &&
                    (wsMode == app.arsumind.android.core.tools.WebSearchMode.ON ||
                        (wsMode == app.arsumind.android.core.tools.WebSearchMode.AUTO &&
                            app.arsumind.android.core.tools.WebSearchEngine.shouldAutoSearch(text)))
                if (shouldSearchWeb && !stoppedByUser) {
                    val wsCfg = container.webSearchSettings.config.value
                    val query = app.arsumind.android.core.tools.WebSearchEngine.extractQuery(text)
                    _uiState.update {
                        it.copy(
                            statusNotice = if (hl) "Web search chal raha hai…" else "Searching the web…"
                        )
                    }
                    val searchResp = container.webSearchEngine.search(
                        query = query,
                        preferredProvider = wsCfg.preferredProvider,
                        tavilyKey = container.webSearchSettings.readApiKey(app.arsumind.android.core.tools.SearchProvider.TAVILY),
                        braveKey = container.webSearchSettings.readApiKey(app.arsumind.android.core.tools.SearchProvider.BRAVE),
                        serperKey = container.webSearchSettings.readApiKey(app.arsumind.android.core.tools.SearchProvider.SERPER),
                        maxResults = 5
                    )
                    if (searchResp.results.isNotEmpty() && !stoppedByUser) {
                        val excerpts = linkedMapOf<String, String>()
                        if (wsCfg.readPagesEnabled) {
                            val urlsToRead = (app.arsumind.android.core.tools.WebSearchEngine.extractUrls(text, 2) +
                                searchResp.results.take(2).map { it.url }).distinct().take(2)
                            _uiState.update {
                                it.copy(
                                    statusNotice = if (hl) "${urlsToRead.size} sources padhe ja rahe hain…"
                                    else "Reading ${urlsToRead.size} sources…"
                                )
                            }
                            urlsToRead.forEach { u ->
                                if (!stoppedByUser) {
                                    container.webSearchEngine.readPageExcerpt(u, 1500)?.let { ex ->
                                        excerpts[u] = ex
                                    }
                                }
                            }
                        }
                        webSearchContextBlock = app.arsumind.android.core.tools.WebSearchEngine.buildSearchContextBlock(
                            response = searchResp,
                            pageExcerpts = excerpts
                        )
                        _uiState.update { st ->
                            st.copy(
                                citationsByMessage = st.citationsByMessage + (assistantMsgId to searchResp.results),
                                statusNotice = if (hl) "${searchResp.results.size} web sources mil gaye (${searchResp.providerUsed})"
                                else "Found ${searchResp.results.size} web sources (${searchResp.providerUsed})"
                            )
                        }
                    } else if (!searchResp.error.isNullOrBlank() && wsMode == app.arsumind.android.core.tools.WebSearchMode.ON) {
                        _uiState.update {
                            it.copy(
                                statusNotice = if (hl) "Web search unavailable: ${searchResp.error}"
                                else "Web search unavailable: ${searchResp.error}"
                            )
                        }
                    }
                }

                val visited = mutableSetOf<String>()
                var attemptCount = 0
                var succeeded = false
                var lastError: app.arsumind.android.domain.NormalizedApiError? = null
                var lastErrorMsg: String? = null

                for ((candidate, reason) in rankedRoutes) {
                    if (stoppedByUser || attemptCount >= Constants.MAX_ATTEMPTS_PER_TURN) break
                    val routeKey = SmartAutoRouter.routeKey(candidate)
                    if (routeKey in visited) continue
                    visited.add(routeKey)
                    attemptCount++

                    // Re-verify gate IMMEDIATELY before attaching secret!
                    val recheck = CostPolicyGate.evaluate(
                        candidate,
                        gateCtx.copy(nowMillis = System.currentTimeMillis())
                    )
                    if (recheck is GateDecision.Deny) {
                        lastError = app.arsumind.android.domain.NormalizedApiError(
                            kind = ApiErrorKind.POLICY_BLOCKED,
                            safeMessage = recheck.detail
                        )
                        lastErrorMsg = recheck.detail
                        continue
                    }
                    val approvedStatus = (recheck as GateDecision.Allow).status

                    val apiKey = if (candidate.providerType.isFake) {
                        ""
                    } else {
                        val key = withContext(Dispatchers.IO) {
                            container.vault.readSecret(candidate.vaultRef)
                        }
                        if (key == null) {
                            lastErrorMsg = "API key unavailable for ${candidate.providerName}."
                            continue
                        }
                        key
                    }

                    val baseSystem = language.replyInstruction + (plan?.let { ChatAgent.prompt(it) }
                        ?: app.arsumind.android.core.export.DocumentBrief.instructions(text))
                    val budgeted = ContextBudgeter.fit(
                        systemPrompt = if (webSearchContextBlock.isBlank()) baseSystem else "$baseSystem\n\n$webSearchContextBlock",
                        historyTurns = historyTurns,
                        currentUserTurn = currentTurn,
                        modelContextLimit = candidate.contextLimit,
                        includeHistory = candidate.consent.allowContext || candidate.providerType.isFake
                    )

                    val attemptId = UUID.randomUUID().toString()
                    currentAttemptId = attemptId
                    val adapter = container.providerRegistry.adapterFor(candidate.providerType)
                    val switchLabel = if (attemptCount > 1) {
                        "Switched to ${candidate.modelDisplayName} · $reason"
                    } else null

                    currentAssistantMsg = currentAssistantMsg.copy(
                        state = TurnState.CONNECTING.name,
                        providerId = candidate.providerId,
                        providerName = candidate.providerName,
                        modelId = candidate.modelId,
                        costStatus = approvedStatus.name,
                        switchReason = switchLabel,
                        errorSummary = null,
                        omittedContextCount = budgeted.omittedMessageCount
                    )
                    assistantMsg = currentAssistantMsg
                    saveMessage(resolvedChatId, currentAssistantMsg, ephemeral)
                    _uiState.update {
                        it.copy(
                            activeProviderLabel = candidate.providerName,
                            activeModelLabel = candidate.modelDisplayName,
                            turnState = TurnState.CONNECTING,
                            lastOmittedContextCount = budgeted.omittedMessageCount
                        )
                    }

                    val buffer = StringBuilder()
                    var lastFlushMs = 0L
                    var hasEmittedOutput = false
                    var attemptFailed: app.arsumind.android.domain.NormalizedApiError? = null
                    var finalLatency: Long? = null
                    var finalFirstToken: Long? = null
                    var usagePrompt: Int? = null
                    var usageComp: Int? = null
                    var usageTotal: Int? = null
                    var usageCost: Double? = null
                    var usageSource = UsageSource.UNKNOWN

                    adapter.streamChat(
                        StreamChatRequest(
                            turnId = turnId,
                            attemptId = attemptId,
                            config = AdapterConfig(
                                providerId = candidate.providerId,
                                providerType = candidate.providerType,
                                baseUrl = candidate.baseUrl,
                                customHeaders = candidate.customHeaders,
                                quotaGroup = candidate.quotaGroup
                            ),
                            apiKey = apiKey,
                            modelId = candidate.modelId,
                            messages = budgeted.messagesToSend,
                            loadAttachmentBytes = { att -> container.attachmentStore.readDecryptedBytes(att.privateRef) }
                        )
                    ).collect { evt ->
                        if (stoppedByUser) return@collect
                        when (evt) {
                            is StreamEvent.Start -> {
                                _uiState.update { it.copy(turnState = TurnState.STREAMING,
                                    statusNotice = if (plan == null) null else if (hl) "Agent kaam kar raha hai…" else "Agent working…") }
                            }
                            is StreamEvent.Delta -> {
                                hasEmittedOutput = true
                                buffer.append(evt.text)
                                val t = System.currentTimeMillis()
                                val interval = if (buffer.length > 6000) 60L else 35L
                                if (t - lastFlushMs >= interval) {
                                    lastFlushMs = t
                                    if (plan == null) {
                                        val liveText = buffer.toString()
                                        _uiState.update {
                                            it.copy(
                                                turnState = TurnState.STREAMING,
                                                streamingMessageId = assistantMsgId,
                                                streamingContent = liveText
                                            )
                                        }
                                    } else {
                                        _uiState.update {
                                            it.copy(
                                                turnState = TurnState.STREAMING,
                                                statusNotice = if (hl) "Agent likh raha hai… (${buffer.length} chars)"
                                                else "Agent writing… (${buffer.length} chars)"
                                            )
                                        }
                                    }
                                }
                            }
                            is StreamEvent.Usage -> {
                                if (evt.usage.source != UsageSource.UNKNOWN) {
                                    usagePrompt = evt.usage.promptTokens
                                    usageComp = evt.usage.completionTokens
                                    usageTotal = evt.usage.totalTokens
                                    usageCost = evt.usage.estimatedCostUsd
                                    usageSource = evt.usage.source
                                }
                                evt.rateLimit?.let { rl ->
                                    repo?.db?.rateLimitDao()?.upsert(
                                        RateLimitEntity(
                                            quotaGroup = rl.quotaGroup,
                                            remainingRequests = rl.remainingRequests,
                                            remainingTokens = rl.remainingTokens,
                                            resetAtMillis = rl.resetAtMillis,
                                            cooldownUntilMillis = null,
                                            updatedAtMillis = System.currentTimeMillis()
                                        )
                                    )
                                }
                            }
                            is StreamEvent.Finish -> {
                                finalLatency = evt.latencyMs
                                finalFirstToken = evt.firstTokenMs
                            }
                            is StreamEvent.Failure -> {
                                attemptFailed = evt.error
                            }
                        }
                    }

                    // Flush final in-memory text overlay off once stream finishes (DB write happens right below).
                    if (_uiState.value.streamingMessageId == assistantMsgId) {
                        _uiState.update { it.copy(streamingMessageId = null, streamingContent = null) }
                    }

                    val parsed = if (plan != null && attemptFailed == null && !stoppedByUser) {
                        withContext(Dispatchers.Default) {
                            runCatching { ChatAgent.decode(plan, buffer.toString(), hl) }.getOrNull()
                        }
                    } else null
                    val badResponse = buffer.isBlank() || (plan != null && parsed == null)
                    // Record attempt stats (metadata only — NEVER store prompt text in attempts!)
                    val attemptStatus = when {
                        stoppedByUser -> "CANCELLED"
                        attemptFailed != null || badResponse -> "FAILED"
                        else -> "SUCCESS"
                    }
                    if (!candidate.providerType.isFake) {
                        repo?.db?.attemptDao()?.upsert(
                            AttemptEntity(
                                id = attemptId,
                                turnId = turnId,
                                providerId = candidate.providerId,
                                modelId = candidate.modelId,
                                quotaGroup = candidate.quotaGroup,
                                route = candidate.baseUrl,
                                status = attemptStatus,
                                errorKind = attemptFailed?.kind?.name ?: if (badResponse) "INVALID_OUTPUT" else null,
                                startedAtMillis = System.currentTimeMillis(),
                                latencyMs = finalLatency,
                                firstTokenMs = finalFirstToken,
                                promptTokens = usagePrompt,
                                completionTokens = usageComp,
                                totalTokens = usageTotal,
                                estimatedCostUsd = usageCost,
                                tokenSource = usageSource.name
                            )
                        )
                    }

                    if (stoppedByUser) {
                        currentAssistantMsg = currentAssistantMsg.copy(
                            content = if (plan == null) buffer.toString() else "",
                            state = TurnState.STOPPED.name,
                            latencyMs = finalLatency,
                            firstTokenMs = finalFirstToken
                        )
                        assistantMsg = currentAssistantMsg
                        saveMessage(resolvedChatId, currentAssistantMsg, ephemeral)
                        break
                    }

                    val err = attemptFailed
                    if (err == null) {
                        val content = buffer.toString()
                        if (badResponse) {
                            lastErrorMsg = if (plan != null) {
                                if (hl) "Sahi tool data nahi mila. Model badlein ya retry karein."
                                else "Invalid tool response. Retry or choose another model."
                            } else "Provider returned an empty response."
                            lastError = null
                            if (isAuto) continue
                            break
                        }
                        val output = if (plan == null) content else {
                            when (val reply = requireNotNull(parsed)) {
                                is ChatAgent.Reply.Answer -> reply.text
                                is ChatAgent.Reply.Ready -> generate(plan, reply.draft, resolvedChatId, assistantMsgId, hl)
                                is ChatAgent.Reply.Ask -> ChatAgent.question(plan, reply.question, hl)

                            }
                        }
                        currentAssistantMsg = currentAssistantMsg.copy(
                            content = output,
                            state = TurnState.COMPLETE.name,
                            errorSummary = null,
                            latencyMs = finalLatency,
                            firstTokenMs = finalFirstToken,
                            promptTokens = usagePrompt,
                            completionTokens = usageComp,
                            totalTokens = usageTotal,
                            tokenSource = usageSource.name
                        )
                        assistantMsg = currentAssistantMsg
                        saveMessage(resolvedChatId, currentAssistantMsg, ephemeral)
                        if (!candidate.providerType.isFake) {
                            repo?.markModelWorkingFromChat(
                                providerId = candidate.providerId,
                                modelId = candidate.modelId,
                                latencyMs = finalLatency,
                                firstTokenMs = finalFirstToken
                            )
                        }
                        succeeded = true
                        break
                    } else {
                        // Persist 429 cooldown for this quota group
                        RetryPolicy.computeCooldownMillis(err, System.currentTimeMillis())?.let { until ->
                            repo?.db?.rateLimitDao()?.upsert(
                                RateLimitEntity(
                                    quotaGroup = candidate.quotaGroup,
                                    cooldownUntilMillis = until,
                                    updatedAtMillis = System.currentTimeMillis()
                                )
                            )
                        }
                        lastError = err
                        val displaySummary = formatErrorSummary(err)
                        lastErrorMsg = displaySummary
                        repo?.logDiagnostic("stream", "${candidate.providerName} ${err.kind}: ${err.safeMessage}")

                        val canFallback = RetryPolicy.shouldFallback(
                            error = err,
                            isAutoMode = isAuto,
                            stoppedByUser = stoppedByUser,
                            hasEmittedOutput = hasEmittedOutput,
                            attemptCount = attemptCount
                        )
                        if (!canFallback) {
                            val nextState = if (isPolicyBlock(err.kind) && !hasEmittedOutput) {
                                TurnState.BLOCKED
                            } else {
                                TurnState.INTERRUPTED
                            }
                            currentAssistantMsg = currentAssistantMsg.copy(
                                content = if (plan == null) buffer.toString() else "",
                                state = nextState.name,
                                errorSummary = displaySummary,
                                latencyMs = finalLatency,
                                firstTokenMs = finalFirstToken
                            )
                            assistantMsg = currentAssistantMsg
                            saveMessage(resolvedChatId, currentAssistantMsg, ephemeral)
                            break
                        }
                    }
                }

                if (turnId != currentTurnId) return@launch

                if (!succeeded && !stoppedByUser && assistantMsg != null &&
                    assistantMsg.state != TurnState.INTERRUPTED.name && assistantMsg.state != TurnState.BLOCKED.name
                ) {
                    val isBlock = lastError != null && isPolicyBlock(lastError.kind)
                    assistantMsg = assistantMsg.copy(
                        state = if (isBlock) TurnState.BLOCKED.name else TurnState.INTERRUPTED.name,
                        errorSummary = lastErrorMsg ?: "All eligible routes exhausted."
                    )
                    saveMessage(resolvedChatId, assistantMsg, ephemeral)
                }

                currentAttemptId = null
                val finalUiTurnState = when {
                    stoppedByUser -> TurnState.STOPPED
                    succeeded -> TurnState.COMPLETE
                    lastError != null && isPolicyBlock(lastError.kind) -> TurnState.BLOCKED
                    else -> TurnState.INTERRUPTED
                }
                _uiState.update {
                    it.copy(
                        isStreaming = false,
                        turnState = finalUiTurnState,
                        statusNotice = if (!succeeded && !stoppedByUser) lastErrorMsg else null
                    )
                }
            } catch (e: CancellationException) {
                currentAttemptId?.let { container.providerRegistry.cancelAllForAttempt(it) }
                currentAttemptId = null
                throw e
            } catch (e: Exception) {
                val norm = ErrorNormalizer.fromException(e)
                val summary = if (e is java.io.IOException && e.message?.startsWith("Could not create ") == true) e.message.orEmpty() else formatErrorSummary(norm)
                repo?.logDiagnostic("chat", "${norm.kind}: ${norm.safeMessage}")
                val targetChatId = chatId
                val targetMsg = assistantMsg
                if (targetChatId != null && targetMsg != null) {
                    saveMessage(
                        targetChatId,
                        targetMsg.copy(state = TurnState.INTERRUPTED.name, errorSummary = summary),
                        ephemeral
                    )
                }
                currentAttemptId = null
                if (turnId == currentTurnId) {
                    _uiState.update {
                        it.copy(
                            isStreaming = false,
                            turnState = TurnState.INTERRUPTED,
                            statusNotice = summary
                        )
                    }
                }
            }
        }
    }

    private fun isPolicyBlock(kind: ApiErrorKind): Boolean = when (kind) {
        ApiErrorKind.POLICY_BLOCKED,
        ApiErrorKind.REDIRECT_BLOCKED,
        ApiErrorKind.SAFETY_REFUSAL -> true
        else -> false
    }

    private fun formatErrorSummary(err: app.arsumind.android.domain.NormalizedApiError): String {
        val prefix = when (err.kind) {
            ApiErrorKind.INTERNAL_ERROR -> "Internal error"
            ApiErrorKind.UNAUTHORIZED_401 -> "Invalid API key"
            ApiErrorKind.FORBIDDEN_403 -> "Access denied"
            ApiErrorKind.RATE_LIMITED_429 -> "Rate limited"
            ApiErrorKind.OFFLINE -> "No internet"
            ApiErrorKind.TIMEOUT -> "Network timeout"
            ApiErrorKind.SERVER_5XX -> "Provider server error"
            ApiErrorKind.POLICY_BLOCKED -> "Pricing/policy restriction"
            ApiErrorKind.SAFETY_REFUSAL -> "Safety refusal"
            ApiErrorKind.REDIRECT_BLOCKED -> "Redirect blocked"
            else -> null
        }
        return if (prefix != null && !err.safeMessage.startsWith(prefix, ignoreCase = true)) {
            "$prefix · ${err.safeMessage}"
        } else {
            err.safeMessage
        }
    }

    private fun handleGateDenied(
        decision: GateDecision.Deny,
        candidate: RouteCandidate,
        text: String,
        attachments: List<ChatAttachmentInput>,
        parentId: String?
    ) {
        when (decision.reason) {
            DenyReason.MISSING_IMAGE_CONSENT -> {
                _uiState.update {
                    it.copy(
                        isStreaming = false,
                        turnState = TurnState.WAITING_FOR_CONSENT,
                        pendingConsent = PendingConsentPrompt(
                            candidate = candidate,
                            isPaidConfirmation = false,
                            isImageConsent = true,
                            userText = text,
                            attachments = attachments,
                            parentId = parentId
                        )
                    )
                }
            }
            DenyReason.MISSING_CONTEXT_CONSENT -> {
                _uiState.update {
                    it.copy(
                        isStreaming = false,
                        turnState = TurnState.WAITING_FOR_CONSENT,
                        pendingConsent = PendingConsentPrompt(
                            candidate = candidate,
                            isPaidConfirmation = false,
                            isImageConsent = false,
                            isContextConsent = true,
                            userText = text,
                            attachments = attachments,
                            parentId = parentId
                        )
                    )
                }
            }
            DenyReason.MISSING_TEXT_CONSENT -> {
                _uiState.update {
                    it.copy(
                        isStreaming = false,
                        turnState = TurnState.WAITING_FOR_CONSENT,
                        pendingConsent = PendingConsentPrompt(
                            candidate = candidate,
                            isPaidConfirmation = false,
                            isImageConsent = false,
                            isTextConsent = true,
                            userText = text,
                            attachments = attachments,
                            parentId = parentId
                        )
                    )
                }
            }
            DenyReason.PAID_REQUIRES_MANUAL_CONFIRM -> {
                _uiState.update {
                    it.copy(
                        isStreaming = false,
                        turnState = TurnState.WAITING_FOR_CONSENT,
                        pendingConsent = PendingConsentPrompt(
                            candidate = candidate,
                            isPaidConfirmation = true,
                            isImageConsent = false,
                            userText = text,
                            attachments = attachments,
                            parentId = parentId
                        )
                    )
                }
            }
            else -> {
                _uiState.update {
                    it.copy(
                        isStreaming = false,
                        turnState = TurnState.BLOCKED,
                        statusNotice = decision.detail
                    )
                }
            }
        }
    }

    private suspend fun ensureChatId(firstPrompt: String, state: ChatUiState): String {
        val existing = state.chatId
        if (existing != null) {
            if (!state.isTemporary && !state.isOfflineDemo) {
                repo?.db?.chatDao()?.touchUpdatedAt(existing, System.currentTimeMillis())
            }
            return existing
        }
        val newId = UUID.randomUUID().toString()
        val title = repo?.generateLocalTitle(firstPrompt) ?: firstPrompt.take(40)
        val now = System.currentTimeMillis()
        val entity = ChatEntity(
            id = newId,
            title = title,
            mode = state.mode.name,
            pinnedProviderId = state.pinnedCandidate?.providerId,
            pinnedCredentialId = state.pinnedCandidate?.credentialId,
            pinnedModelId = state.pinnedCandidate?.modelId,
            createdAtMillis = now,
            updatedAtMillis = now
        )
        repo?.db?.chatDao()?.upsert(entity)
        _uiState.update { it.copy(chatId = newId, chatTitle = title) }
        chatObserveJob?.cancel()
        chatObserveJob = viewModelScope.launch {
            repo?.db?.messageDao()?.observeActiveMessages(newId)?.collect { msgs ->
                _uiState.update { it.copy(messages = msgs) }
            }
        }
        attachObserveJob?.cancel()
        attachObserveJob = viewModelScope.launch {
            repo?.db?.attachmentDao()?.observeForChat(newId)?.collect { atts ->
                _uiState.update { it.copy(attachmentsByMessage = atts.groupBy { a -> a.messageId }) }
            }
        }
        return newId
    }

    private suspend fun saveMessage(chatId: String, msg: MessageEntity, ephemeral: Boolean) {
        if (ephemeral) {
            val idx = tempMessages.indexOfFirst { it.id == msg.id }
            if (idx >= 0) tempMessages[idx] = msg else tempMessages.add(msg)
            _uiState.update { it.copy(messages = tempMessages.toList()) }
        } else {
            repo?.db?.messageDao()?.upsert(msg)
        }
    }

    private suspend fun saveAttachments(msgId: String, list: List<AttachmentEntity>, ephemeral: Boolean) {
        if (ephemeral) {
            tempAttachments[msgId] = list
            _uiState.update { it.copy(attachmentsByMessage = tempAttachments.toMap()) }
        } else {
            repo?.db?.attachmentDao()?.upsertAll(list)
        }
    }
}
