package com.vladislavvest.crowbox.notify

import com.vladislavvest.crowbox.tr

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.vladislavvest.crowbox.CrowApp
import com.vladislavvest.crowbox.MainActivity
import com.vladislavvest.crowbox.R
import java.util.Calendar
import java.util.concurrent.TimeUnit

/** Раз в неделю: «У тебя 3 фильма в планах 🍿». */
object Reminder {
    private const val WORK = "weekly-reminder"
    private const val CHANNEL = "reminders"

    fun schedule(ctx: Context) {
        val wm = WorkManager.getInstance(ctx)
        if (!CrowApp.instance.prefs.weeklyReminder) {
            wm.cancelUniqueWork(WORK)
            return
        }
        val req = PeriodicWorkRequestBuilder<Worker>(7, TimeUnit.DAYS)
            .setInitialDelay(7, TimeUnit.DAYS)
            .build()
        wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    /** Ночью не будим: сколько ждать до десяти утра, или 0, если сейчас день. */
    fun untilMorning(now: Calendar): Long {
        if (now.get(Calendar.HOUR_OF_DAY) in 9..21) return 0
        val morning = (now.clone() as Calendar).apply {
            if (get(Calendar.HOUR_OF_DAY) >= 22) add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 10); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0)
        }
        return morning.timeInMillis - now.timeInMillis
    }

    /** Текст напоминания по самой «наполненной» категории, или null, если в планах пусто. */
    fun text(todoByCat: List<Triple<String, String, Int>>): String? {
        val top = todoByCat.filter { it.third > 0 }.maxByOrNull { it.third } ?: return null
        val (emoji, title, n) = top
        return tr("$emoji $title: в планах $n. Загляни в Crowbox", "$emoji $title: $n to do. Take a look in Crowbox")
    }

    class Worker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
        override suspend fun doWork(): Result {
            val app = applicationContext as CrowApp
            if (!app.prefs.weeklyReminder) return Result.success()
            val wait = untilMorning(Calendar.getInstance())
            if (wait > 0) {
                val later = OneTimeWorkRequestBuilder<Worker>().setInitialDelay(wait, TimeUnit.MILLISECONDS).build()
                WorkManager.getInstance(app).enqueueUniqueWork("$WORK-morning", ExistingWorkPolicy.KEEP, later)
                return Result.success()
            }
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return Result.success()
            val cats = app.db.cards().categoriesOnce()
            val counts = app.db.cards().countsOnce()
            val rows = counts.filter { it.category !in app.prefs.lockedCats }.mapNotNull { c ->
                val cat = cats.firstOrNull { it.key == c.category } ?: return@mapNotNull null
                Triple(cat.emoji, cat.title, c.todo)
            }
            val msg = text(rows) ?: return Result.success()

            val nm = app.getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(NotificationChannel(CHANNEL, tr("Напоминания", "Reminders"), NotificationManager.IMPORTANCE_DEFAULT))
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
                .setAutoCancel(true)
                .build()
            runCatching { NotificationManagerCompat.from(app).notify(7, n) }
            return Result.success()
        }
    }
}
