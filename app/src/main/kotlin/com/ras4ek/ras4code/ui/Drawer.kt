package com.ras4ek.ras4code.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ras4ek.ras4code.Brain
import com.ras4ek.ras4code.R
import com.ras4ek.ras4code.data.Session
import com.ras4ek.ras4code.tr
import kotlinx.coroutines.launch
import java.util.Calendar

@Composable
fun Logo(size: Int) {
    Surface(color = Color(0xFF0B0B10), shape = RoundedCornerShape((size * 0.24f).dp),
        modifier = Modifier.size(size.dp)) {
        // the drawable is the adaptive icon's 108 dp with the visible 72 in the middle
        Icon(painterResource(R.drawable.ic_launcher_foreground), null, tint = Color.Unspecified,
            modifier = Modifier.wrapContentSize(unbounded = true).requiredSize((size * 1.5f).dp))
    }
}

private fun fileName(s: Session): String {
    val title = s.title.replace(Regex("[\\\\/:*?\"<>|]"), " ").trim().take(60).ifEmpty { "chat" }
    return "$title.opencode.json"
}

private fun section(updated: Long): String {
    val day = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    return when {
        updated >= day -> tr("Сегодня", "Today")
        updated >= day - 86_400_000L -> tr("Вчера", "Yesterday")
        updated >= day - 7 * 86_400_000L -> tr("На этой неделе", "This week")
        else -> tr("Раньше", "Earlier")
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatRow(
    brain: Brain,
    chat: Session,
    selected: Boolean,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val pinned = chat.id in brain.prefs.pinned
    Box {
        Surface(
            color = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
            shape = RoundedCornerShape(28.dp),
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).combinedClickable(
                onClick = onOpen,
                onLongClick = { menu = true },
            ),
        ) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    chat.title.ifEmpty { tr("Без названия", "Untitled") },
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f),
                )
                if (pinned) Icon(
                    Icons.Outlined.PushPin, tr("Закреплён", "Pinned"),
                    Modifier.padding(start = 6.dp).size(15.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                if (brain.busy[chat.id] == true) {
                    Spacer(Modifier.width(8.dp))
                    Surface(color = MaterialTheme.colorScheme.primary, shape = CircleShape, modifier = Modifier.size(8.dp)) {}
                } else if (chat.id in brain.unread) {
                    Spacer(Modifier.width(8.dp))
                    Surface(color = MaterialTheme.colorScheme.primary, shape = CircleShape, modifier = Modifier.size(9.dp)) {}
                }
            }
        }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem(
                text = { Text(if (pinned) tr("Открепить", "Unpin") else tr("Закрепить", "Pin")) },
                leadingIcon = { Icon(Icons.Outlined.PushPin, null) },
                onClick = { menu = false; brain.togglePin(chat.id) },
            )
            DropdownMenuItem(text = { Text(tr("Переименовать", "Rename")) },
                leadingIcon = { Icon(Icons.Outlined.Edit, null) },
                onClick = { menu = false; onRename() })
            DropdownMenuItem(text = { Text(tr("Выгрузить в файл", "Export to a file")) },
                leadingIcon = { Icon(Icons.Outlined.FileDownload, null) },
                onClick = { menu = false; onExport() })
            DropdownMenuItem(text = { Text(tr("Удалить", "Delete")) },
                leadingIcon = { Icon(Icons.Outlined.Delete, null) },
                onClick = { menu = false; onDelete() })
        }
    }
}

@Composable
fun Drawer(brain: Brain, close: () -> Unit) {
    var renaming by remember { mutableStateOf<Session?>(null) }
    var deleting by remember { mutableStateOf<Session?>(null) }
    var exporting by remember { mutableStateOf<Session?>(null) }
    var query by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val chat = exporting ?: return@rememberLauncherForActivityResult
        exporting = null
        if (uri != null) scope.launch { runCatching { brain.exportSession(chat.id, uri) }.onFailure { brain.notice = it.message } }
    }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { brain.importSession(uri); close() }
    }
    ModalDrawerSheet(drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.width(310.dp)) {
        // The Margy account on top when signed in, else the app's name with a way in.
        Row(Modifier.fillMaxWidth().clickable { brain.screens.add("account"); close() }
            .padding(start = 20.dp, top = 18.dp, bottom = 10.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            val me = brain.margyMe
            if (me != null) {
                Avatar(brain, me, 38)
                Column(Modifier.padding(start = 12.dp)) {
                    Text(me.display, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("NedoCode", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                Logo(34)
                Column(Modifier.padding(start = 12.dp)) {
                    Text("NedoCode", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text(tr("Войти в аккаунт Margy", "Sign in to Margy"), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary)
                }
            }
        }
        NavigationDrawerItem(
            label = { Text(tr("Новый чат", "New chat")) },
            icon = { Icon(Icons.Outlined.Add, null) },
            selected = false,
            onClick = { brain.openSession(null); close() },
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        val clearQuery: (@Composable () -> Unit)? = if (query.isNotEmpty()) {
            {
                IconButton({ query = "" }) {
                    Icon(Icons.Outlined.Close, tr("Очистить", "Clear"), Modifier.size(18.dp))
                }
            }
        } else null
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            placeholder = { Text(tr("Поиск по чатам", "Search chats"), style = MaterialTheme.typography.bodyMedium) },
            leadingIcon = { Icon(Icons.Outlined.Search, null, Modifier.size(18.dp)) },
            trailingIcon = clearQuery,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        )
        LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            val trimmed = query.trim()
            if (trimmed.isNotEmpty()) {
                val matches = brain.sessions.filter { it.title.contains(trimmed, ignoreCase = true) }
                    .sortedByDescending { it.updated }
                if (matches.isEmpty()) item(key = "empty-search") {
                    Text(tr("Ничего не найдено", "Nothing found"), color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(16.dp))
                }
                items(matches, key = { it.id }) { chat ->
                    ChatRow(brain, chat, selected = chat.id == brain.open,
                        onOpen = { brain.openSession(chat.id); close() },
                        onRename = { renaming = chat },
                        onExport = { exporting = chat; save.launch(fileName(chat)) },
                        onDelete = { deleting = chat })
                }
            } else {
                val pinned = brain.sessions.filter { it.id in brain.prefs.pinned }.sortedByDescending { it.updated }
                val rest = brain.sessions.filter { it.id !in brain.prefs.pinned }.sortedByDescending { it.updated }
                if (pinned.isNotEmpty()) {
                    item(key = "s:pinned") {
                        Text(tr("Закреплённые", "Pinned"), style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 6.dp))
                    }
                    items(pinned, key = { it.id }) { chat ->
                        ChatRow(brain, chat, selected = chat.id == brain.open,
                            onOpen = { brain.openSession(chat.id); close() },
                            onRename = { renaming = chat },
                            onExport = { exporting = chat; save.launch(fileName(chat)) },
                            onDelete = { deleting = chat })
                    }
                }
                var last = ""
                for (chat in rest) {
                    val s = section(chat.updated)
                    if (s != last) {
                        last = s
                        item(key = "s:$s") {
                            Text(s, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 6.dp))
                        }
                    }
                    item(key = chat.id) {
                        ChatRow(brain, chat, selected = chat.id == brain.open,
                            onOpen = { brain.openSession(chat.id); close() },
                            onRename = { renaming = chat },
                            onExport = { exporting = chat; save.launch(fileName(chat)) },
                            onDelete = { deleting = chat })
                    }
                }
                if (pinned.isEmpty() && rest.isEmpty()) item {
                    Text(tr("Здесь будут ваши чаты", "Your chats will be here"), color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(16.dp))
                }
            }
        }
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            NavigationDrawerItem(
                label = { Text(tr("Загрузить диалог", "Import a chat")) },
                icon = { Icon(Icons.Outlined.FileUpload, null) },
                selected = false,
                onClick = { load.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
            )
            NavigationDrawerItem(
                label = { Text(tr("Лимиты", "Limits")) },
                icon = { Icon(Icons.Outlined.DataUsage, null) },
                selected = false,
                onClick = { brain.screens.add("limits"); close() },
            )
            NavigationDrawerItem(
                label = { Text(tr("Скиллы и MCP", "Skills and MCP")) },
                icon = { Icon(Icons.Outlined.Extension, null) },
                selected = false,
                onClick = { brain.screens.add("tools"); close() },
            )
            NavigationDrawerItem(
                label = { Text(tr("Провайдеры и модели", "Providers and models")) },
                icon = { Icon(Icons.Outlined.Hub, null) },
                selected = false,
                onClick = { brain.screens.add("providers"); close() },
            )
            NavigationDrawerItem(
                label = { Text(tr("Настройки", "Settings")) },
                icon = { Icon(Icons.Outlined.Settings, null) },
                selected = false,
                onClick = { brain.screens.add("settings"); close() },
            )
        }
    }

    renaming?.let { chat ->
        var title by remember(chat.id) { mutableStateOf(chat.title) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text(tr("Название чата", "Chat name")) },
            text = { OutlinedTextField(title, { title = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
            confirmButton = { TextButton({ brain.rename(chat, title); renaming = null }) { Text(tr("Сохранить", "Save")) } },
            dismissButton = { TextButton({ renaming = null }) { Text(tr("Отмена", "Cancel")) } },
        )
    }
    deleting?.let { chat ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(tr("Удалить чат?", "Delete the chat?")) },
            text = { Text(chat.title) },
            confirmButton = { TextButton({ brain.delete(chat); deleting = null }) { Text(tr("Удалить", "Delete")) } },
            dismissButton = { TextButton({ deleting = null }) { Text(tr("Отмена", "Cancel")) } },
        )
    }
}
