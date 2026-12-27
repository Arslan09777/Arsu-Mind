package app.arsumind.android.feature.keys

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import app.arsumind.android.app.AppContainer
import app.arsumind.android.core.design.AppStrings
import app.arsumind.android.core.design.ArsuColors
import app.arsumind.android.core.design.ArsuSecondaryButton
import app.arsumind.android.core.design.ArsuSpacing
import app.arsumind.android.core.design.ArsuTheme
import app.arsumind.android.core.design.ArsuType
import app.arsumind.android.core.design.ProviderAvatar
import app.arsumind.android.data.CredentialEntity
import app.arsumind.android.domain.CredentialStatus
import app.arsumind.android.domain.ModelHealthStatus
import app.arsumind.android.domain.ModelSelectorFilter
import app.arsumind.android.domain.ModelTestProgress
import app.arsumind.android.domain.ProviderType
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@Composable
fun keyTestBadgeLabel(badge: KeyTestBadge, s: AppStrings): String = when (badge) {
    KeyTestBadge.NOT_TESTED -> s.testStatusNotTested
    KeyTestBadge.TESTING -> s.testStatusTesting
    KeyTestBadge.VALID -> s.testStatusValid
    KeyTestBadge.INVALID -> s.testStatusInvalid
    KeyTestBadge.ACCESS_DENIED -> s.accessDenied
    KeyTestBadge.RATE_LIMITED -> s.testStatusRateLimited
    KeyTestBadge.NETWORK_ERROR -> s.testStatusNetworkError
    KeyTestBadge.SERVER_ERROR -> s.testStatusServerError
    KeyTestBadge.AUTH_UNVERIFIED -> s.testStatusAuthUnverified
}

fun keyTestBadgeColor(badge: KeyTestBadge, colors: ArsuColors): Color = when (badge) {
    KeyTestBadge.VALID -> colors.freeSuccess
    KeyTestBadge.TESTING -> colors.cyanFocus
    KeyTestBadge.NOT_TESTED, KeyTestBadge.AUTH_UNVERIFIED, KeyTestBadge.RATE_LIMITED -> colors.limitedWarning
    KeyTestBadge.INVALID, KeyTestBadge.ACCESS_DENIED, KeyTestBadge.NETWORK_ERROR, KeyTestBadge.SERVER_ERROR -> colors.errorBlocked
}

@Composable
fun ApiKeysScreen(
    container: AppContainer,
    viewModel: ApiKeysViewModel,
    onBack: () -> Unit
) {
    val repo = container.repository
    val colors = ArsuTheme.colors
    val s = ArsuTheme.strings
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }

    val uiState by viewModel.uiState.collectAsState()
    val credentials by (repo?.credentials?.collectAsState(initial = emptyList()) ?: remember { mutableStateOf(emptyList()) })
    val providers by (repo?.providers?.collectAsState(initial = emptyList()) ?: remember { mutableStateOf(emptyList()) })
    val models by (repo?.models?.collectAsState(initial = emptyList()) ?: remember { mutableStateOf(emptyList()) })
    val evidence by (repo?.costEvidence?.collectAsState(initial = emptyList()) ?: remember { mutableStateOf(emptyList()) })
    val candidates by (repo?.observeAllRouteCandidates()?.collectAsState(initial = emptyList()) ?: remember { mutableStateOf(emptyList()) })
    val policy by container.modelAccessPolicy.collectAsState()
    val testProgress by (repo?.modelHealthTester?.progress?.collectAsState() ?: remember { mutableStateOf(ModelTestProgress()) })
    val scope = rememberCoroutineScope()
    val provMap = remember(providers) { providers.associateBy { it.id } }
    val evMap = remember(evidence) { evidence.associateBy { it.id } }

    var deletingCred by remember { mutableStateOf<CredentialEntity?>(null) }

    LaunchedEffect(uiState.toastMessage) {
        uiState.toastMessage?.let { raw ->
            val msg = if (raw == ApiKeysViewModel.TOAST_KEY_SAVED) s.keySavedSuccess else raw
            snackbar.showSnackbar(msg)
            viewModel.clearToast()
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
                Spacer(Modifier.width(4.dp))
                Text(s.navApiKeys, style = ArsuType.screenTitle, color = colors.primaryText)
            }
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { viewModel.openAddEditor() },
                containerColor = colors.primary,
                contentColor = colors.onPrimary,
                modifier = Modifier.navigationBarsPadding()
            ) {
                Icon(Icons.Rounded.Add, contentDescription = s.addApiKey)
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = ArsuSpacing.horizontalMargin)
        ) {
            Text(s.keyDeleteNote, style = ArsuType.metadata, color = colors.secondaryText)
            Spacer(Modifier.height(12.dp))

            if (credentials.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(s.noKeysEmpty, style = ArsuType.button, color = colors.secondaryText)
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 88.dp)
                ) {
                    items(credentials, key = { it.id }) { cred ->
                        val prov = provMap[cred.providerId]
                        val type = prov?.let { ProviderType.fromId(it.adapterType) } ?: ProviderType.CUSTOM
                        val isTesting = cred.id in uiState.testingCredentialIds
                        val feedback = uiState.cardTestFeedback[cred.id]
                        val badge = when {
                            isTesting -> KeyTestBadge.TESTING
                            feedback != null -> feedback.first
                            else -> runCatching { CredentialStatus.valueOf(cred.status).toTestBadge() }
                                .getOrDefault(KeyTestBadge.NOT_TESTED)
                        }
                        val statusColor = keyTestBadgeColor(badge, colors)
                        val note = if (feedback != null && feedback.second.isNotBlank()) feedback.second else cred.lastTestNote

                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            color = colors.surface,
                            border = BorderStroke(1.dp, colors.divider)
                        ) {
                            Column(
                                modifier = Modifier.padding(ArsuSpacing.cardPadding),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    ProviderAvatar(type.initials, accent = colors.primary)
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(cred.alias, style = ArsuType.button, color = colors.primaryText)
                                        Text(
                                            text = "${prov?.name ?: type.displayName} · ${cred.maskedLastFour.ifBlank { "No key" }}",
                                            style = ArsuType.metadata,
                                            color = colors.secondaryText
                                        )
                                    }
                                    Switch(
                                        checked = cred.enabled,
                                        onCheckedChange = { enabled ->
                                            viewModel.setCredentialEnabled(cred.id, enabled)
                                        }
                                    )
                                }

                                Text(
                                    text = keyTestBadgeLabel(badge, s),
                                    style = ArsuType.metadata,
                                    color = statusColor
                                )
                                if (note.isNotBlank()) {
                                    Text(note, style = ArsuType.metadata, color = colors.secondaryText)
                                }
                                cred.lastTestedMillis?.let { ts ->
                                    Text(
                                        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(ts)),
                                        style = ArsuType.metadata,
                                        color = colors.secondaryText
                                    )
                                }

                                val provStats = remember(models, evMap, cred.providerId) {
                                    ModelSelectorFilter.computeProviderTestStats(
                                        providerId = cred.providerId,
                                        providerName = prov?.name ?: type.displayName,
                                        models = models,
                                        evidenceMap = evMap,
                                        isCustomProvider = type.isCustom
                                    )
                                }
                                if (provStats.totalDiscovered > 0) {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(12.dp),
                                        color = colors.canvas,
                                        border = BorderStroke(1.dp, colors.divider)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(
                                                text = "${provStats.totalDiscovered} discovered · ${provStats.eligibleModels} eligible · ${provStats.workingCount} working",
                                                style = ArsuType.metadata,
                                                color = colors.freeSuccess
                                            )
                                            Text(
                                                text = "${provStats.failedCount} failed · ${provStats.rateLimitedCount + provStats.tempUnavailableCount} temp unavail · ${provStats.remainingTests} remaining",
                                                style = ArsuType.metadata,
                                                color = colors.secondaryText
                                            )
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                TextButton(
                                                    enabled = !testProgress.isRunning,
                                                    onClick = {
                                                        val eligible = candidates.filter {
                                                            it.providerId == cred.providerId && !it.isHidden && !it.isRetired && it.capabilities.isChatCompatible
                                                        }
                                                        scope.launch {
                                                            repo?.modelHealthTester?.runQueue(
                                                                eligible,
                                                                allowUnapprovedLimitedFree = policy.enableLimitedFreeModels || type.isCustom
                                                            )
                                                        }
                                                    },
                                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                                ) {
                                                    Text("Test Eligible", style = ArsuType.metadata, color = colors.cyanFocus)
                                                }
                                                TextButton(
                                                    enabled = !testProgress.isRunning,
                                                    onClick = {
                                                        val failed = candidates.filter {
                                                            it.providerId == cred.providerId && !it.isHidden && !it.isRetired &&
                                                                it.healthStatus in setOf(
                                                                    ModelHealthStatus.FAILED,
                                                                    ModelHealthStatus.RATE_LIMITED,
                                                                    ModelHealthStatus.TEMP_UNAVAILABLE,
                                                                    ModelHealthStatus.ACCESS_DENIED
                                                                )
                                                        }
                                                        scope.launch {
                                                            repo?.modelHealthTester?.runQueue(
                                                                failed,
                                                                allowUnapprovedLimitedFree = policy.enableLimitedFreeModels || type.isCustom
                                                            )
                                                        }
                                                    },
                                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                                ) {
                                                    Text("Retest Failed", style = ArsuType.metadata, color = colors.limitedWarning)
                                                }
                                                TextButton(
                                                    onClick = {
                                                        scope.launch {
                                                            repo?.cleanNonWorkingModels(cred.providerId)
                                                            snackbar.showSnackbar("Cleaned non-working models.")
                                                        }
                                                    },
                                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                                ) {
                                                    Text("Clean", style = ArsuType.metadata, color = colors.secondaryText)
                                                }
                                                if (testProgress.isRunning) {
                                                    TextButton(
                                                        onClick = {
                                                            if (testProgress.isPaused) repo?.modelHealthTester?.resume()
                                                            else repo?.modelHealthTester?.pause()
                                                        },
                                                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                                    ) {
                                                        Text(if (testProgress.isPaused) "Resume" else "Pause", style = ArsuType.metadata, color = colors.primary)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TextButton(
                                        enabled = !isTesting,
                                        onClick = { viewModel.testSavedCredential(cred.id) }
                                    ) {
                                        if (isTesting) {
                                            CircularProgressIndicator(modifier = Modifier.size(16.dp), color = colors.cyanFocus, strokeWidth = 2.dp)
                                            Spacer(Modifier.width(6.dp))
                                            Text(s.testStatusTesting)
                                        } else {
                                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(s.actionTest)
                                        }
                                    }
                                    IconButton(onClick = { viewModel.openEditEditor(prov, cred) }) {
                                        Icon(Icons.Rounded.Edit, contentDescription = s.actionEdit, tint = colors.secondaryText)
                                    }
                                    if (type.revokeKeyUrl.isNotBlank()) {
                                        IconButton(onClick = {
                                            runCatching {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(type.revokeKeyUrl)))
                                            }
                                        }) {
                                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = s.revokeKeyLink, tint = colors.cyanFocus)
                                        }
                                    }
                                    Spacer(Modifier.weight(1f))
                                    IconButton(onClick = { deletingCred = cred }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = s.delete, tint = colors.errorBlocked)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (uiState.isEditorOpen) {
        AddEditKeyDialog(
            draft = uiState.editorDraft,
            isTesting = uiState.isEditorTesting,
            isSaving = uiState.isEditorSaving,
            saveError = uiState.editorSaveError,
            onUpdate = viewModel::updateEditorDraft,
            onTest = viewModel::testEditorConnection,
            onSave = viewModel::saveEditorKey,
            onDismiss = viewModel::dismissEditor
        )
    }

    deletingCred?.let { cred ->
        AlertDialog(
            onDismissRequest = { deletingCred = null },
            containerColor = colors.raisedSheet,
            title = { Text(s.delete, style = ArsuType.screenTitle, color = colors.primaryText) },
            text = { Text("${cred.alias}\n\n${s.keyDeleteNote}", style = ArsuType.metadata, color = colors.secondaryText) },
            confirmButton = {
                TextButton(onClick = {
                    val target = cred.id
                    deletingCred = null
                    viewModel.deleteCredentialKeepChats(target)
                }) {
                    Text(s.delete, color = colors.errorBlocked)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingCred = null }) {
                    Text(s.cancel, color = colors.primaryText)
                }
            }
        )
    }
}

@Composable
private fun AddEditKeyDialog(
    draft: ProviderFormDraft,
    isTesting: Boolean,
    isSaving: Boolean,
    saveError: String?,
    onUpdate: ((ProviderFormDraft) -> ProviderFormDraft) -> Unit,
    onTest: () -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = ArsuTheme.colors
    val s = ArsuTheme.strings
    val isEditing = draft.existingCredentialId != null

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.raisedSheet,
        title = { Text(if (!isEditing) s.addApiKey else s.actionEdit, color = colors.primaryText) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!isEditing) {
                    ProviderType.realProviders.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            pair.forEach { p ->
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable {
                                            onUpdate { d -> d.copy(type = p, baseUrl = p.defaultBaseUrl) }
                                        },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (draft.type == p) colors.userBubble else colors.surface,
                                    border = BorderStroke(1.dp, if (draft.type == p) colors.cyanFocus else colors.divider)
                                ) {
                                    Text(p.displayName, style = ArsuType.metadata, color = colors.primaryText, modifier = Modifier.padding(8.dp))
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
                if (draft.type.isCustom) {
                    OutlinedTextField(
                        value = draft.baseUrl,
                        onValueChange = { url -> onUpdate { it.copy(baseUrl = url) } },
                        label = { Text(s.customBaseUrlLabel) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (draft.isHostChanged) {
                        Text(s.customHostChangedNote, style = ArsuType.metadata, color = colors.limitedWarning)
                    }
                }
                OutlinedTextField(
                    value = draft.alias,
                    onValueChange = { v -> onUpdate { it.copy(alias = v) } },
                    label = { Text(s.keyNicknameLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = draft.apiKeyInput,
                    onValueChange = { v -> onUpdate { it.copy(apiKeyInput = v) } },
                    label = { Text(s.keyFieldLabel) },
                    placeholder = {
                        Text(
                            if (isEditing && draft.existingMaskedLastFour.isNotBlank()) {
                                "${draft.existingMaskedLastFour} (blank keeps current)"
                            } else ""
                        )
                    },
                    singleLine = true,
                    visualTransformation = if (draft.revealKey) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { onUpdate { it.copy(revealKey = !it.revealKey) } }) {
                            Icon(
                                if (draft.revealKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (draft.revealKey) s.hideKey else s.showKey
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                // Separate Test Connection button INSIDE dialog (tests in-memory only — NEVER deletes or overwrites saved key!)
                ArsuSecondaryButton(
                    text = if (isTesting) s.testStatusTesting else s.testConnection,
                    enabled = !isTesting && !isSaving && (draft.apiKeyInput.isNotBlank() || (isEditing && !draft.isHostChanged)),
                    onClick = onTest,
                    modifier = Modifier.fillMaxWidth()
                )

                if (draft.testBadge != KeyTestBadge.NOT_TESTED || draft.testMessage.isNotBlank()) {
                    val badgeColor = keyTestBadgeColor(draft.testBadge, colors)
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = badgeColor.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.4f))
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(keyTestBadgeLabel(draft.testBadge, s), style = ArsuType.metadata, color = badgeColor)
                            if (draft.testMessage.isNotBlank()) {
                                Text(draft.testMessage, style = ArsuType.metadata, color = colors.primaryText)
                            }
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = draft.allowInAuto, onCheckedChange = { c -> onUpdate { it.copy(allowInAuto = c) } })
                    Text(s.consentAutoAllow, style = ArsuType.metadata, color = colors.primaryText)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = draft.allowText, onCheckedChange = { c -> onUpdate { it.copy(allowText = c) } })
                    Text(s.consentText, style = ArsuType.metadata, color = colors.primaryText)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = draft.allowContext, onCheckedChange = { c -> onUpdate { it.copy(allowContext = c) } })
                    Text(s.consentContext, style = ArsuType.metadata, color = colors.primaryText)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = draft.allowImages, onCheckedChange = { c -> onUpdate { it.copy(allowImages = c) } })
                    Text(s.consentImages, style = ArsuType.metadata, color = colors.primaryText)
                }
                (draft.validationError ?: saveError)?.let { msg ->
                    Text(msg, style = ArsuType.metadata, color = colors.errorBlocked)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !isSaving, onClick = onSave) {
                Text(s.saveApiKey, color = colors.cyanFocus)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(s.cancel, color = colors.secondaryText)
            }
        }
    )
}
