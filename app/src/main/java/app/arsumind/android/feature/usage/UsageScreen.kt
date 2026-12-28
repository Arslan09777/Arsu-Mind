package app.arsumind.android.feature.usage

import android.content.Intent
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.arsumind.android.app.AppContainer
import app.arsumind.android.core.design.ArsuSpacing
import app.arsumind.android.core.design.ArsuTheme
import app.arsumind.android.core.design.ArsuType
import app.arsumind.android.domain.UsageSource
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.text.DateFormat
import java.util.Date
import java.util.TimeZone

@Composable
fun UsageScreen(
    container: AppContainer,
    onBack: () -> Unit
) {
    val repo = container.repository
    val colors = ArsuTheme.colors
    val s = ArsuTheme.strings
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var rangeDays by remember { mutableIntStateOf(1) }
    val sinceMillis = remember(rangeDays) { System.currentTimeMillis() - rangeDays * 24L * 3600_000L }

    val attempts by (repo?.db?.attemptDao()?.observeSince(sinceMillis)?.collectAsState(initial = emptyList())
        ?: remember { mutableStateOf(emptyList()) })
    val rateLimits by (repo?.rateLimits?.collectAsState(initial = emptyList())
        ?: remember { mutableStateOf(emptyList()) })

    val totalRequests = attempts.size
    val failures = attempts.count { it.status == "FAILED" }
    val firstTokens = attempts.mapNotNull { it.firstTokenMs }
    val avgFirstToken = if (firstTokens.isNotEmpty()) "${firstTokens.average().toLong()} ms" else s.sourceUnknown
    val knownTokens = attempts.mapNotNull { it.totalTokens }
    val tokensDisplay = if (knownTokens.isNotEmpty()) knownTokens.sum().toString() else s.sourceUnknown
    val tokenSourceLabel = when {
        attempts.any { it.tokenSource == UsageSource.PROVIDER.name } -> s.sourceProvider
        attempts.any { it.tokenSource == UsageSource.ESTIMATED.name } -> s.sourceEstimated
        else -> s.sourceUnknown
    }
    val knownCosts = attempts.mapNotNull { it.estimatedCostUsd }
    val costDisplay = if (knownCosts.isNotEmpty()) "$${String.format("%.5f", knownCosts.sum())}" else s.sourceUnknown

    Scaffold(
        containerColor = colors.canvas,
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
                    Text(s.navUsage, style = ArsuType.screenTitle, color = colors.primaryText)
                }
                Row {
                    IconButton(onClick = {
                        // Metadata-only export: NEVER includes prompts, images, or API keys!
                        val exported = buildJsonObject {
                            put("rangeDays", rangeDays)
                            put("requests", totalRequests)
                            put("failures", failures)
                            put("source", tokenSourceLabel)
                            put("attempts", buildJsonArray {
                                attempts.forEach { a ->
                                    add(buildJsonObject {
                                        put("providerId", a.providerId)
                                        put("modelId", a.modelId)
                                        put("quotaGroup", a.quotaGroup)
                                        put("status", a.status)
                                        put("latencyMs", a.latencyMs ?: -1)
                                        put("tokenSource", a.tokenSource)
                                    })
                                }
                            })
                        }.toString()
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "application/json"
                            putExtra(Intent.EXTRA_TEXT, exported)
                        }
                        runCatching {
                            context.startActivity(Intent.createChooser(send, s.exportMetadata))
                        }
                    }) {
                        Icon(Icons.Rounded.Share, contentDescription = s.exportMetadata, tint = colors.cyanFocus)
                    }
                    IconButton(onClick = {
                        scope.launch {
                            repo?.db?.attemptDao()?.clearAll()
                            repo?.db?.rateLimitDao()?.clearAll()
                        }
                    }) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = s.resetCounters, tint = colors.secondaryText)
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
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1 to s.rangeToday, 7 to s.range7Days, 30 to s.range30Days).forEach { (days, label) ->
                        FilterChip(
                            selected = rangeDays == days,
                            onClick = { rangeDays = days },
                            label = { Text(label, style = ArsuType.metadata) }
                        )
                    }
                }
            }
            item {
                Text(s.usageNote, style = ArsuType.metadata, color = colors.secondaryText)
            }
            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricCard(s.metricRequests, totalRequests.toString(), s.sourceProvider, Modifier.weight(1f))
                    MetricCard(s.metricFailures, failures.toString(), s.sourceProvider, Modifier.weight(1f))
                }
            }
            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricCard(s.metricFirstToken, avgFirstToken, if (firstTokens.isNotEmpty()) s.sourceEstimated else s.sourceUnknown, Modifier.weight(1f))
                    MetricCard(s.metricTokens, tokensDisplay, tokenSourceLabel, Modifier.weight(1f))
                }
            }
            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricCard(s.metricCost, costDisplay, if (knownCosts.isNotEmpty()) s.sourceEstimated else s.sourceUnknown, Modifier.weight(1f))
                    MetricCard(s.metricCredits, s.sourceUnknown, s.sourceUnknown, Modifier.weight(1f))
                }
            }

            if (rateLimits.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(4.dp))
                    Text("Quota groups (deduplicated)", style = ArsuType.button, color = colors.primaryText)
                }
                items(rateLimits, key = { it.quotaGroup }) { rl ->
                    val tz = TimeZone.getDefault().id
                    val resetStr = (rl.cooldownUntilMillis ?: rl.resetAtMillis)?.let {
                        "${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it))} ($tz)"
                    } ?: s.sourceUnknown
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.divider)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(rl.quotaGroup, style = ArsuType.button, color = colors.primaryText)
                            Text(
                                "${s.metricReset}: $resetStr",
                                style = ArsuType.metadata,
                                color = colors.secondaryText
                            )
                            Text(
                                "Remaining req: ${rl.remainingRequests?.toString() ?: s.sourceUnknown} · tokens: ${rl.remainingTokens?.toString() ?: s.sourceUnknown}",
                                style = ArsuType.metadata,
                                color = colors.cyanFocus
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricCard(title: String, value: String, sourceLabel: String, modifier: Modifier = Modifier) {
    val colors = ArsuTheme.colors
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.divider)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = ArsuType.metadata, color = colors.secondaryText)
            Text(value, style = ArsuType.screenTitle, color = colors.primaryText)
            Text(sourceLabel, style = ArsuType.metadata, color = colors.cyanFocus)
        }
    }
}
