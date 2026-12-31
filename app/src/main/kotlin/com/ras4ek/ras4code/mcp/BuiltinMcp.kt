package com.ras4ek.ras4code.mcp

import android.content.Context
import com.ras4ek.ras4code.Brain
import com.ras4ek.ras4code.BuildTools
import com.ras4ek.ras4code.MapTools
import com.ras4ek.ras4code.TeamTools
import com.ras4ek.ras4code.data.jsonOf
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean

/** A tool the app offers to the model over MCP. */
class McpTool(
    val name: String,
    val description: String,
    val schema: JSONObject,
    val call: (JSONObject) -> McpResult,
)

/** What a tool call returns, in the shape MCP's `tools/call` expects. */
class McpResult(val content: JSONArray, val isError: Boolean = false) {
    fun toJson(): JSONObject =
        JSONObject().put("content", content).put("isError", isError)

    companion object {
        fun text(text: String, error: Boolean = false): McpResult =
            McpResult(
                JSONArray().put(JSONObject().put("type", "text").put("text", text)),
                error,
            )

        fun image(base64: String, mime: String = "image/jpeg", text: String? = null): McpResult {
            val blocks = JSONArray()
            if (!text.isNullOrEmpty()) {
                blocks.put(JSONObject().put("type", "text").put("text", text))
            }
            blocks.put(
                JSONObject().put("type", "image").put("data", base64).put("mimeType", mime),
            )
            return McpResult(blocks)
        }
    }
}

fun toolSchema(required: List<String> = emptyList(), vararg props: Pair<String, JSONObject>): JSONObject {
    val properties = JSONObject()
    for ((name, spec) in props) properties.put(name, spec)
    val needed = JSONArray()
    for (name in required) needed.put(name)
    return JSONObject()
        .put("type", "object")
        .put("properties", properties)
        .put("required", needed)
}

fun stringProp(description: String, enumValues: List<String>? = null): JSONObject {
    val spec = JSONObject().put("type", "string").put("description", description)
    if (enumValues != null) {
        val allowed = JSONArray()
        for (value in enumValues) allowed.put(value)
        spec.put("enum", allowed)
    }
    return spec
}

fun stringListProp(description: String): JSONObject =
    JSONObject()
        .put("type", "array")
        .put("description", description)
        .put("items", JSONObject().put("type", "string"))

fun intProp(description: String): JSONObject =
    JSONObject().put("type", "integer").put("description", description)

fun numberProp(description: String): JSONObject =
    JSONObject().put("type", "number").put("description", description)

fun boolProp(description: String): JSONObject =
    JSONObject().put("type", "boolean").put("description", description)

/**
 * NedoCode's built-in Model Context Protocol server. It listens on the loopback interface
 * and speaks the legacy Streamable HTTP dialect, which opencode understands as a remote MCP
 * server. The URL path selects the tool group: `/phone` or `/chat`, and opencode
 * prefixes the exposed tools with that name, giving `phone_*` and `chat_*`.
 *
 * The server lives on the Application object so that when the activity is recreated the
 * address and bearer token stay the same for the already-running opencode process. Tools
 * are resolved from the current Brain on every request, so preference changes apply at once.
 */
class BuiltinMcp(private val context: Context) {
    private val chatTools = ChatTools(context)
    private val teamTools = TeamTools(context)
    private val buildTools = BuildTools(context)
    private val mapTools = MapTools(context)

    @Volatile
    private var brain: Brain? = null

    @Volatile
    var port: Int = 0
        private set

    private val token: String = run {
        val raw = ByteArray(24)
        SecureRandom().nextBytes(raw)
        Base64.getUrlEncoder().withoutPadding().encodeToString(raw)
    }
    private val active = AtomicBoolean(false)
    private var listener: ServerSocket? = null

    fun bind(brain: Brain) {
        this.brain = brain
    }

    @Synchronized
    fun start() {
        if (active.get() || port > 0) return
        val socket = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        listener = socket
        port = socket.localPort
        active.set(true)
        Thread({
            while (active.get()) {
                val client = try {
                    socket.accept()
                } catch (_: Exception) {
                    if (!active.get()) break
                    continue
                }
                Thread({ handleClient(client) }, "ras4-mcp-conn").apply {
                    isDaemon = true
                    start()
                }
            }
        }, "ras4-mcp-listener").apply {
            isDaemon = true
            start()
        }
    }

    @Synchronized
    fun stop() {
        active.set(false)
        port = 0
        runCatching { listener?.close() }
        listener = null
    }

    /** Server entries to merge into opencode's in-memory configuration. */
    fun serversConfig(): JSONObject {
        val servers = JSONObject()
        if (port <= 0) return servers
        if (brain?.prefs?.phoneControl == true) {
            servers.put("phone", remoteEntry("phone"))
        }
        servers.put("chat", remoteEntry("chat"))
        return servers
    }

    private fun remoteEntry(name: String): JSONObject = jsonOf(
        "type" to "remote",
        "url" to "http://127.0.0.1:$port/$name",
        "headers" to JSONObject().put("Authorization", "Bearer $token"),
        "oauth" to false,
        "protocol" to "legacy",
    )

    private fun toolsFor(group: String): List<McpTool> {
        val current = brain ?: return emptyList()
        return when (group) {
            "phone" -> if (current.prefs.phoneControl) current.phoneTools.definitions() else emptyList()
            "chat" -> chatTools.definitions(current) + teamTools.definitions(current) + buildTools.definitions(current) + mapTools.definitions(current)
            else -> emptyList()
        }
    }

    // ---- one HTTP connection -------------------------------------------------

    private fun handleClient(client: Socket) {
        try {
            client.soTimeout = 30_000
            val input = BufferedInputStream(client.getInputStream())
            val head = readHead(input) ?: return
            val lines = head.split("\r\n")
            val requestLine = lines.firstOrNull().orEmpty().split(" ")
            val method = requestLine.getOrNull(0).orEmpty()
            val target = requestLine.getOrNull(1).orEmpty()
            val path = target.substringBefore('?')
            val headers = HashMap<String, String>()
            for (line in lines.drop(1)) {
                val colon = line.indexOf(':')
                if (colon <= 0) continue
                headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
            }

            if (headers["authorization"] != "Bearer $token") {
                reply(client, 401, JSONObject().put("error", "unauthorized").toString())
                return
            }
            val group = when (path) {
                "/phone" -> "phone"
                "/chat" -> "chat"
                else -> {
                    reply(client, 404, JSONObject().put("error", "not found").toString())
                    return
                }
            }
            if (method != "POST") {
                reply(
                    client,
                    405,
                    JSONObject().put("error", "method not allowed").toString(),
                    extra = "Allow: POST\r\n",
                )
                return
            }
            val length = headers["content-length"]?.toIntOrNull() ?: 0
            if (length < 0) {
                reply(client, 400, rpcError(JSONObject.NULL, -32700, "Parse error").toString())
                return
            }
            if (length > MAX_BODY) {
                reply(client, 413, JSONObject().put("error", "too large").toString())
                return
            }
            val body = readBody(input, length)
            val parsed = try {
                JSONTokener(body).nextValue()
            } catch (_: Exception) {
                reply(client, 400, rpcError(JSONObject.NULL, -32700, "Parse error").toString())
                return
            }
            when (parsed) {
                is JSONArray -> {
                    val answers = JSONArray()
                    for (index in 0 until parsed.length()) {
                        val item = parsed.optJSONObject(index) ?: continue
                        dispatch(group, item)?.let { answers.put(it) }
                    }
                    if (answers.length() == 0) reply(client, 202, null)
                    else reply(client, 200, answers.toString())
                }
                is JSONObject -> {
                    val answer = dispatch(group, parsed)
                    if (answer == null) reply(client, 202, null)
                    else reply(client, 200, answer.toString())
                }
                else -> reply(
                    client,
                    400,
                    rpcError(JSONObject.NULL, -32600, "Invalid Request").toString(),
                )
            }
        } catch (_: Exception) {
            // a dropped connection is normal; the next request opens a new one
        } finally {
            runCatching { client.close() }
        }
    }

    /** Reads the request line and headers, stopping before the blank line and body. */
    private fun readHead(input: InputStream): String? {
        val buffer = ByteArrayOutputStream()
        var state = 0
        while (state < 4) {
            val byte = input.read()
            if (byte < 0) return null
            if (buffer.size() > MAX_HEAD) return null
            buffer.write(byte)
            state = when {
                byte == '\r'.code && (state == 0 || state == 2) -> state + 1
                byte == '\n'.code && (state == 1 || state == 3) -> state + 1
                else -> 0
            }
        }
        // Drop the trailing CRLFCRLF so the split yields only the request line and headers.
        return buffer.toString("UTF-8").removeSuffix("\r\n\r\n")
    }

    private fun readBody(input: InputStream, length: Int): String {
        val bytes = ByteArray(length)
        var filled = 0
        while (filled < length) {
            val got = input.read(bytes, filled, length - filled)
            if (got < 0) break
            filled += got
        }
        return String(bytes, 0, filled, Charsets.UTF_8)
    }

    // ---- JSON-RPC ------------------------------------------------------------

    private fun dispatch(group: String, request: JSONObject): JSONObject? {
        val method = request.optString("method")
        val hasId = request.has("id") && !request.isNull("id")
        if (!hasId) return null
        val id = request.opt("id")
        fun ok(result: Any?): JSONObject =
            JSONObject().put("jsonrpc", "2.0").put("id", id).put("result", result)

        return when (method) {
            "initialize" -> {
                val asked = request.optJSONObject("params")?.optString("protocolVersion").orEmpty()
                val version = if (asked in PROTOCOL_VERSIONS) asked else DEFAULT_VERSION
                ok(
                    jsonOf(
                        "protocolVersion" to version,
                        "capabilities" to jsonOf("tools" to jsonOf("listChanged" to false)),
                        "serverInfo" to jsonOf("name" to "ras4-$group", "version" to "1.0.0"),
                    ),
                )
            }
            "ping" -> ok(JSONObject())
            "tools/list" -> {
                val list = JSONArray()
                for (tool in toolsFor(group)) {
                    list.put(
                        jsonOf(
                            "name" to tool.name,
                            "description" to tool.description,
                            "inputSchema" to tool.schema,
                        ),
                    )
                }
                ok(jsonOf("tools" to list))
            }
            "tools/call" -> {
                val params = request.optJSONObject("params") ?: JSONObject()
                val name = params.optString("name")
                val arguments = params.optJSONObject("arguments") ?: JSONObject()
                val tool = toolsFor(group).firstOrNull { it.name == name }
                if (tool == null) {
                    ok(McpResult.text("No tool named \"$name\" is available here.", true).toJson())
                } else {
                    val result = try {
                        tool.call(arguments)
                    } catch (error: Throwable) {
                        McpResult.text(error.message ?: error.toString(), true)
                    }
                    ok(result.toJson())
                }
            }
            else -> when {
                method.startsWith("notifications/") -> null
                else -> rpcError(id, -32601, "Method not found: $method")
            }
        }
    }

    private fun rpcError(id: Any?, code: Int, message: String): JSONObject =
        JSONObject()
            .put("jsonrpc", "2.0")
            .put("id", id ?: JSONObject.NULL)
            .put("error", JSONObject().put("code", code).put("message", message))

    private fun reply(client: Socket, code: Int, body: String?, extra: String = "") {
        val payload = body?.toByteArray(Charsets.UTF_8) ?: ByteArray(0)
        val reason = when (code) {
            200 -> "OK"
            202 -> "Accepted"
            400 -> "Bad Request"
            401 -> "Unauthorized"
            404 -> "Not Found"
            405 -> "Method Not Allowed"
            413 -> "Payload Too Large"
            else -> "Error"
        }
        val headers = buildString {
            append("HTTP/1.1 ").append(code).append(' ').append(reason).append("\r\n")
            if (body != null) append("Content-Type: application/json\r\n")
            append("Content-Length: ").append(payload.size).append("\r\n")
            append(extra)
            append("Connection: close\r\n\r\n")
        }
        val output = client.getOutputStream()
        output.write(headers.toByteArray(Charsets.UTF_8))
        if (payload.isNotEmpty()) output.write(payload)
        output.flush()
    }

    companion object {
        private const val MAX_BODY = 16 * 1024 * 1024
        private const val MAX_HEAD = 64 * 1024
        private const val DEFAULT_VERSION = "2025-11-25"
        private val PROTOCOL_VERSIONS = listOf(
            "2024-11-05", "2025-03-26", "2025-06-18", "2025-11-25", "2026-07-28",
        )
    }
}
