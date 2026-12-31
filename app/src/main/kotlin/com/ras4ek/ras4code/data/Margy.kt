package com.ras4ek.ras4code.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.ras4ek.ras4code.Lang
import com.ras4ek.ras4code.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** A profile badge: a white picture painted in the badge's colour. */
class MargyBadge(val id: String, val title: String, val text: String, val image: String, val colour: String) {
    companion object {
        fun from(o: JSONObject): MargyBadge {
            val lang = if (Lang.ru) "ru" else "en"
            fun pick(base: String) = o.optJSONObject(base + "_tr")?.str(lang) ?: o.str(base).orEmpty()
            return MargyBadge(
                id = o.str("id").orEmpty(),
                title = pick("title"),
                text = pick("text"),
                image = o.str("image").orEmpty(),
                colour = o.str("colour").orEmpty(),
            )
        }
    }
}

/** The profile shown for the account signed in to Margy Store. */
class MargyMe(
    val nick: String,
    val display: String,
    val avatar: String,
    val bio: String,
    val supporter: Boolean,
    val admin: Boolean,
    val nickSet: Boolean,
    val telegram: String,
    val google: String,
    val dmOpen: Boolean,
    val badges: List<MargyBadge>,
) {
    companion object {
        fun from(o: JSONObject) = MargyMe(
            nick = o.str("nick").orEmpty(),
            display = o.str("display") ?: o.str("nick") ?: "Margy",
            avatar = o.str("avatar").orEmpty(),
            bio = o.str("bio").orEmpty(),
            supporter = o.optBoolean("supporter"),
            admin = o.optBoolean("admin"),
            nickSet = o.optBoolean("nick_set", true),
            telegram = o.str("telegram").orEmpty(),
            google = o.str("google").orEmpty(),
            dmOpen = o.optBoolean("dm_open", true),
            badges = o.optJSONArray("badges").objects().map { MargyBadge.from(it) },
        )
    }
}

/**
 * The Margy Store account: Telegram through the project's bot or Google in the browser.
 * The app keeps the store's own token in a private file and uses it for profile and
 * chat backup, so the same account works here and in the store.
 */
class Margy(private val context: Context) {
    class Failure(message: String, val code: Int) : IOException(message)

    private val tokenFile get() = File(context.filesDir, "margy.token")
    val token: String get() = tokenFile.takeIf { it.isFile }?.readText()?.trim().orEmpty()
    val signedIn get() = token.isNotEmpty()

    private fun open(method: String, url: String, body: JSONObject?, bearer: String?,
                     raw: ByteArray?, type: String?): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        if (method == "PATCH" || method == "PUT") {
            // the store takes PATCH and PUT as POST with an override header, like its own app
            c.requestMethod = "POST"
            c.setRequestProperty("X-HTTP-Method-Override", method)
        } else {
            c.requestMethod = method
        }
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
        c.setRequestProperty("User-Agent", "NedoCode")
        if (!bearer.isNullOrEmpty()) c.setRequestProperty("Authorization", "Bearer $bearer")
        val payload: ByteArray? = raw ?: body?.toString()?.toByteArray(Charsets.UTF_8)
        if (payload != null) {
            c.doOutput = true
            c.setFixedLengthStreamingMode(payload.size)
            c.setRequestProperty("Content-Type", type ?: "application/json")
            c.outputStream.use { it.write(payload) }
        }
        return c
    }

    private fun send(method: String, url: String, body: JSONObject? = null, bearer: String? = token,
                     raw: ByteArray? = null, type: String? = null): ByteArray {
        val c = try {
            open(method, url, body, bearer, raw, type)
        } catch (e: IOException) {
            throw Failure(tr("нет связи с сервером Margy", "no connection to the Margy server"), 0)
        }
        try {
            val code = c.responseCode
            val bytes = (if (code in 200..299) c.inputStream else c.errorStream)
                ?.use { it.readBytes() } ?: ByteArray(0)
            if (code !in 200..299) {
                val said = runCatching { JSONObject(String(bytes, Charsets.UTF_8)) }.getOrNull()
                val message = said?.str("error") ?: said?.str("message") ?: said?.str("description") ?: "HTTP $code"
                throw Failure(message, code)
            }
            return bytes
        } catch (f: Failure) {
            throw f
        } catch (e: IOException) {
            throw Failure(tr("нет связи с сервером Margy", "no connection to the Margy server"), 0)
        } finally {
            c.disconnect()
        }
    }

    private fun request(method: String, url: String, body: JSONObject? = null, bearer: String? = token,
                        raw: ByteArray? = null, type: String? = null): JSONObject {
        val text = String(send(method, url, body, bearer, raw, type), Charsets.UTF_8).trim()
        return JSONObject(text.ifEmpty { "{}" })
    }

    private fun store(method: String, path: String, body: JSONObject? = null, bearer: String? = token,
                      raw: ByteArray? = null, type: String? = null) =
        request(method, STORE + path, body, bearer, raw, type)

    private fun keep(said: JSONObject): MargyMe {
        val fresh = said.getString("token").trim()
        tokenFile.writeText(fresh)
        return MargyMe.from(said.getJSONObject("me"))
    }

    suspend fun me(): MargyMe? = withContext(Dispatchers.IO) {
        if (!signedIn) return@withContext null
        try {
            MargyMe.from(store("GET", "/me"))
        } catch (f: Failure) {
            if (f.code == 401) tokenFile.delete()
            throw f
        }
    }

    /**
     * Telegram: the server gives a one-time code, the bot link opens Telegram, and the
     * server notices when the person presses Start there.
     */
    suspend fun telegram(open: (String) -> Unit): MargyMe = withContext(Dispatchers.IO) {
        val begun = request("POST", "$PATCHER/login/start", JSONObject(), bearer = null)
        val code = begun.getString("code")
        withContext(Dispatchers.Main) { open(begun.getString("link")) }
        repeat(POLLS) {
            delay(POLL_DELAY_MS)
            val who = runCatching { request("GET", "$PATCHER/login/check?code=$code", bearer = null) }.getOrNull()
            if (who?.str("state") == "ok") {
                return@withContext keep(store("POST", "/auth/telegram", JSONObject().put("token", who.getString("token"))))
            }
        }
        throw Failure(tr("Вход через Telegram не завершён", "The Telegram sign-in didn't finish"), 0)
    }

    /** Google in the browser: Google returns to the server, and the app keeps asking it. */
    suspend fun google(open: (String) -> Unit): MargyMe = withContext(Dispatchers.IO) {
        val begun = store("POST", "/auth/google/start")
        val code = begun.getString("code")
        withContext(Dispatchers.Main) { open(begun.getString("link")) }
        repeat(POLLS) {
            delay(POLL_DELAY_MS)
            val said = runCatching { store("GET", "/auth/google/check?code=$code") }.getOrNull()
            if (said?.str("state") == "ok") return@withContext keep(said)
        }
        throw Failure(tr("Вход через Google не завершён", "The Google sign-in didn't finish"), 0)
    }

    /** Changes the profile: display name, nick, about, and whether anyone may write first. */
    suspend fun edit(display: String? = null, nick: String? = null, bio: String? = null, dmOpen: Boolean? = null): MargyMe =
        withContext(Dispatchers.IO) {
            MargyMe.from(store("PATCH", "/me", jsonOf(
                "display" to display, "nick" to nick, "bio" to bio, "dm_open" to dmOpen,
            )))
        }

    suspend fun setAvatar(bytes: ByteArray, mime: String) = withContext(Dispatchers.IO) {
        store("POST", "/me/avatar", raw = bytes, type = mime)
    }

    /** Removes one sign-in method from the account; the server always keeps at least one. */
    suspend fun unlink(what: String) = withContext(Dispatchers.IO) {
        store("POST", "/me/unlink", jsonOf("what" to what))
    }

    // ---- chats kept on the server for their owner ----

    class Remote(val id: String, val title: String, val updated: Long)

    suspend fun chats(): List<Remote> = withContext(Dispatchers.IO) {
        store("GET", "/code/chats").optJSONArray("chats").objects().mapNotNull { o ->
            val id = o.str("id")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            Remote(id, o.str("title").orEmpty(), o.optLong("updated"))
        }
    }

    suspend fun putChat(id: String, title: String, updated: Long, json: ByteArray) = withContext(Dispatchers.IO) {
        val gz = ByteArrayOutputStream().also { buf ->
            GZIPOutputStream(buf).use { it.write(json) }
        }.toByteArray()
        val query = "?updated=$updated&title=" + URLEncoder.encode(title, "UTF-8")
        store("PUT", "/code/chats/$id$query", raw = gz, type = "application/gzip")
    }

    suspend fun getChat(id: String): ByteArray = withContext(Dispatchers.IO) {
        val gz = send("GET", "$STORE/code/chats/$id")
        GZIPInputStream(gz.inputStream()).use { it.readBytes() }
    }

    suspend fun deleteChat(id: String) = withContext(Dispatchers.IO) {
        store("DELETE", "/code/chats/$id")
    }

    suspend fun signOut() = withContext(Dispatchers.IO) {
        runCatching { store("POST", "/auth/logout") }
        tokenFile.delete()
    }

    private fun absolute(url: String): String = when {
        url.startsWith("http://") || url.startsWith("https://") -> url
        url.startsWith("/") -> SITE + url
        else -> "$SITE/$url"
    }

    /** Downloads a store picture (avatar, badge) once and keeps it in the cache. */
    suspend fun avatar(url: String): Bitmap? = withContext(Dispatchers.IO) {
        if (url.isBlank()) return@withContext null
        val full = absolute(url)
        val file = File(context.cacheDir, "ras4-avatar-" + full.hashCode().toUInt().toString(16))
        runCatching {
            if (!file.isFile || file.length() == 0L) {
                val c = URL(full).openConnection() as HttpURLConnection
                try {
                    c.connectTimeout = 15_000
                    c.readTimeout = 20_000
                    c.setRequestProperty("User-Agent", "NedoCode")
                    if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
                    val temp = File(file.parentFile, file.name + ".tmp")
                    c.inputStream.use { input -> temp.outputStream().use { input.copyTo(it) } }
                    if (!temp.renameTo(file)) temp.delete()
                    trimAvatarCache(keep = file.name)
                } finally {
                    c.disconnect()
                }
            }
            BitmapFactory.decodeFile(file.absolutePath)
        }.getOrNull()
    }

    /** Keeps the avatar cache small so old profile pictures don't pile up. */
    private fun trimAvatarCache(keep: String) {
        val files = context.cacheDir.listFiles { f -> f.name.startsWith("ras4-avatar-") } ?: return
        if (files.size <= AVATAR_CACHE_MAX) return
        files.sortedBy { it.lastModified() }
            .take(files.size - AVATAR_CACHE_MAX)
            .forEach { if (it.name != keep) runCatching { it.delete() } }
    }

    companion object {
        const val SITE = "https://margy.narez.xyz"
        private const val STORE = "$SITE/store/api"
        private const val PATCHER = "$SITE/api/patcher"
        private const val POLLS = 150
        private const val POLL_DELAY_MS = 2000L
        private const val AVATAR_CACHE_MAX = 32
    }
}
