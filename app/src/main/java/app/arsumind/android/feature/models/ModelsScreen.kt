package app.arsumind.android.feature.models

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.arsumind.android.app.AppContainer
import app.arsumind.android.core.design.ArsuSpacing
import app.arsumind.android.core.design.ArsuTheme
import app.arsumind.android.core.design.ArsuType
import app.arsumind.android.core.design.CostStatusBadge
import app.arsumind.android.data.ModelEntity
import app.arsumind.android.domain.CostStatus
import app.arsumind.android.domain.ModelAccessPolicy
import app.arsumind.android.domain.ModelCapabilityCategory
import app.arsumind.android.domain.ModelHealthStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Composable
fun ModelsScreen(
    container: AppContainer,
    onBack: () -> Unit
) {
    val repo = container.repository
    val colors = ArsuTheme.colors
    val s = ArsuTheme.strings
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    val models by (repo?.models?.collectAsState(initial = emptyList()) ?: remember { mutableStateOf(emptyList()) })
    val evidence by (repo?.costEvidence?.collectAsState(initial = emptyList()) ?: remember { mutableStateOf(emptyList()) })
    val credentials by (repo?.credentials?.collectAsState(initial = emptyList()) ?: remember { mutableStateOf(emptyList()) })
    val providers by (repo?.providers?.collectAsState(initial = emptyList()) ?: remember { mutableStateOf(emptyList()) })
    val candidatesFlow = remember(repo) { repo?.observeAllRouteCandidates() }
    val candidates by (candidatesFlow?.collectAsState(initial = emptyList()) ?: remember { mutableStateOf(emptyList()) })
    val policy by container.modelAccessPolicy.collectAsState()
    val testProgress by (repo?.modelHealthTester?.progress?.collectAsState() ?: remember { mutableStateOf(app.arsumind.android.domain.ModelTestProgress()) })

    val evMap = remember(evidence) { evidence.associateBy { it.id } }
    val provMap = remember(providers) { providers.associateBy { it.id } }
    val candByKey = remember(candidates) { candidates.associateBy { "${it.providerId}:${it.modelId}" } }

    var tabIndex by rememberSaveable { mutableIntStateOf(0) } // 0=My, 1=All, 2=Fav, 3=Hidden, 4=Unavailable
    var refreshing by remember { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf("all") }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showAddManual by remember { mutableStateOf(false) }
    var showPolicyDialog by remember { mutableStateOf(false) }
    var reviewAccessTarget by remember { mutableStateOf<ModelEntity?>(null) }

    val refreshModels: () -> Unit = {
        if (!refreshing && credentials.isNotEmpty()) {
            refreshing = true
            scope.launch {
                try {
                    var syncedCount = 0
                    var failedCount = 0
                    credentials.filter { it.enabled }.forEach { cred ->
                        val res = repo?.testAndSyncModels(cred.id)
                        if (res != null && res.models.isNotEmpty()) syncedCount += res.models.size
                        else if (res?.error != null) failedCount++
                    }
                    snackbar.showSnackbar(
                        if (failedCount == 0) "Synced $syncedCount models."
                        else "Synced $syncedCount models ($failedCount provider error(s))."
                    )
                } catch (e: Exception) {
                    snackbar.showSnackbar("Refresh failed: ${e.message ?: "error"}")
                } finally {
                    refreshing = false
                }
            }
        }
    }

    val startBulkTest: () -> Unit = {
        val eligible = candidates.filter { !it.isHidden && !it.isRetired && it.capabilities.isChatCompatible }
        if (eligible.isEmpty()) {
            scope.launch { snackbar.showSnackbar("No eligible chat models to test.") }
        } else {
            scope.launch {
                repo?.modelHealthTester?.runQueue(
                    eligible,
                    allowUnapprovedLimitedFree = true
                )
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
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = s.back, tint = colors.primaryText)
                    }
                    Text(s.navModels, style = ArsuType.screenTitle, color = colors.primaryText)
                }
                Row {
                    IconButton(onClick = { showPolicyDialog = true }) {
                        Icon(Icons.Rounded.Tune, contentDescription = "Access Policy", tint = colors.primary)
                    }
                    IconButton(onClick = { showAddManual = true }, enabled = providers.isNotEmpty()) {
                        Icon(Icons.Rounded.Add, contentDescription = s.addManualModel, tint = colors.primaryText)
                    }
                    IconButton(enabled = !refreshing && credentials.isNotEmpty(), onClick = refreshModels) {
                        if (refreshing) CircularProgressIndicator(modifier = Modifier.size(20.dp), color = colors.cyanFocus, strokeWidth = 2.dp)
                        else Icon(Icons.Rounded.Refresh, contentDescription = s.refresh, tint = colors.cyanFocus)
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = ArsuSpacing.horizontalMargin),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 5 Management Tabs
            val tabs = listOf("My Models", "All", "Favs", "Hidden", "Unavailable")
            androidx.compose.material3.ScrollableTabRow(
                selectedTabIndex = tabIndex,
                containerColor = colors.canvas,
                contentColor = colors.primaryText,
                edgePadding = 4.dp
            ) {
                tabs.forEachIndexed { idx, label ->
                    Tab(selected = tabIndex == idx, onClick = { tabIndex = idx }, text = { Text(label, style = ArsuType.metadata, maxLines = 1, softWrap = false) })
                }
            }

            // Live Model Health Testing Progress Banner
            if (testProgress.isRunning || testProgress.lastSummary.isNotBlank()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.cyanFocus.copy(alpha = 0.4f))
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = if (testProgress.isRunning) "Testing ${testProgress.testedCount}/${testProgress.totalEligible} · ${testProgress.currentModelId}"
                                else testProgress.lastSummary,
                                style = ArsuType.metadata,
                                color = colors.primaryText,
                                modifier = Modifier.weight(1f)
                            )
                            if (testProgress.isRunning) {
                                Row {
                                    IconButton(onClick = { if (testProgress.isPaused) repo?.modelHealthTester?.resume() else repo?.modelHealthTester?.pause() }, modifier = Modifier.size(30.dp)) {
                                        Icon(if (testProgress.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, contentDescription = "Pause/Resume", tint = colors.cyanFocus, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = { repo?.modelHealthTester?.cancel() }, modifier = Modifier.size(30.dp)) {
                                        Icon(Icons.Rounded.Cancel, contentDescription = "Cancel", tint = colors.errorBlocked, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                        if (testProgress.isRunning && testProgress.totalEligible > 0) {
                            LinearProgressIndicator(
                                progress = { testProgress.testedCount.toFloat() / testProgress.totalEligible.coerceAtLeast(1) },
                                modifier = Modifier.fillMaxWidth(),
                                color = colors.cyanFocus
                            )
                            Text(
                                "Working: ${testProgress.workingCount} · Rate-limited: ${testProgress.rateLimitedCount} · Unavailable: ${testProgress.unavailableCount} · Failed: ${testProgress.failedCount}",
                                style = ArsuType.metadata,
                                color = colors.secondaryText
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text(s.searchModelsHint, color = colors.secondaryText) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf("all" to "All Working", "fav" to "Favs", "vision" to s.filterVision, "coding" to "Coding", "reasoning" to "Reasoning", "custom" to "Custom", "free" to s.filterFree, "limited" to "Limited").forEach { (id, label) ->
                    FilterChip(selected = filter == id, onClick = { filter = id }, label = { Text(label, style = ArsuType.metadata) })
                }
                TextButton(enabled = !testProgress.isRunning && candidates.isNotEmpty(), onClick = startBulkTest) {
                    Text("Test Eligible", style = ArsuType.metadata, color = colors.freeSuccess)
                }
                TextButton(enabled = !testProgress.isRunning && candidates.isNotEmpty(), onClick = {
                    val failedOnes = candidates.filter {
                        !it.isHidden && !it.isRetired && it.capabilities.isChatCompatible &&
                            it.healthStatus in setOf(
                                ModelHealthStatus.FAILED,
                                ModelHealthStatus.RATE_LIMITED,
                                ModelHealthStatus.TEMP_UNAVAILABLE,
                                ModelHealthStatus.ACCESS_DENIED
                            )
                    }
                    if (failedOnes.isEmpty()) {
                        scope.launch { snackbar.showSnackbar("No failed models to retest.") }
                    } else {
                        scope.launch {
                            repo?.modelHealthTester?.runQueue(
                                failedOnes,
                                allowUnapprovedLimitedFree = policy.enableLimitedFreeModels,
                                includeDeprecated = false
                            )
                        }
                    }
                }) {
                    Text("Retest Failed", style = ArsuType.metadata, color = colors.limitedWarning)
                }
                TextButton(onClick = {
                    scope.launch {
                        repo?.cleanNonWorkingModels(null)
                        snackbar.showSnackbar("Cleaned non-working models from My Models.")
                    }
                }) {
                    Text("Clean List", style = ArsuType.metadata, color = colors.secondaryText)
                }
                if (tabIndex == 3) {
                    TextButton(onClick = { scope.launch(Dispatchers.IO) { repo?.db?.modelDao()?.restoreAllHidden() } }) {
                        Text("Restore All", style = ArsuType.metadata, color = colors.cyanFocus)
                    }
                }
            }

            val filtered = remember(models, evMap, provMap, tabIndex, filter, searchQuery) {
                models.filter { m ->
                    val health = runCatching { ModelHealthStatus.valueOf(m.healthStatus) }.getOrDefault(ModelHealthStatus.NOT_TESTED)
                    val ev = m.costEvidenceId?.let { evMap[it] }
                    val st = ev?.status?.let { runCatching { CostStatus.valueOf(it) }.getOrNull() } ?: CostStatus.UNKNOWN
                    val isCustomProv = provMap[m.providerId]?.adapterType == "custom"
                    val isChat = m.supportsText && m.capabilitiesCsv.split(',')
                        .mapNotNull { runCatching { ModelCapabilityCategory.valueOf(it.trim()) }.getOrNull() }
                        .let { it.isEmpty() || it.any { cat -> cat.isChatCompatible } }
                    val tabOk = when (tabIndex) {
                        0 -> health == ModelHealthStatus.WORKING && isChat && !m.isHidden && !m.isRetired
                        1 -> !m.isHidden
                        2 -> m.isFavorite && !m.isHidden
                        3 -> m.isHidden
                        else -> health.isUnavailableBucket || m.isRetired
                    }
                    val filterOk = when (filter) {
                        "fav" -> m.isFavorite
                        "free" -> st == CostStatus.VERIFIED_FREE
                        "limited" -> st == CostStatus.LIMITED_FREE
                        "working" -> health == ModelHealthStatus.WORKING
                        "vision" -> m.supportsVision
                        "coding" -> m.capabilitiesCsv.contains(ModelCapabilityCategory.CODING.name)
                        "reasoning" -> m.capabilitiesCsv.contains(ModelCapabilityCategory.REASONING.name)
                        "custom" -> isCustomProv
                        else -> true
                    }
                    val qOk = searchQuery.isBlank() || m.displayName.contains(searchQuery.trim(), true) || m.modelId.contains(searchQuery.trim(), true)
                    tabOk && filterOk && qOk
                }
            }

            if (filtered.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = if (credentials.isEmpty()) s.noKeysEmpty else "No models in this view.",
                            style = ArsuType.button,
                            color = colors.secondaryText
                        )
                        if (credentials.isNotEmpty() && models.isEmpty()) {
                            TextButton(enabled = !refreshing, onClick = refreshModels) {
                                Text(s.refresh, color = colors.cyanFocus)
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(filtered, key = { "${it.providerId}:${it.modelId}" }) { m ->
                        val ev = m.costEvidenceId?.let { evMap[it] }
                        val st = ev?.status?.let { runCatching { CostStatus.valueOf(it) }.getOrNull() } ?: CostStatus.UNKNOWN
                        val health = runCatching { ModelHealthStatus.valueOf(m.healthStatus) }.getOrDefault(ModelHealthStatus.NOT_TESTED)
                        val healthTint = when (health) {
                            ModelHealthStatus.WORKING -> colors.freeSuccess
                            ModelHealthStatus.TESTING -> colors.cyanFocus
                            ModelHealthStatus.NOT_TESTED -> colors.secondaryText
                            ModelHealthStatus.RATE_LIMITED, ModelHealthStatus.TEMP_UNAVAILABLE, ModelHealthStatus.PRICING_APPROVAL_REQUIRED -> colors.limitedWarning
                            else -> colors.errorBlocked
                        }

                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = colors.surface,
                            border = BorderStroke(1.dp, if (m.isPinned) colors.cyanFocus.copy(alpha = 0.6f) else colors.divider)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(m.customDisplayName?.ifBlank { m.displayName } ?: m.displayName, style = ArsuType.button, color = if (m.isRetired) colors.secondaryText else colors.primaryText)
                                        Text("${provMap[m.providerId]?.name ?: m.providerId} · ${m.modelId} · ${m.contextLimit / 1000}k", style = ArsuType.metadata, color = colors.secondaryText)
                                    }
                                    IconButton(onClick = { scope.launch { repo?.db?.modelDao()?.setPinned(m.providerId, m.modelId, !m.isPinned) } }, modifier = Modifier.size(34.dp)) {
                                        Icon(Icons.Rounded.PushPin, contentDescription = "Pin", tint = if (m.isPinned) colors.cyanFocus else colors.secondaryText, modifier = Modifier.size(16.dp))
                                    }
                                    IconButton(onClick = { scope.launch { repo?.db?.modelDao()?.setFavorite(m.providerId, m.modelId, !m.isFavorite) } }, modifier = Modifier.size(34.dp)) {
                                        Icon(if (m.isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder, contentDescription = s.filterFavorites, tint = if (m.isFavorite) colors.limitedWarning else colors.secondaryText, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = { scope.launch { repo?.db?.modelDao()?.setHidden(m.providerId, m.modelId, !m.isHidden) } }, modifier = Modifier.size(34.dp)) {
                                        Icon(if (m.isHidden) Icons.Rounded.Restore else Icons.Rounded.VisibilityOff, contentDescription = "Hide/Restore", tint = colors.secondaryText, modifier = Modifier.size(17.dp))
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    CostStatusBadge(st, compact = true)
                                    Text(health.name.replace('_', ' '), style = ArsuType.metadata, color = healthTint)
                                    if (m.supportsVision) Icon(Icons.Rounded.Image, contentDescription = "Vision", tint = colors.cyanFocus, modifier = Modifier.size(15.dp))
                                    if (m.userApprovedLimitedFree) Icon(Icons.Rounded.CheckCircle, contentDescription = "Approved", tint = colors.freeSuccess, modifier = Modifier.size(15.dp))
                                    m.lastLatencyMs?.let { ms ->
                                        val label = if (ms >= 1000L) String.format(java.util.Locale.US, "%.1fs", ms / 1000.0) else "${ms}ms"
                                        Text(label, style = ArsuType.metadata, color = colors.secondaryText, maxLines = 1, softWrap = false)
                                    }
                                }
                                if (m.lastTestError.isNotBlank()) {
                                    Text(m.lastTestError, style = ArsuType.metadata, color = colors.errorBlocked)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    TextButton(onClick = {
                                        val cand = candByKey["${m.providerId}:${m.modelId}"]
                                        if (cand != null) {
                                            scope.launch {
                                                val out = repo?.modelHealthTester?.testSingleCandidate(cand, allowUnapprovedLimitedFree = true)
                                                snackbar.showSnackbar("${m.modelId}: ${out?.healthStatus?.name ?: "done"} ${out?.errorSummary.orEmpty()}")
                                            }
                                        }
                                    }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) {
                                        Text("Test Model", style = ArsuType.metadata, color = colors.cyanFocus)
                                    }
                                    if (st == CostStatus.LIMITED_FREE || st == CostStatus.UNKNOWN) {
                                        TextButton(onClick = { reviewAccessTarget = m }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) {
                                            Text(if (m.userApprovedLimitedFree) "Access Approved" else "Review Access", style = ArsuType.metadata, color = if (m.userApprovedLimitedFree) colors.freeSuccess else colors.limitedWarning)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Review Access dialog — fixes NVIDIA NIM & Limited Free locking cleanly!
    reviewAccessTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { reviewAccessTarget = null },
            containerColor = colors.raisedSheet,
            title = { Text("Review Model Access", color = colors.primaryText) },
            text = {
                Text(
                    "This model (${target.modelId}) has a limited free or unverified developer quota. Automatic billing hard-stop could not be confirmed by the API.\n\nEnable Limited Free Access only if your ${provMap[target.providerId]?.name ?: target.providerId} account is on a free/trial tier.",
                    style = ArsuType.metadata,
                    color = colors.secondaryText
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    reviewAccessTarget = null
                    scope.launch(Dispatchers.IO) {
                        repo?.db?.modelDao()?.setUserApprovedLimitedFree(target.providerId, target.modelId, true)
                        snackbar.showSnackbar("Limited Free access enabled for ${target.displayName}")
                    }
                }) { Text("Enable This Model", color = colors.freeSuccess) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        reviewAccessTarget = null
                        scope.launch(Dispatchers.IO) {
                            repo?.db?.modelDao()?.setProviderLimitedFreeApproved(target.providerId, true)
                            snackbar.showSnackbar("Enabled Limited Free access for all ${provMap[target.providerId]?.name ?: target.providerId} models")
                        }
                    }) { Text("Enable Provider", color = colors.cyanFocus) }
                    TextButton(onClick = { reviewAccessTarget = null }) { Text(s.cancel, color = colors.secondaryText) }
                }
            }
        )
    }

    // Configurable Model Access Policy Dialog (Priority 2)
    if (showPolicyDialog) {
        AlertDialog(
            onDismissRequest = { showPolicyDialog = false },
            containerColor = colors.raisedSheet,
            title = { Text("Model Access Policy", color = colors.primaryText) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    PolicySwitch("Enable Free Models", policy.enableFreeModels) { container.updateModelAccessPolicy(policy.copy(enableFreeModels = it)) }
                    PolicySwitch("Enable Limited Free Models", policy.enableLimitedFreeModels) { container.updateModelAccessPolicy(policy.copy(enableLimitedFreeModels = it)) }
                    PolicySwitch("Include NVIDIA NIM Models", policy.includeNvidiaNimModels) { container.updateModelAccessPolicy(policy.copy(includeNvidiaNimModels = it)) }
                    PolicySwitch("Include Free Developer APIs", policy.includeFreeDeveloperApis) { container.updateModelAccessPolicy(policy.copy(includeFreeDeveloperApis = it)) }
                    PolicySwitch("Auto Model Discovery", policy.autoModelDiscovery) { container.updateModelAccessPolicy(policy.copy(autoModelDiscovery = it)) }
                    PolicySwitch("Auto Model Testing", policy.autoModelTesting) { container.updateModelAccessPolicy(policy.copy(autoModelTesting = it)) }
                    PolicySwitch("Show Working Models Only", policy.showWorkingModelsOnly) { container.updateModelAccessPolicy(policy.copy(showWorkingModelsOnly = it)) }
                    PolicySwitch("Selected Models Only Routing", policy.selectedModelsOnlyRouting) { container.updateModelAccessPolicy(policy.copy(selectedModelsOnlyRouting = it)) }
                    PolicySwitch("Allow Paid Models (Off = safe)", policy.allowPaidModels) { container.updateModelAccessPolicy(policy.copy(allowPaidModels = it)) }
                    PolicySwitch("Allow Paid Fallback (Off = safe)", policy.allowPaidFallback) { container.updateModelAccessPolicy(policy.copy(allowPaidFallback = it)) }
                    PolicySwitch("Allow Unknown Cost Models", policy.allowUnknownCostModels) { container.updateModelAccessPolicy(policy.copy(allowUnknownCostModels = it)) }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPolicyDialog = false }) { Text(s.close, color = colors.cyanFocus) }
            }
        )
    }

    if (showAddManual) {
        var selectedProv by remember { mutableStateOf(providers.firstOrNull()?.id.orEmpty()) }
        var modelId by remember { mutableStateOf("") }
        var vision by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showAddManual = false },
            containerColor = colors.raisedSheet,
            title = { Text(s.addManualModel, color = colors.primaryText) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(s.selectProviderLabel, style = ArsuType.metadata, color = colors.secondaryText)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        providers.forEach { p ->
                            FilterChip(selected = p.id == selectedProv, onClick = { selectedProv = p.id }, label = { Text(p.name, style = ArsuType.metadata) })
                        }
                    }
                    OutlinedTextField(value = modelId, onValueChange = { modelId = it }, label = { Text(s.manualModelIdLabel) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(modifier = Modifier.clickable { vision = !vision }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = vision, onCheckedChange = { vision = it })
                        Text("Supports images (vision)", style = ArsuType.metadata, color = colors.primaryText)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (selectedProv.isNotBlank() && modelId.isNotBlank()) {
                        scope.launch {
                            repo?.addManualModel(selectedProv, modelId, vision, 32_768)
                            showAddManual = false
                        }
                    }
                }) { Text(s.save, color = colors.cyanFocus) }
            },
            dismissButton = {
                TextButton(onClick = { showAddManual = false }) { Text(s.cancel, color = colors.secondaryText) }
            }
        )
    }
}

@Composable
private fun PolicySwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val colors = ArsuTheme.colors
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = ArsuType.metadata, color = colors.primaryText, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
