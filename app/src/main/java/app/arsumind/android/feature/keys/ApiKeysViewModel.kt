package app.arsumind.android.feature.keys

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.arsumind.android.core.security.HostValidationResult
import app.arsumind.android.core.security.HostValidator
import app.arsumind.android.core.security.LogRedactor
import app.arsumind.android.data.ArsuRepository
import app.arsumind.android.data.CredentialEntity
import app.arsumind.android.data.ProviderEntity
import app.arsumind.android.domain.ConsentScope
import app.arsumind.android.domain.CredentialStatus
import app.arsumind.android.domain.ProviderType
import app.arsumind.android.providers.AuthTestResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class KeyTestBadge {
    NOT_TESTED,
    TESTING,
    VALID,
    INVALID,
    ACCESS_DENIED,
    RATE_LIMITED,
    NETWORK_ERROR,
    SERVER_ERROR,
    AUTH_UNVERIFIED
}

fun CredentialStatus.toTestBadge(): KeyTestBadge = when (this) {
    CredentialStatus.UNVERIFIED, CredentialStatus.DETACHED_HOST_CHANGED -> KeyTestBadge.NOT_TESTED
    CredentialStatus.TESTING -> KeyTestBadge.TESTING
    CredentialStatus.KEY_ACCEPTED, CredentialStatus.GENERATION_VERIFIED -> KeyTestBadge.VALID
    CredentialStatus.REJECTED -> KeyTestBadge.INVALID
    CredentialStatus.ACCESS_DENIED -> KeyTestBadge.ACCESS_DENIED
    CredentialStatus.RATE_LIMITED -> KeyTestBadge.RATE_LIMITED
    CredentialStatus.NETWORK_ERROR -> KeyTestBadge.NETWORK_ERROR
    CredentialStatus.SERVER_ERROR -> KeyTestBadge.SERVER_ERROR
    CredentialStatus.LIST_LOADED_KEY_UNVERIFIED -> KeyTestBadge.AUTH_UNVERIFIED
}

data class ProviderFormDraft(
    val type: ProviderType = ProviderType.OPENROUTER,
    val baseUrl: String = ProviderType.OPENROUTER.defaultBaseUrl,
    val apiKeyInput: String = "",
    val alias: String = "",
    val revealKey: Boolean = false,
    val allowInAuto: Boolean = false,
    val allowText: Boolean = true,
    val allowContext: Boolean = true,
    val allowImages: Boolean = false,
    val testBadge: KeyTestBadge = KeyTestBadge.NOT_TESTED,
    val testMessage: String = "",
    val lastTestResult: AuthTestResult? = null,
    val validationError: String? = null,
    val existingProviderId: String? = null,
    val existingCredentialId: String? = null,
    val existingBoundHost: String = "",
    val existingMaskedLastFour: String = ""
) {
    val isHostChanged: Boolean
        get() {
            if (existingCredentialId == null || existingBoundHost.isBlank()) return false
            val currentHost = HostValidator.extractHostOrFallback(baseUrl.trim())
            return currentHost.isNotBlank() && !currentHost.equals(existingBoundHost, ignoreCase = true)
        }
}

data class ApiKeysUiState(
    // Setup wizard preserves one draft per provider so switching tabs NEVER loses entered keys!
    val setupSelectedProvider: ProviderType = ProviderType.OPENROUTER,
    val setupDrafts: Map<ProviderType, ProviderFormDraft> = mapOf(
        ProviderType.OPENROUTER to ProviderFormDraft(
            type = ProviderType.OPENROUTER,
            baseUrl = ProviderType.OPENROUTER.defaultBaseUrl
        )
    ),
    val isSetupTesting: Boolean = false,
    val isSetupSaving: Boolean = false,

    // Add / Edit dialog state survives rotation, theme changes, and recompositions!
    val isEditorOpen: Boolean = false,
    val editorDraft: ProviderFormDraft = ProviderFormDraft(),
    val isEditorTesting: Boolean = false,
    val isEditorSaving: Boolean = false,
    val editorSaveError: String? = null,

    // Independent per-card testing map on ApiKeysScreen
    val testingCredentialIds: Set<String> = emptySet(),
    val cardTestFeedback: Map<String, Pair<KeyTestBadge, String>> = emptyMap(),
    val toastMessage: String? = null
) {
    val activeSetupDraft: ProviderFormDraft
        get() = setupDrafts[setupSelectedProvider]
            ?: ProviderFormDraft(
                type = setupSelectedProvider,
                baseUrl = setupSelectedProvider.defaultBaseUrl
            )
}

interface ApiKeyOperations {
    suspend fun testInMemory(
        type: ProviderType,
        baseUrl: String,
        rawApiKey: String,
        existingProviderId: String?
    ): AuthTestResult

    suspend fun save(
        type: ProviderType,
        displayName: String,
        baseUrl: String,
        apiKey: String,
        alias: String,
        consent: ConsentScope,
        existingProviderId: String?,
        existingCredentialId: String?,
        testedResult: AuthTestResult?
    ): ArsuRepository.SaveKeyResult

    suspend fun testSaved(credentialId: String): AuthTestResult
    suspend fun setCredentialEnabled(credentialId: String, enabled: Boolean)
    suspend fun deleteCredentialKeepChats(credentialId: String)
}

class RepositoryApiKeyOperations(private val repo: ArsuRepository?) : ApiKeyOperations {
    override suspend fun testInMemory(
        type: ProviderType,
        baseUrl: String,
        rawApiKey: String,
        existingProviderId: String?
    ): AuthTestResult = repo?.testCandidateConnectionInMemory(
        type = type,
        baseUrl = baseUrl,
        rawApiKey = rawApiKey,
        existingProviderId = existingProviderId
    ) ?: AuthTestResult(CredentialStatus.NETWORK_ERROR, note = "Storage unavailable.")

    override suspend fun save(
        type: ProviderType,
        displayName: String,
        baseUrl: String,
        apiKey: String,
        alias: String,
        consent: ConsentScope,
        existingProviderId: String?,
        existingCredentialId: String?,
        testedResult: AuthTestResult?
    ): ArsuRepository.SaveKeyResult = repo?.saveProviderAndKeyResult(
        type = type,
        displayName = displayName,
        baseUrl = baseUrl,
        apiKey = apiKey,
        alias = alias,
        consent = consent,
        existingProviderId = existingProviderId,
        existingCredentialId = existingCredentialId,
        testedResult = testedResult
    ) ?: ArsuRepository.SaveKeyResult.Error("Storage unavailable.")

    override suspend fun testSaved(credentialId: String): AuthTestResult =
        repo?.testAndSyncModels(credentialId)
            ?: AuthTestResult(CredentialStatus.NETWORK_ERROR, note = "Storage unavailable.")

    override suspend fun setCredentialEnabled(credentialId: String, enabled: Boolean) {
        repo?.db?.credentialDao()?.setEnabled(credentialId, enabled)
    }

    override suspend fun deleteCredentialKeepChats(credentialId: String) {
        repo?.deleteCredentialKeepChats(credentialId)
    }
}

/**
 * Lifecycle-aware ViewModel owning ALL API key drafts, edit dialog state, testing states,
 * and stale-response cancellation guards.
 *
 * Guarantees:
 * - Testing NEVER saves, modifies, clears, or deletes any API key (in memory only).
 * - Entered API keys survive failed tests, network errors, server errors, provider switches,
 *   repeated recompositions, and screen rotations.
 * - Late network responses after editing/switching/canceling are strictly discarded.
 */
class ApiKeysViewModel(
    private val ops: ApiKeyOperations
) : ViewModel() {

    companion object {
        const val TOAST_KEY_SAVED = "__ARSU_KEY_SAVED__"
    }

    private val _uiState = MutableStateFlow(ApiKeysUiState())
    val uiState: StateFlow<ApiKeysUiState> = _uiState.asStateFlow()

    private var setupTestSeq = 0L
    private var editorTestSeq = 0L
    private var setupTestJob: Job? = null
    private var editorTestJob: Job? = null

    fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    // ---- Setup Wizard Actions ----

    fun selectSetupProvider(type: ProviderType) {
        // Switching providers cancels stale in-flight test result binding but KEEPS every provider's draft intact!
        setupTestSeq++
        setupTestJob?.cancel()
        setupTestJob = null
        _uiState.update { state ->
            val drafts = if (state.setupDrafts.containsKey(type)) {
                state.setupDrafts
            } else {
                state.setupDrafts + (type to ProviderFormDraft(type = type, baseUrl = type.defaultBaseUrl))
            }
            state.copy(
                setupSelectedProvider = type,
                setupDrafts = drafts,
                isSetupTesting = false
            )
        }
    }

    fun updateSetupDraft(transform: (ProviderFormDraft) -> ProviderFormDraft) {
        _uiState.update { state ->
            val current = state.activeSetupDraft
            val updated = transform(current)
            val keyOrHostChanged = updated.apiKeyInput != current.apiKeyInput ||
                updated.baseUrl != current.baseUrl
            if (keyOrHostChanged) {
                // Invalidate any stale in-flight test so late response cannot overwrite newer input's state!
                setupTestSeq++
                setupTestJob?.cancel()
                setupTestJob = null
            }
            val finalDraft = if (keyOrHostChanged) {
                updated.copy(
                    testBadge = KeyTestBadge.NOT_TESTED,
                    testMessage = "",
                    lastTestResult = null,
                    validationError = null
                )
            } else {
                updated
            }
            state.copy(
                setupDrafts = state.setupDrafts + (state.setupSelectedProvider to finalDraft),
                isSetupTesting = if (keyOrHostChanged) false else state.isSetupTesting
            )
        }
    }

    fun testSetupConnection() {
        val state = _uiState.value
        if (state.isSetupTesting) return // Prevent duplicate simultaneous test requests
        val draft = state.activeSetupDraft
        val key = draft.apiKeyInput.trim()
        if (key.isEmpty()) {
            updateSetupDraft { it.copy(validationError = "Enter an API key first.") }
            return
        }
        val effectiveUrl = if (draft.type.isCustom) draft.baseUrl.trim() else draft.type.defaultBaseUrl
        if (draft.type.isCustom) {
            val check = HostValidator.validateHttpsBaseUrl(effectiveUrl)
            if (check is HostValidationResult.Invalid) {
                updateSetupDraft { it.copy(validationError = check.reason) }
                return
            }
        }

        val seq = ++setupTestSeq
        val snapshotType = draft.type
        val snapshotKey = draft.apiKeyInput
        val snapshotUrl = effectiveUrl

        _uiState.update { s ->
            val updated = s.activeSetupDraft.copy(
                testBadge = KeyTestBadge.TESTING,
                testMessage = "",
                validationError = null
            )
            s.copy(
                isSetupTesting = true,
                setupDrafts = s.setupDrafts + (snapshotType to updated)
            )
        }

        setupTestJob = viewModelScope.launch {
            val result = try {
                ops.testInMemory(snapshotType, snapshotUrl, key, existingProviderId = null)
            } catch (e: Exception) {
                AuthTestResult(
                    status = CredentialStatus.NETWORK_ERROR,
                    note = LogRedactor.redact(e.message ?: "Connection failed.")
                )
            }
            // Discard stale result if user edited input, switched provider, or started a newer test!
            _uiState.update { s ->
                if (seq != setupTestSeq || s.setupSelectedProvider != snapshotType) {
                    return@update s
                }
                val current = s.activeSetupDraft
                if (current.apiKeyInput != snapshotKey) {
                    return@update s.copy(isSetupTesting = false)
                }
                val msg = LogRedactor.redact(result.note.ifBlank { result.error?.safeMessage.orEmpty() })
                val updated = current.copy(
                    // NEVER clear current.apiKeyInput on success or failure!
                    testBadge = result.status.toTestBadge(),
                    testMessage = msg,
                    lastTestResult = result,
                    validationError = null
                )
                s.copy(
                    isSetupTesting = false,
                    setupDrafts = s.setupDrafts + (snapshotType to updated)
                )
            }
        }
    }

    fun saveSetupKey(onSaved: (ProviderEntity, CredentialEntity) -> Unit) {
        val state = _uiState.value
        if (state.isSetupSaving) return
        val draft = state.activeSetupDraft
        val key = draft.apiKeyInput.trim()
        if (key.isEmpty()) {
            updateSetupDraft { it.copy(validationError = "Enter an API key to save.") }
            return
        }
        val effectiveUrl = if (draft.type.isCustom) draft.baseUrl.trim() else draft.type.defaultBaseUrl
        if (draft.type.isCustom) {
            val check = HostValidator.validateHttpsBaseUrl(effectiveUrl)
            if (check is HostValidationResult.Invalid) {
                updateSetupDraft { it.copy(validationError = check.reason) }
                return
            }
        }

        _uiState.update { it.copy(isSetupSaving = true) }
        viewModelScope.launch {
            val res = ops.save(
                type = draft.type,
                displayName = draft.type.displayName,
                baseUrl = effectiveUrl,
                apiKey = key,
                alias = draft.alias,
                consent = ConsentScope(draft.allowInAuto, draft.allowText, draft.allowContext, draft.allowImages),
                existingProviderId = draft.existingProviderId,
                existingCredentialId = draft.existingCredentialId,
                testedResult = draft.lastTestResult
            )
            when (res) {
                is ArsuRepository.SaveKeyResult.Saved -> {
                    val shouldAutoSync = res.credential.enabled && (
                        draft.lastTestResult == null ||
                            (draft.lastTestResult.status == CredentialStatus.KEY_ACCEPTED && draft.lastTestResult.models.isEmpty())
                        )
                    _uiState.update { s ->
                        val updated = s.activeSetupDraft.copy(
                            existingProviderId = res.provider.id,
                            existingCredentialId = res.credential.id,
                            existingBoundHost = res.credential.boundHost,
                            existingMaskedLastFour = res.credential.maskedLastFour,
                            validationError = null
                        )
                        s.copy(
                            isSetupSaving = false,
                            setupDrafts = s.setupDrafts + (draft.type to updated),
                            toastMessage = TOAST_KEY_SAVED
                        )
                    }
                    if (shouldAutoSync) {
                        testSavedCredential(res.credential.id)
                    }
                    onSaved(res.provider, res.credential)
                }
                is ArsuRepository.SaveKeyResult.DuplicateKey -> {
                    _uiState.update { s ->
                        val updated = s.activeSetupDraft.copy(validationError = "This API key is already saved for this provider.")
                        s.copy(
                            isSetupSaving = false,
                            setupDrafts = s.setupDrafts + (draft.type to updated)
                        )
                    }
                }
                is ArsuRepository.SaveKeyResult.HostChangedRequiresNewKey -> {
                    _uiState.update { s ->
                        val updated = s.activeSetupDraft.copy(validationError = "Host changed — re-enter API key for the new host.")
                        s.copy(
                            isSetupSaving = false,
                            setupDrafts = s.setupDrafts + (draft.type to updated)
                        )
                    }
                }
                is ArsuRepository.SaveKeyResult.Error -> {
                    _uiState.update { s ->
                        val updated = s.activeSetupDraft.copy(validationError = res.message)
                        s.copy(
                            isSetupSaving = false,
                            setupDrafts = s.setupDrafts + (draft.type to updated)
                        )
                    }
                }
            }
        }
    }

    // ---- Add / Edit Dialog Actions (ApiKeysScreen) ----

    fun openAddEditor(defaultType: ProviderType = ProviderType.OPENROUTER) {
        editorTestSeq++
        editorTestJob?.cancel()
        editorTestJob = null
        _uiState.update {
            it.copy(
                isEditorOpen = true,
                isEditorTesting = false,
                isEditorSaving = false,
                editorSaveError = null,
                editorDraft = ProviderFormDraft(
                    type = defaultType,
                    baseUrl = defaultType.defaultBaseUrl
                )
            )
        }
    }

    fun openEditEditor(provider: ProviderEntity?, credential: CredentialEntity) {
        editorTestSeq++
        editorTestJob?.cancel()
        editorTestJob = null
        val type = provider?.let { ProviderType.fromId(it.adapterType) } ?: ProviderType.CUSTOM
        _uiState.update {
            it.copy(
                isEditorOpen = true,
                isEditorTesting = false,
                isEditorSaving = false,
                editorSaveError = null,
                editorDraft = ProviderFormDraft(
                    type = type,
                    baseUrl = provider?.baseUrl ?: type.defaultBaseUrl,
                    apiKeyInput = "",
                    alias = credential.alias,
                    revealKey = false,
                    allowInAuto = provider?.allowInAuto ?: false,
                    allowText = provider?.allowText ?: true,
                    allowContext = provider?.allowContext ?: true,
                    allowImages = provider?.allowImages ?: false,
                    testBadge = runCatching { CredentialStatus.valueOf(credential.status).toTestBadge() }
                        .getOrDefault(KeyTestBadge.NOT_TESTED),
                    testMessage = credential.lastTestNote,
                    existingProviderId = provider?.id ?: credential.providerId,
                    existingCredentialId = credential.id,
                    existingBoundHost = credential.boundHost,
                    existingMaskedLastFour = credential.maskedLastFour
                )
            )
        }
    }

    fun dismissEditor() {
        // Cancel any in-flight test cleanly; saved credentials remain untouched!
        editorTestSeq++
        editorTestJob?.cancel()
        editorTestJob = null
        _uiState.update {
            it.copy(
                isEditorOpen = false,
                isEditorTesting = false,
                isEditorSaving = false,
                editorSaveError = null
            )
        }
    }

    fun updateEditorDraft(transform: (ProviderFormDraft) -> ProviderFormDraft) {
        _uiState.update { state ->
            val current = state.editorDraft
            val updated = transform(current)
            val keyOrHostOrTypeChanged = updated.apiKeyInput != current.apiKeyInput ||
                updated.baseUrl != current.baseUrl ||
                updated.type != current.type
            if (keyOrHostOrTypeChanged) {
                editorTestSeq++
                editorTestJob?.cancel()
                editorTestJob = null
            }
            val finalDraft = if (keyOrHostOrTypeChanged) {
                updated.copy(
                    testBadge = KeyTestBadge.NOT_TESTED,
                    testMessage = "",
                    lastTestResult = null,
                    validationError = null
                )
            } else {
                updated
            }
            state.copy(
                editorDraft = finalDraft,
                isEditorTesting = if (keyOrHostOrTypeChanged) false else state.isEditorTesting,
                editorSaveError = null
            )
        }
    }

    fun testEditorConnection() {
        val state = _uiState.value
        if (state.isEditorTesting) return
        val draft = state.editorDraft
        val enteredKey = draft.apiKeyInput.trim()

        // If editing an existing saved key with no replacement typed, test the SAVED key without modifying it
        // and mirror loading/result state directly into the open editor dialog.
        if (enteredKey.isEmpty() && draft.existingCredentialId != null && !draft.isHostChanged) {
            val savedCredId = draft.existingCredentialId
            val seq = ++editorTestSeq
            editorTestJob?.cancel()
            _uiState.update {
                it.copy(
                    isEditorTesting = true,
                    editorSaveError = null,
                    editorDraft = it.editorDraft.copy(
                        testBadge = KeyTestBadge.TESTING,
                        testMessage = "",
                        validationError = null
                    )
                )
            }
            editorTestJob = viewModelScope.launch {
                val result = try {
                    ops.testSaved(savedCredId)
                } catch (e: Exception) {
                    AuthTestResult(
                        status = CredentialStatus.NETWORK_ERROR,
                        note = LogRedactor.redact(e.message ?: "Connection failed.")
                    )
                }
                _uiState.update { s ->
                    if (!s.isEditorOpen || seq != editorTestSeq || s.editorDraft.existingCredentialId != savedCredId) {
                        return@update s
                    }
                    val msg = LogRedactor.redact(result.note.ifBlank { result.error?.safeMessage.orEmpty() })
                    s.copy(
                        isEditorTesting = false,
                        editorDraft = s.editorDraft.copy(
                            testBadge = result.status.toTestBadge(),
                            testMessage = msg,
                            lastTestResult = result
                        )
                    )
                }
            }
            return
        }
        if (enteredKey.isEmpty()) {
            updateEditorDraft {
                it.copy(
                    validationError = if (draft.isHostChanged) {
                        "Host changed — enter the API key for the new host."
                    } else {
                        "Enter an API key first."
                    }
                )
            }
            return
        }
        val effectiveUrl = if (draft.type.isCustom) draft.baseUrl.trim() else draft.type.defaultBaseUrl
        if (draft.type.isCustom) {
            val check = HostValidator.validateHttpsBaseUrl(effectiveUrl)
            if (check is HostValidationResult.Invalid) {
                updateEditorDraft { it.copy(validationError = check.reason) }
                return
            }
        }

        val seq = ++editorTestSeq
        val snapshotKey = draft.apiKeyInput
        val snapshotType = draft.type
        val snapshotUrl = effectiveUrl

        _uiState.update { s ->
            s.copy(
                isEditorTesting = true,
                editorDraft = s.editorDraft.copy(
                    testBadge = KeyTestBadge.TESTING,
                    testMessage = "",
                    validationError = null
                )
            )
        }

        editorTestJob = viewModelScope.launch {
            val result = try {
                ops.testInMemory(snapshotType, snapshotUrl, enteredKey, draft.existingProviderId)
            } catch (e: Exception) {
                AuthTestResult(
                    status = CredentialStatus.NETWORK_ERROR,
                    note = LogRedactor.redact(e.message ?: "Connection failed.")
                )
            }
            _uiState.update { s ->
                if (!s.isEditorOpen || seq != editorTestSeq || s.editorDraft.apiKeyInput != snapshotKey || s.editorDraft.type != snapshotType) {
                    return@update s
                }
                val msg = LogRedactor.redact(result.note.ifBlank { result.error?.safeMessage.orEmpty() })
                s.copy(
                    isEditorTesting = false,
                    editorDraft = s.editorDraft.copy(
                        // NEVER clear apiKeyInput on success or failure!
                        testBadge = result.status.toTestBadge(),
                        testMessage = msg,
                        lastTestResult = result
                    )
                )
            }
        }
    }

    fun saveEditorKey() {
        val state = _uiState.value
        if (state.isEditorSaving) return
        val draft = state.editorDraft
        val effectiveUrl = if (draft.type.isCustom) draft.baseUrl.trim() else draft.type.defaultBaseUrl
        if (draft.type.isCustom) {
            val check = HostValidator.validateHttpsBaseUrl(effectiveUrl)
            if (check is HostValidationResult.Invalid) {
                _uiState.update { it.copy(editorSaveError = check.reason) }
                return
            }
        }
        if (draft.existingCredentialId == null && draft.apiKeyInput.isBlank()) {
            _uiState.update { it.copy(editorSaveError = "API key required.") }
            return
        }
        if (draft.isHostChanged && draft.apiKeyInput.isBlank()) {
            _uiState.update { it.copy(editorSaveError = "Host changed — re-enter API key for the new host.") }
            return
        }

        _uiState.update { it.copy(isEditorSaving = true, editorSaveError = null) }
        viewModelScope.launch {
            val res = ops.save(
                type = draft.type,
                displayName = draft.type.displayName,
                baseUrl = effectiveUrl,
                apiKey = draft.apiKeyInput,
                alias = draft.alias,
                consent = ConsentScope(draft.allowInAuto, draft.allowText, draft.allowContext, draft.allowImages),
                existingProviderId = draft.existingProviderId,
                existingCredentialId = draft.existingCredentialId,
                testedResult = draft.lastTestResult
            )
            when (res) {
                is ArsuRepository.SaveKeyResult.Saved -> {
                    val keyEntered = draft.apiKeyInput.trim().isNotEmpty()
                    val shouldAutoSync = keyEntered && res.credential.enabled && (
                        draft.lastTestResult == null ||
                            (draft.lastTestResult.status == CredentialStatus.KEY_ACCEPTED && draft.lastTestResult.models.isEmpty())
                        )
                    _uiState.update {
                        it.copy(
                            isEditorOpen = false,
                            isEditorSaving = false,
                            isEditorTesting = false,
                            editorSaveError = null,
                            toastMessage = TOAST_KEY_SAVED
                        )
                    }
                    if (shouldAutoSync) {
                        testSavedCredential(res.credential.id)
                    }
                }
                is ArsuRepository.SaveKeyResult.DuplicateKey -> {
                    _uiState.update {
                        it.copy(
                            isEditorSaving = false,
                            editorSaveError = "This API key is already saved for this provider."
                        )
                    }
                }
                is ArsuRepository.SaveKeyResult.HostChangedRequiresNewKey -> {
                    _uiState.update {
                        it.copy(
                            isEditorSaving = false,
                            editorSaveError = "Host changed — re-enter API key for the new host."
                        )
                    }
                }
                is ArsuRepository.SaveKeyResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isEditorSaving = false,
                            editorSaveError = res.message
                        )
                    }
                }
            }
        }
    }

    // ---- Saved Card Actions (Independent per credential ID) ----

    fun testSavedCredential(credentialId: String) {
        if (credentialId in _uiState.value.testingCredentialIds) return
        _uiState.update { s ->
            s.copy(
                testingCredentialIds = s.testingCredentialIds + credentialId,
                cardTestFeedback = s.cardTestFeedback + (credentialId to (KeyTestBadge.TESTING to ""))
            )
        }
        viewModelScope.launch {
            val result = try {
                ops.testSaved(credentialId)
            } catch (e: Exception) {
                AuthTestResult(
                    status = CredentialStatus.NETWORK_ERROR,
                    note = LogRedactor.redact(e.message ?: "Connection failed.")
                )
            }
            val msg = LogRedactor.redact(result.note.ifBlank { result.error?.safeMessage.orEmpty() })
            _uiState.update { s ->
                s.copy(
                    testingCredentialIds = s.testingCredentialIds - credentialId,
                    cardTestFeedback = s.cardTestFeedback + (credentialId to (result.status.toTestBadge() to msg))
                )
            }
        }
    }

    fun setCredentialEnabled(credentialId: String, enabled: Boolean) {
        viewModelScope.launch {
            ops.setCredentialEnabled(credentialId, enabled)
        }
    }

    fun deleteCredentialKeepChats(credentialId: String) {
        viewModelScope.launch {
            ops.deleteCredentialKeepChats(credentialId)
            _uiState.update { s ->
                s.copy(
                    testingCredentialIds = s.testingCredentialIds - credentialId,
                    cardTestFeedback = s.cardTestFeedback - credentialId
                )
            }
        }
    }
}
