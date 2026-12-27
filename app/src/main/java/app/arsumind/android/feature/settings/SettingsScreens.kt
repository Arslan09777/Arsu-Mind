package app.arsumind.android.feature.settings

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import app.arsumind.android.BuildConfig
import app.arsumind.android.app.AppContainer
import app.arsumind.android.core.design.AppLanguage
import app.arsumind.android.core.design.ArsuPrimaryButton
import app.arsumind.android.core.design.ArsuSecondaryButton
import app.arsumind.android.core.design.ArsuSpacing
import app.arsumind.android.core.design.ArsuTheme
import app.arsumind.android.core.design.ArsuType
import app.arsumind.android.core.design.ArsuWordmark
import app.arsumind.android.core.design.ThemeMode
import app.arsumind.android.data.AppPreferences
import app.arsumind.android.domain.ProviderType
import app.arsumind.android.domain.StagedBackup
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    container: AppContainer,
    prefs: AppPreferences,
    activity: FragmentActivity?,
    onBack: () -> Unit
) {
    val colors = ArsuTheme.colors
    val s = ArsuTheme.strings
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    val strictFree by container.strictFreeEnabled.collectAsState()
    val diagnostics by (container.repository?.diagnostics?.collectAsState() ?: remember { mutableStateOf(emptyList()) })

    var showStrictFreeWarn by remember { mutableStateOf(false) }
    var showBackupDialog by remember { mutableStateOf(false) }
    var showRestorePassDialog by remember { mutableStateOf<ByteArray?>(null) }
    var stagedBackup by remember { mutableStateOf<StagedBackup?>(null) }
    var showDiagnostics by remember { mutableStateOf(false) }
    var pendingBackupBytes by remember { mutableStateOf<ByteArray?>(null) }

    val createBackupDoc = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val bytes = pendingBackupBytes
        pendingBackupBytes = null
        if (uri != null && bytes != null) {
            scope.launch {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                }.onSuccess {
                    snackbar.showSnackbar(s.backupComplete)
                }.onFailure {
                    snackbar.showSnackbar("Backup write failed")
                }
            }
        }
    }

    val openBackupDoc = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val bytes = runCatching {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                }.getOrNull()
                if (bytes != null) {
                    showRestorePassDialog = bytes
                }
            }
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
                Text(s.navSettings, style = ArsuType.screenTitle, color = colors.primaryText)
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = ArsuSpacing.horizontalMargin, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Language (instant switch preserving chat/draft/scroll)
            SettingsCard(title = s.settingLanguage) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    ChoiceChipBox(
                        label = "English",
                        selected = prefs.language != AppLanguage.HINGLISH,
                        modifier = Modifier.weight(1f)
                    ) { scope.launch { container.preferencesStore.setLanguage(AppLanguage.EN) } }
                    ChoiceChipBox(
                        label = "Hinglish",
                        selected = prefs.language == AppLanguage.HINGLISH,
                        modifier = Modifier.weight(1f)
                    ) { scope.launch { container.preferencesStore.setLanguage(AppLanguage.HINGLISH) } }
                }
            }

            // Appearance (System, Light, Midnight, AMOLED)
            SettingsCard(title = s.settingAppearance) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        ChoiceChipBox(s.appearanceSystem, prefs.themeMode == ThemeMode.SYSTEM, Modifier.weight(1f)) {
                            scope.launch { container.preferencesStore.setThemeMode(ThemeMode.SYSTEM) }
                        }
                        ChoiceChipBox(s.appearanceLight, prefs.themeMode == ThemeMode.LIGHT, Modifier.weight(1f)) {
                            scope.launch { container.preferencesStore.setThemeMode(ThemeMode.LIGHT) }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        ChoiceChipBox(s.appearanceMidnight, prefs.themeMode == ThemeMode.MIDNIGHT, Modifier.weight(1f)) {
                            scope.launch { container.preferencesStore.setThemeMode(ThemeMode.MIDNIGHT) }
                        }
                        ChoiceChipBox(s.appearanceAmoled, prefs.themeMode == ThemeMode.AMOLED, Modifier.weight(1f)) {
                            scope.launch { container.preferencesStore.setThemeMode(ThemeMode.AMOLED) }
                        }
                    }
                }
            }

            // Strict Free Mode
            SettingsCard(title = s.settingStrictFree) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.Shield, contentDescription = null, tint = if (strictFree) colors.freeSuccess else colors.errorBlocked)
                    Spacer(Modifier.width(12.dp))
                    Text(s.settingStrictFreeSub, style = ArsuType.metadata, color = colors.secondaryText, modifier = Modifier.weight(1f))
                    Switch(
                        checked = strictFree,
                        onCheckedChange = { enable ->
                            if (enable) container.setStrictFreeEnabled(true)
                            else showStrictFreeWarn = true
                        }
                    )
                }
            }

            // Privacy & App lock
            SettingsCard(title = s.settingPrivacy) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = colors.cyanFocus)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(s.settingAppLock, style = ArsuType.button, color = colors.primaryText)
                            Text(s.settingAppLockSub, style = ArsuType.metadata, color = colors.secondaryText)
                        }
                        Switch(
                            checked = prefs.appLockEnabled,
                            onCheckedChange = { want ->
                                scope.launch { container.preferencesStore.setAppLockEnabled(want) }
                            }
                        )
                    }
                    HorizontalDivider(color = colors.divider)
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(s.settingScreenshotProtect, style = ArsuType.button, color = colors.primaryText)
                            Text(s.settingScreenshotProtectSub, style = ArsuType.metadata, color = colors.secondaryText)
                        }
                        Switch(
                            checked = prefs.screenshotProtection,
                            onCheckedChange = { want ->
                                scope.launch { container.preferencesStore.setScreenshotProtection(want) }
                            }
                        )
                    }
                }
            }

            // Encrypted Backup & Restore
            SettingsCard(title = s.settingBackup) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(s.backupNeverExportsKeys, style = ArsuType.metadata, color = colors.secondaryText)
                    ArsuPrimaryButton(
                        text = s.createBackup,
                        icon = Icons.Rounded.Backup,
                        onClick = { showBackupDialog = true },
                        modifier = Modifier.fillMaxWidth()
                    )
                    ArsuSecondaryButton(
                        text = s.restoreBackup,
                        icon = Icons.Rounded.Restore,
                        onClick = { openBackupDoc.launch(arrayOf("*/*")) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Web Search & Research
            SettingsCard(title = "Web Search & Research") {
                val wsSettings = container.webSearchSettings
                val wsCfg by wsSettings.config.collectAsState()
                var tavilyInput by remember { mutableStateOf("") }
                var braveInput by remember { mutableStateOf("") }
                var serperInput by remember { mutableStateOf("") }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Default uses DuckDuckGo (no key needed). Optional keys are encrypted in Android Keystore.",
                        style = ArsuType.metadata,
                        color = colors.secondaryText
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Read top webpage content", style = ArsuType.messageBody, color = colors.primaryText)
                        Switch(
                            checked = wsCfg.readPagesEnabled,
                            onCheckedChange = { wsSettings.setReadPagesEnabled(it) }
                        )
                    }
                    Text("Preferred provider", style = ArsuType.metadata, color = colors.secondaryText)
                    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(app.arsumind.android.core.tools.SearchProvider.entries.size) { idx ->
                            val p = app.arsumind.android.core.tools.SearchProvider.entries[idx]
                            val selected = wsCfg.preferredProvider == p
                            androidx.compose.material3.FilterChip(
                                selected = selected,
                                onClick = { wsSettings.setPreferredProvider(p) },
                                label = { Text(p.label, maxLines = 1) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = tavilyInput,
                        onValueChange = { tavilyInput = it },
                        label = { Text(if (wsCfg.hasTavilyKey) "Tavily API key (Saved)" else "Tavily API key (Optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        trailingIcon = {
                            TextButton(onClick = {
                                if (tavilyInput.isNotBlank()) {
                                    wsSettings.saveApiKey(app.arsumind.android.core.tools.SearchProvider.TAVILY, tavilyInput)
                                    tavilyInput = ""
                                    scope.launch { snackbar.showSnackbar("Tavily key saved securely") }
                                }
                            }) { Text("Save") }
                        }
                    )
                    OutlinedTextField(
                        value = braveInput,
                        onValueChange = { braveInput = it },
                        label = { Text(if (wsCfg.hasBraveKey) "Brave API key (Saved)" else "Brave API key (Optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        trailingIcon = {
                            TextButton(onClick = {
                                if (braveInput.isNotBlank()) {
                                    wsSettings.saveApiKey(app.arsumind.android.core.tools.SearchProvider.BRAVE, braveInput)
                                    braveInput = ""
                                    scope.launch { snackbar.showSnackbar("Brave key saved securely") }
                                }
                            }) { Text("Save") }
                        }
                    )
                    OutlinedTextField(
                        value = serperInput,
                        onValueChange = { serperInput = it },
                        label = { Text(if (wsCfg.hasSerperKey) "Serper API key (Saved)" else "Serper API key (Optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        trailingIcon = {
                            TextButton(onClick = {
                                if (serperInput.isNotBlank()) {
                                    wsSettings.saveApiKey(app.arsumind.android.core.tools.SearchProvider.SERPER, serperInput)
                                    serperInput = ""
                                    scope.launch { snackbar.showSnackbar("Serper key saved securely") }
                                }
                            }) { Text("Save") }
                        }
                    )
                }
            }

            // Storage & Diagnostics
            SettingsCard(title = s.settingStorage) {
                val encBytes = remember { container.attachmentStore.totalEncryptedBytes() }
                var tempCacheBytes by remember { mutableStateOf(0L) }
                LaunchedEffect(Unit) {
                    tempCacheBytes = app.arsumind.android.core.storage.CacheManager.cacheSizeBytes(context)
                }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "${s.localStorageLine} (${encBytes / 1024} KB attachments · ${app.arsumind.android.core.storage.CacheManager.formatBytes(tempCacheBytes)} cache)",
                        style = ArsuType.metadata,
                        color = colors.secondaryText
                    )
                    ArsuSecondaryButton(
                        text = s.clearTempCache,
                        icon = Icons.Rounded.CleaningServices,
                        onClick = {
                            scope.launch {
                                val removedOrphans = container.repository?.cleanupOrphanFiles() ?: 0
                                val freed = app.arsumind.android.core.storage.CacheManager.clearTempCache(context)
                                tempCacheBytes = app.arsumind.android.core.storage.CacheManager.cacheSizeBytes(context)
                                snackbar.showSnackbar("${s.clearOrphanDone} ($removedOrphans · freed ${app.arsumind.android.core.storage.CacheManager.formatBytes(freed)})")
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(onClick = { showDiagnostics = true }) {
                        Text(s.settingDiagnostics, color = colors.cyanFocus)
                    }
                }
            }

            // About ARSU Mind
            SettingsCard(title = s.settingAbout) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ArsuWordmark(markSize = 28.dp, fontSize = 20.sp, knockoutColor = colors.surface)
                    Text(s.tagline, style = ArsuType.button, color = colors.cyanFocus)
                    Text(s.versionLine(BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE), style = ArsuType.metadata, color = colors.secondaryText)
                    Text(s.aboutDisclaimer, style = ArsuType.metadata, color = colors.secondaryText)
                    Spacer(Modifier.height(4.dp))
                    Text(s.providerPrivacyLinks, style = ArsuType.metadata, color = colors.primaryText)
                    ProviderType.realProviders.filter { it.privacyPolicyUrl.isNotBlank() }.forEach { p ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(p.privacyPolicyUrl))) }
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(p.displayName, style = ArsuType.metadata, color = colors.cyanFocus)
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = colors.cyanFocus, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    if (showStrictFreeWarn) {
        AlertDialog(
            onDismissRequest = { showStrictFreeWarn = false },
            containerColor = colors.raisedSheet,
            title = { Text(s.strictFreeOffTitle, color = colors.errorBlocked) },
            text = { Text(s.strictFreeOffBody, style = ArsuType.metadata, color = colors.secondaryText) },
            confirmButton = {
                TextButton(onClick = {
                    showStrictFreeWarn = false
                    if (prefs.appLockEnabled && activity != null) {
                        container.appLockManager.promptUnlock(
                            activity = activity,
                            title = s.strictFreeOffTitle,
                            subtitle = s.lockScreenSubtitle,
                            onSuccess = { container.setStrictFreeEnabled(false) },
                            onError = {}
                        )
                    } else {
                        container.setStrictFreeEnabled(false)
                    }
                }) { Text(s.confirm, color = colors.errorBlocked) }
            },
            dismissButton = {
                TextButton(onClick = { showStrictFreeWarn = false }) { Text(s.cancel, color = colors.primaryText) }
            }
        )
    }

    if (showBackupDialog) {
        var pass by remember { mutableStateOf("") }
        var includeImgs by remember { mutableStateOf(true) }
        var err by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showBackupDialog = false },
            containerColor = colors.raisedSheet,
            title = { Text(s.createBackup, color = colors.primaryText) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = pass,
                        onValueChange = { pass = it; err = null },
                        label = { Text(s.backupPasswordLabel) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = includeImgs, onCheckedChange = { includeImgs = it })
                        Text(s.backupIncludeImages, style = ArsuType.metadata, color = colors.primaryText)
                    }
                    err?.let { Text(it, style = ArsuType.metadata, color = colors.errorBlocked) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (pass.length < 8) {
                        err = "Minimum 8 characters required"
                        return@TextButton
                    }
                    scope.launch {
                        val res = container.backupService?.createEncryptedBackup(pass, includeImgs)
                        res?.onSuccess { bytes ->
                            showBackupDialog = false
                            pendingBackupBytes = bytes
                            createBackupDoc.launch("ARSU-Mind-Backup-${System.currentTimeMillis()}.arsubak")
                        }?.onFailure { e ->
                            err = e.message ?: "Backup failed"
                        }
                    }
                }) { Text(s.continueBtn, color = colors.cyanFocus) }
            },
            dismissButton = {
                TextButton(onClick = { showBackupDialog = false }) { Text(s.cancel, color = colors.secondaryText) }
            }
        )
    }

    showRestorePassDialog?.let { bytes ->
        var pass by remember { mutableStateOf("") }
        var err by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showRestorePassDialog = null },
            containerColor = colors.raisedSheet,
            title = { Text(s.restoreBackup, color = colors.primaryText) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = pass,
                        onValueChange = { pass = it; err = null },
                        label = { Text(s.backupPasswordLabel) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    err?.let { Text(it, style = ArsuType.metadata, color = colors.errorBlocked) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        val res = container.backupService?.stageAndVerifyBackup(bytes, pass)
                        res?.onSuccess { staged ->
                            showRestorePassDialog = null
                            stagedBackup = staged
                        }?.onFailure {
                            err = s.backupWrongPassword
                        }
                    }
                }) { Text(s.continueBtn, color = colors.cyanFocus) }
            },
            dismissButton = {
                TextButton(onClick = { showRestorePassDialog = null }) { Text(s.cancel, color = colors.secondaryText) }
            }
        )
    }

    stagedBackup?.let { staged ->
        AlertDialog(
            onDismissRequest = { stagedBackup = null },
            containerColor = colors.raisedSheet,
            title = { Text(s.restoreBackup, color = colors.primaryText) },
            text = {
                Text(
                    "${s.backupPreviewSummary(staged.payload.manifest.chatCount, staged.payload.manifest.messageCount)}\nDuplicates: ${staged.duplicateChatIds}\n\n${s.backupNeverExportsKeys}",
                    style = ArsuType.metadata,
                    color = colors.secondaryText
                )
            },
            confirmButton = {
                Row {
                    TextButton(onClick = {
                        stagedBackup = null
                        scope.launch {
                            container.backupService?.commitRestore(staged, replaceExisting = false)
                            snackbar.showSnackbar(s.restoreSuccess)
                        }
                    }) { Text(s.restoreMerge, color = colors.cyanFocus) }
                    TextButton(onClick = {
                        stagedBackup = null
                        scope.launch {
                            container.backupService?.commitRestore(staged, replaceExisting = true)
                            snackbar.showSnackbar(s.restoreSuccess)
                        }
                    }) { Text(s.restoreReplace, color = colors.errorBlocked) }
                }
            },
            dismissButton = {
                TextButton(onClick = { stagedBackup = null }) { Text(s.cancel, color = colors.secondaryText) }
            }
        )
    }

    if (showDiagnostics) {
        AlertDialog(
            onDismissRequest = { showDiagnostics = false },
            containerColor = colors.raisedSheet,
            title = { Text(s.settingDiagnostics, color = colors.primaryText) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (diagnostics.isEmpty()) {
                        Text("No diagnostic events recorded.", style = ArsuType.metadata, color = colors.secondaryText)
                    } else {
                        diagnostics.take(30).forEach { ev ->
                            Text("[${ev.tag}] ${ev.message}", style = ArsuType.code.copy(fontSize = androidx.compose.ui.unit.TextUnit(11f, androidx.compose.ui.unit.TextUnitType.Sp)), color = colors.secondaryText)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDiagnostics = false }) { Text(s.close, color = colors.cyanFocus) }
            }
        )
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    val colors = ArsuTheme.colors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.divider)
    ) {
        Column(modifier = Modifier.padding(ArsuSpacing.cardPadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = ArsuType.button, color = colors.primaryText)
            content()
        }
    }
}

@Composable
private fun ChoiceChipBox(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = ArsuTheme.colors
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) colors.userBubble else colors.raisedSheet,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) colors.cyanFocus else colors.divider)
    ) {
        Text(
            text = label,
            style = ArsuType.metadata,
            color = if (selected) colors.cyanFocus else colors.primaryText,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
        )
    }
}
