package com.ras4ek.ras4code

import android.content.Context
import com.ras4ek.ras4code.data.Session
import com.ras4ek.ras4code.data.jsonOf
import com.ras4ek.ras4code.data.objects
import com.ras4ek.ras4code.data.str
import com.ras4ek.ras4code.engine.ShellResult
import com.ras4ek.ras4code.mcp.McpResult
import com.ras4ek.ras4code.mcp.McpTool
import com.ras4ek.ras4code.mcp.intProp
import com.ras4ek.ras4code.mcp.stringProp
import com.ras4ek.ras4code.mcp.toolSchema
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.File

/**
 * "Build until green": run a build/test in the project's sandbox, feed errors to a
 * dedicated fixer session, and repeat until the command exits successfully or the
 * round limit is reached. The lead chat gets a short report at the end.
 */
class BuildTools(private val context: Context) {
    private fun shortOutput(output: String, max: Int = 7000): String {
        val clean = output.trim()
        if (clean.length <= max) return clean.ifEmpty { "[нет вывода]" }
        return "…[начало скрыто]…\n" + clean.takeLast(max)
    }

    private suspend fun messages(brain: Brain, sessionId: String): List<JSONObject> =
        brain.api.get("/api/session/$sessionId/message?limit=200").optJSONArray("data").objects()

    private suspend fun isBusy(brain: Brain, sessionId: String): Boolean {
        val list = brain.api.get("/api/session").optJSONArray("data").objects()
        val raw = list.firstOrNull { it.str("id") == sessionId } ?: return false
        return Session.from(raw).busy
    }

    private fun latestText(list: List<JSONObject>): String {
        val userIndex = list.indexOfFirst { it.str("type") == "user" }
        val slice = if (userIndex >= 0) list.subList(0, userIndex) else list
        val texts = ArrayList<String>()
        for (message in slice.asReversed()) {
            if (message.str("type") != "assistant") continue
            val content = message.optJSONArray("content") ?: continue
            for (i in 0 until content.length()) {
                val part = content.optJSONObject(i) ?: continue
                if (part.str("type") == "text") part.str("text")?.trim()?.takeIf { it.isNotEmpty() }?.let { texts.add(it) }
            }
        }
        return texts.joinToString("\n\n").trim()
    }

    private suspend fun createFixer(brain: Brain, root: File): String? {
        val m = brain.currentModel() ?: return null
        val made = brain.api.post(
            "/api/session",
            jsonOf(
                "model" to jsonOf(
                    "id" to m.id,
                    "providerID" to m.provider,
                    "variant" to brain.variantOf(m).ifEmpty { null },
                ),
                "agent" to brain.agentFor(m),
                "location" to jsonOf("directory" to root.absolutePath),
            ),
        ).getJSONObject("data")
        val id = made.getString("id")
        runCatching { brain.api.call("PATCH", "/api/session/$id", jsonOf("title" to "Стройка до зелёного")) }
        return id
    }

    private suspend fun askFixer(brain: Brain, sessionId: String, prompt: String, timeoutMs: Long): String {
        val before = messages(brain, sessionId).firstOrNull()?.takeIf { it.str("type") == "idle" }?.str("id")
        brain.api.post("/api/session/$sessionId/prompt", jsonOf("text" to prompt))
        val deadline = System.currentTimeMillis() + timeoutMs.coerceIn(30_000L, 1_800_000L)
        while (System.currentTimeMillis() < deadline) {
            delay(1500)
            val list = runCatching { messages(brain, sessionId) }.getOrNull() ?: continue
            val newest = list.firstOrNull()
            if (newest?.str("type") == "idle" && newest.str("id") != before && !isBusy(brain, sessionId)) {
                val err = newest.optJSONObject("error")?.let { it.str("message") ?: it.str("type") }
                val text = latestText(list)
                return if (err != null) "Ошибка агента: $err\n$text" else text
            }
        }
        runCatching { brain.api.post("/api/session/$sessionId/interrupt") }
        return "[таймаут ожидания исправления]"
    }

    private suspend fun loop(
        brain: Brain,
        commandArg: String,
        maxRounds: Int,
        timeoutSec: Int,
        fixTimeoutSec: Int,
    ): String {
        if (!brain.ready) return "opencode ещё не запущен."
        val root = (brain.session()?.directory?.takeIf { it.isNotBlank() }?.let { File(it) }
            ?: brain.folder()).let { if (it.isDirectory) it else brain.folder() }
        val command = commandArg.trim().ifEmpty {
            brain.detectCheckCommand(root) ?: return "Не понял, какую проверку запускать. Укажите command вручную (например, npm test или sh ./gradlew test)."
        }
        val rounds = maxRounds.coerceIn(1, 6)
        val buildTimeout = timeoutSec.coerceIn(10, 3600).toLong() * 1000L
        val fixTimeout = fixTimeoutSec.coerceIn(30, 1800).toLong() * 1000L
        var fixerId: String? = null
        val log = StringBuilder()
        var finalCode = -1
        var finalOutput = ""
        try {
            for (round in 1..rounds) {
                val result: ShellResult = brain.runCheck(command, root, buildTimeout)
                finalCode = result.code
                finalOutput = result.output
                val status = if (result.code == 0) "ЗЕЛЕНО" else "КРАСНО (код ${result.code})"
                log.appendLine("Раунд $round: $status")
                if (result.code == 0) {
                    val report = buildString {
                        appendLine("Стройка до зелёного завершена успешно за $round раунд(а/ов).")
                        appendLine("Проект: ${root.absolutePath}")
                        appendLine("Команда: $command")
                        appendLine()
                        appendLine("Итог проверки (код 0):")
                        appendLine(shortOutput(finalOutput, 2500))
                        if (log.isNotBlank()) {
                            appendLine()
                            appendLine(log.toString().trim())
                        }
                    }.trim()
                    return report
                }
                if (round == rounds) break
                if (fixerId == null) {
                    fixerId = createFixer(brain, root)
                    if (fixerId == null) {
                        log.appendLine("Нет выбранной модели для исправлений.")
                        break
                    }
                }
                val fixPrompt = """
                    Ты — исполнитель режима «Стройка до зелёного» в NedoCode.
                    Проект: ${root.absolutePath}
                    Нужно сделать так, чтобы команда проверки завершалась с кодом 0:
                    $command

                    Раунд $round из $rounds. Проверка сейчас упала с кодом ${result.code}.
                    Вывод проверки:
                    ${shortOutput(result.output, 6500)}

                    Исправь причину прямо в файлах проекта (используй доступные инструменты). Не задавай вопросы человеку, не вызывай chat_build_green и chat_team_run. После исправлений коротко напиши, что изменил; приложение само перезапустит проверку.
                """.trimIndent()
                val reply = askFixer(brain, fixerId, fixPrompt, fixTimeout)
                log.appendLine("Исправление: ${reply.replace('\n', ' ').take(800)}")
            }
            val report = buildString {
                appendLine("Стройка до зелёного не стала зелёной за $rounds раунд(а/ов).")
                appendLine("Проект: ${root.absolutePath}")
                appendLine("Команда: $command")
                appendLine("Последний код: $finalCode")
                appendLine()
                appendLine("Последний вывод проверки:")
                appendLine(shortOutput(finalOutput, 4500))
                if (log.isNotBlank()) {
                    appendLine()
                    appendLine(log.toString().trim())
                }
            }.trim()
            return report
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            return "Стройка прервалась: ${e.message ?: e}\n${log.toString().trim()}"
        } finally {
            if (fixerId != null) runCatching { brain.api.delete("/api/session/$fixerId") }
            runCatching {
                brain.projectMap.ensure(root, force = true)
                brain.refreshPrompt()
            }
        }
    }

    fun definitions(brain: Brain): List<McpTool> = listOf(
        McpTool(
            "build_check",
            tr(
                "Один раз запустить сборку/тесты/проверку в папке проекта (в Alpine, если она включена) и вернуть код выхода и вывод. Команду можно не указывать — приложение попробует угадать по типу проекта.",
                "Run a build/test/check once in the project folder (in Alpine when enabled) and return the exit code and output. The command is optional — the app tries to detect it from the project type.",
            ),
            toolSchema(
                listOf(),
                "command" to stringProp(tr("Команда проверки, например npm test или sh ./gradlew test. Если пусто — автоопределение.", "Check command, e.g. npm test or sh ./gradlew test. Empty means auto-detect.")),
                "timeout_sec" to intProp(tr("Лимит в секундах, по умолчанию 600.", "Timeout in seconds, default 600.")),
            ),
        ) { args ->
            val commandArg = args.optString("command").trim()
            val timeout = args.optInt("timeout_sec", 600).coerceIn(10, 3600).toLong() * 1000L
            try {
                val text = runBlocking(Dispatchers.IO) {
                    if (!brain.ready) return@runBlocking "opencode ещё не запущен."
                    val root = (brain.session()?.directory?.takeIf { it.isNotBlank() }?.let { File(it) }
                        ?: brain.folder()).let { if (it.isDirectory) it else brain.folder() }
                    val command = commandArg.ifEmpty {
                        brain.detectCheckCommand(root) ?: return@runBlocking "Не удалось определить команду проверки — укажите command."
                    }
                    val result = brain.runCheck(command, root, timeout)
                    val status = if (result.code == 0) "ЗЕЛЕНО" else "КРАСНО (код ${result.code})"
                    buildString {
                        appendLine("Проверка: $command")
                        appendLine("Результат: $status")
                        appendLine("Проект: ${root.absolutePath}")
                        appendLine()
                        appendLine(shortOutput(result.output, 6500))
                    }.trim()
                }
                McpResult.text(text, text.startsWith("КРАСНО") || text.startsWith("Не "))
            } catch (e: Throwable) {
                McpResult.text(e.message ?: e.toString(), true)
            }
        },

        McpTool(
            "build_green",
            tr(
                "Режим «Стройка до зелёного»: запускает сборку/тесты в Alpine (или в shell), при ошибке передаёт вывод отдельному агенту-исполнителю, тот правит проект, затем проверка повторяется — до зелёного результата или лимита раундов. В конце возвращает короткий отчёт. Используй, когда человек просит «строй до зелёного» или нужно довести сборку/тесты до успеха.",
                "Build-until-green mode: runs the build/tests in Alpine (or the shell), sends failures to a dedicated fixer agent that edits the project, then reruns the check until it passes or the round limit is reached. Returns a short report. Use when the person asks to build until green or a build/test must be made to pass.",
            ),
            toolSchema(
                listOf(),
                "command" to stringProp(tr("Команда проверки; если пусто — автоопределение (npm test, gradlew, pytest, go test, cargo test и т.п.).", "Check command; empty means auto-detect (npm test, gradlew, pytest, go test, cargo test, etc.).")),
                "max_rounds" to intProp(tr("Сколько раундов проверки делать, по умолчанию 3, максимум 6.", "How many check rounds, default 3, max 6.")),
                "timeout_sec" to intProp(tr("Лимит одной проверки в секундах, по умолчанию 600.", "Per-check timeout in seconds, default 600.")),
                "fix_timeout_sec" to intProp(tr("Лимит ожидания исправления агентом в секундах, по умолчанию 600.", "Timeout for the fixer agent in seconds, default 600.")),
            ),
        ) { args ->
            val command = args.optString("command").trim()
            val rounds = args.optInt("max_rounds", 3)
            val timeout = args.optInt("timeout_sec", 600)
            val fixTimeout = args.optInt("fix_timeout_sec", 600)
            try {
                val text = runBlocking(Dispatchers.IO) { loop(brain, command, rounds, timeout, fixTimeout) }
                McpResult.text(text, false)
            } catch (e: Throwable) {
                McpResult.text(e.message ?: e.toString(), true)
            }
        },
    )
}
