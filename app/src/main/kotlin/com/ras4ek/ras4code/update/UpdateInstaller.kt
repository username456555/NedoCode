package com.ras4ek.ras4code.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import com.ras4ek.ras4code.BuildConfig
import com.ras4ek.ras4code.tr
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Downloads and verifies a new APK, preferring a small bsdiff patch when this build matches. */
object UpdateInstaller {
    fun downloadAndPrepare(
        ctx: Context,
        info: UpdateInfo,
        onProgress: ((Float) -> Unit)? = null,
    ): File {
        val cache = ctx.cacheDir
        val out = File(cache, "NedoCode-update-${info.version}.apk")
        runCatching { out.delete() }

        if (!info.patchUrl.isNullOrBlank() && info.fromVersionCode == BuildConfig.VERSION_CODE) {
            val patchFile = File(cache, "NedoCode-update-${info.version}.patch")
            try {
                runCatching { patchFile.delete() }
                download(info.patchUrl, patchFile, info.patchSize) { p ->
                    onProgress?.invoke((p * 0.18f).coerceIn(0f, 0.18f))
                }
                if (info.patchSha256.isNotBlank() && !sha256(patchFile).equals(info.patchSha256, ignoreCase = true)) {
                    error(tr("Патч повреждён", "Patch is corrupted"))
                }
                val oldApk = File(ctx.applicationInfo.sourceDir)
                if (!oldApk.isFile) error(tr("Не найден установленный APK", "Installed APK not found"))
                val part = File(cache, out.name + ".part")
                runCatching { part.delete() }
                try {
                    onProgress?.invoke(0.18f)
                    ApkDelta.apply(oldApk, patchFile, part) { p ->
                        onProgress?.invoke((0.18f + p * 0.14f).coerceIn(0.18f, 0.32f))
                    }
                    verify(part, info)
                    runCatching { out.delete() }
                    if (!part.renameTo(out)) {
                        part.copyTo(out, overwrite = true)
                        runCatching { part.delete() }
                    }
                    runCatching { patchFile.delete() }
                    onProgress?.invoke(1f)
                    return out
                } catch (e: Throwable) {
                    runCatching { part.delete() }
                    throw e
                }
            } catch (e: Throwable) {
                runCatching { patchFile.delete() }
                // fall through to the full APK when the patch is missing, broken or doesn't match
            }
        }

        download(info.apkUrl, out, info.apkSize) { p -> onProgress?.invoke(p.coerceIn(0f, 1f)) }
        verify(out, info)
        onProgress?.invoke(1f)
        return out
    }

    /** Starts Android's PackageInstaller session for the downloaded APK; returns an error message or null. */
    fun install(ctx: Context, apk: File): String? {
        val installer = ctx.packageManager.packageInstaller
        var sessionId = -1
        return try {
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            params.setSize(apk.length())
            sessionId = installer.createSession(params)
            installer.openSession(sessionId).use { session ->
                session.openWrite("base.apk", 0, apk.length()).use { out ->
                    apk.inputStream().use { input -> input.copyTo(out) }
                    session.fsync(out)
                }
                val callback = Intent(ctx, UpdateInstallReceiver::class.java)
                    .setAction("com.ras4ek.ras4code.UPDATE_INSTALL_RESULT")
                    .putExtra(PackageInstaller.EXTRA_SESSION_ID, sessionId)
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
                val pi = PendingIntent.getBroadcast(ctx, sessionId, callback, flags)
                session.commit(pi.intentSender)
            }
            null
        } catch (e: Throwable) {
            runCatching { if (sessionId >= 0) installer.abandonSession(sessionId) }
            tr(
                "Не удалось запустить установку: ${e.message ?: "ошибка"}",
                "Couldn't start the install: ${e.message ?: "error"}",
            )
        }
    }

    private fun verify(file: File, info: UpdateInfo) {
        if (info.apkSize > 0 && file.length() != info.apkSize) {
            error(tr("Размер APK не совпал", "APK size mismatch"))
        }
        if (info.apkSha256.isNotBlank() && !sha256(file).equals(info.apkSha256, ignoreCase = true)) {
            error(tr("APK повреждён", "APK is corrupted"))
        }
    }

    private fun download(url: String, target: File, expectedSize: Long, onProgress: (Float) -> Unit) {
        runCatching { target.delete() }
        val conn = (URL(url).openConnection() as HttpURLConnection)
        conn.connectTimeout = 20_000
        conn.readTimeout = 120_000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("Accept", "application/octet-stream")
        conn.setRequestProperty("User-Agent", "NedoCode")
        try {
            if (conn.responseCode != 200) {
                error(tr("Не удалось скачать файл: HTTP ${conn.responseCode}", "Couldn't download file: HTTP ${conn.responseCode}"))
            }
            val total = if (expectedSize > 0) expectedSize else conn.contentLengthLong
            var done = 0L
            var lastPct = -1
            conn.inputStream.use { input ->
                FileOutputStream(target).use { output ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        done += n
                        if (done > 300L * 1024 * 1024) error(tr("Файл слишком большой", "The file is too big"))
                        output.write(buf, 0, n)
                        if (total > 0) {
                            val pct = ((done.toDouble() / total.toDouble()) * 100).toInt().coerceIn(0, 100)
                            if (pct != lastPct) {
                                lastPct = pct
                                onProgress((done.toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f))
                            }
                        }
                    }
                }
            }
        } catch (e: Throwable) {
            runCatching { target.delete() }
            throw e
        } finally {
            conn.disconnect()
        }
    }

    fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
