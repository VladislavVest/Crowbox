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
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.vladislavvest.crowbox.CrowApp
import com.vladislavvest.crowbox.MainActivity
import com.vladislavvest.crowbox.R
import com.vladislavvest.crowbox.data.Card
import java.util.concurrent.TimeUnit

/** «Напомни про этот фильм в пятницу»: уведомление про одну карточку в выбранное время. */
object CardReminder {
    private const val CHANNEL = "card-reminders"
    private fun work(id: Long) = "remind-$id"
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("crowbox-reminders", Context.MODE_PRIVATE)

    /** Когда напомнить про карточку (0 — не напоминать). */
    fun at(id: Long): Long = prefs(CrowApp.instance).getLong("r$id", 0L)

    /** Все будущие напоминания. */
    fun times(): List<Long> = prefs(CrowApp.instance).all.values.filterIsInstance<Long>().filter { it > System.currentTimeMillis() }

    fun schedule(ctx: Context, card: Card, time: Long) {
        val delay = (time - System.currentTimeMillis()).coerceAtLeast(0)
        val req = OneTimeWorkRequestBuilder<Worker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setInputData(workDataOf("id" to card.id))
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork(work(card.id), ExistingWorkPolicy.REPLACE, req)
        prefs(ctx).edit().putLong("r${card.id}", time).apply()
        CrowApp.instance.reminderTick.value++
    }

    fun cancel(ctx: Context, id: Long) {
        WorkManager.getInstance(ctx).cancelUniqueWork(work(id))
        prefs(ctx).edit().remove("r$id").apply()
        CrowApp.instance.reminderTick.value++
    }

    class Worker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
        override suspend fun doWork(): Result {
            val app = applicationContext as CrowApp
            val id = inputData.getLong("id", -1L)
            prefs(app).edit().remove("r$id").apply()
            val card = app.db.cards().byIdOnce(id) ?: return Result.success()
            val secret = card.category in app.prefs.lockedCats
            val sub = com.vladislavvest.crowbox.ai.Subscription.ofCard(card)
            // подписку уже отменил или оплатил
            if (sub != null && card.done) return Result.success()
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return Result.success()
            val nm = app.getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(NotificationChannel(CHANNEL, tr("Напоминания о карточках", "Card reminders"), NotificationManager.IMPORTANCE_HIGH))
            }
            val cat = app.catOf(card.category)
            val hiddenText = tr("🔒 Карточка из секретной папки", "🔒 A card from a secret folder")
            val open = PendingIntent.getActivity(
                app, id.toInt(),
                Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_CARD, id)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val n = NotificationCompat.Builder(app, CHANNEL)
                .setSmallIcon(R.drawable.ic_notify)
                .setContentTitle(if (sub != null && !secret) "💳 " + com.vladislavvest.crowbox.ai.Subscription.line(sub) else tr("${cat.emoji} Ты просил напомнить", "${cat.emoji} You asked for a reminder"))
                .setContentText(if (secret) hiddenText else card.title)
                .setStyle(NotificationCompat.BigTextStyle().bigText(when {
                    secret -> hiddenText
                    sub != null -> card.title + tr("\nЕсли подписка не нужна, отмени её заранее", "\nIf you don't need it, cancel in advance")
                    else -> listOf(card.title, card.summary, card.why).filter { it.isNotBlank() }.joinToString("\n")
                }))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            runCatching { NotificationManagerCompat.from(app).notify(1000 + id.toInt(), n) }
            return Result.success()
        }
    }
}
