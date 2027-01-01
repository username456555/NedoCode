package com.ras4ek.ras4code.update

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ras4ek.ras4code.R
import com.ras4ek.ras4code.tr
import com.ras4ek.ras4code.ui.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.concurrent.TimeUnit

object UpdateScheduler {
    const val EXTRA_INSTALL_APK = "install_update_path"
    private const val WORK_NAME = "nedocode_night_update"
    private const val CHANNEL_ID = "updates"
    private const val NOTIFICATION_ID = 3

    /** Delay until the next 02:00 local time. */
    fun delayToNight(now: Long = System.currentTimeMillis()): Long {
        val target = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 2)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= now) add(Calendar.DAY_OF_YEAR, 1)
        }
        return target.timeInMillis - now
    }

    fun schedule(ctx: Context, info: UpdateInfo, delayMs: Long = delayToNight()) {
        val request = OneTimeWorkRequestBuilder<UpdateWorker>()
            .setInitialDelay(delayMs.coerceAtLeast(0L), TimeUnit.MILLISECONDS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInputData(info.toData())
            .addTag("nedocode_update")
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE, request)
    }

    fun notifyReady(ctx: Context, version: String, apkPath: String) {
        ensureChannel(ctx)
        val open = Intent(ctx, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(EXTRA_INSTALL_APK, apkPath)
        }
        val pending = PendingIntent.getActivity(
            ctx, 200, open,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val text = tr("Откройте NedoCode, чтобы установить её.", "Open NedoCode to install it.")
        val note = Notification.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(tr("Обновление $version готово", "Update $version is ready"))
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        runCatching {
            ctx.getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, note)
        }
    }

    fun notifyFailed(ctx: Context, version: String) {
        ensureChannel(ctx)
        val open = PendingIntent.getActivity(
            ctx, 201, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val text = tr("Не удалось скачать обновление. Попробуйте позже.", "Couldn't download the update. Try again later.")
        val note = Notification.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(tr("Обновление $version не установлено", "Update $version wasn't installed"))
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching {
            ctx.getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, note)
        }
    }

    private fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = ctx.getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        tr("Обновления", "Updates"),
                        NotificationManager.IMPORTANCE_DEFAULT,
                    ),
                )
            }
        }
    }
}

class UpdateWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val info = UpdateInfo.fromData(inputData) ?: return Result.failure()
        return try {
            val apk = withContext(Dispatchers.IO) {
                UpdateInstaller.downloadAndPrepare(applicationContext, info, null)
            }
            UpdateScheduler.notifyReady(applicationContext, info.version, apk.absolutePath)
            Result.success()
        } catch (e: Throwable) {
            if (runAttemptCount < 2) {
                Result.retry()
            } else {
                UpdateScheduler.notifyFailed(applicationContext, info.version)
                Result.failure()
            }
        }
    }
}
