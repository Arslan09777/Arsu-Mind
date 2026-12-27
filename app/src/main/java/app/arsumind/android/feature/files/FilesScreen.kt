package app.arsumind.android.feature.files

import android.content.Intent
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
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.arsumind.android.app.AppContainer
import app.arsumind.android.core.design.ArsuSpacing
import app.arsumind.android.core.design.ArsuTheme
import app.arsumind.android.core.design.ArsuType
import app.arsumind.android.data.GeneratedFileEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.text.DateFormat
import java.util.Date

@Composable
fun FilesScreen(
    container: AppContainer,
    onBack: () -> Unit
) {
    val repo = container.repository
    val colors = ArsuTheme.colors
    val s = ArsuTheme.strings
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    val activeFiles by (repo?.generatedFiles?.collectAsState(initial = emptyList()) ?: remember { mutableStateOf(emptyList()) })
    val trashFiles by (repo?.trashFiles?.collectAsState(initial = emptyList()) ?: remember { mutableStateOf(emptyList()) })
    var category by rememberSaveable { mutableStateOf("ALL") }
    var query by rememberSaveable { mutableStateOf("") }

    val sourceList = if (category == "TRASH") trashFiles else activeFiles
    val filtered = remember(sourceList, category, query) {
        sourceList.filter { f ->
            val catOk = when (category) {
                "ALL", "TRASH" -> true
                "FAV" -> f.isFavorite
                else -> f.category.equals(category, ignoreCase = true)
            }
            val qOk = query.isBlank() || f.name.contains(query.trim(), ignoreCase = true)
            catOk && qOk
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
                Text("ARSU Files", style = ArsuType.screenTitle, color = colors.primaryText)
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
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search generated files…", color = colors.secondaryText) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("ALL" to "All", "EXCEL" to "Excel", "PDF" to "PDF", "WORD" to "Word", "PRESENTATION" to "Slides", "CSV" to "CSV", "FAV" to "Favourites", "TRASH" to "Trash").forEach { (id, label) ->
                    FilterChip(
                        selected = category == id,
                        onClick = { category = id },
                        label = { Text(label, style = ArsuType.metadata) }
                    )
                }
            }

            if (filtered.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (category == "TRASH") "Trash is empty." else "No files yet. Export Excel, PDF, Word, or Slides from any chat or ARSU Tools.",
                        style = ArsuType.metadata,
                        color = colors.secondaryText
                    )
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(filtered, key = { it.id }) { file ->
                        FileRowCard(
                            entity = file,
                            isTrash = category == "TRASH",
                            onOpen = {
                                scope.launch {
                                    val result = kotlinx.coroutines.withContext(Dispatchers.IO) {
                                        container.fileManager.openIntent(file)
                                    }
                                    result.mapCatching { context.startActivity(Intent.createChooser(it, file.name)) }
                                        .onFailure { snackbar.showSnackbar(it.message ?: file.name) }
                                }
                            },
                            onShare = {
                                scope.launch {
                                    val result = kotlinx.coroutines.withContext(Dispatchers.IO) {
                                        container.fileManager.shareIntent(file)
                                    }
                                    result.mapCatching { context.startActivity(Intent.createChooser(it, file.name)) }
                                        .onFailure { snackbar.showSnackbar(it.message ?: file.name) }
                                }
                            },
                            onFav = {
                                scope.launch { repo?.db?.generatedFileDao()?.setFavorite(file.id, !file.isFavorite, System.currentTimeMillis()) }
                            },
                            onDeleteOrRestore = {
                                scope.launch(Dispatchers.IO) {
                                    if (category == "TRASH") {
                                        repo?.db?.generatedFileDao()?.restoreFromTrash(file.id)
                                    } else {
                                        repo?.db?.generatedFileDao()?.moveToTrash(file.id, System.currentTimeMillis())
                                    }
                                }
                            },
                            onDeletePermanent = {
                                scope.launch(Dispatchers.IO) {
                                    runCatching { File(file.filePath).delete() }
                                    repo?.db?.generatedFileDao()?.deletePermanent(file.id)
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FileRowCard(
    entity: GeneratedFileEntity,
    isTrash: Boolean,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onFav: () -> Unit,
    onDeleteOrRestore: () -> Unit,
    onDeletePermanent: () -> Unit
) {
    val colors = ArsuTheme.colors
    val icon = when (entity.category) {
        "EXCEL", "CSV" -> Icons.Rounded.TableChart
        "PDF" -> Icons.Rounded.PictureAsPdf
        "PRESENTATION" -> Icons.Rounded.Slideshow
        else -> Icons.Rounded.Description
    }
    val tint = when (entity.category) {
        "EXCEL", "CSV" -> colors.freeSuccess
        "PDF" -> colors.errorBlocked
        "PRESENTATION" -> colors.limitedWarning
        else -> colors.cyanFocus
    }
    val sizeLabel = if (entity.sizeBytes < 1024) "${entity.sizeBytes} B" else "${entity.sizeBytes / 1024} KB"
    val dateLabel = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(entity.updatedAtMillis))

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.divider)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(entity.name, style = ArsuType.button, color = colors.primaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${entity.category} · v${entity.version} · $sizeLabel · $dateLabel", style = ArsuType.metadata, color = colors.secondaryText)
                }
                if (!isTrash) {
                    IconButton(onClick = onFav, modifier = Modifier.size(36.dp)) {
                        Icon(if (entity.isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder, contentDescription = "Favourite", tint = if (entity.isFavorite) colors.limitedWarning else colors.secondaryText)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!isTrash) {
                    IconButton(onClick = onOpen, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.Rounded.OpenInNew, contentDescription = "Open", tint = colors.cyanFocus, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onShare, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.Rounded.Share, contentDescription = "Share", tint = colors.primaryText, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onDeleteOrRestore, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Move to trash", tint = colors.errorBlocked, modifier = Modifier.size(18.dp))
                    }
                } else {
                    IconButton(onClick = onDeleteOrRestore, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.Rounded.RestoreFromTrash, contentDescription = "Restore", tint = colors.freeSuccess, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onDeletePermanent, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete forever", tint = colors.errorBlocked, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}
