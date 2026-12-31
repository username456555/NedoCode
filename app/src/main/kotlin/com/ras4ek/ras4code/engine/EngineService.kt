package com.ras4ek.ras4code.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.ras4ek.ras4code.R
import com.ras4ek.ras4code.Ras4App
import com.ras4ek.ras4code.tr
import com.ras4ek.ras4code.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

private const val CHANNEL_ID = "work"
private const val NOTIFICATION_ID = 1

/**
 * Keeps the app process (and opencode inside it) alive while the screen is off or the
 * app is in the background. The ongoing notification shows whether a model is writing.
 */
class EngineService : Service() {
    private val worker = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                tr("Работа в фоне", "Background work"),
                NotificationManager.IMPORTANCE_LOW,
            )
            manager.createNotificationChannel(channel)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        on = true
        val notification = buildNotification(this, working)
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        val app = application as? Ras4App
        if (app != null && !app.engine.running) {
            worker.launch {
                runCatching { app.engine.start() }
                if (app.engine.running) {
                    runCatching {
                        getSystemService(NotificationManager::class.java)
                            .notify(NOTIFICATION_ID, buildNotification(this@EngineService, working))
                    }
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        on = false
        worker.cancel()
        super.onDestroy()
    }

    companion object {
        @Volatile private var on = false
        @Volatile private var working = false

        private fun buildNotification(context: Context, busy: Boolean): Notification {
            val openApp = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val title = if (busy) tr("Модель отвечает", "The model is answering")
            else tr("NedoCode работает в фоне", "NedoCode is running in the background")
            val text = if (busy) tr("Ответ продолжится с выключенным экраном", "The answer continues with the screen off")
            else tr("Движок готов, можно вернуться в приложение", "The engine is ready, come back any time")
            return Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(openApp)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build()
        }

        /** Starts the sticky foreground service; safe to call repeatedly. */
        fun start(context: Context) {
            if (on) return
            on = true
            runCatching { context.startForegroundService(Intent(context, EngineService::class.java)) }
        }

        /** Switches the notification between "answering" and "idle". */
        fun setBusy(context: Context, busy: Boolean) {
            val changed = working != busy
            working = busy
            if (!on) {
                if (busy) start(context)
                return
            }
            if (changed) {
                runCatching {
                    context.getSystemService(NotificationManager::class.java)
                        .notify(NOTIFICATION_ID, buildNotification(context, busy))
                }
            }
        }

        fun stop(context: Context) {
            on = false
            working = false
            runCatching { context.stopService(Intent(context, EngineService::class.java)) }
        }
    }
}
