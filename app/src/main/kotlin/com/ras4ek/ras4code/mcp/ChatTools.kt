package com.ras4ek.ras4code.mcp

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.ras4ek.ras4code.Brain
import com.ras4ek.ras4code.data.ChatFile
import com.ras4ek.ras4code.data.jsonOf
import com.ras4ek.ras4code.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * The chat_* MCP tools: files that show up right in the conversation as cards the
 * person can open, preview, copy or share.
 */
class ChatTools(private val context: Context) {
    /** Cards are copied into the app; anything bigger than this is too heavy for the chat. */
    private val cardLimit = 160L * 1024 * 1024

    private fun safeName(raw: String): String {
        val cleaned = raw.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[\\x00-\\x1F<>:\"|?*]"), "_").trim().trim('.')
        return cleaned.ifBlank { "file" }.take(120)
    }

    /** Resolves a path the model gave: absolute, next to the chat, in the app folder or in phone storage. */
    private fun locate(raw: String, brain: Brain): File? {
        val cleaned = raw.trim().removePrefix("file://").removePrefix("~")
        if (cleaned.isEmpty()) return null
        if (cleaned.startsWith("/")) {
            val direct = File(cleaned)
            return if (direct.exists()) direct else locate(direct.name, brain)
        }
        val roots = buildList {
            brain.session()?.directory?.let { add(File(it)) }
            add(brain.folder())
            add(brain.engine.workspace)
            add(brain.phone)
            add(File(brain.phone, "Download"))
            add(File(brain.phone, "Documents"))
            add(File(brain.phone, "DCIM"))
            add(File(brain.phone, "Pictures"))
        }.distinctBy { it.absolutePath }
        return roots.asSequence().map { File(it, cleaned) }.firstOrNull { it.exists() }
    }

    private fun zipFolder(folder: File, out: File) {
        val base = folder.absolutePath.trimEnd('/') + "/"
        val baseCanonical = runCatching { folder.canonicalPath.trimEnd('/') + "/" }.getOrDefault(base)
        ZipOutputStream(FileOutputStream(out)).use { zip ->
            folder.walkTopDown().maxDepth(40).forEach { entry ->
                if (!entry.exists() || entry.absolutePath == out.absolutePath) return@forEach
                val canonical = runCatching { entry.canonicalPath }.getOrNull() ?: return@forEach
                // Never pack a link that points outside the folder the person asked for.
                if (!canonical.startsWith(baseCanonical)) return@forEach
                val relative = entry.absolutePath.removePrefix(base)
                if (relative.isEmpty() || relative.startsWith(".")) return@forEach
                if (entry.isDirectory) {
                    zip.putNextEntry(ZipEntry("$relative/"))
                    zip.closeEntry()
                } else if (entry.isFile) {
                    zip.putNextEntry(ZipEntry(relative))
                    entry.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
    }

    private fun copyWithLimit(source: File, target: File) {
        source.inputStream().use { input ->
            target.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > cardLimit) {
                        error(tr(
                            "Файл больше 160 МБ — слишком большой для карточки в чате.",
                            "The file is over 160 MB — too big for a chat card.",
                        ))
                    }
                    output.write(buffer, 0, read)
                }
            }
        }
    }

    private val memoryFile: File get() = File(context.filesDir, "memory.md")

    private fun readMemory(): MutableList<String> =
        if (memoryFile.isFile) memoryFile.readLines().map { it.trim() }.filter { it.isNotEmpty() }.toMutableList()
        else mutableListOf()

    private fun writeMemory(lines: List<String>) {
        memoryFile.parentFile?.mkdirs()
        memoryFile.writeText(lines.joinToString("\n", postfix = if (lines.isEmpty()) "" else "\n"))
    }

    private fun notifyPerson(brain: Brain, title: String, text: String): McpResult {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return McpResult.text(
                tr(
                    "Уведомления запрещены: разрешите их NedoCode в настройках Android.",
                    "Notifications are blocked: allow them for NedoCode in Android settings.",
                ),
                true,
            )
        }
        val manager = context.getSystemService(NotificationManager::class.java)
            ?: return McpResult.text("NotificationManager недоступен.", true)
        val channelId = "ras4_notify"
        if (manager.getNotificationChannel(channelId) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    channelId,
                    tr("Уведомления ИИ", "AI notifications"),
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = tr("Сообщения от агента", "Messages from the agent")
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                },
            )
        }
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: Intent().setClassName(context.packageName, "com.ras4ek.ras4code.ui.MainActivity")
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pending = PendingIntent.getActivity(
            context,
            0,
            open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle(title.ifBlank { "NedoCode" })
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        manager.notify((System.currentTimeMillis() % Int.MAX_VALUE).toInt(), notification)
        return McpResult.text(tr("Уведомление отправлено.", "Notification sent."))
    }

    fun definitions(brain: Brain): List<McpTool> = listOf(
        McpTool(
            "send_file",
            tr(
                "Показать файл человеку в чате как красивую карточку: он сможет открыть его, посмотреть код, скопировать или скачать. Вызывайте, когда создали или нашли файл, который нужен человеку. Путь можно указать относительно рабочей папки чата.",
                "Show a file to the person in the chat as a neat card: they can open it, view code, copy or download it. Call it whenever you created or found a file the person needs. The path may be relative to the chat's working folder.",
            ),
            toolSchema(
                listOf("path"),
                "path" to stringProp(tr("Путь к файлу или папке на телефоне.", "Path to the file or folder on the phone.")),
                "name" to stringProp(tr("Имя, под которым показать файл (по умолчанию настоящее имя).", "Name to show for the file (real name by default).")),
                "caption" to stringProp(tr("Короткая подпись: что это за файл и зачем он человеку.", "A short caption: what the file is and why the person needs it.")),
            ),
        ) { args ->
            try {
                val raw = args.optString("path").trim()
                val found = if (raw.isEmpty()) null else locate(raw, brain)
                when {
                    raw.isEmpty() -> McpResult.text(tr("Не указан путь к файлу.", "No file path given."), true)
                    found == null -> McpResult.text(
                        tr(
                            "Файл не найден: $raw. Проверьте путь относительно папки чата ${brain.folder().absolutePath}.",
                            "File not found: $raw. Check the path relative to the chat folder ${brain.folder().absolutePath}.",
                        ),
                        true,
                    )
                    else -> {
                        val shownName = safeName(
                            args.optString("name").trim().ifBlank {
                                if (found.isDirectory) found.name + ".zip" else found.name
                            },
                        )
                        val folder = File(context.filesDir, "chat_files/${UUID.randomUUID()}").apply { mkdirs() }
                        val card = File(folder, shownName)
                        try {
                            if (found.isDirectory) zipFolder(found, card) else copyWithLimit(found, card)
                        } catch (e: Throwable) {
                            folder.deleteRecursively()
                            throw e
                        }
                        val mime = if (found.isDirectory) "application/zip" else ChatFile.mimeOf(shownName)
                        val caption = args.optString("caption").trim().takeIf { it.isNotEmpty() }
                        val payload = jsonOf(
                            "ok" to true,
                            "name" to shownName,
                            "mime" to mime,
                            "size" to card.length(),
                            "path" to card.absolutePath,
                            "caption" to caption,
                            "message" to tr("Файл показан в чате как карточка: $shownName", "The file is shown in the chat as a card: $shownName"),
                        )
                        McpResult.text(payload.toString())
                    }
                }
            } catch (e: Throwable) {
                McpResult.text(e.message ?: e.toString(), true)
            }
        },

        McpTool(
            "memory_save",
            tr(
                "Надолго запомнить важный факт о человеке, его проектах, вкусах или постоянных просьбах. Память сохраняется между чатами. Не записывай пароли, ключи и разовые мелочи.",
                "Remember an important fact about the person, their projects, tastes or recurring requests. Memory persists across chats. Don't store passwords, keys or one-off details.",
            ),
            toolSchema(
                listOf("content"),
                "content" to stringProp(tr("Факт одной короткой фразой.", "The fact in one short sentence.")),
            ),
        ) { args ->
            val fact = args.optString("content").replace(Regex("\\s+"), " ").trim().take(600)
            if (fact.isEmpty()) {
                McpResult.text(tr("Пустой текст памяти.", "Empty memory text."), true)
            } else {
                val lines = readMemory()
                when {
                    lines.any { it.equals(fact, ignoreCase = true) } ->
                        McpResult.text(tr("Это уже есть в памяти.", "That is already in memory."))
                    lines.size >= 200 ->
                        McpResult.text(tr("Память заполнена (200 записей). Удалите лишнее через memory_delete.", "Memory is full (200 entries). Remove some with memory_delete."), true)
                    else -> {
                        lines += fact
                        writeMemory(lines)
                        brain.refreshPrompt()
                        McpResult.text(tr("Запомнил (${lines.size}/200): $fact", "Remembered (${lines.size}/200): $fact"))
                    }
                }
            }
        },

        McpTool(
            "memory_list",
            tr(
                "Показать всё, что ИИ помнит о человеке.",
                "Show everything the AI remembers about the person.",
            ),
            toolSchema(),
        ) { _ ->
            val lines = readMemory()
            if (lines.isEmpty()) {
                McpResult.text(tr("Память пуста.", "Memory is empty."))
            } else {
                McpResult.text(lines.mapIndexed { i, line -> "${i + 1}. $line" }.joinToString("\n"))
            }
        },

        McpTool(
            "memory_delete",
            tr(
                "Удалить запись из памяти по её номеру (номер из memory_list).",
                "Delete one memory entry by its number (the number from memory_list).",
            ),
            toolSchema(
                listOf("index"),
                "index" to intProp(tr("Номер записи, начиная с 1.", "Entry number, starting at 1.")),
            ),
        ) { args ->
            val lines = readMemory()
            val index = args.optInt("index", 0)
            if (index !in 1..lines.size) {
                McpResult.text(tr("Нет записи с номером $index.", "There is no entry number $index."), true)
            } else {
                val removed = lines.removeAt(index - 1)
                writeMemory(lines)
                brain.refreshPrompt()
                McpResult.text(tr("Удалено: $removed", "Deleted: $removed"))
            }
        },

        McpTool(
            "notify",
            tr(
                "Показать уведомление на телефоне. Вызывай, когда долгая задача готова или человек отошёл.",
                "Post a notification on the phone. Use it when a long task is done or the person stepped away.",
            ),
            toolSchema(
                listOf("text"),
                "text" to stringProp(tr("Текст уведомления.", "Notification text.")),
                "title" to stringProp(tr("Заголовок (по умолчанию NedoCode).", "Title (NedoCode by default).")),
            ),
        ) { args ->
            val text = args.optString("text").trim()
            if (text.isEmpty()) {
                McpResult.text(tr("Пустой текст уведомления.", "Empty notification text."), true)
            } else {
                notifyPerson(brain, args.optString("title").trim(), text)
            }
        },

        McpTool(
            "search",
            tr(
                "Найти по прошлым чатам: что человек или ИИ писали про тему. Возвращает совпадения с названием чата и кусочком текста.",
                "Search past chats for what the person or the AI said about a topic. Returns matches with the chat title and a snippet.",
            ),
            toolSchema(
                listOf("query"),
                "query" to stringProp(tr("Слово или фраза для поиска.", "Word or phrase to look for.")),
                "limit" to intProp(tr("Сколько совпадений вернуть, по умолчанию 10, максимум 25.", "How many matches to return, default 10, max 25.")),
            ),
        ) { args ->
            val query = args.optString("query").trim()
            if (query.isEmpty()) {
                McpResult.text(tr("Пустой запрос.", "Empty query."), true)
            } else {
                val limit = args.optInt("limit", 10).coerceIn(1, 25)
                try {
                    McpResult.text(runBlocking(Dispatchers.IO) { brain.searchChats(query, limit) })
                } catch (e: Throwable) {
                    McpResult.text(e.message ?: e.toString(), true)
                }
            }
        },

        McpTool(
            "ask",
            tr(
                "Задать человеку вопрос с кнопками-вариантами прямо в чате и дождаться ответа. Используйте для выбора из вариантов или уточнения, вместо длинного вопроса текстом. Человек может нажать вариант или написать свой ответ.",
                "Ask the person a question with tappable options right in the chat and wait for the answer. Use it to offer choices or clarify instead of writing a long question. The person can tap an option or type their own answer.",
            ),
            toolSchema(
                listOf("question"),
                "question" to stringProp(tr("Текст вопроса.", "The question.")),
                "options" to stringListProp(tr("2–6 коротких вариантов ответа (необязательно).", "2–6 short answer options (optional).")),
                "timeout_sec" to intProp(tr("Сколько секунд ждать ответ, по умолчанию 120, максимум 600.", "Seconds to wait for the answer, default 120, max 600.")),
            ),
        ) { args ->
            val question = args.optString("question").trim()
            if (question.isEmpty()) {
                McpResult.text(tr("Пустой вопрос.", "Empty question."), true)
            } else {
                val arr = args.optJSONArray("options")
                val options = if (arr == null) emptyList() else (0 until arr.length()).mapNotNull { index ->
                    arr.optString(index).trim().takeIf { it.isNotEmpty() }
                }.take(8)
                val timeout = args.optInt("timeout_sec", 120).coerceIn(10, 600).toLong()
                try {
                    val answer = runBlocking(Dispatchers.IO) { brain.askPerson(question, options, timeout) }
                    if (answer == null) {
                        McpResult.text(
                            tr("Человек не ответил: закрыл вопрос или время вышло.", "The person didn't answer: they dismissed the question or time ran out."),
                            true,
                        )
                    } else {
                        McpResult.text(tr("Ответ человека: $answer", "The person answered: $answer"))
                    }
                } catch (e: Throwable) {
                    McpResult.text(e.message ?: e.toString(), true)
                }
            }
        },
    )
}
