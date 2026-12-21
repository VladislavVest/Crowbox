package com.vladislavvest.crowbox.notify

import android.content.Context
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
            withTimeoutOrNull(9 * 60_000L) {
                app.scanner.start()
                app.scanner.awaitIdle()
                app.refiner.awaitIdle()
            }
            return Result.success()
        }
    }
}
