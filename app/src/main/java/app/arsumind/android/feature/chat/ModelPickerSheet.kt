package app.arsumind.android.feature.chat

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.IconButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import app.arsumind.android.domain.ModelAccessPolicy
import app.arsumind.android.domain.ModelSelectorFilter
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.arsumind.android.core.design.ArsuSpacing
import app.arsumind.android.core.design.ArsuTheme
import app.arsumind.android.core.design.ArsuType
import app.arsumind.android.core.design.CostStatusBadge
import app.arsumind.android.domain.CostStatus
import app.arsumind.android.domain.RouteCandidate

@Composable
fun ModelPickerBottomSheet(
    candidates: List<RouteCandidate>,
    selectedCandidate: RouteCandidate?,
    isAutoMode: Boolean,
    strictFreeEnabled: Boolean,
    hasPendingImages: Boolean,
    onSelectAuto: () -> Unit,
    onSelectManual: (RouteCandidate) -> Unit,
    policy: ModelAccessPolicy,
    onOpenKeys: () -> Unit,
    onOpenTesting: () -> Unit,
    onOpenModelsManager: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = ArsuTheme.colors
    val s = ArsuTheme.strings
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val hl = s.language == app.arsumind.android.core.design.AppLanguage.HINGLISH
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("all") }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(15_000)
            now = System.currentTimeMillis()
        }
    }
    val working = remember(candidates, policy, strictFreeEnabled, hasPendingImages, now, selectedCandidate) {
        ModelSelectorFilter.pickerRoutes(candidates, policy, strictFreeEnabled, hasPendingImages,
            now, selectedCandidate?.credentialId)
    }
    val catalog = remember(candidates) {
        candidates.filter { it.credentialEnabled && it.providerEnabled && !it.providerType.isFake &&
            !it.isHidden && !it.isRetired && it.capabilities.isChatCompatible &&
            it.costEvidence?.status != CostStatus.PAID }.distinctBy { it.providerId to it.modelId }
    }
    val byProvider = remember(catalog) { catalog.groupBy { it.providerId } }
    var detailsOpen by rememberSaveable { mutableStateOf(false) }
    val visible = remember(working, filter, query) {
        ModelSelectorFilter.filterWorkingModels(working, filter, query, policy)
    }
    val list = rememberLazyListState()
    LaunchedEffect(query, filter) { list.scrollToItem(0) }
    val searching = query.isNotBlank() || filter != "all"

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.raisedSheet,
        shape = RoundedCornerShape(topStart = ArsuSpacing.sheetTopRadius, topEnd = ArsuSpacing.sheetTopRadius)
    ) {
        Column(
            Modifier.fillMaxWidth().fillMaxHeight(.88f).imePadding()
                .padding(horizontal = ArsuSpacing.horizontalMargin)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(if (hl) "Model chuno" else "Choose model", color = colors.primaryText,
                    style = ArsuType.screenTitle, modifier = Modifier.weight(1f))
                IconButton(onClick = { onDismiss(); onOpenTesting() }) {
                    Icon(Icons.Rounded.Science, "Model Testing", tint = colors.cyanFocus)
                }
                IconButton(onClick = { onDismiss(); onOpenModelsManager() }) {
                    Icon(Icons.Rounded.Tune, s.navModels, tint = colors.primaryText)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, s.close, tint = colors.secondaryText)
                }
            }
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                placeholder = { Text(s.searchModelsHint, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = colors.secondaryText) },
                trailingIcon = {
                    if (query.isNotEmpty()) IconButton(onClick = { query = "" }) {
                        Icon(Icons.Rounded.Close, if (hl) "Search hatao" else "Clear search", tint = colors.secondaryText)
                    }
                },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.cyanFocus, unfocusedBorderColor = colors.divider,
                    focusedTextColor = colors.primaryText, unfocusedTextColor = colors.primaryText,
                    focusedPlaceholderColor = colors.secondaryText, unfocusedPlaceholderColor = colors.secondaryText
                )
            )
            LazyColumn(
                state = list,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item("filters") {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        (listOf(
                            "all" to (if (hl) "Sab" else "All"), "fav" to s.filterFavorites,
                            "vision" to s.filterVision, "coding" to "Coding",
                            "reasoning" to "Reasoning", "custom" to "Custom"
                        ) + byProvider.map { (id, routes) ->
                            "provider:$id" to "${routes.first().providerName} · ${working.count { it.providerId == id }}/${routes.size}"
                        }).forEach { (id, label) ->
                            FilterChip(selected = filter == id, onClick = { filter = if (filter == id) "all" else id },
                                label = { Text(label, style = ArsuType.metadata) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = colors.surface, labelColor = colors.secondaryText,
                                    selectedContainerColor = colors.userBubble, selectedLabelColor = colors.cyanFocus
                                ))
                        }
                    }
                }
                if (!searching) item("auto") {
                    PickerOption(
                        title = s.smartAuto,
                        detail = if (hl) "Har sawaal ke liye khud model chune" else "Pick a model for each request",
                        active = isAutoMode,
                        onClick = onSelectAuto,
                        leading = { Icon(Icons.Rounded.AutoAwesome, null, tint = colors.cyanFocus) }
                    )
                }
                item("catalog") {
                    TextButton(onClick = { detailsOpen = !detailsOpen }) {
                        Text("${working.size} ready / ${catalog.size} listed  ·  " +
                            if (detailsOpen) "−" else if (hl) "Baaki kyun? +" else "Details +", color = colors.cyanFocus)
                    }
                    if (detailsOpen) {
                        byProvider.forEach { (id, models) ->
                            val readyIds = working.filter { it.providerId == id }.map { it.modelId }.toSet()
                            val reasons = models.filterNot { it.modelId in readyIds }.groupingBy {
                                when {
                                    hasPendingImages && !it.capabilities.supportsVision -> "No vision"
                                    (it.cooldownUntilMillis ?: 0L) > now -> "Cooldown"
                                    it.costEvidence?.status == CostStatus.LIMITED_FREE &&
                                        !it.userApprovedLimitedFree && it.costEvidence?.hardStopVerified != true && strictFreeEnabled -> "Review access"
                                    it.healthStatus.name == "WORKING" -> "Refresh / settings"
                                    else -> it.healthStatus.name.lowercase().replace('_', ' ')
                                }
                            }.eachCount()
                            Text("${models.first().providerName} · ${readyIds.size}/${models.size}  " +
                                reasons.entries.joinToString(" · ") { "${it.key}: ${it.value}" },
                                style = ArsuType.metadata, color = colors.secondaryText)
                        }
                        TextButton(onClick = { onDismiss(); onOpenModelsManager() }) { Text(s.navModels) }
                    }
                }
                item("count") {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        val heading = when {
                            searching -> if (hl) "Mile" else "Matches"
                            hasPendingImages -> "Vision"
                            else -> if (hl) "Available models" else "Working models"
                        }
                        Text("$heading  ·  ${visible.size}", color = colors.secondaryText,
                            style = ArsuType.metadata, modifier = Modifier.weight(1f))
                        TextButton(onClick = { onDismiss(); onOpenTesting() }) {
                            Text(if (hl) "Models test karo" else "Test models", color = colors.cyanFocus)
                        }
                    }
                }
                if (visible.isEmpty()) item("empty") {
                    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(when {
                            searching -> if (hl) "Koi match nahi mila." else "No models match these filters."
                            hasPendingImages -> if (hl) "Photo ke liye koi model ready nahi hai." else "No working vision model for this photo."
                            candidates.isEmpty() -> if (hl) "API key jodo ya models refresh karo." else "Add an API key or refresh your models."
                            else -> if (hl) "Abhi koi model ready nahi hai. Testing aur access check karo." else "No model is ready. Check testing and access."
                        }, style = ArsuType.messageBody, color = colors.secondaryText)
                        TextButton(onClick = {
                            if (searching) { query = ""; filter = "all" }
                            else { onDismiss(); if (candidates.isEmpty()) onOpenKeys() else onOpenModelsManager() }
                        }) {
                            Text(when {
                                searching -> if (hl) "Filters hatao" else "Clear filters"
                                candidates.isEmpty() -> s.addApiKey
                                else -> s.navModels
                            }, color = colors.primary)
                        }
                    }
                }
                items(visible, key = { "route:${it.providerId}:${it.credentialId}:${it.modelId}" }) { c ->
                    val selected = !isAutoMode && selectedCandidate?.providerId == c.providerId &&
                        selectedCandidate.credentialId == c.credentialId && selectedCandidate.modelId == c.modelId
                    val details = buildList {
                        add(c.providerName)
                        if (c.providerType.isCustom) add("Custom")
                        else if (c.costEvidence?.status == CostStatus.LIMITED_FREE) add("Limited free")
                        else if (c.costEvidence?.status == CostStatus.VERIFIED_FREE) add("Free")
                        if (c.capabilities.supportsVision) add("Vision")
                        if (c.contextLimit >= 1000) add("${c.contextLimit / 1000}k")
                    }
                    PickerOption(
                        title = c.modelDisplayName.ifBlank { c.modelId }, detail = details.joinToString(" · "),
                        active = selected, onClick = { onSelectManual(c) },
                        leading = {
                            when {
                                c.isFavorite -> Icon(Icons.Rounded.Star, s.filterFavorites, tint = colors.limitedWarning)
                                c.capabilities.supportsVision -> Icon(Icons.Rounded.Image, s.filterVision, tint = colors.cyanFocus)
                                else -> Text(c.providerName.take(2).uppercase(), color = colors.primary, style = ArsuType.button)
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun PickerOption(title: String, detail: String, active: Boolean, onClick: () -> Unit,
                         leading: @Composable () -> Unit) {
    val colors = ArsuTheme.colors
    Surface(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .selectable(selected = active, onClick = onClick, role = Role.RadioButton),
        color = if (active) colors.userBubble else colors.surface,
        border = BorderStroke(1.dp, if (active) colors.cyanFocus else colors.divider),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) { leading() }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, color = colors.primaryText, style = ArsuType.button, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(detail, color = colors.secondaryText, style = ArsuType.metadata)
            }
            if (active) Icon(Icons.Rounded.Check, null, tint = colors.cyanFocus)
        }
    }
}

@Composable
fun PricingPolicyBottomSheet(
    strictFreeEnabled: Boolean,
    activeProviderName: String,
    activeModelName: String,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = ArsuTheme.colors
    val s = ArsuTheme.strings
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.raisedSheet,
        shape = RoundedCornerShape(topStart = ArsuSpacing.sheetTopRadius, topEnd = ArsuSpacing.sheetTopRadius)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ArsuSpacing.horizontalMargin)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(s.pricingSheetTitle, style = ArsuType.screenTitle, color = colors.primaryText)
            Text(
                text = if (strictFreeEnabled) s.freeOnly else s.paidAllowed,
                style = ArsuType.button.copy(fontWeight = FontWeight.SemiBold),
                color = if (strictFreeEnabled) colors.freeSuccess else colors.errorBlocked
            )
            if (activeProviderName.isNotBlank()) {
                Text(
                    text = "$activeProviderName · $activeModelName",
                    style = ArsuType.metadata,
                    color = colors.secondaryText
                )
            }
            HorizontalDivider(color = colors.divider)
            Text(s.pricingSheetNote, style = ArsuType.metadata.copy(fontSize = 13.sp), color = colors.secondaryText)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CostStatusBadge(CostStatus.VERIFIED_FREE, compact = true)
                CostStatusBadge(CostStatus.LIMITED_FREE, compact = true)
                CostStatusBadge(CostStatus.PAID, compact = true)
                CostStatusBadge(CostStatus.UNKNOWN, compact = true)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = {
                    onDismiss()
                    onOpenSettings()
                }) {
                    Text(s.navSettings, color = colors.cyanFocus)
                }
                TextButton(onClick = onDismiss) {
                    Text(s.close, color = colors.primaryText)
                }
            }
        }
    }
}
