package com.ras4ek.ras4code

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ras4ek.ras4code.data.Ask
import com.ras4ek.ras4code.data.ChatFile
import com.ras4ek.ras4code.data.Integration
import com.ras4ek.ras4code.data.Margy
import com.ras4ek.ras4code.data.MargyMe
import com.ras4ek.ras4code.data.Message
import com.ras4ek.ras4code.data.Model
import com.ras4ek.ras4code.data.Part
import com.ras4ek.ras4code.data.Prefs
import com.ras4ek.ras4code.data.Session
import com.ras4ek.ras4code.data.jsonOf
import com.ras4ek.ras4code.data.objects
import com.ras4ek.ras4code.data.str
import com.ras4ek.ras4code.data.strings
import com.ras4ek.ras4code.engine.Api
import com.ras4ek.ras4code.engine.ApiError
import com.ras4ek.ras4code.engine.ClaudeCode
import com.ras4ek.ras4code.engine.Engine
import com.ras4ek.ras4code.engine.EngineService
import com.ras4ek.ras4code.engine.Linux
import com.ras4ek.ras4code.engine.Local
import com.ras4ek.ras4code.engine.ShellResult
import com.ras4ek.ras4code.phone.PhoneControl
import com.ras4ek.ras4code.phone.PhoneHud
import com.ras4ek.ras4code.phone.PhoneService
import com.ras4ek.ras4code.phone.PhoneTools
import com.ras4ek.ras4code.update.UpdateInfo
import com.ras4ek.ras4code.update.UpdateInstaller
import com.ras4ek.ras4code.update.UpdateScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * NedoCode's brain: the one place that talks to opencode, keeps the phone-friendly state
 * (chats, pins, drafts, unread marks, wallpapers) and connects the optional pieces around it.
 */
class Brain(app: Application) : AndroidViewModel(app) {
    private val ctx: Application get() = getApplication()

    // ---- engines and side services ----

    val engine: Engine = (app as Ras4App).engine
    val api = Api(engine)
    val claude = ClaudeCode(app, engine)
    val margy = Margy(app)
    val linux = Linux(app, engine)
    val local = Local(app)
    val phoneTools = PhoneTools()
    val projectMap = ProjectMap(app)

    /** The Margy Store profile, when signed in. */
    var margyMe by mutableStateOf<MargyMe?>(null)

    /** Whether the accessibility service is connected; refreshed when the app comes back. */
    var phoneConnected by mutableStateOf(PhoneService.connected())
        private set

    /** What went wrong starting the models on the phone, if anything. */
    var localError by mutableStateOf<String?>(null)
        private set

    val linuxActive: Boolean get() = prefs.linux && linux.installed

    // ---- what the screens show ----

    /** null while starting, "" when ready, else what went wrong. */
    var engineError by mutableStateOf<String?>(null)
        private set
    val ready: Boolean get() = engineError == ""

    var prefs by mutableStateOf(Prefs.load(app))
        private set
    var integrations by mutableStateOf<List<Integration>>(emptyList())
        private set
    var models by mutableStateOf<List<Model>>(emptyList())
        private set
    var defaultModel by mutableStateOf<String?>(null)
        private set
    val sessions = mutableStateListOf<Session>()
    var open by mutableStateOf<String?>(null)
        private set
    var messages by mutableStateOf<List<Message>>(emptyList())
        private set
    val busy = mutableStateMapOf<String, Boolean>()
    /** Chats whose answer finished while the person was looking at another one. */
    val unread = mutableStateListOf<String>()
    var asks by mutableStateOf<List<Ask>>(emptyList())
        private set
    var forms by mutableStateOf<List<JSONObject>>(emptyList())
        private set

    /** Errors from actions (sending, connecting), shown once. */
    var notice by mutableStateOf<String?>(null)

    /** A question the AI asked with chat_ask, waiting for the person to tap an option. */
    class PendingQuestion(val question: String, val options: List<String>)
    var pendingQuestion by mutableStateOf<PendingQuestion?>(null)
        private set
    private var questionReply: CompletableDeferred<String?>? = null

    /** Shows a question dialog and waits for the answer; null means cancelled or timed out. */
    suspend fun askPerson(question: String, options: List<String>, timeoutSec: Long): String? {
        val reply = CompletableDeferred<String?>()
        withContext(Dispatchers.Main) {
            questionReply?.complete(null)
            questionReply = reply
            pendingQuestion = PendingQuestion(question.trim(), options)
        }
        return try {
            withTimeoutOrNull(timeoutSec.coerceIn(5, 600) * 1000L) { reply.await() }
        } finally {
            withContext(Dispatchers.Main) {
                if (questionReply === reply) {
                    questionReply = null
                    pendingQuestion = null
                }
            }
        }
    }

    fun answerQuestion(answer: String?) {
        pendingQuestion = null
        questionReply?.complete(answer?.trim()?.takeIf { it.isNotEmpty() })
    }

    val screens = mutableStateListOf<String>()
    var shared by mutableStateOf<Pair<String, List<String>>?>(null)

    // ---- persistence helpers ----

    private val prefsWrites = Channel<Prefs>(Channel.CONFLATED)

    // Drafts: unsent words and attachments per chat, so a phone call or an app switch never eats them.
    private data class SavedDraft(val text: String, val files: List<String>)
    private val draftCache = HashMap<String, SavedDraft>()
    private val draftFile get() = File(ctx.filesDir, "drafts.json")
    private var draftWriteJob: Job? = null

    // ---- streaming state ----

    private data class StreamKey(val message: String, val reasoning: Boolean, val ordinal: Int)
    private data class StreamPiece(val order: Int, val text: String)
    private val live = mutableStateMapOf<StreamKey, StreamPiece>()
    private var liveOrder = 0
    private var messageReload: Job? = null
    private var sessionReload: Job? = null
    private var eventStreamJob: Job? = null
    private var mapRefreshJob: Job? = null

    init {
        draftCache.putAll(readDrafts())
        prefsWrites.trySend(prefs)

        (app as Ras4App).builtin.bind(this)
        engine.extraEnv = { claude.env() + linux.env(prefs.linux) + mapOf("OPENCODE_CONFIG_CONTENT" to builtIn()) }
        engine.beforeStart = {
            claude.writeResolv()
            linux.writeResolv(claude.dns())
            writePrompt()
        }

        viewModelScope.launch(Dispatchers.IO) {
            for (snapshot in prefsWrites) runCatching { Prefs.save(ctx, snapshot) }
        }
        viewModelScope.launch { boot() }
        viewModelScope.launch(Dispatchers.IO) { runCatching { maybeAutoBackup() } }
        viewModelScope.launch {
            runCatching { margyMe = margy.me() }
            syncSoon(1500)
        }
    }

    // ---- drafts ----

    private fun draftKey(id: String?) = id ?: "__new__"

    fun draftText(id: String?): String = draftCache[draftKey(id)]?.text.orEmpty()

    fun draftFiles(id: String?): List<String> = draftCache[draftKey(id)]?.files.orEmpty().filter { File(it).isFile }

    fun saveDraft(id: String?, text: String, files: List<String>) {
        val key = draftKey(id)
        val cleanFiles = files.filter { it.isNotBlank() }.distinct()
        val old = draftCache[key]
        if (text.isBlank() && cleanFiles.isEmpty()) {
            if (old == null) return
            draftCache.remove(key)
        } else {
            if (old != null && old.text == text && old.files == cleanFiles) return
            draftCache[key] = SavedDraft(text, cleanFiles)
        }
        scheduleDraftWrite()
    }

    fun clearDraft(id: String?) {
        if (draftCache.remove(draftKey(id)) != null) scheduleDraftWrite()
    }

    private fun scheduleDraftWrite() {
        draftWriteJob?.cancel()
        draftWriteJob = viewModelScope.launch {
            delay(250)
            val snapshot = draftsJson().toString()
            withContext(Dispatchers.IO) { runCatching { draftFile.writeText(snapshot) } }
        }
    }

    private fun draftsJson(): JSONObject {
        val out = JSONObject()
        for ((key, draft) in draftCache) {
            out.put(key, jsonOf("text" to draft.text, "files" to JSONArray(draft.files)))
        }
        return out
    }

    private fun readDrafts(): Map<String, SavedDraft> {
        val out = LinkedHashMap<String, SavedDraft>()
        val raw = runCatching { if (draftFile.isFile) draftFile.readText() else "" }.getOrDefault("")
        if (raw.isBlank()) return out
        runCatching {
            val root = JSONObject(raw)
            val keys = root.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val obj = root.optJSONObject(key) ?: continue
                val text = obj.str("text").orEmpty()
                val files = obj.optJSONArray("files").strings()
                if (text.isNotBlank() || files.isNotEmpty()) out[key] = SavedDraft(text, files)
            }
        }
        return out
    }

    // ---- lifecycle ----

    private suspend fun boot() {
        engineError = if (engine.running) "" else null
        withContext(Dispatchers.IO) { runCatching { (ctx as? Ras4App)?.builtin?.start() } }
        // the local server goes first: opencode is told its address when it starts
        localError = runCatching { local.start(prefs.localContext, 0) }.exceptionOrNull()?.message
        if (!engine.running) {
            try {
                engine.start()
            } catch (e: Exception) {
                engineError = e.message ?: e.toString()
                return
            }
        }
        engineError = ""
        EngineService.start(ctx)
        refreshAll()
        restoreLastChat()
        eventStreamJob?.cancel()
        eventStreamJob = viewModelScope.launch { listen() }
        syncSoon(1000)
    }

    /** After the app comes back, reopen the chat that was on screen so a running answer is visible again. */
    private fun restoreLastChat() {
        val last = prefs.lastSession
        if (open == null && last.isNotBlank() && sessions.any { it.id == last }) openSession(last)
    }

    fun restart() {
        eventStreamJob?.cancel()
        engine.stop()
        local.stop()
        viewModelScope.launch { boot() }
    }

    /** Re-read the state of the accessibility service after returning to the app. */
    fun refreshRuntime() {
        phoneConnected = PhoneService.connected()
    }

    fun setPhoneControl(on: Boolean) {
        if (prefs.phoneControl == on) return
        update { it.copy(phoneControl = on) }
        if (!on) PhoneControl.revoke()
        restart()
    }

    /** The person pressed "take control back" while the agent had the phone. */
    fun revokePhoneControl() {
        PhoneControl.revoke()
        phoneConnected = PhoneService.connected()
    }

    override fun onCleared() {
        eventStreamJob?.cancel()
        draftWriteJob?.cancel()
        if (draftCache.isNotEmpty()) runCatching { draftFile.writeText(draftsJson().toString()) }
        if (busy.values.any { it }) {
            // keep the engine and the foreground service alive so the running answer finishes with the screen off
            EngineService.setBusy(ctx, true)
        } else {
            engine.stop()
            local.stop()
            EngineService.stop(ctx)
            (ctx as? Ras4App)?.builtin?.stop()
        }
        super.onCleared()
    }

    // ---- Margy profile and chat sync ----

    suspend fun margySignIn(google: Boolean, open: (String) -> Unit) {
        margyMe = if (google) margy.google(open) else margy.telegram(open)
        syncSoon(500)
    }

    suspend fun margyEdit(display: String? = null, nick: String? = null, bio: String? = null, dmOpen: Boolean? = null) {
        margyMe = margy.edit(display, nick, bio, dmOpen)
    }

    suspend fun margyAvatar(uri: Uri) {
        val path = importPicture(uri) ?: error(tr("Не удалось прочитать картинку", "Couldn't read the picture"))
        val bytes = withContext(Dispatchers.IO) {
            runCatching { File(path).readBytes() }.getOrElse { error(tr("Не удалось прочитать картинку", "Couldn't read the picture")) }
        }
        withContext(Dispatchers.IO) { runCatching { File(path).parentFile?.deleteRecursively() } }
        margy.setAvatar(bytes, "image/jpeg")
        margyMe = margy.me()
    }

    suspend fun margyUnlink(what: String) {
        margy.unlink(what)
        margyMe = margy.me()
    }

    fun margySignOut() = viewModelScope.launch {
        margy.signOut()
        margyMe = null
    }

    var syncing by mutableStateOf(false)
        private set
    var syncError by mutableStateOf<String?>(null)
        private set
    private var syncJob: Job? = null
    private val syncFile get() = File(ctx.filesDir, "sync.json")

    /** What each chat looked like at the last sync, here and on the server: chat id to (local, remote) update times. */
    private fun syncState(): MutableMap<String, Pair<Long, Long>> = runCatching {
        val raw = JSONObject(syncFile.readText())
        val out = LinkedHashMap<String, Pair<Long, Long>>()
        val keys = raw.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val pair = raw.optJSONArray(key) ?: continue
            if (pair.length() >= 2) out[key] = pair.getLong(0) to pair.getLong(1)
        }
        out
    }.getOrDefault(LinkedHashMap<String, Pair<Long, Long>>())

    private fun saveSyncState(state: Map<String, Pair<Long, Long>>) {
        runCatching {
            val out = JSONObject()
            for ((key, pair) in state) out.put(key, JSONArray().put(pair.first).put(pair.second))
            syncFile.writeText(out.toString())
        }
    }

    fun syncSoon(delayMs: Long = 4000) {
        if (!prefs.sync || margyMe == null) return
        syncJob?.cancel()
        syncJob = viewModelScope.launch {
            delay(delayMs)
            syncNow()
        }
    }

    /**
     * Two-way, by update times: what changed here goes up, what changed elsewhere comes down
     * (opencode's own export and import), and a chat deleted on one side goes on the other.
     */
    suspend fun syncNow() {
        if (!prefs.sync || margyMe == null || !ready || syncing) return
        syncing = true
        syncError = null
        try {
            loadSessions()
            val state = syncState()
            val remote = margy.chats().associateBy { it.id }
            val local = sessions.toList().associateBy { it.id }
            for ((id, s) in local) {
                if (busy[id] == true) continue
                val was = state[id]
                val r = remote[id]
                val changedHere = was == null || s.updated > was.first
                val changedThere = r != null && (was == null || r.updated > was.second)
                when {
                    r == null && was != null -> {
                        api.delete("/api/session/$id")
                        state.remove(id)
                    }
                    r != null && changedThere && (!changedHere || r.updated > s.updated) -> {
                        val pulled = pull(id)
                        if (pulled != null) state[id] = pulled to r.updated
                    }
                    changedHere -> {
                        val data = api.get("/api/experimental/session/$id/export").getJSONObject("data")
                        margy.putChat(id, s.title, s.updated, data.toString().toByteArray())
                        state[id] = s.updated to s.updated
                    }
                }
            }
            for ((id, r) in remote) {
                if (id in local) continue
                if (id in state) {
                    margy.deleteChat(id)
                    state.remove(id)
                    continue
                }
                val pulled = pull(id)
                if (pulled != null) state[id] = pulled to r.updated
            }
            saveSyncState(state)
            loadSessions()
            open?.let { loadMessages(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            syncError = e.message ?: e.toString()
        } finally {
            syncing = false
        }
    }

    /** Brings one chat down from the server in place of the local one; returns its new local update time. */
    private suspend fun pull(id: String): Long? {
        val o = JSONObject(margy.getChat(id).toString(Charsets.UTF_8)).let { it.optJSONObject("data") ?: it }
        runCatching { api.delete("/api/session/$id") }
        val made = api.post("/api/experimental/session/import", jsonOf(
            "info" to o.getJSONObject("info"),
            "messages" to o.getJSONArray("messages"),
            "location" to jsonOf("directory" to folder().absolutePath),
        ))
        return made.optJSONObject("data")?.optJSONObject("time")?.optLong("updated")
    }

    // ---- loading opencode's state ----

    private suspend fun guard(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            notice = e.message ?: e.toString()
        }
    }

    suspend fun refreshAll() {
        guard { loadProviders() }
        guard { loadSessions() }
        guard { loadAsks() }
    }

    suspend fun loadProviders() {
        integrations = api.get("/api/integration").optJSONArray("data").objects().map { Integration.from(it) }
            .sortedBy { it.name.lowercase() }
        models = api.get("/api/model").optJSONArray("data").objects().map { Model.from(it) }
            .sortedWith(compareBy<Model> { it.provider }.thenByDescending { it.released })
        defaultModel = runCatching { api.get("/api/model/default").optJSONObject("data") }.getOrNull()
            ?.let { "${it.str("providerID")}/${it.str("id")}" }
    }

    private suspend fun loadSessions() {
        val list = api.get("/api/session").optJSONArray("data").objects()
            .filter { it.str("parentID") == null }
            .map { Session.from(it) }
            .sortedByDescending { it.updated }
        sessions.clear()
        sessions.addAll(list)
        val known = list.map { it.id }.toSet()
        for (id in busy.keys.filter { it !in known }) busy.remove(id)
        for (s in list) busy[s.id] = s.busy
        for (id in unread.filter { it !in known }) unread.remove(id)
        updateService()
        publishPhoneHud()
    }

    private suspend fun loadMessages(id: String) {
        val raw = api.get("/api/session/$id/message?limit=200").optJSONArray("data").objects()
        val list = withContext(Dispatchers.IO) { raw.mapNotNull { Message.from(it, ::attachment) }.reversed() }
        if (open == id) {
            messages = list
            publishPhoneHud()
        }
    }

    /** The file itself when it is still on the phone, else its bytes from opencode written to the cache once. */
    private fun attachment(message: String, index: Int, f: JSONObject): ChatFile? {
        val sourceName = f.str("name")?.takeIf { it.isNotBlank() } ?: "file"
        val mime = f.str("mime")?.takeIf { it.isNotBlank() } ?: ChatFile.mimeOf(sourceName)
        val src = f.optJSONObject("source")?.str("uri")?.takeIf { it.startsWith("file://") }?.removePrefix("file://")
        if (src != null) {
            val existing = File(src)
            if (existing.isFile) return ChatFile(existing.absolutePath, sourceName, mime, existing.length())
        }
        val data = f.str("data") ?: return null
        val out = File(ctx.cacheDir, "attachments/$message/$index/${safeName(sourceName)}")
        if (!out.isFile) runCatching {
            out.parentFile?.mkdirs()
            out.writeBytes(Base64.decode(data, Base64.DEFAULT))
        }
        return if (out.isFile) ChatFile(out.absolutePath, sourceName, mime, out.length()) else null
    }

    private suspend fun loadAsks() {
        asks = api.get("/api/permission/request").optJSONArray("data").objects().map { Ask.from(it) }
        val id = open
        forms = if (id == null) emptyList() else runCatching {
            api.get("/api/session/$id/form").optJSONArray("data").objects()
        }.getOrDefault(emptyList())
    }

    private fun reloadMessagesSoon(settled: Boolean = false) {
        val id = open ?: return
        messageReload?.cancel()
        messageReload = viewModelScope.launch {
            delay(140)
            guard { loadMessages(id) }
            // once a turn is over the stored messages hold everything that streamed
            if (settled && open == id && busy[id] != true) {
                live.clear()
                liveOrder = 0
                publishPhoneHud()
            }
        }
    }

    private fun reloadSessionsSoon() {
        sessionReload?.cancel()
        sessionReload = viewModelScope.launch {
            delay(300)
            guard { loadSessions() }
        }
    }

    // ---- opencode events ----

    /** opencode's event stream: reconnects by itself after a drop, and restarts a dead engine. */
    private suspend fun listen() {
        while (true) {
            try {
                api.events { e -> viewModelScope.launch { onEvent(e) } }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
            delay(1000)
            if (!engine.running) {
                engineError = tr("Переподключаюсь к opencode…", "Reconnecting to opencode…")
                val restarted = runCatching { engine.start() }.isSuccess
                if (!restarted) {
                    engineError = tr("opencode остановился", "opencode stopped") + "\n" + engine.log.readText().takeLast(1200)
                    delay(3000)
                    continue
                }
                engineError = ""
                refreshAll()
                restoreLastChat()
            } else {
                guard { loadSessions() }
                guard { loadAsks() }
            }
            reloadMessagesSoon()
        }
    }

    private fun onEvent(e: JSONObject) {
        val type = e.str("type") ?: return
        val data = e.optJSONObject("data") ?: JSONObject()
        val sid = data.str("sessionID")
        when {
            type == "session.text.delta" || type == "session.reasoning.delta" -> {
                if (sid != open) return
                val messageId = data.str("assistantMessageID") ?: return
                val delta = data.str("delta") ?: return
                val key = StreamKey(messageId, type == "session.reasoning.delta", data.optInt("ordinal"))
                val old = live[key]
                if (old == null) live[key] = StreamPiece(liveOrder++, delta)
                else live[key] = old.copy(text = old.text + delta)
                publishPhoneHud()
                return
            }
            type == "session.execution.started" && sid != null -> {
                busy[sid] = true
                updateService()
                publishPhoneHud()
            }
            type.startsWith("session.execution.") && sid != null -> {
                busy[sid] = false
                if (sid != open && sid !in unread) unread.add(sid)
                syncSoon()
                updateService()
                publishPhoneHud()
                reloadSessionsSoon()
                refreshMapSoon()
                if (sid == open) {
                    reloadMessagesSoon(settled = true)
                    return
                }
            }
            type == "session.created" || type == "session.renamed" || type == "session.deleted" ||
                type == "session.model.selected" -> reloadSessionsSoon()
            type.startsWith("permission.") || type.startsWith("form.") || type.startsWith("session.form") -> {
                viewModelScope.launch { guard { loadAsks() } }
            }
            type.startsWith("integration.") || type.startsWith("credential.") || type.startsWith("config.") ||
                type.startsWith("provider.") || type.startsWith("model.") || type.startsWith("catalog.") -> {
                viewModelScope.launch { guard { loadProviders() } }
            }
        }
        if (sid != null && sid == open && type.startsWith("session.")) reloadMessagesSoon()
    }

    private fun updateService() {
        EngineService.setBusy(ctx, busy.values.any { it })
    }

    /** The open chat's messages with whatever is still streaming laid over them. */
    fun shown(): List<Message> {
        if (live.isEmpty()) return messages
        val byMessage = HashMap<String, MutableList<Pair<StreamKey, StreamPiece>>>()
        for ((key, piece) in live) byMessage.getOrPut(key.message) { mutableListOf() }.add(key to piece)
        fun part(key: StreamKey, text: String): Part =
            if (key.reasoning) Part.Reasoning(text, 0) else Part.Text(text)
        val out = messages.map { m ->
            val pieces = byMessage[m.id] ?: return@map m
            val parts = m.parts.toMutableList()
            for ((key, piece) in pieces.sortedBy { it.second.order }) {
                // the ordinal-th stored part of the same kind, if opencode has kept it already
                val matching = parts.withIndex().filter { (_, p) -> if (key.reasoning) p is Part.Reasoning else p is Part.Text }
                val stored = matching.getOrNull(key.ordinal)
                if (stored == null) {
                    parts += part(key, piece.text)
                } else {
                    val oldText = when (val p = stored.value) {
                        is Part.Text -> p.text
                        is Part.Reasoning -> p.text
                        else -> ""
                    }
                    if (oldText.length < piece.text.length) parts[stored.index] = part(key, piece.text)
                }
            }
            Message(
                m.id, m.role, text = m.text, files = m.files, parts = parts, model = m.model,
                error = m.error, outcome = m.outcome, tokensIn = m.tokensIn, tokensOut = m.tokensOut, done = m.done,
            )
        }.toMutableList()
        for ((id, pieces) in byMessage) if (out.none { it.id == id }) {
            out += Message(
                id, "assistant",
                parts = pieces.sortedBy { it.second.order }.map { part(it.first, it.second.text) },
                done = false,
            )
        }
        return out
    }

    /** Mirrors the latest agent reasoning and message into the phone-control HUD. */
    private fun publishPhoneHud() {
        val last = shown().lastOrNull { it.role == "assistant" }
        var reasoning = ""
        var reasoningMs = 0L
        var message = ""
        if (last != null) {
            val thought = last.parts.filterIsInstance<Part.Reasoning>().lastOrNull { it.text.isNotBlank() }
            if (thought != null) {
                reasoning = thought.text.trim()
                reasoningMs = thought.ms
            }
            message = last.parts.filterIsInstance<Part.Text>().joinToString("\n") { it.text }.trim()
            if (message.isEmpty()) message = last.text.trim()
        }
        val active = open?.let { busy[it] == true } ?: busy.values.any { it }
        PhoneHud.update(reasoning, reasoningMs, message, active)
    }

    // ---- models ----

    fun model(ref: String?) = models.firstOrNull { it.ref == ref }

    fun providerName(id: String) = if (id == Local.PROVIDER) tr("На телефоне", "On the phone")
        else integrations.firstOrNull { it.id == id }?.name ?: id

    fun session(id: String? = open) = sessions.firstOrNull { it.id == id }

    fun currentModel(): Model? = model(session()?.model) ?: model(prefs.model) ?: model(defaultModel) ?: models.firstOrNull()

    fun variantOf(m: Model) = prefs.variants[m.ref]?.takeIf { it in m.variants } ?: ""

    fun update(change: (Prefs) -> Prefs) {
        val next = change(prefs)
        if (next == prefs) return
        prefs = next
        prefsWrites.trySend(next)
    }

    private fun modelRef(m: Model) = jsonOf(
        "id" to m.id,
        "providerID" to m.provider,
        "variant" to variantOf(m).ifEmpty { null },
    )

    fun pick(m: Model) {
        update { it.copy(model = m.ref, recent = (listOf(m.ref) + it.recent.filter { r -> r != m.ref }).take(8)) }
        val id = open ?: return
        viewModelScope.launch { guard { api.post("/api/session/$id/model", jsonOf("model" to modelRef(m))); loadSessions() } }
    }

    fun setVariant(m: Model, v: String) {
        update { it.copy(variants = if (v.isEmpty()) it.variants - m.ref else it.variants + (m.ref to v)) }
        val id = open ?: return
        if (session()?.model == m.ref) viewModelScope.launch { guard { api.post("/api/session/$id/model", jsonOf("model" to modelRef(m))) } }
    }

    fun isLocal(m: Model) = m.provider == Local.PROVIDER

    /** opencode's own agent with tools, or the plain chat for models on the phone unless asked otherwise. */
    fun agentFor(m: Model) = if (isLocal(m) && !prefs.localTools) "chat" else "build"

    fun setLocalTools(on: Boolean) {
        update { it.copy(localTools = on) }
        val id = open ?: return
        val m = currentModel() ?: return
        viewModelScope.launch { guard { api.post("/api/session/$id/agent", jsonOf("agent" to agentFor(m))); loadSessions() } }
    }

    fun favourite(m: Model) = update {
        it.copy(favourites = if (m.ref in it.favourites) it.favourites - m.ref else it.favourites + m.ref)
    }

    // ---- chats ----

    fun openSession(id: String?) {
        open = id
        if (id != null) unread.remove(id)
        update { it.copy(lastSession = id.orEmpty()) }
        messages = emptyList()
        live.clear()
        liveOrder = 0
        publishPhoneHud()
        if (id != null) {
            viewModelScope.launch {
                guard { loadMessages(id) }
                guard { loadAsks() }
            }
        } else {
            viewModelScope.launch { guard { loadAsks() } }
        }
    }

    fun rename(s: Session, title: String) = viewModelScope.launch {
        guard { api.call("PATCH", "/api/session/${s.id}", jsonOf("title" to title.trim())); loadSessions() }
    }

    fun togglePin(id: String) = update {
        it.copy(pinned = if (id in it.pinned) it.pinned - id else it.pinned + id)
    }

    /** Pins or unpins one message inside a chat. */
    fun toggleMessagePin(session: String, message: String) = update { p ->
        val current = p.pinnedMessages[session].orEmpty()
        val next = if (message in current) current - message else (current + message).takeLast(50)
        val map = p.pinnedMessages.toMutableMap()
        if (next.isEmpty()) map.remove(session) else map[session] = next
        p.copy(pinnedMessages = map)
    }

    fun delete(s: Session) = viewModelScope.launch {
        guard {
            api.delete("/api/session/${s.id}")
            if (s.id in prefs.pinned || s.id in prefs.pinnedMessages) update {
                it.copy(pinned = it.pinned - s.id, pinnedMessages = it.pinnedMessages - s.id)
            }
            clearDraft(s.id)
            unread.remove(s.id)
            if (prefs.sync && margyMe != null) runCatching {
                margy.deleteChat(s.id)
                saveSyncState(syncState().also { it.remove(s.id) })
            }
            if (open == s.id) openSession(null)
            loadSessions()
        }
    }

    fun send(text: String, files: List<String>) {
        val m = currentModel() ?: return
        viewModelScope.launch {
            guard {
                val mapRoot = session(open)?.directory?.takeIf { it.isNotBlank() }?.let { File(it) } ?: folder()
                runCatching {
                    withContext(Dispatchers.IO) { projectMap.ensure(mapRoot) }
                    refreshPrompt()
                }
                var active = open
                if (active == null) {
                    val created = api.post("/api/session", jsonOf(
                        "model" to modelRef(m),
                        "agent" to agentFor(m),
                        "location" to jsonOf("directory" to folder().absolutePath),
                    )).getJSONObject("data").getString("id")
                    open = created
                    unread.remove(created)
                    update { it.copy(lastSession = created) }
                    messages = emptyList()
                    live.clear()
                    liveOrder = 0
                    publishPhoneHud()
                    active = created
                } else {
                    if (session(active)?.model != m.ref || session(active)?.variant.orEmpty() != variantOf(m)) {
                        api.post("/api/session/$active/model", jsonOf("model" to modelRef(m)))
                    }
                    if (session(active)?.agent != null && session(active)?.agent != agentFor(m)) {
                        runCatching { api.post("/api/session/$active/agent", jsonOf("agent" to agentFor(m))) }
                    }
                }
                val id = active ?: return@guard
                prompt(id, text, files)
                loadSessions()
                loadMessages(id)
            }
        }
    }

    private suspend fun prompt(id: String, text: String, files: List<String>) {
        val list = JSONArray()
        for (p in files) list.put(jsonOf("uri" to "file://$p", "name" to File(p).name))
        busy[id] = true
        publishPhoneHud()
        try {
            api.post("/api/session/$id/prompt", jsonOf("text" to text.trim(), "files" to list.takeIf { it.length() > 0 }))
        } catch (e: Exception) {
            busy[id] = false
            updateService()
            publishPhoneHud()
            throw e
        }
    }

    fun stop() {
        val id = open ?: return
        viewModelScope.launch { guard { api.post("/api/session/$id/interrupt") } }
    }

    /** Rolls the chat back to before a message of the person's, then sends it again, changed or not. */
    fun resend(user: Message, text: String = user.text) {
        val id = open ?: return
        viewModelScope.launch {
            guard {
                api.post("/api/session/$id/revert/stage", jsonOf("messageID" to user.id))
                api.post("/api/session/$id/revert/commit")
                live.clear()
                liveOrder = 0
                publishPhoneHud()
                prompt(id, text, user.files.map { it.path }.filter { File(it).isFile })
                loadMessages(id)
            }
        }
    }

    fun again() {
        val last = messages.lastOrNull { it.user } ?: return
        resend(last)
    }

    fun reply(ask: Ask, decision: String) = viewModelScope.launch {
        guard {
            api.post("/api/session/${ask.session}/permission/${ask.id}/reply", jsonOf("decision" to decision))
            loadAsks()
        }
    }

    fun answer(form: JSONObject, answer: JSONObject) = viewModelScope.launch {
        guard {
            api.post("/api/session/${form.str("sessionID")}/form/${form.str("id")}/reply", jsonOf("answer" to answer))
            loadAsks()
        }
    }

    fun dismiss(form: JSONObject) = viewModelScope.launch {
        guard {
            api.delete("/api/session/${form.str("sessionID")}/form/${form.str("id")}")
            loadAsks()
        }
    }

    // ---- export and import, in opencode's own transfer format ----

    suspend fun exportSession(id: String, to: Uri) {
        val data = api.get("/api/experimental/session/$id/export").getJSONObject("data")
        withContext(Dispatchers.IO) {
            ctx.contentResolver.openOutputStream(to, "wt")?.use { it.write(data.toString(1).toByteArray()) }
                ?: error(tr("Не удалось открыть файл для записи", "Couldn't open the file for writing"))
        }
    }

    fun importSession(from: Uri) = viewModelScope.launch {
        guard {
            val text = withContext(Dispatchers.IO) {
                ctx.contentResolver.openInputStream(from)?.use { it.readBytes().toString(Charsets.UTF_8) }
                    ?: error(tr("Не удалось открыть файл", "Couldn't open the file"))
            }
            val o = JSONObject(text).let { it.optJSONObject("data") ?: it }
            if (!o.has("info") || !o.has("messages")) error(tr("Это не выгрузка диалога opencode", "This isn't an opencode chat export"))
            val body = jsonOf(
                "info" to o.getJSONObject("info"),
                "messages" to o.getJSONArray("messages"),
                "location" to jsonOf("directory" to folder().absolutePath),
            )
            val made = try {
                api.post("/api/experimental/session/import", body)
            } catch (e: ApiError) {
                if (e.code == 409) error(tr("Этот диалог уже есть в приложении", "This chat is already in the app")) else throw e
            }
            loadSessions()
            made.optJSONObject("data")?.str("id")?.let { openSession(it) }
        }
    }

    // ---- providers ----

    suspend fun connectKey(integration: String, key: String) {
        api.post("/api/integration/${Api.enc(integration)}/connect/key", jsonOf("key" to key.trim()))
        loadProviders()
    }

    /** Writes an OpenAI- or Anthropic-compatible provider into opencode.json and reloads opencode. */
    suspend fun saveCustomProvider(id: String, displayName: String, adapter: String, baseUrl: String, apiKey: String, modelsText: String) {
        val clean = id.trim().lowercase().replace(Regex("[^a-z0-9._-]+"), "-").trim('-')
        if (clean.isEmpty()) error(tr("Введите id провайдера (латиницей)", "Enter a provider id (letters and digits)"))
        if (baseUrl.isBlank()) error(tr("Введите адрес API (base URL)", "Enter the API base URL"))
        val c = readConfig()
        val providers = c.optJSONObject("providers") ?: JSONObject().also { c.put("providers", it) }
        val p = providers.optJSONObject(clean) ?: JSONObject()
        p.put("name", displayName.trim().ifBlank { clean })
        p.put("package", adapter)
        val settings = p.optJSONObject("settings") ?: JSONObject().also { p.put("settings", it) }
        settings.put("baseURL", baseUrl.trim().trimEnd('/'))
        if (apiKey.isNotBlank()) settings.put("apiKey", apiKey.trim())
        val models = p.optJSONObject("models") ?: JSONObject().also { p.put("models", it) }
        for (line in modelsText.split('\n', ',')) {
            val mid = line.trim()
            if (mid.isEmpty()) continue
            if (!models.has(mid)) models.put(mid, JSONObject().put("name", mid))
        }
        providers.put(clean, p)
        saveConfig(c.toString(2))
    }

    suspend fun disconnect(integration: String) {
        val creds = api.get("/api/credential").optJSONArray("data").objects().filter { it.str("integrationID") == integration }
        for (c in creds) api.delete("/api/credential/${Api.enc(c.str("id") ?: continue)}")
        loadProviders()
    }

    /** Starts a sign-in through the browser; returns the attempt (url, instructions, mode). */
    suspend fun oauth(integration: String, method: String?): JSONObject =
        api.post("/api/integration/${Api.enc(integration)}/connect/oauth", jsonOf("methodID" to method)).getJSONObject("data")

    suspend fun oauthStatus(integration: String, attempt: String): String =
        api.get("/api/integration/${Api.enc(integration)}/connect/oauth/${Api.enc(attempt)}").optJSONObject("data")?.str("status") ?: "pending"

    suspend fun oauthComplete(integration: String, attempt: String, code: String) {
        api.post("/api/integration/${Api.enc(integration)}/connect/oauth/${Api.enc(attempt)}/complete", jsonOf("code" to code.trim()))
    }

    /** Tells opencode the person chose Claude Code, once `claude auth login` has gone through. */
    suspend fun connectClaude() {
        api.post("/api/integration/${ClaudeCode.ID}/connect/external", jsonOf("methodID" to ClaudeCode.METHOD))
        // opencode asks Claude Code for its models in the background; they come a few seconds later
        repeat(20) {
            loadProviders()
            if (models.any { it.provider == ClaudeCode.ID }) return
            delay(1500)
        }
    }

    /** opencode's own limits: the Go allowance and Console budgets, when signed in to an opencode account. */
    suspend fun opencodeLimits(): JSONObject? = api.get("/api/experimental/usage/limits").optJSONObject("data")

    // ---- skills and MCP servers ----

    val skillsDir get() = File(engine.config, "skills")

    suspend fun skills(): List<JSONObject> = api.get("/api/skill").optJSONArray("data").objects()

    suspend fun mcpServers(): List<JSONObject> = api.get("/api/mcp").optJSONArray("data").objects()

    private fun slug(raw: String) = raw.lowercase().replace(Regex("[^a-z0-9._-]+"), "-").trim('-', '.').ifBlank { "skill" }

    /** A skill from a file: a SKILL.md alone, or a zip with one (and its scripts and references). */
    suspend fun installSkill(uri: Uri, name: String) {
        withContext(Dispatchers.IO) {
            val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error(tr("Не удалось открыть файл", "Couldn't open the file"))
            val isZip = name.endsWith(".zip", true) ||
                (bytes.size > 2 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte())
            if (isZip) {
                val entries = mutableListOf<Pair<String, ByteArray>>()
                ZipInputStream(bytes.inputStream()).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        val path = entry.name.replace('\\', '/')
                        if (!entry.isDirectory && !path.startsWith("/") && ".." !in path.split('/')) {
                            entries += path to zip.readBytes()
                        }
                    }
                }
                val manifest = entries.map { it.first }
                    .filter { it.substringAfterLast('/') == "SKILL.md" }
                    .minByOrNull { it.count { c -> c == '/' } }
                    ?: error(tr("В архиве нет SKILL.md", "There's no SKILL.md in the archive"))
                val root = manifest.substringBeforeLast('/', "")
                val folderName = root.substringAfterLast('/').ifEmpty { name.substringBeforeLast('.').ifEmpty { "skill" } }
                val folder = File(skillsDir, slug(folderName))
                folder.deleteRecursively()
                folder.mkdirs()
                for ((path, data) in entries) {
                    if (root.isNotEmpty() && !path.startsWith("$root/")) continue
                    val relative = if (root.isEmpty()) path else path.removePrefix("$root/")
                    if (relative.isEmpty()) continue
                    val out = File(folder, relative)
                    if (!out.absolutePath.startsWith(folder.absolutePath + File.separator)) continue
                    out.parentFile?.mkdirs()
                    out.writeBytes(data)
                }
            } else {
                val text = bytes.toString(Charsets.UTF_8)
                val title = Regex("(?m)^name:\\s*[\"']?([^\"'\\n]+)").find(text)?.groupValues?.get(1)?.trim()
                    ?: name.substringBeforeLast('.').takeIf { it != "SKILL" && it.isNotBlank() } ?: "skill"
                val folder = File(skillsDir, slug(title))
                folder.mkdirs()
                File(folder, "SKILL.md").writeText(text)
            }
        }
        reload()
    }

    /** Only the skills that live in the app's own skills folder can be removed from here. */
    fun removable(skillPath: String) = File(skillPath).absolutePath.startsWith(skillsDir.absolutePath + "/")

    suspend fun removeSkill(skillPath: String) {
        if (!removable(skillPath)) return
        withContext(Dispatchers.IO) { File(skillPath).parentFile?.deleteRecursively() }
        reload()
    }

    private suspend fun readConfig(): JSONObject = withContext(Dispatchers.IO) {
        val text = configFile.takeIf { it.exists() }?.readText().orEmpty()
        if (text.isBlank()) JSONObject().put("\$schema", "https://opencode.ai/config.json")
        else JSONObject(text.lines().filterNot { it.trimStart().startsWith("//") }.joinToString("\n"))
    }

    suspend fun addMcp(name: String, server: JSONObject) {
        val c = readConfig()
        val mcp = c.optJSONObject("mcp") ?: JSONObject().also { c.put("mcp", it) }
        val servers = mcp.optJSONObject("servers") ?: JSONObject().also { mcp.put("servers", it) }
        servers.put(name, server)
        saveConfig(c.toString(2))
    }

    suspend fun removeMcp(name: String) {
        val c = readConfig()
        c.optJSONObject("mcp")?.optJSONObject("servers")?.remove(name)
        saveConfig(c.toString(2))
    }

    // ---- the app's own instructions ----

    private val promptFile get() = File(engine.home, ".config/ras4code/ras4code.md")

    /** Rebuild the instruction file after the AI's long-term memory or settings changed. */
    fun refreshPrompt() = writePrompt()

    private val memoryFile get() = File(ctx.filesDir, "memory.md")

    /** What the AI remembers about the person, one fact per line. */
    fun memoryText(): String = if (memoryFile.isFile) memoryFile.readText().trim() else ""

    fun clearMemory() {
        runCatching { memoryFile.delete() }
        refreshPrompt()
    }

    /** Full-text search in past chats (up to 60 most recent, newest first). */
    suspend fun searchChats(query: String, limit: Int): String = withContext(Dispatchers.IO) {
        val needle = query.trim()
        if (needle.isEmpty()) return@withContext "Пустой запрос."
        if (!ready) return@withContext "opencode ещё не запущен."
        runCatching { loadSessions() }
        val matches = mutableListOf<String>()
        var scanned = 0
        val started = System.currentTimeMillis()
        val dateFormat = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault())
        for (s in sessions.take(60)) {
            if (matches.size >= limit || System.currentTimeMillis() - started > 12_000) break
            val raw = runCatching {
                api.get("/api/session/${s.id}/message?limit=200").optJSONArray("data").objects()
            }.getOrNull() ?: continue
            scanned++
            for (o in raw) {
                val m = Message.from(o) ?: continue
                val body = buildString {
                    if (m.text.isNotBlank()) append(m.text)
                    for (p in m.parts) {
                        if (p is Part.Text && p.text.isNotBlank()) {
                            if (isNotEmpty()) append('\n')
                            append(p.text)
                        }
                    }
                }
                val at = body.indexOf(needle, ignoreCase = true)
                if (at < 0) continue
                val from = (at - 90).coerceAtLeast(0)
                val to = (at + needle.length + 160).coerceAtMost(body.length)
                val snippet = body.substring(from, to).replace(Regex("\\s+"), " ").trim()
                val who = if (m.user) "человек" else "ИИ"
                val date = if (s.updated > 0) dateFormat.format(Date(s.updated)) else ""
                matches += "• «${s.title.ifBlank { "Без названия" }}»${if (date.isNotEmpty()) " ($date)" else ""}, $who: …$snippet…"
                if (matches.size >= limit) break
            }
        }
        if (matches.isEmpty()) {
            "Ничего не нашлось по запросу «$needle» (проверено чатов: $scanned)."
        } else {
            "Нашёл (${matches.size}):\n" + matches.joinToString("\n")
        }
    }

    // ---- commands, checks and the live project map ----

    /** Runs a command in the project folder: inside Alpine when enabled, otherwise Android's shell. */
    suspend fun runInProject(
        command: String,
        root: File = folder(),
        timeoutMs: Long = 600_000L,
    ): ShellResult = withContext(Dispatchers.IO) {
        val dir = if (root.isDirectory) root else folder()
        val quoted = "'" + dir.absolutePath.replace("'", "'\\''") + "'"
        val script = "cd $quoted 2>/dev/null || exit 97\n$command"
        if (linuxActive) {
            linux.runIn(engine.workspace, script, claude.dns(), timeoutMs)
        } else {
            val pb = ProcessBuilder("/system/bin/sh", "-c", script)
                .directory(dir)
                .redirectErrorStream(true)
            pb.environment().putAll(engine.baseEnv())
            val p = pb.start()
            p.outputStream.close()
            val text = StringBuilder()
            val reader = Thread {
                runCatching {
                    p.inputStream.bufferedReader().use { r ->
                        val buf = CharArray(4096)
                        while (true) {
                            val n = r.read(buf)
                            if (n < 0) break
                            synchronized(text) { text.append(buf, 0, n) }
                        }
                    }
                }
            }
            reader.isDaemon = true
            reader.start()
            val finished = p.waitFor(timeoutMs.coerceAtLeast(1000L), TimeUnit.MILLISECONDS)
            if (!finished) {
                runCatching { p.destroy() }
                reader.join(1000)
                val out = synchronized(text) { text.toString() }.trim()
                ShellResult(124, out + "\n[timeout after ${timeoutMs / 1000}s]")
            } else {
                reader.join(2000)
                ShellResult(p.exitValue(), synchronized(text) { text.toString() }.trim())
            }
        }
    }

    /** Picks a reasonable check command for common project types; null means ask the person. */
    fun detectCheckCommand(root: File = folder()): String? {
        fun has(name: String) = File(root, name).isFile
        fun hasDir(name: String) = File(root, name).isDirectory
        if (has("package.json")) {
            val text = runCatching { File(root, "package.json").readText() }.getOrDefault("")
            val scripts = Regex("\"scripts\"\\s*:\\s*\\{([\\s\\S]*?)\\}").find(text)?.groupValues?.get(1).orEmpty()
            if (Regex("\"test\"\\s*:").containsMatchIn(scripts)) return "npm test"
            if (Regex("\"build\"\\s*:").containsMatchIn(scripts)) return "npm run build"
            if (Regex("\"lint\"\\s*:").containsMatchIn(scripts)) return "npm run lint"
            return "npm test"
        }
        if (has("gradlew")) return "sh ./gradlew test --console=plain"
        if (has("pyproject.toml") || has("pytest.ini") || hasDir("tests") || hasDir("test")) {
            return "python3 -m pytest -q"
        }
        if (has("go.mod")) return "go test ./..."
        if (has("Cargo.toml")) return "cargo test"
        if (has("Makefile")) {
            val text = runCatching { File(root, "Makefile").readText() }.getOrDefault("")
            if (Regex("(?m)^test\\s*:").containsMatchIn(text)) return "make test"
        }
        if (has("mix.exs")) return "mix test"
        if (has("pubspec.yaml")) return "flutter test"
        if (has("composer.json")) return "composer test"
        if (has("Gemfile") && (hasDir("spec") || hasDir("test"))) return "bundle exec rspec"
        if (has("build.gradle.kts") || has("build.gradle")) return "gradle test --console=plain"
        return null
    }

    private suspend fun runCheckInternal(root: File, command: String, timeoutMs: Long): ShellResult =
        runInProject(command, root, timeoutMs)

    suspend fun runCheck(command: String, root: File = folder(), timeoutMs: Long = 600_000L): ShellResult =
        runCheckInternal(root, command, timeoutMs)

    /** Rebuild the project map in the background after files change and refresh the prompt. */
    fun refreshMapSoon(delayMs: Long = 800L) {
        mapRefreshJob?.cancel()
        mapRefreshJob = viewModelScope.launch(Dispatchers.IO) {
            delay(delayMs)
            val root = folder()
            runCatching { projectMap.ensure(root) }
            runCatching { refreshPrompt() }
        }
    }

    // ---- in-app update from GitHub releases ----

    /** A newer release waiting for the person's answer. */
    var updateOffer by mutableStateOf<UpdateInfo?>(null)
        private set
    var updateBusy by mutableStateOf(false)
        private set
    var updateChecking by mutableStateOf(false)
        private set
    var updateProgress by mutableStateOf<Float?>(null)
        private set
    var updateStatus by mutableStateOf<String?>(null)
        private set

    private val updaterPrefs get() = ctx.getSharedPreferences("nedocode_updater", 0)
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    private fun versionParts(raw: String): List<Int> =
        Regex("[0-9]+").findAll(raw).map { it.value.toIntOrNull() ?: 0 }.take(3).toList()

    private fun isNewerVersion(remote: String, current: String): Boolean {
        val a = versionParts(remote)
        val b = versionParts(current)
        for (i in 0 until 3) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    private fun httpText(url: String, accept: String = "application/vnd.github+json"): String {
        val conn = (URL(url).openConnection() as HttpURLConnection)
        conn.connectTimeout = 15_000
        conn.readTimeout = 20_000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("Accept", accept)
        conn.setRequestProperty("User-Agent", "NedoCode")
        try {
            if (conn.responseCode != 200) {
                error(tr("Сервер ответил ${conn.responseCode}", "Server answered ${conn.responseCode}"))
            }
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    /** Looks at the latest GitHub release; null means this build is up to date. */
    suspend fun checkUpdate(): UpdateInfo? = withContext(Dispatchers.IO) {
        val release = JSONObject(httpText("https://api.github.com/repos/username456555/NedoCode/releases/latest"))
        val tag = release.optString("tag_name").trim().removePrefix("v")
        if (tag.isEmpty() || !isNewerVersion(tag, BuildConfig.VERSION_NAME)) return@withContext null
        val assets = release.optJSONArray("assets")
        val list = (0 until (assets?.length() ?: 0)).mapNotNull { assets?.optJSONObject(it) }
        val apk = list.firstOrNull { it.optString("name").endsWith(".apk", ignoreCase = true) }
            ?: error(tr("В последнем релизе нет APK", "The latest release has no APK"))
        val manifest = list.firstOrNull { it.optString("name") == "update.json" }
        val meta = manifest?.let {
            runCatching {
                JSONObject(httpText(it.optString("browser_download_url"), "application/octet-stream"))
            }.getOrNull()
        }
        val patchName = meta?.optString("patch").orEmpty()
        val patchAsset = if (patchName.isNotBlank()) {
            list.firstOrNull { it.optString("name") == patchName }
        } else {
            null
        }
        val fromCode = meta?.optInt("fromVersionCode", 0) ?: 0
        UpdateInfo(
            version = tag,
            notes = release.optString("body").take(700),
            apkUrl = apk.optString("browser_download_url"),
            apkSha256 = meta?.optString("apkSha256").orEmpty(),
            apkSize = meta?.optLong("apkSize", 0L) ?: 0L,
            patchUrl = patchAsset
                ?.takeIf { fromCode == BuildConfig.VERSION_CODE }
                ?.optString("browser_download_url")
                ?.takeIf { it.isNotBlank() },
            patchSha256 = meta?.optString("patchSha256").orEmpty(),
            patchSize = meta?.optLong("patchSize", 0L) ?: 0L,
            fromVersionCode = fromCode,
            fromVersion = meta?.optString("fromVersion").orEmpty(),
        )
    }

    /** Quiet daily check when the app comes to the foreground; only prompts while online. */
    fun autoCheckUpdate() {
        if (updateChecking || updateBusy || updateOffer != null) return
        val sp = updaterPrefs
        val now = System.currentTimeMillis()
        if (now < sp.getLong("snoozed_until", 0L)) return
        if (now < sp.getLong("night_until", 0L)) return
        if (now - sp.getLong("last_check", 0L) < 20L * 60L * 60L * 1000L) return
        if (now - sp.getLong("last_try", 0L) < 5L * 60L * 1000L) return
        sp.edit().putLong("last_try", now).apply()
        viewModelScope.launch {
            updateChecking = true
            runCatching { checkUpdate() }.onSuccess { offer ->
                sp.edit().putLong("last_check", System.currentTimeMillis()).apply()
                if (offer != null) {
                    updateStatus = null
                    updateOffer = offer
                }
            }
            updateChecking = false
        }
    }

    fun checkUpdateManual() {
        if (updateChecking) return
        viewModelScope.launch {
            updateChecking = true
            updateStatus = null
            runCatching { checkUpdate() }.fold(
                onSuccess = { offer ->
                    updaterPrefs.edit().putLong("last_check", System.currentTimeMillis()).apply()
                    if (offer == null) {
                        updateStatus = tr("Установлена последняя версия.", "You have the latest version.")
                    } else {
                        updateStatus = null
                        updateOffer = offer
                    }
                },
                onFailure = {
                    updateStatus = tr(
                        "Не удалось проверить обновления: ${it.message ?: "ошибка"}",
                        "Couldn't check for updates: ${it.message ?: "error"}",
                    )
                },
            )
            updateChecking = false
        }
    }

    fun dismissUpdate() {
        if (updateBusy) return
        updateOffer = null
        updateStatus = null
        updaterPrefs.edit()
            .putLong("snoozed_until", System.currentTimeMillis() + 24L * 60L * 60L * 1000L)
            .apply()
    }

    /** Downloads the update now (delta patch when possible) and opens Android's installer. */
    fun updateNow() {
        val offer = updateOffer ?: return
        if (updateBusy) return
        updateBusy = true
        updateProgress = 0f
        updateStatus = null
        viewModelScope.launch {
            var lastPct = -1
            val progress: (Float) -> Unit = { value ->
                val pct = (value.coerceIn(0f, 1f) * 100).toInt()
                if (pct != lastPct) {
                    lastPct = pct
                    mainHandler.post { updateProgress = value.coerceIn(0f, 1f) }
                }
            }
            runCatching {
                withContext(Dispatchers.IO) { UpdateInstaller.downloadAndPrepare(ctx, offer, progress) }
            }.fold(
                onSuccess = { file ->
                    updaterPrefs.edit().putLong("last_check", System.currentTimeMillis()).apply()
                    updateBusy = false
                    updateProgress = null
                    updateOffer = null
                    updateStatus = tr("Обновление скачано, открываю установщик…", "Update downloaded, opening the installer…")
                    installUpdate(file.absolutePath)
                },
                onFailure = { err ->
                    updateBusy = false
                    updateProgress = null
                    updateStatus = tr(
                        "Не удалось скачать обновление: ${err.message ?: "ошибка"}",
                        "Couldn't download the update: ${err.message ?: "error"}",
                    )
                },
            )
        }
    }

    /** Schedules the download for ~02:00 with WorkManager; runs when the internet is available. */
    fun updateTonight() {
        val offer = updateOffer ?: return
        if (updateBusy) return
        val delay = UpdateScheduler.delayToNight()
        UpdateScheduler.schedule(ctx, offer, delay)
        updateOffer = null
        updateStatus = null
        updaterPrefs.edit().putLong("night_until", System.currentTimeMillis() + delay + 12L * 60L * 60L * 1000L).apply()
        Toast.makeText(
            ctx,
            tr(
                "Обновление установится ночью, когда появится интернет",
                "The update will run at night when the internet is available",
            ),
            Toast.LENGTH_LONG,
        ).show()
    }

    /** Opens Android's installer for a downloaded update APK. */
    fun installUpdate(path: String) {
        val file = File(path)
        if (!file.isFile) {
            val msg = tr("Файл обновления не найден", "The update file isn't there")
            notice = msg
            updateStatus = msg
            Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
            return
        }
        if (Build.VERSION.SDK_INT >= 26 && !ctx.packageManager.canRequestPackageInstalls()) {
            runCatching {
                ctx.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            val msg = tr(
                "Разрешите NedoCode установку приложений, затем в Настройках снова нажмите «Проверить обновления» → «Обновить сейчас».",
                "Allow NedoCode to install apps, then in Settings tap \"Check for updates\" → \"Update now\" again.",
            )
            notice = msg
            updateStatus = msg
            Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
            return
        }
        val err = UpdateInstaller.install(ctx, file)
        if (err != null) {
            notice = err
            updateStatus = err
            Toast.makeText(ctx, err, Toast.LENGTH_LONG).show()
        } else {
            updateStatus = tr("Открываю системный установщик…", "Opening the system installer…")
        }
    }

    // ---- logs export ----

    private fun tailText(file: File, maxBytes: Int): String? {
        if (!file.isFile) return null
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                val len = raf.length()
                if (len <= 0L) return@use ""
                val start = (len - maxBytes).coerceAtLeast(0L)
                raf.seek(start)
                val buf = ByteArray((len - start).toInt())
                raf.readFully(buf)
                String(buf, Charsets.UTF_8)
            }
        }.getOrNull()
    }

    private fun addZipText(zip: ZipOutputStream, name: String, text: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(text.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun addZipTail(zip: ZipOutputStream, name: String, file: File, maxBytes: Int) {
        val text = tailText(file, maxBytes) ?: return
        addZipText(zip, name, text)
    }

    /** Packs engine logs and basic device info into Downloads/NedoCode/ without keys or settings. */
    suspend fun exportLogs(): String = withContext(Dispatchers.IO) {
        val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
        val name = "NedoCode-logs-$stamp.zip"
        val temp = File(ctx.cacheDir, "logs-export.zip")
        runCatching { temp.delete() }
        ZipOutputStream(temp.outputStream().buffered()).use { zip ->
            val info = buildString {
                appendLine("NedoCode ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                appendLine("Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}")
                appendLine("Engine running: ${engine.running}; error: ${engineError ?: "none"}")
                appendLine("Linux: installed=${linux.installed}, enabled=${prefs.linux}, active=$linuxActive")
                appendLine("Phone control: enabled=${prefs.phoneControl}, service connected=$phoneConnected")
                appendLine("Local model port: ${local.port}")
                appendLine("Chats: ${sessions.size}; memory entries: ${memoryText().lines().count { it.isNotBlank() }}")
                appendLine("Workspace: ${folder().absolutePath}")
                appendLine("Exported at: ${Date()}")
            }
            addZipText(zip, "info.txt", info)
            addZipTail(zip, "opencode.log", engine.log, 600_000)
            addZipTail(zip, "llama.log", local.log, 400_000)
            addZipTail(zip, "claude-usage.log", File(engine.home, "claude-usage.log"), 200_000)
            var added = 0
            val logDirs = listOf(
                File(engine.home, ".local/share/opencode/log"),
                File(engine.home, ".local/state/opencode/log"),
            )
            for (dir in logDirs) {
                val files = dir.listFiles().orEmpty()
                    .filter { it.isFile && it.length() > 0 }
                    .sortedByDescending { it.lastModified() }
                for (f in files) {
                    if (added >= 12) break
                    addZipTail(zip, "opencode/${f.name}", f, 300_000)
                    added++
                }
            }
        }
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                val resolver = ctx.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, name)
                    put(MediaStore.Downloads.MIME_TYPE, "application/zip")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/NedoCode")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error(tr("Хранилище недоступно", "Storage isn't available"))
                try {
                    resolver.openOutputStream(uri)!!.use { out ->
                        temp.inputStream().use { it.copyTo(out) }
                    }
                    val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                    resolver.update(uri, done, null, null)
                } catch (e: Throwable) {
                    runCatching { resolver.delete(uri, null, null) }
                    throw e
                }
            } else {
                @Suppress("DEPRECATION")
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "NedoCode")
                if (!dir.isDirectory && !dir.mkdirs()) error(tr("Нет доступа к Downloads", "No access to Downloads"))
                temp.copyTo(File(dir, name), overwrite = true)
            }
        } finally {
            runCatching { temp.delete() }
        }
        "Downloads/NedoCode/$name"
    }

    // ---- settings backup ----

    /** Thrown when a backup is encrypted and no password was supplied yet. */
    class BackupLocked : Exception()

    private fun saveDownload(name: String, mime: String, bytes: ByteArray) {
        if (Build.VERSION.SDK_INT >= 29) {
            val resolver = ctx.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/NedoCode")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error(tr("Хранилище недоступно", "Storage isn't available"))
            try {
                resolver.openOutputStream(uri)!!.use { it.write(bytes) }
                val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
            } catch (e: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw e
            }
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "NedoCode")
            if (!dir.isDirectory && !dir.mkdirs()) error(tr("Нет доступа к Downloads", "No access to Downloads"))
            File(dir, name).writeBytes(bytes)
        }
    }

    private fun deleteDownload(name: String) {
        if (Build.VERSION.SDK_INT >= 29) {
            val resolver = ctx.contentResolver
            runCatching {
                val cursor = resolver.query(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.RELATIVE_PATH),
                    MediaStore.Downloads.DISPLAY_NAME + "=?",
                    arrayOf(name),
                    null,
                )
                cursor?.use { rows ->
                    val idCol = rows.getColumnIndexOrThrow(MediaStore.Downloads._ID)
                    val pathCol = rows.getColumnIndexOrThrow(MediaStore.Downloads.RELATIVE_PATH)
                    while (rows.moveToNext()) {
                        val path = rows.getString(pathCol).orEmpty()
                        if (path.contains("NedoCode")) {
                            val id = rows.getString(idCol)
                            runCatching {
                                resolver.delete(
                                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                                    MediaStore.Downloads._ID + "=?",
                                    arrayOf(id),
                                )
                            }
                        }
                    }
                }
            }
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "NedoCode")
            runCatching { File(dir, name).delete() }
        }
    }

    private fun authFile(): File = File(engine.home, ".local/share/opencode/auth.json")

    /** Packs app settings, providers, keys, rules, memory and wallpaper into JSON bytes. */
    private suspend fun buildBackupPayload(snapshot: Prefs): ByteArray {
        val configPath = configFile
        val rulesPath = rulesFile
        val memoryPath = memoryFile
        val authPath = authFile()
        val wallpaperPath = snapshot.wallpaper
        return withContext(Dispatchers.IO) {
            val configText = configPath.takeIf { it.isFile }?.readText().orEmpty()
            val authText = authPath.takeIf { it.isFile }?.readText().orEmpty()
            val rulesText = rulesPath.takeIf { it.isFile }?.readText().orEmpty()
            val memory = memoryPath.takeIf { it.isFile }?.readText().orEmpty()
            val wallBytes = wallpaperPath.takeIf { it.isNotBlank() }
                ?.let { File(it) }
                ?.takeIf { it.isFile }
                ?.let { file -> runCatching { file.readBytes() }.getOrNull() }
            val root = JSONObject().apply {
                put("app", "NedoCode")
                put("format", 1)
                put("createdAt", SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date()))
                put("version", BuildConfig.VERSION_NAME)
                put("prefs", snapshot.json())
                if (configText.isNotBlank()) put("opencodeConfig", configText)
                if (authText.isNotBlank()) put("opencodeAuth", authText)
                if (rulesText.isNotBlank()) put("rules", rulesText)
                if (memory.isNotBlank()) put("memory", memory)
                if (wallBytes != null && wallBytes.isNotEmpty()) {
                    put("wallpaperBase64", Base64.encodeToString(wallBytes, Base64.NO_WRAP))
                }
            }
            root.toString(2).toByteArray(Charsets.UTF_8)
        }
    }

    private fun encryptBackup(payload: ByteArray, password: String): ByteArray {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val iterations = 120_000
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(password.toCharArray(), salt, iterations, 256)).encoded
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        val sealed = cipher.doFinal(payload)
        val wrapper = JSONObject().apply {
            put("app", "NedoCode")
            put("format", 2)
            put("encrypted", true)
            put("iterations", iterations)
            put("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
            put("data", Base64.encodeToString(sealed, Base64.NO_WRAP))
        }
        return wrapper.toString(2).toByteArray(Charsets.UTF_8)
    }

    private fun decryptBackup(wrapper: JSONObject, password: String): ByteArray {
        val salt = Base64.decode(wrapper.optString("salt"), Base64.DEFAULT)
        val iv = Base64.decode(wrapper.optString("iv"), Base64.DEFAULT)
        val data = Base64.decode(wrapper.optString("data"), Base64.DEFAULT)
        val iterations = wrapper.optInt("iterations", 120_000).coerceIn(10_000, 1_000_000)
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(password.toCharArray(), salt, iterations, 256)).encoded
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        return try {
            cipher.doFinal(data)
        } catch (e: javax.crypto.AEADBadTagException) {
            error(tr("Неверный пароль", "Wrong password"))
        } catch (e: Throwable) {
            error(tr("Не удалось расшифровать копию", "Couldn't decrypt the backup"))
        }
    }

    /** Saves a backup to Downloads/NedoCode; with a password it is encrypted with AES-GCM. */
    suspend fun exportBackup(password: String = "", auto: Boolean = false): String {
        val payload = buildBackupPayload(prefs)
        val bytes = if (password.isNotEmpty()) {
            withContext(Dispatchers.IO) { encryptBackup(payload, password) }
        } else {
            payload
        }
        val name = if (auto) {
            "NedoCode-auto-backup.json"
        } else {
            val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
            "NedoCode-backup-$stamp.json"
        }
        withContext(Dispatchers.IO) {
            if (auto) deleteDownload(name)
            saveDownload(name, "application/json", bytes)
        }
        return "Downloads/NedoCode/$name"
    }

    /** Once per day, if enabled, refreshes the automatic plain backup. */
    suspend fun maybeAutoBackup() {
        if (!prefs.autoBackup) return
        val stampFile = File(ctx.filesDir, "auto_backup.txt")
        val last = runCatching { stampFile.readText().trim().toLong() }.getOrNull() ?: 0L
        if (System.currentTimeMillis() - last < 24L * 60 * 60 * 1000) return
        exportBackup(auto = true)
        runCatching { stampFile.writeText(System.currentTimeMillis().toString()) }
    }

    private fun readBackupRoot(uri: Uri, password: String? = null): JSONObject {
        val bytes = ctx.contentResolver.openInputStream(uri)?.use { input ->
            val data = input.readBytes()
            if (data.size > 24 * 1024 * 1024) error(tr("Файл копии слишком большой", "The backup file is too large"))
            data
        } ?: error(tr("Не удалось открыть файл", "Couldn't open the file"))
        var root = runCatching { JSONObject(String(bytes, Charsets.UTF_8)) }
            .getOrElse { error(tr("Это не файл резервной копии NedoCode", "This isn't a NedoCode backup file")) }
        if (root.optString("app") != "NedoCode") {
            error(tr("Это не файл резервной копии NedoCode", "This isn't a NedoCode backup file"))
        }
        if (root.optBoolean("encrypted", false)) {
            if (password.isNullOrEmpty()) throw BackupLocked()
            val plain = decryptBackup(root, password)
            root = runCatching { JSONObject(String(plain, Charsets.UTF_8)) }
                .getOrElse { error(tr("Не удалось прочитать копию", "Couldn't read the backup")) }
        }
        if (root.optInt("format", 1) > 1) {
            error(tr("Копия создана более новой версией NedoCode", "The backup was made by a newer NedoCode version"))
        }
        val prefsObj = root.optJSONObject("prefs")
            ?: error(tr("В копии нет настроек", "The backup has no settings"))
        runCatching { Prefs.fromJson(prefsObj) }
            .getOrElse { error(tr("Настройки в копии повреждены", "Settings in the backup are damaged")) }
        root.optString("opencodeConfig").takeIf { it.isNotBlank() }?.let { config ->
            runCatching { JSONObject(config.lines().filterNot { it.trimStart().startsWith("//") }.joinToString("\n")) }
                .getOrElse { error(tr("В копии повреждён opencode.json", "opencode.json in the backup is broken")) }
        }
        return root
    }

    /** Reads a backup file and describes what is inside before the person confirms the restore. */
    suspend fun inspectBackup(uri: Uri, password: String? = null): String {
        val root = withContext(Dispatchers.IO) { readBackupRoot(uri, password) }
        val parts = mutableListOf<String>()
        if (root.optJSONObject("prefs") != null) parts += tr("настройки, темы и акцент", "settings, themes and accent")
        if (root.optString("opencodeConfig").isNotBlank()) parts += tr("провайдеры и opencode.json", "providers and opencode.json")
        if (root.optString("opencodeAuth").isNotBlank()) parts += tr("входы провайдеров", "provider sign-ins")
        if (root.optString("rules").isNotBlank()) parts += tr("правила AGENTS.md", "AGENTS.md rules")
        if (root.optString("memory").isNotBlank()) parts += tr("память ИИ", "AI memory")
        if (root.optString("wallpaperBase64").isNotBlank()) parts += tr("обои", "wallpaper")
        val created = root.optString("createdAt").takeIf { it.isNotBlank() }
        val version = root.optString("version").takeIf { it.isNotBlank() }
        val head = listOfNotNull(created, version?.let { "NedoCode $it" }).joinToString(" · ")
        return buildString {
            if (head.isNotBlank()) appendLine(head)
            append(tr("Содержимое: ", "Contents: ") + parts.joinToString(", "))
        }
    }

    /** Replaces app settings and opencode config/auth/rules/memory from a backup file. */
    suspend fun restoreBackup(uri: Uri, password: String? = null): String {
        val root = withContext(Dispatchers.IO) { readBackupRoot(uri, password) }
        val restored = Prefs.fromJson(root.getJSONObject("prefs"))
        val configText = root.optString("opencodeConfig").takeIf { it.isNotBlank() }
        val authText = root.optString("opencodeAuth").takeIf { it.isNotBlank() }
        val rulesText = root.optString("rules").takeIf { it.isNotBlank() }
        val memoryText = root.optString("memory").takeIf { it.isNotBlank() }
        val wallB64 = root.optString("wallpaperBase64").takeIf { it.isNotBlank() }
        val oldWallpaper = prefs.wallpaper
        val newWallpaper = withContext(Dispatchers.IO) {
            val wallPath = if (wallB64 != null) {
                runCatching {
                    val bytes = Base64.decode(wallB64, Base64.DEFAULT)
                    val dir = wallpaperDir.apply { mkdirs() }
                    val out = File(dir, "wall-${System.currentTimeMillis()}.jpg")
                    out.writeBytes(bytes)
                    out.absolutePath
                }.getOrDefault("")
            } else ""
            runCatching {
                engine.config.mkdirs()
                if (configText != null) configFile.writeText(configText) else configFile.delete()
                if (authText != null) {
                    val auth = authFile()
                    auth.parentFile?.mkdirs()
                    auth.writeText(authText)
                } else authFile().delete()
                if (rulesText != null) rulesFile.writeText(rulesText) else rulesFile.delete()
                if (memoryText != null) memoryFile.writeText(memoryText) else memoryFile.delete()
            }.getOrElse {
                error(tr("Не удалось записать настройки: ${it.message ?: "ошибка"}", "Couldn't write settings: ${it.message ?: "error"}"))
            }
            wallPath
        }
        update { restored.copy(wallpaper = newWallpaper) }
        if (oldWallpaper.isNotBlank() && oldWallpaper != newWallpaper) deleteOwnWallpaper(oldWallpaper, keep = newWallpaper)
        refreshPrompt()
        if (configText != null || authText != null) restart() else reload()
        return tr("Настройки восстановлены. Провайдеры и opencode перезапускаются…", "Settings restored. Providers and opencode are restarting…")
    }

    /** What the model is told about NedoCode, kept apart from the person's own AGENTS.md. */
    private fun writePrompt() {
        promptFile.parentFile?.mkdirs()
        fun asset(name: String) = ctx.assets.open(name).use { it.readBytes().toString(Charsets.UTF_8) }
        val memory = if (memoryFile.isFile) memoryFile.readText().trim() else ""
        val projectMemo = runCatching { projectMap.cachedArchitecture(folder()) }.getOrNull().orEmpty().trim()
        promptFile.writeText(
            asset("ras4code.md") + "\n" +
                asset(if (linuxActive) "linux.md" else "android.md") + "\n" +
                asset(if (prefs.phoneControl) "phone.md" else "phone_off.md") +
                if (memory.isNotEmpty()) {
                    "\n\n## Что ты помнишь о человеке\n" +
                        "Это твоя долговременная память из прошлых чатов. Учитывай её; " +
                        "новые важные факты сохраняй через memory_save, лишнее удаляй через memory_delete. " +
                        "Если чат становится очень длинным, кратко сохрани в память самое важное " +
                        "(без паролей и ключей) и предложи человеку начать новый чат; старые детали " +
                        "можно найти через chat_search.\n\n" +
                        memory + "\n"
                } else "",
        )
        if (projectMemo.isNotBlank()) {
            promptFile.appendText("\n\n## Живая карта проекта\n$projectMemo\n")
        }
    }

    private fun builtIn(): String {
        val o = jsonOf("instructions" to JSONArray().put(promptFile.absolutePath))
        local.provider(prefs.localContext)?.let { o.put("providers", jsonOf(Local.PROVIDER to it)) }
        val servers = (ctx as? Ras4App)?.builtin?.serversConfig()
        if (servers != null && servers.length() > 0) o.put("mcp", jsonOf("servers" to servers))
        // A plain conversation without tools: opencode then sends ~600 tokens instead of ~6000, which on a
        // phone's processor is the difference between seconds and minutes before the first word.
        o.put("agents", jsonOf("chat" to jsonOf(
            "description" to "Conversation without tools",
            "mode" to "primary",
            "permissions" to JSONArray().put(jsonOf("action" to "*", "resource" to "*", "effect" to "deny")),
        )))
        return o.toString()
    }

    // ---- folders ----

    /** The phone's shared storage, where the person's own files are. */
    val phone: File get() = Environment.getExternalStorageDirectory()

    /** Whether the app may reach every file; re-read when the person comes back from the system settings. */
    var filesGranted by mutableStateOf(allFiles())
        private set

    fun checkFiles() { filesGranted = allFiles() }

    private fun allFiles() = Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager()

    /** Where a new chat works: the chosen folder when the app may reach it, else its own workspace. */
    fun folder(): File {
        val chosen = prefs.folder.takeIf { it.isNotBlank() }?.let { File(it) }
        return if (chosen != null && filesGranted && (chosen.isDirectory || chosen.mkdirs())) chosen else engine.workspace
    }

    fun folderLabel(path: String?): String = when {
        path == null || path == engine.workspace.absolutePath -> tr("Папка приложения", "App folder")
        path == phone.absolutePath -> tr("Память телефона", "Phone storage")
        path.startsWith(phone.absolutePath + "/") -> path.removePrefix(phone.absolutePath + "/")
        else -> path
    }

    // ---- opencode's own files ----

    val configFile get() = File(engine.config, "opencode.json")
    val rulesFile get() = File(engine.config, "AGENTS.md")

    suspend fun saveConfig(text: String) {
        if (text.isNotBlank()) JSONObject(text.lines().filterNot { it.trimStart().startsWith("//") }.joinToString("\n"))
        withContext(Dispatchers.IO) {
            engine.config.mkdirs()
            configFile.writeText(text)
        }
        reload()
    }

    suspend fun saveRules(text: String) {
        withContext(Dispatchers.IO) {
            engine.config.mkdirs()
            rulesFile.writeText(text)
        }
        reload()
    }

    suspend fun reload() {
        runCatching { api.post("/api/location/reload") }
        loadProviders()
    }

    // ---- attached files ----

    private fun displayName(uri: Uri): String? = runCatching {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment?.substringAfterLast('/')

    private fun safeName(raw: String): String {
        val cleaned = raw.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[\\x00-\\x1F<>:\"|?*]"), "_").trim().trim('.')
        return cleaned.ifBlank { "file" }.take(120)
    }

    /** Decodes a picture downscaled to [maxSide] so photos from a modern camera don't blow up RAM. */
    private fun decodeScaled(uri: Uri, maxSide: Int): Bitmap? {
        val decoded = runCatching {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { decoder, info, _ ->
                val side = maxOf(info.size.width, info.size.height)
                if (side > maxSide && side > 0) {
                    val k = maxSide.toFloat() / side
                    decoder.setTargetSize(
                        (info.size.width * k).toInt().coerceAtLeast(1),
                        (info.size.height * k).toInt().coerceAtLeast(1),
                    )
                }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }.getOrNull()
        if (decoded != null) return decoded
        return runCatching {
            val raw = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: return null
            val side = maxOf(raw.width, raw.height)
            if (side > maxSide && side > 0) {
                val scaled = Bitmap.createScaledBitmap(
                    raw,
                    (raw.width * maxSide / side).coerceAtLeast(1),
                    (raw.height * maxSide / side).coerceAtLeast(1),
                    true,
                )
                if (scaled !== raw) raw.recycle()
                scaled
            } else raw
        }.getOrNull()
    }

    /** Copies a picture into the app, downscaled to what models look at anyway, keeping a readable file name. */
    suspend fun importPicture(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val bitmap = decodeScaled(uri, 1568) ?: error("decode failed")
            val base = displayName(uri)?.substringBeforeLast('.')?.let { safeName(it) }
                ?.takeIf { it.isNotBlank() && it != "file" } ?: "image"
            val dir = File(ctx.filesDir, "chat_uploads/${UUID.randomUUID()}").apply { mkdirs() }
            val out = File(dir, "$base.jpg")
            out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            bitmap.recycle()
            out.absolutePath
        }.getOrNull()
    }

    // ---- wallpapers ----

    private val wallpaperDir get() = File(ctx.filesDir, "wallpapers")

    /** Keeps a chosen gallery picture as the chat wallpaper, downscaled so it stays light on RAM. */
    suspend fun setWallpaper(uri: Uri) {
        val saved = withContext(Dispatchers.IO) {
            runCatching {
                val bitmap = decodeScaled(uri, 1600) ?: error("decode failed")
                val dir = wallpaperDir.apply { mkdirs() }
                val out = File(dir, "wall-${System.currentTimeMillis()}.jpg")
                out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                bitmap.recycle()
                out.absolutePath
            }.getOrNull()
        }
        if (saved == null) {
            notice = tr("Не удалось поставить эту картинку. Попробуйте другую.", "Couldn't use that picture. Try another one.")
            return
        }
        val old = prefs.wallpaper
        update { it.copy(wallpaper = saved) }
        deleteOwnWallpaper(old, keep = saved)
    }

    private suspend fun deleteOwnWallpaper(path: String, keep: String? = null) {
        if (path.isBlank() || path == keep) return
        withContext(Dispatchers.IO) {
            runCatching {
                val file = File(path)
                if (file.parentFile?.absolutePath == wallpaperDir.absolutePath) file.delete()
            }
        }
    }

    /** Removes the gallery wallpaper, leaving the built-in background choice in charge. */
    fun clearWallpaper() {
        val old = prefs.wallpaper
        update { it.copy(wallpaper = "") }
        if (old.isNotBlank()) viewModelScope.launch { deleteOwnWallpaper(old) }
    }

    /** Picks a built-in live background; a custom gallery picture is turned off so the choice is visible. */
    fun setBackground(kind: String) {
        val old = prefs.wallpaper
        update { it.copy(background = kind, wallpaper = "") }
        if (old.isNotBlank()) viewModelScope.launch { deleteOwnWallpaper(old) }
    }

    /** Copies any file the person picked into the app (opencode attachments are limited to 20 MB). */
    suspend fun importFile(uri: Uri): String? = withContext(Dispatchers.IO) {
        val original = displayName(uri)?.let { safeName(it) } ?: "file-${System.currentTimeMillis()}"
        val dir = File(ctx.filesDir, "chat_uploads/${UUID.randomUUID()}").apply { mkdirs() }
        val out = File(dir, original)
        val limit = 20L * 1024 * 1024
        try {
            val input = ctx.contentResolver.openInputStream(uri)
                ?: error(tr("Не удалось открыть файл", "Couldn't open the file"))
            var tooBig = false
            input.use { ins ->
                out.outputStream().use { outs ->
                    val buf = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val n = ins.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > limit) {
                            tooBig = true
                            break
                        }
                        outs.write(buf, 0, n)
                    }
                }
            }
            if (tooBig) {
                dir.deleteRecursively()
                withContext(Dispatchers.Main) {
                    notice = tr(
                        "Файл больше 20 МБ: opencode не принимает такие вложения.",
                        "The file is over 20 MB: opencode doesn't accept attachments that big.",
                    )
                }
                null
            } else {
                out.absolutePath
            }
        } catch (e: CancellationException) {
            dir.deleteRecursively()
            throw e
        } catch (e: Exception) {
            dir.deleteRecursively()
            withContext(Dispatchers.Main) {
                notice = tr(
                    "Не получилось прикрепить файл: ${e.message ?: "ошибка"}",
                    "Couldn't attach the file: ${e.message ?: "error"}",
                )
            }
            null
        }
    }
}
