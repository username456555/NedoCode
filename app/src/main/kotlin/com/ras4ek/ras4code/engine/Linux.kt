package com.ras4ek.ras4code.engine

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** Result of one shell command run in the agent's sandbox. */
data class ShellResult(val code: Int, val output: String)

/**
 * Alpine Linux for the agent. NedoCode downloads Alpine's minirootfs and runs it through
 * proot (lib/libproot.so); once installed, opencode's SHELL becomes lib/liblinux.so, so
 * every command the model runs lands in Alpine and gets apk for whatever it needs.
 */
class Linux(private val context: Context, private val engine: Engine) {
    private val dir get() = File(context.filesDir, "linux")
    val rootfs get() = File(dir, "rootfs")
    private val libs get() = context.applicationInfo.nativeLibraryDir

    val installed get() = File(rootfs, "etc/alpine-release").isFile
    val version get() = File(rootfs, "etc/alpine-release").takeIf { it.isFile }?.readText()?.trim()

    /**
     * Environment that moves opencode's shell into Alpine. The variable names are read by
     * the native launchers (liblinux.so / libprootloader.so), so they stay as they are.
     */
    fun env(enabled: Boolean): Map<String, String> {
        if (!enabled || !installed) return emptyMap()
        val tmp = File(context.cacheDir, "proot").apply { mkdirs() }
        return mapOf(
            "SHELL" to "$libs/liblinux.so",
            "MARGY_PROOT" to "$libs/libproot.so",
            "MARGY_PROOT_LOADER" to "$libs/libprootloader.so",
            "MARGY_PROOT_TMP" to tmp.absolutePath,
            "MARGY_ROOTFS" to rootfs.absolutePath,
            "MARGY_FILES" to context.filesDir.absolutePath,
            "MARGY_CACHE" to context.cacheDir.absolutePath,
        )
    }

    /** Alpine doesn't know Android's DNS; it gets the phone's own servers. */
    fun writeResolv(servers: String) {
        if (!installed) return
        runCatching {
            val target = File(rootfs, "etc/resolv.conf")
            if (target.exists() || target.parentFile?.isDirectory == true) {
                target.delete()
                target.writeText(servers)
            }
        }
    }

    /** Downloads the newest minirootfs of the pinned Alpine branch and unpacks it with Android's tar. */
    suspend fun install(progress: (Long, Long) -> Unit) = withContext(Dispatchers.IO) {
        val yaml = URL("$BASE/latest-releases.yaml").openStream().bufferedReader().use { it.readText() }
        val block = yaml.split("\n-").firstOrNull { "flavor: alpine-minirootfs" in it }
            ?: error("Alpine: no minirootfs in latest-releases.yaml")
        fun field(name: String): String = Regex("""(?m)^\s*$name:\s*(\S+)""").find(block)?.groupValues?.get(1)
            ?: error("Alpine: no $name")
        val file = field("file")
        val expected = field("sha256")
        dir.mkdirs()
        val archive = File(dir, "rootfs.tar.gz")
        val digest = MessageDigest.getInstance("SHA-256")
        val c = URL("$BASE/$file").openConnection() as HttpURLConnection
        c.connectTimeout = 20_000
        c.readTimeout = 60_000
        c.setRequestProperty("User-Agent", "NedoCode")
        try {
            if (c.responseCode != 200) error("Alpine: HTTP ${c.responseCode}")
            val total = c.contentLengthLong
            var done = 0L
            c.inputStream.use { input ->
                archive.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        digest.update(buf, 0, n)
                        done += n
                        progress(done, total)
                    }
                }
            }
        } catch (e: Exception) {
            archive.delete()
            throw e
        } finally {
            c.disconnect()
        }
        val got = digest.digest().joinToString("") { "%02x".format(it) }
        if (!got.equals(expected, ignoreCase = true)) {
            archive.delete()
            error("Alpine: the download is damaged (sha256)")
        }

        val fresh = File(dir, "rootfs.new")
        wipe(fresh)
        fresh.mkdirs()
        val tar = ProcessBuilder("/system/bin/tar", "xzf", archive.absolutePath, "-C", fresh.absolutePath)
            .redirectErrorStream(true).start()
        val output = tar.inputStream.bufferedReader().use { it.readText() }
        val code = tar.waitFor()
        if (code != 0 || !File(fresh, "etc/alpine-release").isFile) {
            wipe(fresh)
            error("tar: $output")
        }
        archive.delete()
        wipe(rootfs)
        if (!fresh.renameTo(rootfs)) {
            wipe(fresh)
            error("Alpine: couldn't move rootfs into place")
        }
        File(rootfs, "root").mkdirs()
    }

    /** Runs one command inside Alpine, the same way opencode will, and returns its output. */
    suspend fun run(command: String, servers: String): String =
        runIn(engine.workspace, command, servers).output

    /** Runs a command with exit code and a timeout; output is streamed so a hang can be stopped. */
    suspend fun runIn(
        workdir: File,
        command: String,
        servers: String,
        timeoutMs: Long = 600_000L,
    ): ShellResult = withContext(Dispatchers.IO) {
        if (!installed) return@withContext ShellResult(127, "Alpine isn't installed yet.")
        writeResolv(servers)
        val pb = ProcessBuilder("$libs/liblinux.so", "-c", command)
            .directory(if (workdir.isDirectory) workdir else engine.workspace)
            .redirectErrorStream(true)
        pb.environment().putAll(engine.baseEnv() + env(true))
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
            return@withContext ShellResult(124, out + "\n[timeout after ${timeoutMs / 1000}s]")
        }
        reader.join(2000)
        val out = synchronized(text) { text.toString() }.trim()
        ShellResult(p.exitValue(), out)
    }

    fun remove() {
        wipe(dir)
    }

    /**
     * Deletes a tree without following symlinks. The rootfs is full of them, and one that
     * points at /storage must never take the person's own files along.
     */
    private fun wipe(root: File) {
        val start = root.toPath()
        if (!Files.exists(start, LinkOption.NOFOLLOW_LINKS)) return
        runCatching {
            Files.walkFileTree(start, object : SimpleFileVisitor<Path>() {
                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    runCatching { Files.deleteIfExists(file) }
                    return FileVisitResult.CONTINUE
                }

                override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult {
                    runCatching { Files.deleteIfExists(file) }
                    return FileVisitResult.CONTINUE
                }

                override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
                    runCatching { Files.deleteIfExists(dir) }
                    return FileVisitResult.CONTINUE
                }
            })
        }
        if (Files.exists(start, LinkOption.NOFOLLOW_LINKS)) start.toFile().deleteRecursively()
    }

    companion object {
        private const val BASE = "https://dl-cdn.alpinelinux.org/alpine/v3.22/releases/aarch64"
    }
}
