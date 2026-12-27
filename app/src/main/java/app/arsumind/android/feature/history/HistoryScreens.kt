package app.arsumind.android.feature.history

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.arsumind.android.app.AppContainer
import app.arsumind.android.core.design.ArsuSpacing
import app.arsumind.android.core.design.ArsuTheme
import app.arsumind.android.core.design.ArsuType
import app.arsumind.android.data.ChatEntity
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable

@Composable
fun HistorySearchScreen(
    container: AppContainer,
    initialTab: Int = 0, // 0 = All/Search, 1 = Archived, 2 = Trash
    onOpenChat: (String) -> Unit,
    onBack: () -> Unit
) {
    val repo = container.repository
    val colors = ArsuTheme.colors
    val s = ArsuTheme.strings
    val scope = rememberCoroutineScope()

    var tabIndex by rememberSaveable { mutableIntStateOf(initialTab) }
    var query by rememberSaveable { mutableStateOf("") }
    var renamingChat by remember { mutableStateOf<ChatEntity?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deletingChat by remember { mutableStateOf<Pair<ChatEntity, Boolean>?>(null) }
    var showDeleteAllConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(initialTab) {
        tabIndex = initialTab
    }

    val searchResults by (
        if (query.isBlank()) repo?.activeChats
        else repo?.db?.chatDao()?.searchChats(query.trim())
        )?.collectAsState(initial = emptyList()) ?: remember { mutableStateOf(emptyList()) }

    val archived by (repo?.archivedChats?.collectAsState(initial = emptyList()) ?: remember { mutableStateOf(emptyList()) })
    val trash by (repo?.trashChats?.collectAsState(initial = emptyList()) ?: remember { mutableStateOf(emptyList()) })

    val displayed = when (tabIndex) {
        1 -> archived
        2 -> trash
        else -> searchResults
    }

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
                    Text(s.navSearch, style = ArsuType.screenTitle, color = colors.primaryText)
                }
                if (tabIndex == 2 && trash.isNotEmpty()) {
                    TextButton(onClick = { showDeleteAllConfirm = true }) {
                        Text(s.deleteAll, color = colors.errorBlocked)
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
            TabRow(selectedTabIndex = tabIndex, containerColor = colors.canvas, contentColor = colors.primaryText) {
                Tab(selected = tabIndex == 0, onClick = { tabIndex = 0 }, text = { Text(s.navRecent, style = ArsuType.metadata) })
                Tab(selected = tabIndex == 1, onClick = { tabIndex = 1 }, text = { Text(s.navArchived, style = ArsuType.metadata) })
                Tab(selected = tabIndex == 2, onClick = { tabIndex = 2 }, text = { Text(s.navTrash, style = ArsuType.metadata) })
            }

            if (tabIndex == 0) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(s.searchChatsHint, color = colors.secondaryText) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = colors.secondaryText) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            } else if (tabIndex == 2) {
                Text(s.trashRetentionNote, style = ArsuType.metadata, color = colors.secondaryText)
            }

            if (displayed.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(s.emptyHistory, style = ArsuType.button, color = colors.secondaryText)
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(displayed, key = { it.id }) { chat ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = tabIndex != 2) { onOpenChat(chat.id) },
                            shape = RoundedCornerShape(16.dp),
                            color = colors.surface,
                            border = BorderStroke(1.dp, colors.divider)
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = chat.title,
                                        style = ArsuType.button,
                                        color = colors.primaryText
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(chat.updatedAtMillis)),
                                        style = ArsuType.metadata,
                                        color = colors.secondaryText
                                    )
                                }
                                if (tabIndex == 2) {
                                    IconButton(onClick = { scope.launch { repo?.db?.chatDao()?.restoreFromTrash(chat.id) } }) {
                                        Icon(Icons.Rounded.RestoreFromTrash, contentDescription = s.restoreChat, tint = colors.freeSuccess)
                                    }
                                    IconButton(onClick = { deletingChat = chat to true }) {
                                        Icon(Icons.Rounded.DeleteForever, contentDescription = s.deletePermanent, tint = colors.errorBlocked)
                                    }
                                } else {
                                    IconButton(onClick = {
                                        renamingChat = chat
                                        renameText = chat.title
                                    }) {
                                        Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = s.renameChat, tint = colors.secondaryText, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = { scope.launch { repo?.db?.chatDao()?.setPinned(chat.id, !chat.isPinned) } }) {
                                        Icon(
                                            Icons.Rounded.PushPin,
                                            contentDescription = if (chat.isPinned) s.unpinChat else s.pinChat,
                                            tint = if (chat.isPinned) colors.cyanFocus else colors.secondaryText,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(onClick = { scope.launch { repo?.db?.chatDao()?.setArchived(chat.id, !chat.archived) } }) {
                                        Icon(
                                            if (chat.archived) Icons.Rounded.Unarchive else Icons.Rounded.Archive,
                                            contentDescription = if (chat.archived) s.unarchiveChat else s.archiveChat,
                                            tint = colors.secondaryText,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(onClick = { deletingChat = chat to false }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = s.delete, tint = colors.errorBlocked, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    renamingChat?.let { chat ->
        AlertDialog(
            onDismissRequest = { renamingChat = null },
            containerColor = colors.raisedSheet,
            title = { Text(s.renameChat, color = colors.primaryText) },
            text = {
                OutlinedTextField(value = renameText, onValueChange = { renameText = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
            },
            confirmButton = {
                TextButton(onClick = {
                    val title = renameText.trim()
                    if (title.isNotEmpty()) {
                        scope.launch { repo?.db?.chatDao()?.rename(chat.id, title, System.currentTimeMillis()) }
                    }
                    renamingChat = null
                }) { Text(s.save, color = colors.cyanFocus) }
            },
            dismissButton = {
                TextButton(onClick = { renamingChat = null }) { Text(s.cancel, color = colors.secondaryText) }
            }
        )
    }

    deletingChat?.let { (chat, permanent) ->
        AlertDialog(
            onDismissRequest = { deletingChat = null },
            containerColor = colors.raisedSheet,
            title = { Text(s.deleteChatTitle, color = colors.primaryText) },
            text = { Text(chat.title, style = ArsuType.metadata, color = colors.secondaryText) },
            confirmButton = {
                TextButton(onClick = {
                    deletingChat = null
                    scope.launch {
                        if (permanent) repo?.db?.chatDao()?.deletePermanent(chat.id)
                        else repo?.db?.chatDao()?.moveToTrash(chat.id, System.currentTimeMillis())
                    }
                }) { Text(if (permanent) s.deletePermanent else s.delete, color = colors.errorBlocked) }
            },
            dismissButton = {
                TextButton(onClick = { deletingChat = null }) { Text(s.cancel, color = colors.primaryText) }
            }
        )
    }

    if (showDeleteAllConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteAllConfirm = false },
            containerColor = colors.raisedSheet,
            title = { Text(s.deleteAll, color = colors.primaryText) },
            text = { Text(s.deleteAllConfirmBody(trash.size), style = ArsuType.metadata, color = colors.secondaryText) },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteAllConfirm = false
                    scope.launch {
                        trash.forEach { repo?.db?.chatDao()?.deletePermanent(it.id) }
                    }
                }) { Text(s.deletePermanent, color = colors.errorBlocked) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteAllConfirm = false }) { Text(s.cancel, color = colors.primaryText) }
            }
        )
    }
}
