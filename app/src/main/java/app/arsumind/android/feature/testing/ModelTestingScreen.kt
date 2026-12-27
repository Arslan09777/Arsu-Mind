package app.arsumind.android.feature.testing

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.arsumind.android.app.AppContainer
import app.arsumind.android.core.design.AppLanguage
import app.arsumind.android.core.design.ArsuSpacing
import app.arsumind.android.core.design.ArsuTheme
import app.arsumind.android.core.design.ArsuType
import app.arsumind.android.domain.CostStatus
import app.arsumind.android.domain.ModelCapabilityCategory
import app.arsumind.android.domain.ModelHealthStatus
import app.arsumind.android.domain.ModelSelectorFilter
import app.arsumind.android.domain.ModelTestProgress
import app.arsumind.android.domain.ProviderType
import app.arsumind.android.domain.TestingMode
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@Composable
fun ModelTestingScreen(
    container: AppContainer,
    language: AppLanguage,
    onManage: () -> Unit,
    onBack: () -> Unit
) {
    val repo = container.repository
    val colors = ArsuTheme.colors
    val s = ArsuTheme.strings
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val isHl = language == AppLanguage.HINGLISH

    val providers by (repo?.providers?.collectAsState(initial = emptyList()) ?: remember { mutableStateOf(emptyList()) })
    val credentials by (repo?.credentials?.collectAsState(initial = emptyList()) ?: remember { mutableStateOf(emptyList()) })
    val models by (repo?.models?.collectAsState(initial = emptyList()) ?: remember { mutableStateOf(emptyList()) })
    val evidence by (repo?.costEvidence?.collectAsState(initial = emptyList()) ?: remember { mutableStateOf(emptyList()) })
    val routes = remember(repo) { repo?.observeAllRouteCandidates() }
    val candidates by (routes?.collectAsState(initial = emptyList()) ?: remember { mutableStateOf(emptyList()) })
    val policy by container.modelAccessPolicy.collectAsState()
    val progress by (repo?.modelHealthTester?.progress?.collectAsState() ?: remember { mutableStateOf(ModelTestProgress()) })
    val history by (repo?.modelHealthTester?.history?.collectAsState() ?: remember { mutableStateOf(emptyList()) })

    val evMap = remember(evidence) { evidence.associateBy { it.id } }
    val credByProv = remember(credentials) { credentials.groupBy { it.providerId } }

    var selectedMode by rememberSaveable { mutableStateOf(TestingMode.QUICK) }
    var expandedProviderId by rememberSaveable { mutableStateOf<String?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }

    val strict by container.strictFreeEnabled.collectAsState()
    fun eligible(routes: List<app.arsumind.android.domain.RouteCandidate>) = routes.filter { c ->
        val ev = c.costEvidence
        c.providerEnabled && c.credentialEnabled && !c.providerType.isFake && !c.isHidden &&
            !c.isRetired && c.capabilities.isChatCompatible && c.healthStatus != ModelHealthStatus.DEPRECATED &&
            ev?.status != CostStatus.PAID && (c.providerType.isCustom ||
            (ev != null && !ev.hasPaidExtrasRisk &&
            (ev.status == CostStatus.VERIFIED_FREE && policy.enableFreeModels ||
            ev.status == CostStatus.LIMITED_FREE && policy.enableLimitedFreeModels &&
                (ev.hardStopVerified || c.userApprovedLimitedFree || !strict))))
    }
    val eligibleAll = remember(candidates, strict, policy) { eligible(candidates).distinctBy { it.providerId to it.modelId } }
    var syncReport by rememberSaveable { mutableStateOf("") }
    val untestedAll = remember(eligibleAll) {
        eligibleAll.filter { it.healthStatus == ModelHealthStatus.NOT_TESTED }
    }
    val workingAll = remember(eligibleAll) {
        eligibleAll.filter { it.healthStatus == ModelHealthStatus.WORKING }
    }
    val failedAll = remember(eligibleAll) {
        eligibleAll.filter {
            it.healthStatus in setOf(
                ModelHealthStatus.FAILED,
                ModelHealthStatus.RATE_LIMITED,
                ModelHealthStatus.TEMP_UNAVAILABLE,
                ModelHealthStatus.ACCESS_DENIED
            )
        }
    }

    val startBatch: (List<app.arsumind.android.domain.RouteCandidate>, String) -> Unit = { list, label ->
        if (refreshing) Unit else if (list.isEmpty()) {
            scope.launch { snackbar.showSnackbar(if (isHl) "$label ke liye koi model nahi mila." else "No models found for $label.") }
        } else {
            val started = repo?.modelHealthTester?.startQueue(
                candidates = (list.map { it.providerId to it.modelId }.toSet()).let { ids ->
                    eligible(candidates).filter { (it.providerId to it.modelId) in ids }
                },
                mode = selectedMode,
                allowUnapprovedLimitedFree = !container.strictFreeEnabled.value && policy.enableLimitedFreeModels,
                includeDeprecated = false
            ) ?: false
            scope.launch {
                snackbar.showSnackbar(
                    if (started) (if (isHl) "${list.size} models test ho rahe hain..." else "Testing ${list.size} models...")
                    else (if (isHl) "Testing pehle se chal rahi hai." else "A testing queue is already running.")
                )
            }
        }
    }

    fun refreshAllCatalogues(test: Boolean) {
        val store = repo ?: return
        if (refreshing || progress.isRunning) return
        refreshing = true
        syncReport = ""
        scope.launch {
            try {
                val successful = mutableSetOf<String>()
                val results = mutableListOf<String>()
                for (cred in credentials.filter { it.enabled }) {
                    val name = providers.firstOrNull { it.id == cred.providerId }?.name ?: "API"
                    val result = try { store.testAndSyncModels(cred.id) }
                    catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
                    catch (_: Exception) { null }
                    if (result != null && result.error == null) successful.add(cred.id)
                    results.add("$name · ${cred.alias} · " + if (result == null) "Failed"
                        else "${result.status} · ${result.models.size} listed")
                    syncReport = results.joinToString("\n")
                }
                if (test) {
                    val fresh = eligible(store.getRouteCandidatesSnapshot()).filter { it.credentialId in successful }
                    if (fresh.isEmpty()) syncReport += "\nNo eligible routes. Check API keys and model access."
                    else if (!store.modelHealthTester.startQueue(fresh, selectedMode, !strict && policy.enableLimitedFreeModels))
                        syncReport += "\nTesting already running."
                }
            } finally { refreshing = false }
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
                    Icon(Icons.Rounded.Science, contentDescription = null, tint = colors.cyanFocus, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Model Testing", style = ArsuType.screenTitle, color = colors.primaryText)
                }
                Row {
                    IconButton(onClick = { showHistory = true }) {
                        Icon(Icons.Rounded.History, contentDescription = "View Test History", tint = colors.primary)
                    }
                    IconButton(enabled = !refreshing && credentials.isNotEmpty(), onClick = { refreshAllCatalogues(false) }) {
                        if (refreshing) CircularProgressIndicator(modifier = Modifier.size(20.dp), color = colors.cyanFocus, strokeWidth = 2.dp)
                        else Icon(Icons.Rounded.Refresh, contentDescription = "Refresh Models", tint = colors.cyanFocus)
                    }
                }
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = ArsuSpacing.horizontalMargin),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 28.dp)
        ) {
            item {
                Button(onClick = { refreshAllCatalogues(true) },
                    enabled = !refreshing && !progress.isRunning && credentials.any { it.enabled },
                    modifier = Modifier.fillMaxWidth()) {
                    Text(if (refreshing) "Syncing…" else if (isHl) "Sab keys sync + test karo" else "Sync & test all keys")
                }
                Text(if (isHl) "Tests quota use karte hain. Custom API ki pricing khud check karein."
                    else "Tests consume quota. Check your custom endpoint pricing.",
                    style = ArsuType.metadata, color = colors.secondaryText)
                val reviews = candidates.asSequence().filter { it.providerEnabled && it.credentialEnabled &&
                    !it.isHidden && !it.isRetired && it.capabilities.isChatCompatible && !it.providerType.isCustom &&
                    it.costEvidence?.status == CostStatus.LIMITED_FREE && it.costEvidence?.hardStopVerified != true &&
                    !it.userApprovedLimitedFree }.distinctBy { it.providerId to it.modelId }.count()
                if (reviews > 0 && strict) TextButton(onClick = onManage) {
                    Text(if (isHl) "$reviews limited free · Access check karo" else "$reviews limited free · Review access",
                        color = colors.limitedWarning)
                }
                if (syncReport.isNotEmpty()) Text(syncReport, style = ArsuType.metadata, color = colors.cyanFocus)
            }
            // Mode Selector & Estimate
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (isHl) "Testing Mode (estimated ${eligibleAll.size} eligible models)" else "Testing Mode (est. ${eligibleAll.size} eligible requests)",
                        style = ArsuType.metadata,
                        color = colors.secondaryText
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TestingMode.entries.forEach { m ->
                            FilterChip(
                                selected = selectedMode == m,
                                onClick = { selectedMode = m },
                                label = { Text(if (isHl) m.labelHl else m.labelEn, style = ArsuType.metadata) }
                            )
                        }
                    }
                }
            }

            // Live Progress Banner
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, if (progress.isRunning) colors.cyanFocus else colors.divider)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = when {
                                        progress.isRunning && progress.isPaused -> if (isHl) "Testing ruk gayi (Paused)" else "Testing Paused"
                                        progress.isRunning -> "Testing ${progress.currentProvider} · ${progress.testedCount}/${progress.totalEligible}"
                                        progress.lastSummary.isNotBlank() -> progress.lastSummary
                                        else -> if (isHl) "${workingAll.size} working models ready hain" else "${workingAll.size} working models verified"
                                    },
                                    style = ArsuType.button,
                                    color = colors.primaryText
                                )
                                if (progress.isRunning && progress.currentModelId.isNotBlank()) {
                                    Text(
                                        text = progress.currentModelId,
                                        style = ArsuType.metadata,
                                        color = colors.cyanFocus,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (progress.isRunning) {
                                Row {
                                    IconButton(onClick = { if (progress.isPaused) repo?.modelHealthTester?.resume() else repo?.modelHealthTester?.pause() }) {
                                        Icon(if (progress.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, contentDescription = "Pause/Resume", tint = colors.cyanFocus)
                                    }
                                    IconButton(onClick = { repo?.modelHealthTester?.cancel() }) {
                                        Icon(Icons.Rounded.Stop, contentDescription = "Stop Testing", tint = colors.errorBlocked)
                                    }
                                }
                            }
                        }

                        if (progress.isRunning && progress.totalEligible > 0) {
                            LinearProgressIndicator(
                                progress = { progress.testedCount.toFloat() / progress.totalEligible.coerceAtLeast(1) },
                                modifier = Modifier.fillMaxWidth(),
                                color = colors.cyanFocus
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Working: ${if (progress.isRunning) progress.workingCount else workingAll.size}", style = ArsuType.metadata, color = colors.freeSuccess)
                            Text("Failed: ${if (progress.isRunning) progress.failedCount else failedAll.size}", style = ArsuType.metadata, color = colors.errorBlocked)
                            Text("Untested: ${untestedAll.size}", style = ArsuType.metadata, color = colors.secondaryText)
                            progress.avgLatencyMs?.let { Text("Avg: ${it}ms", style = ArsuType.metadata, color = colors.cyanFocus) }
                        }
                    }
                }
            }

            // Primary Action Buttons
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { startBatch(eligibleAll, "All Providers") },
                            enabled = !progress.isRunning && eligibleAll.isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (isHl) "Start Testing" else "Start Testing", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { startBatch(untestedAll, "Untested") },
                            enabled = !progress.isRunning && untestedAll.isNotEmpty(),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Test Untested (${untestedAll.size})", maxLines = 1)
                        }
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { startBatch(workingAll, "Retest Working") },
                            enabled = !progress.isRunning && workingAll.isNotEmpty()
                        ) { Text("Retest Working (${workingAll.size})") }
                        OutlinedButton(
                            onClick = { startBatch(failedAll, "Retry Failed") },
                            enabled = !progress.isRunning && failedAll.isNotEmpty()
                        ) { Text("Retry Failed (${failedAll.size})") }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    repo?.cleanNonWorkingModels(null)
                                    snackbar.showSnackbar(
                                        if (isHl) "Sirf working models rakhe gaye." else "Kept working models only."
                                    )
                                }
                            }
                        ) {
                            Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Keep Working Only")
                        }
                    }
                }
            }

            // Provider-wise expandable diagnostic cards
            if (providers.isEmpty()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.divider)
                    ) {
                        Text(
                            text = if (isHl) "Pehle API Keys mein jakar koi provider add karo." else "Add an API key in API Keys first to test models.",
                            style = ArsuType.button,
                            color = colors.secondaryText,
                            modifier = Modifier.padding(20.dp)
                        )
                    }
                }
            } else {
                items(providers, key = { it.id }) { prov ->
                    val type = ProviderType.fromId(prov.adapterType)
                    val stats = remember(models, evMap, prov.id) {
                        ModelSelectorFilter.computeProviderTestStats(
                            providerId = prov.id,
                            providerName = prov.name,
                            models = models,
                            evidenceMap = evMap,
                            isCustomProvider = type.isCustom
                        )
                    }
                    val provModels = remember(models, prov.id) { models.filter { it.providerId == prov.id } }
                    val provCandidates = remember(eligibleAll, prov.id) { eligibleAll.filter { it.providerId == prov.id } }
                    val provCreds = credByProv[prov.id].orEmpty()
                    val isExpanded = expandedProviderId == prov.id
                    val avgMs = remember(provModels) {
                        val list = provModels.mapNotNull { it.lastLatencyMs }.filter { it > 0L }
                        if (list.isEmpty()) null else list.average().toLong()
                    }
                    val excludedPaid = remember(provModels, evMap) {
                        provModels.count { m ->
                            m.costEvidenceId?.let { evMap[it]?.status } == CostStatus.PAID.name
                        }
                    }
                    val unsupported = remember(provModels) {
                        provModels.count { m ->
                            !m.supportsText || m.capabilitiesCsv.split(',')
                                .mapNotNull { runCatching { ModelCapabilityCategory.valueOf(it.trim()) }.getOrNull() }
                                .let { it.isNotEmpty() && it.none { cat -> cat.isChatCompatible } }
                        }
                    }

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, if (isExpanded) colors.cyanFocus.copy(alpha = 0.6f) else colors.divider)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { expandedProviderId = if (isExpanded) null else prov.id },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(prov.name, style = ArsuType.button, color = colors.primaryText)
                                    Text(
                                        text = "${provCreds.count { it.enabled }} active key(s) · ${stats.totalDiscovered} discovered · ${stats.workingCount} working",
                                        style = ArsuType.metadata,
                                        color = if (stats.workingCount > 0) colors.freeSuccess else colors.secondaryText
                                    )
                                }
                                Icon(
                                    imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = "Expand",
                                    tint = colors.secondaryText
                                )
                            }

                            Text(
                                text = "Eligible: ${stats.eligibleModels} · Failed: ${stats.failedCount} · Rate-limited: ${stats.rateLimitedCount} · Untested: ${stats.remainingTests}",
                                style = ArsuType.metadata,
                                color = colors.secondaryText
                            )
                            Text(
                                text = buildString {
                                    append("Unsupported: $unsupported · Paid excluded: $excludedPaid")
                                    avgMs?.let { append(" · Avg ${it}ms") }
                                    stats.lastTestedMillis?.let {
                                        append(" · ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it))}")
                                    }
                                },
                                style = ArsuType.metadata,
                                color = colors.secondaryText
                            )

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(
                                    enabled = !progress.isRunning && provCandidates.isNotEmpty(),
                                    onClick = { startBatch(provCandidates, prov.name) },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                ) { Text("Test Provider", style = ArsuType.metadata, color = colors.cyanFocus) }
                                TextButton(
                                    onClick = {
                                        scope.launch {
                                            repo?.cleanNonWorkingModels(prov.id)
                                            snackbar.showSnackbar("Cleaned non-working models for ${prov.name}.")
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                ) { Text("Clean List", style = ArsuType.metadata, color = colors.secondaryText) }
                            }

                            if (isExpanded) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    provModels.take(80).forEach { m ->
                                        val h = runCatching { ModelHealthStatus.valueOf(m.healthStatus) }.getOrDefault(ModelHealthStatus.NOT_TESTED)
                                        val tint = when (h) {
                                            ModelHealthStatus.WORKING -> colors.freeSuccess
                                            ModelHealthStatus.RATE_LIMITED, ModelHealthStatus.TEMP_UNAVAILABLE -> colors.limitedWarning
                                            ModelHealthStatus.NOT_TESTED -> colors.secondaryText
                                            else -> colors.errorBlocked
                                        }
                                        val cand = provCandidates.firstOrNull { it.modelId == m.modelId }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(m.modelId, style = ArsuType.metadata, color = colors.primaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text(
                                                    text = buildString {
                                                        append(h.name.replace('_', ' '))
                                                        m.lastLatencyMs?.let { append(" · ${it}ms") }
                                                        if (m.lastTestError.isNotBlank()) append(" · ${m.lastTestError}")
                                                    },
                                                    style = ArsuType.metadata,
                                                    color = tint,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            if (cand != null) {
                                                TextButton(
                                                    onClick = {
                                                        scope.launch {
                                                            val out = repo?.modelHealthTester?.testSingleCandidate(
                                                                cand,
                                                                allowUnapprovedLimitedFree = !container.strictFreeEnabled.value && policy.enableLimitedFreeModels || type.isCustom,
                                                                mode = selectedMode
                                                            )
                                                            snackbar.showSnackbar("${m.modelId}: ${out?.healthStatus?.name ?: "done"}")
                                                        }
                                                    },
                                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                                ) { Text("Test", style = ArsuType.metadata, color = colors.cyanFocus) }
                                            }
                                        }
                                    }
                                    if (provModels.size > 80) {
                                        Text("+${provModels.size - 80} more in Models manager", style = ArsuType.metadata, color = colors.secondaryText)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showHistory) {
        AlertDialog(
            onDismissRequest = { showHistory = false },
            containerColor = colors.raisedSheet,
            title = { Text(if (isHl) "Test History" else "Model Test History", color = colors.primaryText) },
            text = {
                if (history.isEmpty()) {
                    Text(if (isHl) "Abhi tak koi test run nahi hua." else "No test logs recorded yet in this session.", color = colors.secondaryText)
                } else {
                    LazyColumn(modifier = Modifier.height(320.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(history, key = { it.id }) { entry ->
                            Column {
                                Text("${entry.providerName} · ${entry.modelId}", style = ArsuType.metadata, color = colors.primaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${entry.status.name} · ${entry.mode.name}${entry.latencyMs?.let { " · ${it}ms" }.orEmpty()}${if (entry.note.isNotBlank()) " · ${entry.note}" else ""}",
                                    style = ArsuType.metadata,
                                    color = if (entry.status == ModelHealthStatus.WORKING) colors.freeSuccess else colors.secondaryText,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showHistory = false }) { Text(s.close, color = colors.cyanFocus) }
            },
            dismissButton = {
                if (history.isNotEmpty()) {
                    TextButton(onClick = { repo?.modelHealthTester?.clearHistory() }) { Text("Clear", color = colors.errorBlocked) }
                }
            }
        )
    }
}
