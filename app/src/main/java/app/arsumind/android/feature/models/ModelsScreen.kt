package app.arsumind.android.feature.models

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.unit.dp
import app.arsumind.android.app.AppContainer
import app.arsumind.android.core.design.ArsuSpacing
import app.arsumind.android.core.design.ArsuTheme
import app.arsumind.android.core.design.ArsuType
import app.arsumind.android.core.design.CostStatusBadge
import app.arsumind.android.domain.CostStatus
import kotlinx.coroutines.launch

import androidx.compose.foundation.clickable
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.saveable.rememberSaveable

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

    val evMap = remember(evidence) { evidence.associateBy { it.id } }
    val provMap = remember(providers) { providers.associateBy { it.id } }

    var refreshing by remember { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf("all") }
    var showAddManual by remember { mutableStateOf(false) }
    var verifyFreeTarget by remember { mutableStateOf<Pair<String, String>?>(null) }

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
                    IconButton(onClick = { showAddManual = true }, enabled = providers.isNotEmpty()) {
                        Icon(Icons.Rounded.Add, contentDescription = s.addManualModel, tint = colors.primaryText)
                    }
                    IconButton(
                        enabled = !refreshing && credentials.isNotEmpty(),
                        onClick = refreshModels
                    ) {
                        if (refreshing) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = colors.cyanFocus, strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = s.refresh, tint = colors.cyanFocus)
                        }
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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("all" to s.filterAll, "free" to s.filterFree, "vision" to s.filterVision, "fav" to s.filterFavorites).forEach { (id, label) ->
                    FilterChip(
                        selected = filter == id,
                        onClick = { filter = id },
                        label = { Text(label, style = ArsuType.metadata) }
                    )
                }
            }

            val filtered = models.filter { m ->
                val st = m.costEvidenceId?.let { evMap[it]?.status }?.let { runCatching { CostStatus.valueOf(it) }.getOrNull() } ?: CostStatus.UNKNOWN
                when (filter) {
                    "free" -> st == CostStatus.VERIFIED_FREE || st == CostStatus.LIMITED_FREE
                    "vision" -> m.supportsVision
                    "fav" -> m.isFavorite
                    else -> true
                }
            }

            if (filtered.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = if (credentials.isEmpty()) s.noKeysEmpty else s.noFreeModel,
                            style = ArsuType.button,
                            color = colors.secondaryText
                        )
                        if (credentials.isNotEmpty() && models.isEmpty()) {
                            TextButton(enabled = !refreshing, onClick = refreshModels) {
                                if (refreshing) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), color = colors.cyanFocus, strokeWidth = 2.dp)
                                    Spacer(Modifier.width(6.dp))
                                    Text(s.testStatusTesting, color = colors.cyanFocus)
                                } else {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, tint = colors.cyanFocus, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(s.refresh, color = colors.cyanFocus)
                                }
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
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = colors.surface,
                            border = BorderStroke(1.dp, colors.divider)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(m.displayName, style = ArsuType.button, color = if (m.isRetired) colors.secondaryText else colors.primaryText)
                                        Text(
                                            "${provMap[m.providerId]?.name ?: m.providerId} · ${m.modelId} · ${m.contextLimit / 1000}k",
                                            style = ArsuType.metadata,
                                            color = colors.secondaryText
                                        )
                                    }
                                    IconButton(onClick = {
                                        scope.launch {
                                            repo?.db?.modelDao()?.setFavorite(m.providerId, m.modelId, !m.isFavorite)
                                        }
                                    }) {
                                        Icon(
                                            if (m.isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                            contentDescription = s.filterFavorites,
                                            tint = if (m.isFavorite) colors.limitedWarning else colors.secondaryText
                                        )
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    CostStatusBadge(st, compact = true)
                                    if (m.supportsVision) {
                                        Icon(Icons.Rounded.Image, contentDescription = "Vision", tint = colors.cyanFocus, modifier = Modifier.size(16.dp))
                                    }
                                    if (m.isRetired) {
                                        Text(s.modelRetired, style = ArsuType.metadata, color = colors.errorBlocked)
                                    }
                                }
                                ev?.notes?.takeIf { it.isNotBlank() }?.let {
                                    Text(it, style = ArsuType.metadata, color = colors.secondaryText)
                                }
                                if (st == CostStatus.LIMITED_FREE || st == CostStatus.UNKNOWN) {
                                    TextButton(
                                        onClick = { verifyFreeTarget = m.providerId to m.modelId },
                                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                                    ) {
                                        Text("Confirm free tier with hard stop", style = ArsuType.metadata, color = colors.cyanFocus)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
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
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        providers.forEach { p ->
                            FilterChip(
                                selected = p.id == selectedProv,
                                onClick = { selectedProv = p.id },
                                label = { Text(p.name, style = ArsuType.metadata) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = modelId,
                        onValueChange = { modelId = it },
                        label = { Text(s.manualModelIdLabel) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.clickable { vision = !vision },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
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

    verifyFreeTarget?.let { (provId, modelId) ->
        AlertDialog(
            onDismissRequest = { verifyFreeTarget = null },
            containerColor = colors.raisedSheet,
            title = { Text("Confirm free tier", color = colors.primaryText) },
            text = {
                Text(
                    "Only confirm if you verified on the provider dashboard that billing is disabled or a hard stop prevents charges for $modelId. Valid for 24h.",
                    style = ArsuType.metadata,
                    color = colors.secondaryText
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    verifyFreeTarget = null
                    scope.launch { repo?.markCostEvidenceConfirmedFree(provId, modelId, hardStopConfirmed = true) }
                }) { Text(s.confirm, color = colors.freeSuccess) }
            },
            dismissButton = {
                TextButton(onClick = { verifyFreeTarget = null }) { Text(s.cancel, color = colors.secondaryText) }
            }
        )
    }
}
