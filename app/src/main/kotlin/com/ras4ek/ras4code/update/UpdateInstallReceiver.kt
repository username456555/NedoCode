package com.ras4ek.ras4code.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import com.ras4ek.ras4code.tr

/** Receives the result of an in-app update install started through PackageInstaller. */
class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)

        // Android is showing its own confirmation dialog; bring it to the front.
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val confirm = if (Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_INTENT) as? Intent
            }
            if (confirm != null) {
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(confirm) }
                    .onFailure {
                        lastMessage = tr(
                            "Не удалось открыть окно установки: ${it.message ?: "ошибка"}",
                            "Couldn't open the install window: ${it.message ?: "error"}",
                        )
                    }
            } else {
                lastMessage = tr("Android не смог показать окно установки.", "Android couldn't show the install window.")
            }
            return
        }

        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
        lastMessage = when (status) {
            PackageInstaller.STATUS_SUCCESS -> tr("Установлено", "Installed")
            PackageInstaller.STATUS_FAILURE_ABORTED -> tr("Установка отменена", "Install cancelled")
            PackageInstaller.STATUS_FAILURE_CONFLICT ->
                tr("Конфликт подписи или версии", "Signature or version conflict")
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                tr("Несовместимо с этим телефоном", "Incompatible with this phone")
            PackageInstaller.STATUS_FAILURE_STORAGE -> tr("Не хватает места для установки", "Not enough space to install")
            PackageInstaller.STATUS_FAILURE_BLOCKED -> tr("Система заблокировала установку", "The system blocked the install")
            PackageInstaller.STATUS_FAILURE_INVALID -> tr("Файл APK повреждён", "The APK file is damaged")
            else -> tr("Установка не удалась", "Install failed") + " ($status)" +
                if (message.isNotBlank()) ": $message" else ""
        }
    }

    companion object {
        @Volatile
        var lastMessage: String? = null
    }
}
