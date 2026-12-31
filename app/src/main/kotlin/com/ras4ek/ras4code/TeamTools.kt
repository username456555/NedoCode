package com.ras4ek.ras4code

import android.content.Context
import com.ras4ek.ras4code.data.Session
import com.ras4ek.ras4code.data.jsonOf
import com.ras4ek.ras4code.data.objects
import com.ras4ek.ras4code.data.str
import com.ras4ek.ras4code.mcp.McpResult
import com.ras4ek.ras4code.mcp.McpTool
import com.ras4ek.ras4code.mcp.boolProp
import com.ras4ek.ras4code.mcp.intProp
import com.ras4ek.ras4code.mcp.stringListProp
import com.ras4ek.ras4code.mcp.stringProp
import com.ras4ek.ras4code.mcp.toolSchema
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Coordinated parallel agents for one project: a lead chat can split a goal into tasks,
 * run up to three opencode sessions side by side on the same working folder, follow them
 * through a shared board and get a review before integrating the result.
 */
class TeamTools(private val context: Context) {
    private val boardFile get() = File(context.filesDir, "team_board.json")

    @Synchronized
    private fun readBoard(): JSONObject = runCatching {
        if (boardFile.isFile) JSONObject(boardFile.readText()) else JSONObject()
    }.getOrDefault(JSONObject())

    @Synchronized
    private fun saveBoard(board: JSONObject) {
        runCatching {
            boardFile.parentFile?.mkdirs()
            boardFile.writeText(board.toString(2))
        }
    }

    private fun now(): Long = System.currentTimeMillis()

    private fun short(text: String, max: Int): String =
        text.trim().replace(Regex("\\s+\\n"), "\n").let { if (it.length <= max) it else it.take(max) + "\n…" }

    private fun stamp(): String =
        SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())

    private fun note(board: JSONObject, from: String, text: String) {
        val notes = board.optJSONArray("notes") ?: JSONArray()
        val item = JSONObject().put("time", now()).put("from", from.take(40)).put("text", text.take(1200))
        val next = JSONArray()
        for (i in 0 until notes.length()) notes.opt(i)?.let { next.put(it) }
        next.put(item)
        val trimmed = JSONArray()
        val start = maxOf(0, next.length() - 40)
        for (i in start until next.length()) trimmed.put(next.opt(i))
        board.put("notes", trimmed)
    }

    // ---- opencode workers ------------------------------------------------------

    private fun modelRef(brain: Brain): JSONObject {
        val m = brain.currentModel() ?: error("Сначала выберите модель в чате.")
        return jsonOf(
            "id" to m.id,
            "providerID" to m.provider,
            "variant" to brain.variantOf(m).ifEmpty { null },
        )
    }

    private suspend fun createSession(brain: Brain, title: String, root: File, planner: Boolean = false): String {
        val m = brain.currentModel() ?: error("Сначала выберите модель в чате.")
        val made = brain.api.post(
            "/api/session",
            jsonOf(
                "model" to modelRef(brain),
                "agent" to if (planner) "chat" else brain.agentFor(m),
                "location" to jsonOf("directory" to root.absolutePath),
            ),
        ).getJSONObject("data")
        val id = made.getString("id")
        runCatching { brain.api.call("PATCH", "/api/session/$id", jsonOf("title" to title.take(80))) }
        return id
    }

    private suspend fun messages(brain: Brain, sessionId: String): List<JSONObject> =
        brain.api.get("/api/session/$sessionId/message?limit=200").optJSONArray("data").objects()

    private suspend fun sessionBusy(brain: Brain, sessionId: String): Boolean {
        val list = brain.api.get("/api/session").optJSONArray("data").objects()
        val raw = list.firstOrNull { it.str("id") == sessionId } ?: return false
        return Session.from(raw).busy
    }

    private fun latestText(list: List<JSONObject>): String {
        // opencode returns messages newest first
        val userIndex = list.indexOfFirst { it.str("type") == "user" }
        val slice = if (userIndex >= 0) list.subList(0, userIndex) else list
        val texts = ArrayList<String>()
        for (message in slice.asReversed()) {
            if (message.str("type") != "assistant") continue
            val content = message.optJSONArray("content") ?: continue
            for (i in 0 until content.length()) {
                val part = content.optJSONObject(i) ?: continue
                if (part.str("type") == "text") {
                    val text = part.str("text").orEmpty().trim()
                    if (text.isNotEmpty()) texts.add(text)
                }
            }
        }
        return texts.joinToString("\n\n").trim().ifEmpty { "[пустой ответ]" }
    }

    private fun errorOf(list: List<JSONObject>): String? {
        val newest = list.firstOrNull() ?: return null
        if (newest.str("type") == "idle") {
            return newest.optJSONObject("error")?.let { it.str("message") ?: it.str("type") }
        }
        return null
    }

    private suspend fun sendAndWait(
        brain: Brain,
        sessionId: String,
        text: String,
        timeoutMs: Long,
    ): String {
        val before = messages(brain, sessionId).firstOrNull()?.takeIf { it.str("type") == "idle" }?.str("id")
        brain.api.post("/api/session/$sessionId/prompt", jsonOf("text" to text))
        val deadline = now() + timeoutMs.coerceIn(30_000L, 1_800_000L)
        var lastList: List<JSONObject> = emptyList()
        while (now() < deadline) {
            delay(1400)
            val list = runCatching { messages(brain, sessionId) }.getOrNull() ?: continue
            lastList = list
            val newest = list.firstOrNull()
            val idle = newest?.str("type") == "idle" && newest.str("id") != before
            if (idle && !sessionBusy(brain, sessionId)) {
                val err = errorOf(list)
                val report = latestText(list)
                return if (err != null) "Ошибка агента: $err\n\n$report" else report
            }
        }
        runCatching { brain.api.post("/api/session/$sessionId/interrupt") }
        val partial = runCatching { latestText(lastList) }.getOrNull().orEmpty()
        return "[таймаут ${timeoutMs / 1000} с] $partial"
    }

    private suspend fun deleteSession(brain: Brain, id: String) {
        runCatching { brain.api.delete("/api/session/$id") }
    }

    private suspend fun planTasks(brain: Brain, root: File, goal: String, sessions: MutableList<String>): List<JSONObject> {
        val id = createSession(brain, "Команда: план", root, planner = true)
        sessions.add(id)
        try {
            val prompt = """
                Ты — планировщик команды NedoCode. Общая цель в проекте ${root.absolutePath}:
                $goal

                Разбей цель на 2–4 конкретные независимые задачи для параллельных агентов, работающих в одной папке проекта.
                Задачи должны по возможности не пересекаться по файлам; если файлы общие — явно укажи порядок и границы.
                Верни ТОЛЬКО JSON-массив без пояснений и без markdown: [{"title":"короткое название","task":"подробное задание агенту: что сделать, где и как проверить"}].
            """.trimIndent()
            val answer = sendAndWait(brain, id, prompt, 240_000L)
            val start = answer.indexOf('[')
            val end = answer.lastIndexOf(']')
            if (start >= 0 && end > start) {
                val arr = runCatching { JSONArray(answer.substring(start, end + 1)) }.getOrNull()
                val tasks = ArrayList<JSONObject>()
                if (arr != null) {
                    for (i in 0 until minOf(arr.length(), 4)) {
                        val item = arr.opt(i)
                        when (item) {
                            is JSONObject -> {
                                val title = item.str("title") ?: "Задача ${i + 1}"
                                val task = item.str("task") ?: item.str("description") ?: continue
                                tasks.add(JSONObject().put("title", title.take(90)).put("task", task))
                            }
                            is String -> if (item.isNotBlank()) {
                                tasks.add(JSONObject().put("title", item.take(48)).put("task", item))
                            }
                        }
                    }
                }
                if (tasks.isNotEmpty()) return tasks
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
        }
        return listOf(JSONObject().put("title", "Выполнить цель").put("task", goal))
    }

    private suspend fun runTeam(
        brain: Brain,
        goal: String,
        explicitTasks: List<String>,
        workerCount: Int,
        workerTimeoutMs: Long,
        review: Boolean,
    ): String {
        if (!brain.ready) return "opencode ещё не запущен."
        val root = (brain.session()?.directory?.takeIf { it.isNotBlank() }?.let { File(it) }
            ?: brain.folder()).let { if (it.isDirectory) it else brain.folder() }
        val sessions = ArrayList<String>()
        val board = JSONObject()
            .put("goal", goal)
            .put("root", root.absolutePath)
            .put("started", now())
            .put("status", "running")
            .put("notes", JSONArray())
            .put("review", "")
        saveBoard(board)
        val taskList = ArrayList<JSONObject>()
        try {
            if (explicitTasks.isNotEmpty()) {
                explicitTasks.take(4).forEachIndexed { index, raw ->
                    val text = raw.trim()
                    if (text.isNotEmpty()) {
                        taskList.add(
                            JSONObject()
                                .put("id", index + 1)
                                .put("title", text.lineSequence().first().take(70))
                                .put("task", text)
                                .put("status", "queued")
                                .put("report", ""),
                        )
                    }
                }
            }
            if (taskList.isEmpty()) {
                val planned = planTasks(brain, root, goal, sessions)
                planned.forEachIndexed { index, task ->
                    taskList.add(
                        JSONObject()
                            .put("id", index + 1)
                            .put("title", task.str("title").orEmpty())
                            .put("task", task.str("task").orEmpty())
                            .put("status", "queued")
                            .put("report", ""),
                    )
                }
            }
            val taskArray = JSONArray()
            taskList.forEach { taskArray.put(it) }
            board.put("tasks", taskArray)
            saveBoard(board)

            val workers = workerCount.coerceIn(1, 3)
            for (batch in taskList.chunked(workers)) {
                coroutineScope {
                    batch.map { task ->
                        async(Dispatchers.IO) {
                            val number = task.optInt("id")
                            val title = task.str("title").orEmpty()
                            var sessionId: String? = null
                            try {
                                sessionId = createSession(brain, "Команда: $title", root)
                                synchronized(sessions) { sessions.add(sessionId) }
                                task.put("session", sessionId)
                                task.put("status", "running")
                                saveBoard(board)
                                val workerPrompt = """
                                    Ты — один из агентов команды NedoCode, работающей параллельно над одним проектом.
                                    Папка проекта: ${root.absolutePath}
                                    Общая цель: $goal
                                    Твоя задача №$number «$title»: ${task.str("task").orEmpty()}

                                    Правила команды:
                                    - Работай только над своей задачей; не переделывай чужие файлы без необходимости.
                                    - Другие агенты могут работать в этой же папке прямо сейчас. Если заметил общий контекст или вопрос — оставь короткую заметку через chat_team_board (поле note).
                                    - Не вызывай chat_team_run (это рекурсивный запуск команды) и не задавай вопросы человеку.
                                    - Проверь результат доступными средствами, если это возможно.
                                    - В конце дай короткий отчёт: что сделано, какие файлы затронуты, что проверено, что осталось или требует решения ведущего.
                                """.trimIndent()
                                val report = sendAndWait(brain, sessionId, workerPrompt, workerTimeoutMs)
                                task.put("report", short(report, 5000))
                                task.put("status", if (report.startsWith("[таймаут")) "timeout" else "done")
                            } catch (e: CancellationException) {
                                task.put("status", "cancelled")
                                throw e
                            } catch (e: Throwable) {
                                task.put("status", "error")
                                task.put("report", e.message ?: e.toString())
                            } finally {
                                task.remove("session")
                                saveBoard(board)
                                if (sessionId != null) deleteSession(brain, sessionId)
                            }
                        }
                    }.awaitAll()
                }
            }

            if (review) {
                val done = taskList.count { it.str("status") == "done" }
                if (done > 0) {
                    board.put("status", "reviewing")
                    saveBoard(board)
                    var reviewId: String? = null
                    try {
                        reviewId = createSession(brain, "Команда: ревью", root)
                        synchronized(sessions) { sessions.add(reviewId) }
                        val reports = taskList.joinToString("\n\n") {
                            "Задача ${it.optInt("id")} (${it.str("title").orEmpty()}, ${it.str("status").orEmpty()}):\n${it.str("report").orEmpty()}"
                        }
                        val notes = board.optJSONArray("notes")?.let { arr ->
                            (0 until arr.length()).mapNotNull { i ->
                                arr.optJSONObject(i)?.let { n -> "• ${n.str("from").orEmpty()}: ${n.str("text").orEmpty()}" }
                            }.joinToString("\n")
                        }.orEmpty()
                        val reviewPrompt = """
                            Ты — ревьюер команды NedoCode. Общая цель в проекте ${root.absolutePath}:
                            $goal

                            Отчёты исполнителей:
                            $reports

                            Заметки команды:
                            ${notes.ifBlank { "нет" }}

                            Проверь результат в проекте: прочитай изменённые файлы, при необходимости запусти быстрые проверки.
                            НЕ редактируй файлы. Найди критические ошибки, конфликты между задачами и незакрытые хвосты.
                            Ответь коротко: «ГОТОВО» если всё в порядке, иначе список конкретных проблем с путями к файлам.
                        """.trimIndent()
                        val verdict = sendAndWait(brain, reviewId, reviewPrompt, 420_000L)
                        board.put("review", short(verdict, 5000))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        board.put("review", "Ревью не удалось: ${e.message ?: e}")
                    } finally {
                        if (reviewId != null) deleteSession(brain, reviewId)
                    }
                }
            }
            board.put("status", "done")
            board.put("finished", now())
            saveBoard(board)
        } catch (e: CancellationException) {
            board.put("status", "cancelled")
            saveBoard(board)
            throw e
        } catch (e: Throwable) {
            board.put("status", "error: ${e.message ?: e}")
            saveBoard(board)
            return "Команда не смогла завершиться: ${e.message ?: e}"
        } finally {
            synchronized(sessions) { sessions.toList() }.forEach { runCatching { deleteSession(brain, it) } }
        }

        runCatching {
            brain.projectMap.ensure(root, force = true)
            brain.refreshPrompt()
        }

        val out = StringBuilder()
        out.appendLine("Команда завершила работу. Проект: ${root.absolutePath}")
        out.appendLine("Цель: $goal")
        for (task in taskList) {
            out.appendLine()
            out.appendLine("### Задача ${task.optInt("id")}: ${task.str("title").orEmpty()} — ${task.str("status").orEmpty()}")
            out.appendLine(short(task.str("report").orEmpty(), 3000))
        }
        val notes = board.optJSONArray("notes")
        if (notes != null && notes.length() > 0) {
            out.appendLine()
            out.appendLine("### Заметки команды")
            for (i in 0 until notes.length()) {
                val n = notes.optJSONObject(i) ?: continue
                out.appendLine("• ${n.str("from").orEmpty()}: ${n.str("text").orEmpty()}")
            }
        }
        val verdict = board.str("review").orEmpty()
        if (verdict.isNotBlank()) {
            out.appendLine()
            out.appendLine("### Ревью")
            out.appendLine(short(verdict, 3500))
        }
        out.appendLine()
        out.appendLine("Проверь отчёты и ревью, при необходимости внеси правки и скажи человеку итог.")
        return out.toString().trim()
    }

    fun definitions(brain: Brain): List<McpTool> = listOf(
        McpTool(
            "team_run",
            tr(
                "Согласованная команда агентов на одном проекте. Ведущий чат передаёт цель (и по желанию список задач), приложение само разбивает цель на 2–4 задачи, запускает 2–3 параллельных агентов в отдельных сессиях на той же папке проекта, ведёт общую доску и заметки, затем при необходимости запускает ревьюера. Возвращает отчёты и ревью для интеграции. Используй для крупных задач, которые можно разделить на части.",
                "A coordinated team of agents on one project. The lead chat passes a goal (and optionally tasks); the app splits the goal into 2–4 tasks, runs 2–3 parallel agents in separate sessions on the same project folder, keeps a shared board and notes, then optionally runs a reviewer. Returns reports and review for integration. Use for larger tasks that can be split.",
            ),
            toolSchema(
                listOf("goal"),
                "goal" to stringProp(tr("Общая цель команды.", "The team's overall goal.")),
                "tasks" to stringListProp(tr("Готовые задачи (необязательно). Если не передать — приложение само разобьёт цель на 2–4 задачи.", "Ready tasks (optional). If omitted, the app splits the goal into 2–4 tasks itself.")),
                "workers" to intProp(tr("Сколько агентов запускать одновременно: 1–3, по умолчанию 2 (на слабом телефоне лучше 2).", "How many agents run at once: 1–3, default 2 (2 is best on a weak phone).")),
                "timeout_sec" to intProp(tr("Лимит времени на одного агента в секундах, по умолчанию 600.", "Per-agent time limit in seconds, default 600.")),
                "review" to boolProp(tr("Запустить ревьюера после работы (по умолчанию да).", "Run a reviewer after the work (default yes).")),
            ),
        ) { args ->
            val goal = args.optString("goal").trim()
            if (goal.isEmpty()) {
                McpResult.text(tr("Пустая цель команды.", "Empty team goal."), true)
            } else {
                val tasks = args.optJSONArray("tasks")?.let { arr ->
                    (0 until arr.length()).mapNotNull { arr.optString(it).trim().takeIf { t -> t.isNotEmpty() } }
                }.orEmpty()
                val workers = args.optInt("workers", 2)
                val timeout = args.optInt("timeout_sec", 600).coerceIn(60, 1800).toLong() * 1000L
                val review = if (args.has("review")) args.optBoolean("review", true) else true
                try {
                    val result = runBlocking(Dispatchers.IO) {
                        runTeam(brain, goal, tasks, workers, timeout, review)
                    }
                    McpResult.text(result)
                } catch (e: Throwable) {
                    McpResult.text(e.message ?: e.toString(), true)
                }
            }
        },

        McpTool(
            "team_board",
            tr(
                "Общая доска команды агентов: статусы задач, отчёты, заметки. Без note — показать доску; с note — добавить заметку (например, коллеге-агенту или ведущему).",
                "Shared board of the agent team: task statuses, reports, notes. Without note — show the board; with note — add a note (for a teammate or the lead).",
            ),
            toolSchema(
                listOf(),
                "note" to stringProp(tr("Текст заметки для команды (необязательно).", "Note text for the team (optional).")),
                "from" to stringProp(tr("Кто оставил заметку (необязательно).", "Who left the note (optional).")),
            ),
        ) { args ->
            val noteText = args.optString("note").trim()
            val board = readBoard()
            if (noteText.isNotEmpty()) {
                note(board, args.optString("from").trim().ifBlank { "агент" }, noteText)
                board.put("updated", now())
                saveBoard(board)
            }
            if (board.length() == 0) {
                McpResult.text(tr("Доска команды пока пуста: команда ещё не запускалась.", "The team board is empty: no team has run yet."))
            } else {
                val out = StringBuilder()
                out.appendLine("Цель: ${board.str("goal").orEmpty()}")
                out.appendLine("Статус: ${board.str("status").orEmpty()}; проект: ${board.str("root").orEmpty()}")
                val tasks = board.optJSONArray("tasks")
                if (tasks != null) for (i in 0 until tasks.length()) {
                    val t = tasks.optJSONObject(i) ?: continue
                    out.appendLine("• Задача ${t.optInt("id")}: ${t.str("title").orEmpty()} — ${t.str("status").orEmpty()}")
                    val report = t.str("report").orEmpty()
                    if (report.isNotBlank()) out.appendLine("  ${short(report.replace('\n', ' '), 500)}")
                }
                val verdict = board.str("review").orEmpty()
                if (verdict.isNotBlank()) out.appendLine("Ревью: ${short(verdict, 900)}")
                val notes = board.optJSONArray("notes")
                if (notes != null && notes.length() > 0) {
                    out.appendLine("Заметки:")
                    for (i in maxOf(0, notes.length() - 15) until notes.length()) {
                        val n = notes.optJSONObject(i) ?: continue
                        out.appendLine("• ${n.str("from").orEmpty()} [${stampOf(n.optLong("time"))}]: ${n.str("text").orEmpty()}")
                    }
                }
                McpResult.text(out.toString().trim())
            }
        },
    )

    private fun stampOf(time: Long): String =
        if (time <= 0) "" else SimpleDateFormat("HH:mm", Locale.US).format(Date(time))
}
