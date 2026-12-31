package com.ras4ek.ras4code.phone

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.ras4ek.ras4code.tr
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Optional notification access for the agent: when the person turns NedoCode on in
 * Settings → Notifications → Notification access, the phone_notifications tool can list
 * current notifications. It never stores them; values live only in the listener.
 */
class NotifService : NotificationListenerService() {
    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
    }

    override fun onListenerDisconnected() {
        if (instance === this) instance = null
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    companion object {
        @Volatile
        private var instance: NotifService? = null

        fun connected(): Boolean = instance != null

        fun list(limit: Int = 30): String {
            val service = instance ?: return tr(
                "Доступ к уведомлениям выключен. Включите NedoCode в Настройки → Уведомления → Доступ к уведомлениям (или «Доступ к уведомлениям» в настройках NedoCode).",
                "Notification access is off. Turn on NedoCode in Settings → Notifications → Notification access (or \"Notification access\" in NedoCode settings).",
            )
            val notes = runCatching { service.activeNotifications }.getOrNull()
                ?: return tr("Не удалось прочитать уведомления.", "Couldn't read notifications.")
            val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
            val rows = notes.asSequence()
                .filter { it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }
                .sortedByDescending { it.postTime }
                .mapNotNull { sbn -> format(service, sbn, timeFormat) }
                .take(limit.coerceIn(1, 80))
                .toList()
            return if (rows.isEmpty()) {
                tr("Активных уведомлений нет.", "There are no active notifications.")
            } else {
                tr("Уведомления (${rows.size}):", "Notifications (${rows.size}):") + "\n" + rows.joinToString("\n")
            }
        }

        private fun format(service: NotifService, sbn: StatusBarNotification, timeFormat: SimpleDateFormat): String? {
            val n = sbn.notification
            val extras = n.extras ?: return null
            val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
            val big = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()
            val small = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()
            val body = (big?.takeIf { it.isNotEmpty() } ?: small.orEmpty())
                .replace(Regex("\\s+"), " ")
                .take(300)
            if (title.isEmpty() && body.isEmpty()) return null
            val app = runCatching {
                val pm = service.packageManager
                pm.getApplicationLabel(pm.getApplicationInfo(sbn.packageName, 0)).toString()
            }.getOrElse { sbn.packageName }
            val time = timeFormat.format(Date(sbn.postTime))
            val parts = buildList {
                add("[$time] $app")
                if (title.isNotEmpty()) add(": $title")
                if (body.isNotEmpty()) add(" — $body")
            }
            return "• " + parts.joinToString("")
        }
    }
}
