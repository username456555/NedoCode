package com.ras4ek.ras4code.ui

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ras4ek.ras4code.Brain
import com.ras4ek.ras4code.data.ChatFile
import com.ras4ek.ras4code.data.Message
import com.ras4ek.ras4code.data.Part
import com.ras4ek.ras4code.data.str
import com.ras4ek.ras4code.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

fun thinkingLabel(v: String): String = when (v) {
    "" -> tr("Авто", "Auto")
    "none" -> tr("Выкл", "Off")
    "minimal" -> tr("Минимум", "Minimal")
    "low" -> tr("Мало", "Low")
    "medium" -> tr("Средне", "Medium")
    "high" -> tr("Много", "High")
    "xhigh" -> tr("Очень много", "Extra high")
    "max" -> tr("Максимум", "Max")
    else -> v
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(brain: Brain, openDrawer: () -> Unit) {
    val id = brain.open
    val model = brain.currentModel()
    val running = id != null && brain.busy[id] == true
    var picker by remember { mutableStateOf(false) }
    var text by remember(id) { mutableStateOf(brain.draftText(id)) }
    val attachments = remember(id) {
        mutableStateListOf<String>().apply {
            addAll(brain.draftFiles(id).filter { File(it).isFile })
        }
    }
    var importing by remember(id) { mutableIntStateOf(0) }
    var viewing by remember { mutableStateOf<ChatFile?>(null) }
    var editing by remember(id) { mutableStateOf<Message?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val list = rememberLazyListState()
    val away by remember { derivedStateOf { list.firstVisibleItemIndex > 2 } }
    var showPinned by remember(id) { mutableStateOf(false) }
    var chatMenu by remember(id) { mutableStateOf(false) }
    val pinnedSession = id != null && id in brain.prefs.pinned
    val shown = brain.shown()
    val lastAnswer = shown.lastOrNull { it.role == "assistant" }?.id
    // A failed turn records the error both on the answer and on the end-of-turn marker.
    val repeatedErrors = shown.indices
        .filter { index ->
            shown[index].role == "idle" &&
                shown[index].error != null &&
                shown.getOrNull(index - 1)?.error != null
        }
        .map { shown[it].id }
        .toSet()
    val reversed = shown.filter { it.id !in repeatedErrors }.asReversed()
    val dotsVisible = running && shown.isNotEmpty() && shown.last().role != "assistant"
    val pinnedIds = id?.let { brain.prefs.pinnedMessages[it] }.orEmpty()
    val pinnedMessages = pinnedIds.mapNotNull { pinnedId ->
        shown.firstOrNull { it.id == pinnedId && it.role != "idle" }
    }
    fun jumpTo(messageId: String) {
        val target = reversed.indexOfFirst { it.id == messageId }
        if (target < 0) return
        scope.launch { list.animateScrollToItem(target + if (dotsVisible) 1 else 0) }
    }

    // A share from another app lands in the composer.
    LaunchedEffect(brain.shared) {
        val incoming = brain.shared ?: return@LaunchedEffect
        text = incoming.first
        attachments.clear()
        attachments.addAll(incoming.second)
        brain.shared = null
    }
    LaunchedEffect(id) {
        if (id != null) list.scrollToItem(0)
    }
    LaunchedEffect(id, text, attachments.toList(), editing) {
        if (editing == null) brain.saveDraft(id, text, attachments.toList())
    }

    fun addUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        scope.launch {
            importing++
            try {
                for (uri in uris) {
                    val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty()
                    val saved = if (mime.startsWith("image/")) {
                        brain.importPicture(uri) ?: brain.importFile(uri)
                    } else {
                        brain.importFile(uri)
                    }
                    if (saved != null && saved !in attachments) attachments += saved
                }
            } finally {
                importing--
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        CenterAlignedTopAppBar(
            navigationIcon = {
                IconButton(openDrawer) { Icon(Icons.Outlined.Menu, tr("Меню", "Menu")) }
            },
            title = {
                Column(
                    Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(enabled = brain.ready) { picker = true }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            model?.name ?: if (brain.ready) tr("Выберите модель", "Pick a model") else "NedoCode",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 220.dp),
                        )
                        if (brain.ready) Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.size(20.dp))
                    }
                    model?.let { current ->
                        Text(
                            brain.providerName(current.provider),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            actions = {
                IconButton({ brain.openSession(null) }, enabled = id != null) {
                    Icon(Icons.Outlined.EditNote, tr("Новый чат", "New chat"))
                }
                Box {
                    IconButton({ chatMenu = true }, enabled = id != null) {
                        Icon(Icons.Outlined.MoreVert, tr("Меню чата", "Chat menu"))
                    }
                    DropdownMenu(chatMenu, { chatMenu = false }) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (pinnedSession) tr("Открепить чат", "Unpin chat")
                                    else tr("Закрепить чат", "Pin chat"),
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Outlined.PushPin,
                                    null,
                                    tint = if (pinnedSession) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                            onClick = {
                                chatMenu = false
                                id?.let { brain.togglePin(it) }
                            },
                        )
                    }
                }
            },
            colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface,
            ),
        )

        if (brain.ready && id != null && pinnedMessages.isNotEmpty()) {
            PinnedMessageBar(
                message = pinnedMessages.last(),
                count = pinnedMessages.size,
                onClick = {
                    if (pinnedMessages.size > 1) showPinned = true else jumpTo(pinnedMessages.last().id)
                },
                onUnpin = { id?.let { sid -> brain.toggleMessagePin(sid, pinnedMessages.last().id) } },
            )
        }

        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            when {
                !brain.ready -> Starting(brain)
                id == null || shown.isEmpty() -> Welcome(brain, onSuggestion = { text = it })
                else -> {
                    LaunchedEffect(shown.size) { list.animateScrollToItem(0) }
                    LazyColumn(
                        state = list,
                        reverseLayout = true,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (dotsVisible) {
                            item(key = "dots") { Dots() }
                        }
                        items(reversed, key = { it.id }) { message ->
                            when (message.role) {
                                "user" -> UserBubble(
                                    message,
                                    bubbleColor = customColor(brain.prefs.bubbleColor),
                                    pinned = message.id in pinnedIds,
                                    onPin = { id?.let { sid -> brain.toggleMessagePin(sid, message.id) } },
                                    onOpen = { viewing = it },
                                    onEdit = {
                                        editing = message
                                        text = message.text
                                        attachments.clear()
                                    },
                                )
                                "assistant" -> Answer(
                                    message = message,
                                    live = running && !message.done,
                                    last = !running && message.id == lastAnswer,
                                    pinned = message.id in pinnedIds,
                                    onPin = { id?.let { sid -> brain.toggleMessagePin(sid, message.id) } },
                                    again = { brain.again() },
                                    onOpen = { viewing = it },
                                )
                                "idle" -> when {
                                    message.error != null -> ErrorCard(message.error)
                                    message.outcome == "interrupted" -> Text(
                                        tr("Остановлено", "Stopped"),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.outline,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (brain.ready && id != null && shown.isNotEmpty() && away) {
                FilledIconButton(
                    onClick = { scope.launch { list.animateScrollToItem(0) } },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(12.dp)
                        .size(40.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                ) {
                    Icon(
                        Icons.Outlined.KeyboardArrowDown,
                        tr("К последнему сообщению", "Jump to latest"),
                        Modifier.size(20.dp),
                    )
                }
            }
        }

        Composer(
            brain = brain,
            text = text,
            onText = { text = it },
            attachments = attachments,
            importing = importing,
            editing = editing,
            cancelEdit = {
                editing = null
                text = brain.draftText(id)
                attachments.clear()
                attachments.addAll(brain.draftFiles(id).filter { File(it).isFile })
            },
            running = running,
            onPickPictures = { addUris(it) },
            onPickFiles = { addUris(it) },
            onOpenFile = { viewing = it },
            send = {
                val pendingEdit = editing
                if (pendingEdit != null) brain.resend(pendingEdit, text) else brain.send(text, attachments.toList())
                brain.clearDraft(id)
                text = ""
                attachments.clear()
                editing = null
            },
            stop = { brain.stop() },
        )
    }

    if (showPinned && id != null && pinnedMessages.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { showPinned = false },
            title = { Text(tr("Закреплённые сообщения", "Pinned messages")) },
            text = {
                Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState())) {
                    pinnedMessages.asReversed().forEach { pinned ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    showPinned = false
                                    jumpTo(pinned.id)
                                }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    if (pinned.user) tr("Вы", "You") else tr("Агент", "Agent"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    messagePreview(pinned),
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton({ id?.let { sid -> brain.toggleMessagePin(sid, pinned.id) } }, Modifier.size(36.dp)) {
                                Icon(Icons.Outlined.PushPin, tr("Открепить", "Unpin"), Modifier.size(18.dp))
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton({ showPinned = false }) { Text(tr("Закрыть", "Close")) } },
        )
    }

    if (picker) ModelSheet(brain) { picker = false }
    viewing?.let { file -> FileViewerDialog(file) { viewing = null } }
    Asks(brain)
    QuestionDialog(brain)
    brain.notice?.let { message ->
        AlertDialog(
            onDismissRequest = { brain.notice = null },
            title = { Text(tr("Не получилось", "That didn't work")) },
            text = { Text(message) },
            confirmButton = { TextButton({ brain.notice = null }) { Text("OK") } },
        )
    }
}

private fun messagePreview(message: Message): String {
    val raw = when {
        message.text.isNotBlank() -> message.text
        message.role == "assistant" -> message.parts.filterIsInstance<Part.Text>()
            .joinToString(" ") { it.text }
            .ifBlank {
                message.parts.filterIsInstance<Part.Tool>().lastOrNull()?.let { summary(it) }.orEmpty()
            }
        message.files.isNotEmpty() -> tr("Вложение", "Attachment")
        else -> ""
    }
    return raw.replace(Regex("\\s+"), " ").trim().ifEmpty { tr("Сообщение", "Message") }
}

@Composable
private fun PinnedMessageBar(
    message: Message,
    count: Int,
    onClick: () -> Unit,
    onUnpin: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
        shape = shape,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(shape)
            .clickable(onClick = onClick),
    ) {
        Row(
            Modifier.padding(start = 12.dp, top = 7.dp, bottom = 7.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Outlined.PushPin,
                null,
                Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                Text(
                    if (count > 1) tr("Закреплено · $count", "Pinned · $count") else tr("Закреплено", "Pinned"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    messagePreview(message),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
            IconButton(onUnpin, Modifier.size(32.dp)) {
                Icon(
                    Icons.Outlined.Close,
                    tr("Открепить", "Unpin"),
                    Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
    }
}

@Composable
private fun Starting(brain: Brain) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Logo(72)
        Spacer(Modifier.height(24.dp))
        val error = brain.engineError
        if (error == null) {
            CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
            Text(
                tr("Запускаю opencode…", "Starting opencode…"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 14.dp),
            )
        } else {
            Text(tr("opencode не запустился", "opencode didn't start"), style = MaterialTheme.typography.titleMedium)
            SelectionContainer {
                Text(
                    error,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            }
            Button({ brain.restart() }) { Text(tr("Ещё раз", "Try again")) }
        }
    }
}

@Composable
private fun Welcome(brain: Brain, onSuggestion: (String) -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Logo(72)
        Spacer(Modifier.height(16.dp))
        Text(
            tr("Чем помочь?", "How can I help?"),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )
        if (brain.integrations.none { it.connected }) {
            Spacer(Modifier.height(8.dp))
            Text(
                tr(
                    "Бесплатные модели opencode работают сразу. Для остальных подключите OpenCode Go, Zen или другого провайдера.",
                    "opencode's free models work right away. For the rest, connect OpenCode Go, Zen or another provider.",
                ),
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            OutlinedButton({ brain.screens.add("providers") }) {
                Text(tr("Провайдеры", "Providers"))
            }
        }
        Spacer(Modifier.height(16.dp))
        val tips = listOf(
            tr("Что ты умеешь?", "What can you do?"),
            tr("Прикрепи файл и разбери его", "Attach a file and look at it"),
            tr("Напиши пример на Kotlin", "Write a Kotlin example"),
        )
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            for (tip in tips) {
                AssistChip(onClick = { onSuggestion(tip) }, label = { Text(tip) })
            }
        }
    }
}

@Composable
fun Thumb(path: String, size: Int, modifier: Modifier = Modifier) {
    val bitmap by produceState<ImageBitmap?>(null, path) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, bounds)
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= size * 3) sample *= 2
                BitmapFactory.decodeFile(
                    path,
                    BitmapFactory.Options().apply { inSampleSize = sample },
                )?.asImageBitmap()
            }.getOrNull()
        }
    }
    Box(
        modifier
            .size(size.dp)
            .clip(RoundedCornerShape(14.dp)),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            modifier = Modifier.fillMaxSize(),
        ) {}
        bitmap?.let {
            Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun UserBubble(
    message: Message,
    bubbleColor: Color? = null,
    pinned: Boolean = false,
    onPin: () -> Unit = {},
    onOpen: (ChatFile) -> Unit,
    onEdit: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    fun share() {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, message.text)
        }
        context.startActivity(Intent.createChooser(send, null))
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
        if (message.files.isNotEmpty()) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (file in message.files) {
                    if (file.isImage && !file.isSvg) {
                        Thumb(
                            file.path,
                            132,
                            Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onOpen(file) },
                        )
                    } else {
                        FileCard(file, user = true, onClick = { onOpen(file) })
                    }
                }
            }
        }
        if (message.text.isNotEmpty()) {
            Box {
                val shape = RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp)
                val bubbleTint = bubbleColor
                Surface(
                    color = bubbleTint ?: MaterialTheme.colorScheme.secondaryContainer,
                    shape = shape,
                    modifier = Modifier
                        .widthIn(max = 320.dp)
                        .clip(shape)
                        .combinedClickable(onClick = {}, onLongClick = { menu = true }),
                ) {
                    Text(
                        message.text,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (bubbleTint != null) {
                            if (bubbleTint.luminance() > 0.5f) Color(0xFF001D1A) else Color.White
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
                    )
                }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(if (pinned) tr("Открепить", "Unpin") else tr("Закрепить", "Pin")) },
                        leadingIcon = {
                            Icon(
                                Icons.Outlined.PushPin,
                                null,
                                tint = if (pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        onClick = {
                            menu = false
                            onPin()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(tr("Копировать", "Copy")) },
                        leadingIcon = { Icon(Icons.Outlined.ContentCopy, null, tint = Ras4Copy) },
                        onClick = {
                            clipboard.setText(AnnotatedString(message.text))
                            menu = false
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(tr("Поделиться", "Share")) },
                        leadingIcon = { Icon(Icons.Outlined.Share, null) },
                        onClick = {
                            menu = false
                            share()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(tr("Изменить", "Edit")) },
                        leadingIcon = { Icon(Icons.Outlined.Edit, null) },
                        onClick = {
                            menu = false
                            onEdit()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun Dots() {
    val transition = rememberInfiniteTransition(label = "dots")
    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier.padding(vertical = 10.dp),
    ) {
        for (index in 0 until 3) {
            val alpha by transition.animateFloat(
                0.25f,
                1f,
                infiniteRepeatable(tween(600, delayMillis = index * 150), RepeatMode.Reverse),
                label = "dot$index",
            )
            Surface(
                color = MaterialTheme.colorScheme.primary,
                shape = CircleShape,
                modifier = Modifier
                    .size(8.dp)
                    .alpha(alpha),
            ) {}
        }
    }
}

private fun seconds(ms: Long): Long = ((ms + 500) / 1000).coerceAtLeast(1)

private fun tokens(n: Long): String = when {
    n >= 1_000_000 -> "%.1fM".format(n / 1e6)
    n >= 10_000 -> "${n / 1000}k"
    n >= 1000 -> "%.1fk".format(n / 1e3)
    else -> n.toString()
}

@Composable
private fun ErrorCard(error: String) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(14.dp)) {
            Icon(
                Icons.Outlined.ErrorOutline,
                null,
                Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onErrorContainer,
            )
            Text(
                error,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.padding(start = 10.dp),
            )
        }
    }
}

@Composable
private fun Thoughts(reasoning: Part.Reasoning, live: Boolean) {
    var open by remember { mutableStateOf(false) }
    if (reasoning.text.isBlank()) return
    Column {
        Row(
            Modifier
                .clip(RoundedCornerShape(12.dp))
                .clickable { open = !open }
                .padding(vertical = 6.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Outlined.Psychology,
                null,
                Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                when {
                    live -> tr("Думает…", "Thinking…")
                    reasoning.ms > 0 -> tr("Думал ${seconds(reasoning.ms)} с", "Thought for ${seconds(reasoning.ms)} s")
                    else -> tr("Размышления", "Thoughts")
                },
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 6.dp),
            )
            Icon(
                if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                null,
                Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        AnimatedVisibility(open || live) {
            Row(
                Modifier
                    .height(IntrinsicSize.Min)
                    .padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
            ) {
                Box(
                    Modifier
                        .padding(end = 12.dp)
                        .width(2.dp)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.outlineVariant),
                )
                Text(
                    if (live && !open) reasoning.text.takeLast(600) else reasoning.text.trim(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (live && !open) 6 else Int.MAX_VALUE,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** What a tool did, in one line; the details open on tap. */
private fun summary(tool: Part.Tool): String {
    val input = tool.input
    val argument = input.str("command")
        ?: input.str("filePath")?.substringAfterLast('/')
        ?: input.str("path")?.substringAfterLast('/')
        ?: input.str("pattern")
        ?: input.str("url")
        ?: input.str("query")
        ?: input.str("description")
    return if (argument != null) "${tool.name}: $argument" else tool.name
}

@Composable
private fun ToolCard(tool: Part.Tool) {
    var open by remember { mutableStateOf(false) }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { open = !open },
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                when (tool.status) {
                    "completed" -> Icon(
                        Icons.Outlined.TaskAlt,
                        null,
                        Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    "error" -> Icon(
                        Icons.Outlined.ErrorOutline,
                        null,
                        Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.error,
                    )
                    else -> CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                }
                Text(
                    summary(tool),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .weight(1f),
                )
                Icon(
                    if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    null,
                    Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            AnimatedVisibility(open) {
                val body = listOfNotNull(
                    tool.input.toString(2).takeIf { tool.input.length() > 0 },
                    tool.error,
                    tool.output.ifBlank { null },
                ).joinToString("\n\n")
                Text(
                    body.take(6000),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .horizontalScroll(rememberScrollState()),
                )
            }
        }
    }
}

/** A chat_send_file tool result, turned back into the file card the agent wanted to show. */
private fun sentFile(tool: Part.Tool): Pair<ChatFile, String?>? {
    if (tool.status != "completed") return null
    if (!tool.name.contains("send_file", ignoreCase = true)) return null
    val output = tool.output.trim()
    val start = output.indexOf('{')
    val end = output.lastIndexOf('}')
    if (start < 0 || end <= start) return null
    val json = runCatching { JSONObject(output.substring(start, end + 1)) }.getOrNull() ?: return null
    if (!json.optBoolean("ok")) return null
    val path = json.str("path")?.takeIf { it.isNotBlank() } ?: return null
    val file = File(path)
    if (!file.isFile) return null
    val name = json.str("name")?.takeIf { it.isNotBlank() } ?: file.name
    val mime = json.str("mime")?.takeIf { it.isNotBlank() } ?: ChatFile.mimeOf(name)
    val size = json.optLong("size", file.length()).takeIf { it > 0 } ?: file.length()
    val caption = json.str("caption")?.takeIf { it.isNotBlank() }
    return ChatFile(file.absolutePath, name, mime, size) to caption
}

@Composable
private fun Answer(
    message: Message,
    live: Boolean,
    last: Boolean,
    pinned: Boolean,
    onPin: () -> Unit,
    again: () -> Unit,
    onOpen: (ChatFile) -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val plainText = message.parts.filterIsInstance<Part.Text>().joinToString("\n\n") { it.text }.trim()
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        message.parts.forEachIndexed { index, part ->
            when (part) {
                is Part.Reasoning -> Thoughts(part, live && index == message.parts.lastIndex)
                is Part.Text -> {
                    // Some models put their thinking inside the answer between think tags.
                    val trimmed = part.text.trimStart()
                    val thinkOpen = "\u003cthink\u003e"
                    val thinkClose = "\u003c/think\u003e"
                    if (trimmed.startsWith(thinkOpen)) {
                        val end = trimmed.indexOf(thinkClose)
                        val thought = if (end < 0) trimmed.removePrefix(thinkOpen) else trimmed.substring(thinkOpen.length, end)
                        Thoughts(Part.Reasoning(thought, 0), live && end < 0)
                        val rest = if (end < 0) "" else trimmed.substring(end + thinkClose.length).trim()
                        if (rest.isNotEmpty()) SelectionContainer { Markdown(rest) }
                    } else if (part.text.isNotBlank()) {
                        SelectionContainer { Markdown(part.text.trim()) }
                    }
                }
                is Part.Tool -> {
                    val sent = sentFile(part)
                    if (sent != null) {
                        FileCard(
                            sent.first,
                            caption = sent.second,
                            agent = true,
                            onClick = { onOpen(sent.first) },
                        )
                    } else {
                        ToolCard(part)
                    }
                }
            }
        }
        if (live && message.parts.isEmpty()) Dots()
        message.error?.let { ErrorCard(it) }
        if (!live && (plainText.isNotEmpty() || last)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val small = Modifier.size(36.dp)
                val tint = IconButtonDefaults.iconButtonColors(
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (plainText.isNotEmpty()) {
                    IconButton(
                        onClick = onPin,
                        modifier = small,
                        colors = if (pinned) {
                            IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.primary)
                        } else tint,
                    ) {
                        Icon(
                            Icons.Outlined.PushPin,
                            if (pinned) tr("Открепить", "Unpin") else tr("Закрепить", "Pin"),
                            Modifier.size(18.dp),
                        )
                    }
                    IconButton(
                        onClick = {
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, plainText)
                            }
                            context.startActivity(Intent.createChooser(send, null))
                        },
                        modifier = small,
                        colors = tint,
                    ) {
                        Icon(Icons.Outlined.Share, tr("Поделиться", "Share"), Modifier.size(18.dp))
                    }
                    CopyIconButton(plainText, small, iconSize = 18.dp)
                }
                if (last) {
                    IconButton(again, small, colors = tint) {
                        Icon(
                            Icons.Outlined.Refresh,
                            tr("Ответить заново", "Answer again"),
                            Modifier.size(19.dp),
                        )
                    }
                }
                val info = listOfNotNull(
                    message.model,
                    if (message.tokensOut > 0) "${tokens(message.tokensIn)} → ${tokens(message.tokensOut)}" else null,
                ).joinToString(" · ")
                Text(
                    info,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun Composer(
    brain: Brain,
    text: String,
    onText: (String) -> Unit,
    attachments: MutableList<String>,
    importing: Int,
    editing: Message?,
    cancelEdit: () -> Unit,
    running: Boolean,
    onPickPictures: (List<Uri>) -> Unit,
    onPickFiles: (List<Uri>) -> Unit,
    onOpenFile: (ChatFile) -> Unit,
    send: () -> Unit,
    stop: () -> Unit,
) {
    val model = brain.currentModel()
    val pickPictures = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(6)) {
        onPickPictures(it)
    }
    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
        onPickFiles(it)
    }
    var attachMenu by remember { mutableStateOf(false) }
    val canSend = brain.ready && model != null && (text.isNotBlank() || attachments.isNotEmpty() || editing != null)

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
    ) {
        Column(Modifier.padding(6.dp)) {
            editing?.let {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 14.dp),
                ) {
                    Icon(
                        Icons.Outlined.Edit,
                        null,
                        Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        tr("Изменение сообщения", "Editing a message"),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(start = 6.dp)
                            .weight(1f),
                    )
                    IconButton(cancelEdit, Modifier.size(32.dp)) {
                        Icon(Icons.Outlined.Close, tr("Отмена", "Cancel"), Modifier.size(18.dp))
                    }
                }
            }

            if (editing == null && (attachments.isNotEmpty() || importing > 0)) {
                Row(
                    Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    for (path in attachments.toList()) {
                        val file = ChatFile.of(path)
                        if (file != null && !(file.isImage && !file.isSvg)) {
                            FileCard(
                                file,
                                dense = true,
                                onClick = { onOpenFile(file) },
                                trailing = {
                                    Surface(
                                        color = Color.Black.copy(alpha = 0.45f),
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .clickable { attachments.remove(path) },
                                    ) {
                                        Icon(
                                            Icons.Outlined.Close,
                                            null,
                                            tint = Color.White,
                                            modifier = Modifier.padding(5.dp),
                                        )
                                    }
                                },
                            )
                        } else {
                            Box {
                                Thumb(path, 64)
                                Surface(
                                    color = Color.Black.copy(alpha = 0.55f),
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(3.dp)
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .clickable { attachments.remove(path) },
                                ) {
                                    Icon(
                                        Icons.Outlined.Close,
                                        null,
                                        tint = Color.White,
                                        modifier = Modifier.padding(3.dp),
                                    )
                                }
                            }
                        }
                    }
                    if (importing > 0) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 6.dp),
                        ) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text(
                                tr("Добавляю…", "Adding…"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 6.dp),
                            )
                        }
                    }
                }
            }

            TextField(
                value = text,
                onValueChange = onText,
                placeholder = { Text(tr("Сообщение", "Message")) },
                maxLines = 8,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    disabledContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (editing == null) {
                    Box {
                        IconButton({ attachMenu = true }) {
                            Icon(Icons.Outlined.AttachFile, tr("Прикрепить", "Attach"))
                        }
                        DropdownMenu(attachMenu, { attachMenu = false }) {
                            DropdownMenuItem(
                                text = { Text(tr("Фото и картинки", "Photos and images")) },
                                leadingIcon = { Icon(Icons.Outlined.AddPhotoAlternate, null) },
                                onClick = {
                                    attachMenu = false
                                    pickPictures.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                    )
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(tr("Любой файл", "Any file")) },
                                leadingIcon = { Icon(Icons.Outlined.AttachFile, null) },
                                onClick = {
                                    attachMenu = false
                                    pickFiles.launch(arrayOf("*/*"))
                                },
                            )
                        }
                    }
                }
                if (editing == null) {
                    val quickPrompts = remember(brain.prefs.quickPrompts) {
                        brain.prefs.quickPrompts.lines().map { it.trim() }.filter { it.isNotEmpty() }
                    }
                    if (quickPrompts.isNotEmpty()) {
                        var promptMenu by remember { mutableStateOf(false) }
                        Box {
                            IconButton({ promptMenu = true }) {
                                Icon(Icons.Outlined.Bolt, tr("Быстрые промпты", "Quick prompts"))
                            }
                            DropdownMenu(promptMenu, { promptMenu = false }) {
                                for (prompt in quickPrompts) {
                                    DropdownMenuItem(
                                        text = { Text(prompt, maxLines = 3, overflow = TextOverflow.Ellipsis) },
                                        onClick = {
                                            promptMenu = false
                                            onText(if (text.isBlank()) prompt else text.trimEnd() + "\n" + prompt)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
                if (model != null && model.variants.isNotEmpty()) ThinkingChip(brain)
                if (model != null && brain.isLocal(model)) {
                    val tools = brain.prefs.localTools
                    Surface(
                        color = if (tools) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { brain.setLocalTools(!tools) },
                    ) {
                        Row(
                            Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Outlined.Build, null, Modifier.size(16.dp))
                            Text(
                                if (tools) tr("Агент", "Agent") else tr("Чат", "Chat"),
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(start = 6.dp),
                            )
                        }
                    }
                }
                if (editing == null) {
                    Box(Modifier.weight(1f)) { FolderChip(brain) }
                } else {
                    Spacer(Modifier.weight(1f))
                }
                if (running) {
                    FilledIconButton(stop) { Icon(Icons.Outlined.Stop, tr("Остановить", "Stop")) }
                } else {
                    FilledIconButton(send, enabled = canSend) {
                        Icon(Icons.AutoMirrored.Outlined.Send, tr("Отправить", "Send"), Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ThinkingChip(brain: Brain) {
    val model = brain.currentModel() ?: return
    var menu by remember { mutableStateOf(false) }
    val current = brain.variantOf(model)
    Box {
        Surface(
            color = if (current.isEmpty()) Color.Transparent else MaterialTheme.colorScheme.secondaryContainer,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .clip(RoundedCornerShape(18.dp))
                .clickable { menu = true },
        ) {
            Row(
                Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Psychology, null, Modifier.size(18.dp))
                Text(
                    thinkingLabel(current),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        }
        DropdownMenu(menu, { menu = false }) {
            Text(
                tr("Размышления", "Thinking"),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
            for (variant in listOf("") + model.variants) {
                DropdownMenuItem(
                    text = {
                        Text(
                            thinkingLabel(variant),
                            fontWeight = if (variant == current) FontWeight.Bold else FontWeight.Normal,
                        )
                    },
                    onClick = {
                        brain.setVariant(model, variant)
                        menu = false
                    },
                )
            }
        }
    }
}

/** opencode asking before a tool runs, or a question the model put as a form. */
@Composable
private fun QuestionDialog(brain: Brain) {
    val question = brain.pendingQuestion ?: return
    var custom by remember(question) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { brain.answerQuestion(null) },
        title = { Text(tr("Вопрос от ИИ", "Question from the AI")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(question.question)
                if (question.options.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    for (option in question.options) {
                        OutlinedButton(
                            onClick = { brain.answerQuestion(option) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp),
                        ) {
                            Text(option, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                TextField(
                    value = custom,
                    onValueChange = { custom = it },
                    placeholder = {
                        Text(
                            if (question.options.isEmpty()) tr("Ваш ответ", "Your answer")
                            else tr("Или напишите свой ответ…", "Or type your own answer…"),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 4,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { brain.answerQuestion(custom) },
                enabled = custom.isNotBlank(),
            ) { Text(tr("Ответить", "Answer")) }
        },
        dismissButton = {
            TextButton({ brain.answerQuestion(null) }) { Text(tr("Отмена", "Cancel")) }
        },
    )
}

@Composable
private fun Asks(brain: Brain) {
    val ask = brain.asks.firstOrNull { it.session == brain.open }
    if (ask != null) {
        AlertDialog(
            onDismissRequest = {},
            icon = { Icon(Icons.Outlined.Build, null) },
            title = { Text(tr("Разрешить: ${ask.action}?", "Allow ${ask.action}?")) },
            text = {
                Column {
                    ask.message?.let { Text(it) }
                    for (resource in ask.resources.take(6)) {
                        Text(
                            resource,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            },
            confirmButton = {
                Row {
                    TextButton({ brain.reply(ask, "always") }) { Text(tr("Всегда", "Always")) }
                    TextButton({ brain.reply(ask, "once") }) { Text(tr("Разрешить", "Allow")) }
                }
            },
            dismissButton = {
                TextButton({ brain.reply(ask, "reject") }) { Text(tr("Запретить", "Deny")) }
            },
        )
        return
    }
    val form = brain.forms.firstOrNull() ?: return
    FormDialog(form, onAnswer = { brain.answer(form, it) }, onCancel = { brain.dismiss(form) })
}
