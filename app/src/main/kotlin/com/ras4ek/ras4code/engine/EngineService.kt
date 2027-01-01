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
import android.os.PowerManager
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
private const val ALERT_CHANNEL_ID = "agent_alerts"
private const val ALERT_NOTIFICATION_ID = 2

/**
 * Keeps the app process (and opencode inside it) alive while the screen is off or the
 * app is in the background. The ongoing notification shows whether a model is writing,
 * and a dismissible shade notification tells the person when the agent keeps working
 * after they leave the app or turn the screen off.
 */
class EngineService : Service() {
    private val worker = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureWorkChannel(this)
        ensureAlertChannel(this)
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
        updateWakeLock(this, working)
        if (app != null) {
            // Make sure the process-wide brain is alive so streaming continues after returning from background.
            runCatching { app.brain }
            if (!app.engine.running) {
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
        }
        return START_STICKY
    }

    override fun onDestroy() {
        on = false
        updateWakeLock(this, false)
        worker.cancel()
        super.onDestroy()
    }

    companion object {
        @Volatile private var on = false
        @Volatile private var working = false
        @Volatile private var appVisible = true
        @Volatile private var alertPosted = false
        @Volatile private var wakeLock: PowerManager.WakeLock? = null

        /** Keeps the CPU awake while the model is answering in the background or with the screen off. */
        private fun updateWakeLock(context: Context, hold: Boolean) {
            runCatching {
                if (hold) {
                    val manager = context.getSystemService(PowerManager::class.java)
                    var lock = wakeLock
                    if (lock == null) {
                        lock = manager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "NedoCode:agent")
                        lock.setReferenceCounted(false)
                        wakeLock = lock
                    }
                    if (!lock.isHeld) lock.acquire(6 * 60 * 60 * 1000L)
                } else {
                    wakeLock?.let { if (it.isHeld) it.release() }
                }
            }
        }

        private fun ensureWorkChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= 26) {
                val manager = context.getSystemService(NotificationManager::class.java)
                if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                    manager.createNotificationChannel(
                        NotificationChannel(
                            CHANNEL_ID,
                            tr("Работа в фоне", "Background work"),
                            NotificationManager.IMPORTANCE_LOW,
                        ),
                    )
                }
            }
        }

        private fun ensureAlertChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= 26) {
                val manager = context.getSystemService(NotificationManager::class.java)
                if (manager.getNotificationChannel(ALERT_CHANNEL_ID) == null) {
                    manager.createNotificationChannel(
                        NotificationChannel(
                            ALERT_CHANNEL_ID,
                            tr("Агент в фоне", "Agent in the background"),
                            NotificationManager.IMPORTANCE_DEFAULT,
                        ),
                    )
                }
            }
        }

        private fun openApp(context: Context, requestCode: Int): PendingIntent = PendingIntent.getActivity(
            context,
            requestCode,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        private fun buildNotification(context: Context, busy: Boolean): Notification {
            val title = if (busy) tr("Модель отвечает", "The model is answering")
            else tr("NedoCode работает в фоне", "NedoCode is running in the background")
            val text = if (busy) tr("Ответ продолжится с выключенным экраном", "The answer continues with the screen off")
            else tr("Движок готов, можно вернуться в приложение", "The engine is ready, come back any time")
            return Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(openApp(context, 0))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build()
        }

        /** True when the app is in the background and the agent is working or just finished. */
        private fun postAlert(context: Context, done: Boolean) {
            if (!done && alertPosted) return
            alertPosted = true
            ensureAlertChannel(context)
            val title = if (done) tr("Агент закончил работу", "The agent has finished")
            else tr("Агент работает в фоне", "The agent is working in the background")
            val text = if (done) tr("Ответ готов — нажмите, чтобы открыть NedoCode", "The answer is ready — tap to open NedoCode")
            else tr("Можно свернуть приложение или выключить экран", "You can leave the app or turn off the screen")
            val note = Notification.Builder(context, ALERT_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setContentIntent(openApp(context, 1))
                .setAutoCancel(true)
                .setOnlyAlertOnce(false)
                .build()
            runCatching {
                context.getSystemService(NotificationManager::class.java).notify(ALERT_NOTIFICATION_ID, note)
            }
        }

        private fun clearAlert(context: Context) {
            alertPosted = false
            runCatching {
                context.getSystemService(NotificationManager::class.java).cancel(ALERT_NOTIFICATION_ID)
            }
        }

        /** Called by the activity when it comes to the foreground or leaves it. */
        fun setAppVisible(context: Context, visible: Boolean) {
            appVisible = visible
            if (visible) {
                clearAlert(context)
            } else if (working) {
                postAlert(context, false)
            }
        }

        /** Starts the sticky foreground service; safe to call repeatedly. */
        fun start(context: Context) {
            if (on) return
            on = true
            runCatching { context.startForegroundService(Intent(context, EngineService::class.java)) }
        }

        /** Switches the ongoing notification between "answering" and "idle" and posts alerts. */
        fun setBusy(context: Context, busy: Boolean) {
            val changed = working != busy
            working = busy
            updateWakeLock(context, busy)
            if (!on && busy) start(context)
            if (on && changed) {
                runCatching {
                    context.getSystemService(NotificationManager::class.java)
                        .notify(NOTIFICATION_ID, buildNotification(context, busy))
                }
            }
            when {
                busy -> if (!appVisible) postAlert(context, false)
                alertPosted -> if (appVisible) clearAlert(context) else postAlert(context, true)
            }
        }

        fun stop(context: Context) {
            on = false
            working = false
            alertPosted = false
            updateWakeLock(context, false)
            runCatching {
                context.getSystemService(NotificationManager::class.java).cancel(ALERT_NOTIFICATION_ID)
            }
            runCatching { context.stopService(Intent(context, EngineService::class.java)) }
        }
    }
}
