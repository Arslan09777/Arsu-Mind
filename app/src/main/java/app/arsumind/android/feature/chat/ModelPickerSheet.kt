package app.arsumind.android.feature.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import app.arsumind.android.domain.CostPolicyGate
import app.arsumind.android.domain.CostStatus
import app.arsumind.android.domain.GateDecision
import app.arsumind.android.domain.GateRequestContext
import app.arsumind.android.domain.RouteCandidate

@Composable
fun ModelPickerBottomSheet(
    candidates: List<RouteCandidate>,
    selectedCandidate: RouteCandidate?,
    isAutoMode: Boolean,
    strictFreeEnabled: Boolean,
    hasPendingImages: Boolean,
    policy: app.arsumind.android.domain.ModelAccessPolicy = app.arsumind.android.domain.ModelAccessPolicy(allowPaidModels = !strictFreeEnabled),
    onSelectAuto: () -> Unit,
    onSelectManual: (RouteCandidate) -> Unit,
    onOpenModelsManager: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = ArsuTheme.colors
    val s = ArsuTheme.strings
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var tabIndex by remember { mutableIntStateOf(if (isAutoMode) 0 else 1) }
    var searchQuery by remember { mutableStateOf("") }
    var filterMode by remember { mutableStateOf("all") }
    var disabledReasonDialog by remember { mutableStateOf<Pair<String, String>?>(null) }

    val now = remember { System.currentTimeMillis() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.raisedSheet,
        shape = RoundedCornerShape(topStart = ArsuSpacing.sheetTopRadius, topEnd = ArsuSpacing.sheetTopRadius)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = ArsuSpacing.horizontalMargin)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TabRow(
                selectedTabIndex = tabIndex,
                containerColor = colors.raisedSheet,
                contentColor = colors.primaryText,
                indicator = { tabPositions ->
                    TabRowDefaults.SecondaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(tabPositions[tabIndex]),
                        color = colors.cyanFocus
                    )
                }
            ) {
                Tab(
                    selected = tabIndex == 0,
                    onClick = { tabIndex = 0 },
                    text = { Text(s.tabAuto, style = ArsuType.button) }
                )
                Tab(
                    selected = tabIndex == 1,
                    onClick = { tabIndex = 1 },
                    text = { Text(s.tabManual, style = ArsuType.button) }
                )
            }

            if (tabIndex == 0) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectAuto() },
                    shape = RoundedCornerShape(18.dp),
                    color = if (isAutoMode) colors.userBubble else colors.surface,
                    border = BorderStroke(if (isAutoMode) 2.dp else 1.dp, if (isAutoMode) colors.cyanFocus else colors.divider)
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = colors.cyanFocus, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(s.smartAuto, style = ArsuType.button, color = colors.primaryText)
                            Text(s.autoExplainBody, style = ArsuType.metadata, color = colors.secondaryText)
                        }
                        if (isAutoMode) {
                            Icon(Icons.Rounded.Check, contentDescription = null, tint = colors.cyanFocus)
                        }
                    }
                }
                Text(
                    text = s.pricingSheetNote,
                    style = ArsuType.metadata,
                    color = colors.secondaryText
                )
            } else {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(s.searchModelsHint, color = colors.secondaryText) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = colors.secondaryText) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.cyanFocus,
                        unfocusedBorderColor = colors.divider,
                        focusedTextColor = colors.primaryText,
                        unfocusedTextColor = colors.primaryText
                    )
                )

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "all" to "All Working",
                        "fav" to s.filterFavorites,
                        "vision" to s.filterVision,
                        "coding" to "Coding",
                        "reasoning" to "Reasoning",
                        "custom" to "Custom"
                    ).forEach { (id, label) ->
                        FilterChip(
                            selected = filterMode == id,
                            onClick = { filterMode = id },
                            label = { Text(label, style = ArsuType.metadata) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.userBubble,
                                selectedLabelColor = colors.cyanFocus
                            )
                        )
                    }
                }

                // STRICT WORKING MODELS ONLY: never show untested, failed, hidden, deprecated, or non-chat models.
                val filtered = remember(candidates, filterMode, searchQuery, strictFreeEnabled, policy) {
                    app.arsumind.android.domain.ModelSelectorFilter.filterWorkingModels(
                        candidates = candidates,
                        filter = filterMode,
                        searchQuery = searchQuery,
                        policy = policy
                    )
                }

                if (filtered.isEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = if (candidates.isEmpty()) s.noFreeModel else "No verified working models yet. Test models first.",
                            style = ArsuType.button,
                            color = colors.secondaryText
                        )
                        Spacer(Modifier.height(8.dp))
                        TextButton(onClick = {
                            onDismiss()
                            onOpenModelsManager()
                        }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(s.navModels)
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filtered, key = { "${it.providerId}:${it.credentialId}:${it.modelId}" }) { c ->
                            val decision = CostPolicyGate.evaluate(
                                c,
                                GateRequestContext(
                                    strictFreeEnabled = strictFreeEnabled,
                                    isAutoMode = false,
                                    includesContextHistory = false,
                                    hasAttachments = hasPendingImages,
                                    paidConfirmedByUserOnce = false,
                                    policy = policy,
                                    nowMillis = now
                                )
                            )
                            val allowed = decision is GateDecision.Allow
                            val isSelected = !isAutoMode &&
                                selectedCandidate?.providerId == c.providerId &&
                                selectedCandidate.modelId == c.modelId
                            val costStatus = c.costEvidence?.status ?: CostStatus.UNKNOWN

                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (allowed || (!strictFreeEnabled && costStatus == CostStatus.PAID) || c.providerType.isCustom) {
                                            onSelectManual(c)
                                        } else if (decision is GateDecision.Deny) {
                                            disabledReasonDialog = c.modelDisplayName to decision.detail
                                        }
                                    },
                                shape = RoundedCornerShape(14.dp),
                                color = if (isSelected) colors.userBubble else colors.surface,
                                border = BorderStroke(if (isSelected) 2.dp else 1.dp, if (isSelected) colors.cyanFocus else colors.divider)
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = c.modelDisplayName,
                                                style = ArsuType.button,
                                                color = if (allowed) colors.primaryText else colors.secondaryText
                                            )
                                            Text(
                                                text = "${c.providerName} · ${c.contextLimit / 1000}k ctx",
                                                style = ArsuType.metadata,
                                                color = colors.secondaryText
                                            )
                                        }
                                        if (isSelected) {
                                            Icon(Icons.Rounded.Check, contentDescription = null, tint = colors.cyanFocus)
                                        } else if (!allowed) {
                                            Icon(Icons.Rounded.Lock, contentDescription = null, tint = colors.limitedWarning, modifier = Modifier.size(18.dp))
                                        } else if (c.isFavorite) {
                                            Icon(Icons.Rounded.Star, contentDescription = null, tint = colors.limitedWarning, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        CostStatusBadge(costStatus, compact = true)
                                        if (c.capabilities.supportsVision) {
                                            Icon(Icons.Rounded.Image, contentDescription = "Vision", tint = colors.cyanFocus, modifier = Modifier.size(16.dp))
                                        }
                                        if (c.isRetired) {
                                            Text(s.modelRetired, style = ArsuType.metadata, color = colors.errorBlocked)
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

    disabledReasonDialog?.let { (name, reason) ->
        AlertDialog(
            onDismissRequest = { disabledReasonDialog = null },
            containerColor = colors.raisedSheet,
            title = { Text(name, style = ArsuType.button, color = colors.primaryText) },
            text = { Text(reason, style = ArsuType.metadata.copy(fontSize = 14.sp), color = colors.secondaryText) },
            confirmButton = {
                TextButton(onClick = { disabledReasonDialog = null }) {
                    Text(s.close, color = colors.cyanFocus)
                }
            }
        )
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
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
