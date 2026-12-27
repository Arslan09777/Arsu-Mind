package app.arsumind.android.feature.keys

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import app.arsumind.android.app.AppContainer
import app.arsumind.android.core.design.ArsuSpacing
import app.arsumind.android.core.design.ArsuTheme
import app.arsumind.android.core.design.ArsuType
import app.arsumind.android.core.design.ProviderAvatar
import app.arsumind.android.core.security.HostValidationResult
import app.arsumind.android.core.security.HostValidator
import app.arsumind.android.data.CredentialEntity
import app.arsumind.android.data.ProviderEntity
import app.arsumind.android.domain.ConsentScope
import app.arsumind.android.domain.CredentialStatus
import app.arsumind.android.domain.ProviderType
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@Composable
fun ApiKeysScreen(
    container: AppContainer,
    onBack: () -> Unit
) {
    val repo = container.repository
    val colors = ArsuTheme.colors
    val s = ArsuTheme.strings
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val credentials by (repo?.credentials?.collectAsState(initial = emptyList()) ?: remember { mutableStateOf(emptyList()) })
    val providers by (repo?.providers?.collectAsState(initial = emptyList()) ?: remember { mutableStateOf(emptyList()) })
    val provMap = remember(providers) { providers.associateBy { it.id } }

    var testingCredId by remember { mutableStateOf<String?>(null) }
    var editingCred by remember { mutableStateOf<Pair<ProviderEntity?, CredentialEntity?>?>(null) }
    var deletingCred by remember { mutableStateOf<CredentialEntity?>(null) }

    Scaffold(
        containerColor = colors.canvas,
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
                onClick = { editingCred = null to null },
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
                        val statusColor = when (cred.status) {
                            CredentialStatus.KEY_ACCEPTED.name, CredentialStatus.GENERATION_VERIFIED.name -> colors.freeSuccess
                            CredentialStatus.LIST_LOADED_KEY_UNVERIFIED.name, CredentialStatus.UNVERIFIED.name -> colors.limitedWarning
                            else -> colors.errorBlocked
                        }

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
                                            scope.launch {
                                                repo?.db?.credentialDao()?.upsert(cred.copy(enabled = enabled))
                                            }
                                        }
                                    )
                                }

                                Text(cred.status.replace('_', ' '), style = ArsuType.metadata, color = statusColor)
                                if (cred.lastTestNote.isNotBlank()) {
                                    Text(cred.lastTestNote, style = ArsuType.metadata, color = colors.secondaryText)
                                }
                                cred.lastTestedMillis?.let { ts ->
                                    Text(
                                        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(ts)),
                                        style = ArsuType.metadata,
                                        color = colors.secondaryText
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TextButton(
                                        enabled = testingCredId == null,
                                        onClick = {
                                            testingCredId = cred.id
                                            scope.launch {
                                                repo?.testAndSyncModels(cred.id)
                                                testingCredId = null
                                            }
                                        }
                                    ) {
                                        if (testingCredId == cred.id) {
                                            CircularProgressIndicator(modifier = Modifier.size(16.dp), color = colors.cyanFocus, strokeWidth = 2.dp)
                                        } else {
                                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(s.actionTest)
                                        }
                                    }
                                    IconButton(onClick = { editingCred = prov to cred }) {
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

    editingCred?.let { (prov, cred) ->
        AddEditKeyDialog(
            container = container,
            existingProvider = prov,
            existingCredential = cred,
            onDismiss = { editingCred = null }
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
                    scope.launch { repo?.deleteCredentialKeepChats(target) }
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
    container: AppContainer,
    existingProvider: ProviderEntity?,
    existingCredential: CredentialEntity?,
    onDismiss: () -> Unit
) {
    val colors = ArsuTheme.colors
    val s = ArsuTheme.strings
    val scope = rememberCoroutineScope()

    var type by remember {
        mutableStateOf(existingProvider?.let { ProviderType.fromId(it.adapterType) } ?: ProviderType.OPENROUTER)
    }
    var baseUrl by remember { mutableStateOf(existingProvider?.baseUrl ?: type.defaultBaseUrl) }
    var alias by remember { mutableStateOf(existingCredential?.alias.orEmpty()) }
    var apiKey by remember { mutableStateOf("") }
    var reveal by remember { mutableStateOf(false) }
    var allowInAuto by remember { mutableStateOf(existingProvider?.allowInAuto ?: false) }
    var allowText by remember { mutableStateOf(existingProvider?.allowText ?: true) }
    var allowContext by remember { mutableStateOf(existingProvider?.allowContext ?: true) }
    var allowImages by remember { mutableStateOf(existingProvider?.allowImages ?: false) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.raisedSheet,
        title = { Text(if (existingCredential == null) s.addApiKey else s.actionEdit, color = colors.primaryText) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (existingCredential == null) {
                    ProviderType.realProviders.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            pair.forEach { p ->
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable {
                                            type = p
                                            baseUrl = p.defaultBaseUrl
                                        },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (type == p) colors.userBubble else colors.surface,
                                    border = BorderStroke(1.dp, if (type == p) colors.cyanFocus else colors.divider)
                                ) {
                                    Text(p.displayName, style = ArsuType.metadata, color = colors.primaryText, modifier = Modifier.padding(8.dp))
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
                if (type.isCustom) {
                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = { baseUrl = it; error = null },
                        label = { Text(s.customBaseUrlLabel) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (existingCredential != null) {
                        Text(s.customHostChangedNote, style = ArsuType.metadata, color = colors.limitedWarning)
                    }
                }
                OutlinedTextField(
                    value = alias,
                    onValueChange = { alias = it },
                    label = { Text(s.keyNicknameLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it; error = null },
                    label = { Text(s.keyFieldLabel) },
                    placeholder = { Text(if (existingCredential != null) "Leave blank to keep current" else "") },
                    singleLine = true,
                    visualTransformation = if (reveal) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { reveal = !reveal }) {
                            Icon(if (reveal) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, contentDescription = null)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = allowInAuto, onCheckedChange = { allowInAuto = it })
                    Text(s.consentAutoAllow, style = ArsuType.metadata, color = colors.primaryText)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = allowText, onCheckedChange = { allowText = it })
                    Text(s.consentText, style = ArsuType.metadata, color = colors.primaryText)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = allowContext, onCheckedChange = { allowContext = it })
                    Text(s.consentContext, style = ArsuType.metadata, color = colors.primaryText)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = allowImages, onCheckedChange = { allowImages = it })
                    Text(s.consentImages, style = ArsuType.metadata, color = colors.primaryText)
                }
                error?.let {
                    Text(it, style = ArsuType.metadata, color = colors.errorBlocked)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val url = if (type.isCustom) baseUrl else type.defaultBaseUrl
                if (type.isCustom) {
                    val v = HostValidator.validateHttpsBaseUrl(url)
                    if (v is HostValidationResult.Invalid) {
                        error = v.reason
                        return@TextButton
                    }
                }
                if (existingCredential == null && apiKey.isBlank()) {
                    error = "API key required"
                    return@TextButton
                }
                scope.launch {
                    container.repository?.saveProviderAndKey(
                        type = type,
                        displayName = type.displayName,
                        baseUrl = url,
                        apiKey = apiKey,
                        alias = alias,
                        consent = ConsentScope(allowInAuto, allowText, allowContext, allowImages),
                        existingProviderId = existingProvider?.id,
                        existingCredentialId = existingCredential?.id
                    )
                    onDismiss()
                }
            }) {
                Text(s.save, color = colors.cyanFocus)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(s.cancel, color = colors.secondaryText)
            }
        }
    )
}
