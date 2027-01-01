package com.ras4ek.ras4code.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Everything NedoCode remembers on its own. Chats, keys and providers stay inside opencode;
 * this file only holds the app's look and personal choices.
 */
data class Prefs(
    val model: String? = null,
    val favourites: List<String> = emptyList(),
    val recent: List<String> = emptyList(),
    /** Chats pinned to the top of the drawer. */
    val pinned: List<String> = emptyList(),
    /** Pinned messages per chat: session id -> message ids. */
    val pinnedMessages: Map<String, List<String>> = emptyMap(),
    /** Thinking level picked per model ref; empty means the model's own default. */
    val variants: Map<String, String> = emptyMap(),
    val theme: String = "dark",
    /** Optional custom accent colour in #RRGGBB; empty follows the chosen theme. */
    val accent: String = "",
    /** Built-in live background: none, aurora, neon, newyear, stars, sunset, ocean, sakura or fireflies. */
    val background: String = "none",
    /** Optional picture from the gallery used as the chat background (copied into app files). */
    val wallpaper: String = "",
    /** What moves over a custom wallpaper: auto, none, snow, stars, bokeh or rain. */
    val wallpaperEffect: String = "auto",
    /** Last opened chat, restored on launch so an answer still running is picked up. */
    val lastSession: String = "",
    /** Control of the phone is on; phone_* tools only exist while it is. */
    val phoneControl: Boolean = false,
    val dynamic: Boolean = false,
    /** Hold the display on its highest available refresh rate while NedoCode is open. */
    val highRefresh: Boolean = false,
    /** Where new chats work; empty means the app's own workspace. */
    val folder: String = "",
    /** Run the agent's commands in Alpine once it is installed. */
    val linux: Boolean = true,
    /** Mirror chats to the Margy account. */
    val sync: Boolean = false,
    /** Context window for on-device models: bigger remembers more but eats RAM. */
    val localContext: Int = 16384,
    /** On-device models get opencode's tools too; off, they only chat with a much shorter prompt. */
    val localTools: Boolean = false,
    /** Text scale for the whole app: 1 is the system default, 0.8-1.4 is allowed. */
    val fontScale: Float = 1f,
    /** Keep the screen on while the model is answering. */
    val keepAwake: Boolean = false,
    /** Follow a day/night schedule (light 7-19, dark at night) instead of the chosen theme. */
    val autoTheme: Boolean = false,
    /** Save a fresh automatic backup once a day into Downloads/NedoCode. */
    val autoBackup: Boolean = false,
    /** Composer quick prompts, one per line. */
    val quickPrompts: String = "",
    /** Optional user message bubble colour in #RRGGBB; empty follows the theme. */
    val bubbleColor: String = "",
) {
    fun json(): JSONObject = jsonOf(
        "model" to model,
        "favourites" to JSONArray(favourites),
        "recent" to JSONArray(recent),
        "pinned" to JSONArray(pinned),
        "pinnedMessages" to JSONObject().apply { for ((key, value) in pinnedMessages) put(key, JSONArray(value)) },
        "variants" to JSONObject().apply { for ((key, value) in variants) put(key, value) },
        "theme" to theme,
        "accent" to accent,
        "background" to background,
        "wallpaper" to wallpaper,
        "wallpaperEffect" to wallpaperEffect,
        "lastSession" to lastSession,
        "phoneControl" to phoneControl,
        "dynamic" to dynamic,
        "highRefresh" to highRefresh,
        "folder" to folder,
        "linux" to linux,
        "sync" to sync,
        "localContext" to localContext,
        "localTools" to localTools,
        "fontScale" to fontScale,
        "keepAwake" to keepAwake,
        "autoTheme" to autoTheme,
        "autoBackup" to autoBackup,
        "quickPrompts" to quickPrompts,
        "bubbleColor" to bubbleColor,
    )

    companion object {
        private const val FILE_NAME = "prefs.json"

        private fun file(context: Context) = File(context.filesDir, FILE_NAME)

        fun fromJson(obj: JSONObject): Prefs {
            val loadedVariants = obj.optJSONObject("variants")?.let { map ->
                val result = LinkedHashMap<String, String>()
                val keys = map.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    result[key] = map.optString(key)
                }
                result
            }.orEmpty()
            val loadedPinnedMessages = obj.optJSONObject("pinnedMessages")?.let { map ->
                val result = LinkedHashMap<String, List<String>>()
                val keys = map.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val ids = map.optJSONArray(key).strings()
                    if (ids.isNotEmpty()) result[key] = ids
                }
                result
            }.orEmpty()
            return Prefs(
                model = obj.str("model"),
                favourites = obj.optJSONArray("favourites").strings(),
                recent = obj.optJSONArray("recent").strings(),
                pinned = obj.optJSONArray("pinned").strings(),
                pinnedMessages = loadedPinnedMessages,
                variants = loadedVariants,
                theme = if (obj.str("theme") == "light") "light" else "dark",
                accent = obj.str("accent") ?: "",
                background = (obj.str("background") ?: "none").let { if (it == "auto" || it == "") "none" else it },
                wallpaper = obj.str("wallpaper") ?: "",
                wallpaperEffect = obj.str("wallpaperEffect") ?: "auto",
                lastSession = obj.str("lastSession") ?: "",
                phoneControl = obj.optBoolean("phoneControl", false),
                dynamic = obj.optBoolean("dynamic", false),
                highRefresh = obj.optBoolean("highRefresh", false),
                folder = obj.str("folder") ?: "",
                linux = obj.optBoolean("linux", true),
                sync = obj.optBoolean("sync", false),
                localContext = obj.optInt("localContext", 16384),
                localTools = obj.optBoolean("localTools", false),
                fontScale = obj.optDouble("fontScale", 1.0).toFloat().let { if (it.isFinite()) it.coerceIn(0.8f, 1.4f) else 1f },
                keepAwake = obj.optBoolean("keepAwake", false),
                autoTheme = obj.optBoolean("autoTheme", false),
                autoBackup = obj.optBoolean("autoBackup", false),
                quickPrompts = obj.str("quickPrompts") ?: "",
                bubbleColor = obj.str("bubbleColor") ?: "",
            )
        }

        fun load(context: Context): Prefs {
            val disk = file(context)
            val obj = if (disk.isFile) runCatching { JSONObject(disk.readText()) }.getOrNull() else null
            return if (obj == null) Prefs() else fromJson(obj)
        }

        fun save(context: Context, prefs: Prefs) {
            val target = file(context)
            val tmp = File(context.filesDir, "$FILE_NAME.tmp")
            runCatching {
                tmp.writeText(prefs.json().toString(1))
                if (!tmp.renameTo(target)) {
                    target.writeText(tmp.readText())
                    tmp.delete()
                }
            }
        }
    }
}
