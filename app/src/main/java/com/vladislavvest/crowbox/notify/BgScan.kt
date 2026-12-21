package com.vladislavvest.crowbox.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.vladislavvest.crowbox.MainActivity
import com.vladislavvest.crowbox.R
import com.vladislavvest.crowbox.tr
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.vladislavvest.crowbox.CrowApp
import com.vladislavvest.crowbox.scan.photoPermissions
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.TimeUnit

/** Раз в день, когда телефон на зарядке: ворон сам ищет новые скрины, раскладывает их и, если ИИ включён, проверяет. */
object BgScan {
    private const val WORK = "daily-bg-scan"
    private const val CHANNEL = "bgscan"

    fun schedule(ctx: Context) {
        val wm = WorkManager.getInstance(ctx)
        if (!CrowApp.instance.prefs.bgScan) {
            wm.cancelUniqueWork(WORK)
            return
        }
        val req = PeriodicWorkRequestBuilder<Worker>(1, TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiresCharging(true).setRequiresBatteryNotLow(true).build())
            .setInitialDelay(6, TimeUnit.HOURS)
            .build()
        wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    class Worker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
        override suspend fun doWork(): Result {
            val app = applicationContext as CrowApp
            if (!app.prefs.bgScan) return Result.success()
            if (photoPermissions().none { ContextCompat.checkSelfPermission(app, it) == PackageManager.PERMISSION_GRANTED }) return Result.success()
            // приложение не на экране: если телефон его выгрузит, это не падение ИИ
            if (app.prefs.bgSince == 0L) app.prefs.bgSince = System.currentTimeMillis()
            // WorkManager даёт около 10 минут: ждём чуть меньше, недоделанное ИИ продолжит при открытии
            val before = app.db.cards().allOnce().size
            var aiRan = false
            withTimeoutOrNull(9 * 60_000L) {
                app.scanner.start()
                app.scanner.awaitIdle()
                aiRan = app.refiner.busy
                app.refiner.awaitIdle()
            }
            val added = app.db.cards().allOnce().size - before
            if (added > 0) {
                val moved = if (aiRan) app.refiner.state.value.moved.size else 0
                notify(app, tr("Ворон разобрал новых скринов: $added", "The crow sorted new screenshots: $added") +
                    if (moved > 0) tr(". ИИ переложил: $moved", ". AI moved: $moved") else "")
            }
            return Result.success()
        }

        /** Тихое уведомление, без звука. */
        private fun notify(app: CrowApp, msg: String) {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return
            val nm = app.getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(NotificationChannel(CHANNEL, tr("Разбор в фоне", "Background sorting"), NotificationManager.IMPORTANCE_LOW))
            }
            val open = PendingIntent.getActivity(
                app, 0, Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val n = NotificationCompat.Builder(app, CHANNEL)
                .setSmallIcon(R.drawable.ic_notify)
                .setContentTitle("Crowbox")
                .setContentText(msg)
                .setContentIntent(open)
                .setSilent(true)
                .setAutoCancel(true)
                .build()
            runCatching { NotificationManagerCompat.from(app).notify(8, n) }
        }
    }
}
