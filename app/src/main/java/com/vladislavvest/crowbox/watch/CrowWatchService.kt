package com.vladislavvest.crowbox.watch

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.vladislavvest.crowbox.BuildConfig
import com.vladislavvest.crowbox.CrowApp
import com.vladislavvest.crowbox.MainActivity
import com.vladislavvest.crowbox.R
import com.vladislavvest.crowbox.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Ворон на посту: раз в несколько секунд смотрит, не открыт ли ТикТок, Ютуб или Инста, и считает время.
 * Засиделся — прилетает поверх ([CrowOverlay]). Что открыто, никуда не записывается и не отправляется.
 * При погашенном экране ничего не делает.
 */
class CrowWatchService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val app get() = application as CrowApp
    private val overlay by lazy { CrowOverlay(this) }
    private val timer by lazy { WatchTimer(app.prefs.watchMinutes * 60_000L) }
    private var loop: Job? = null
    private var front = Front()
    private var eventsFrom = 0L

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            if (i?.action == Intent.ACTION_SCREEN_ON) startLoop() else { loop?.cancel(); loop = null; overlay.hide() }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, tr("Ворон на посту", "Crow on duty"), NotificationManager.IMPORTANCE_MIN)
        )
        val ok = runCatching {
            ServiceCompat.startForeground(this, NOTE_ID, note(), if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
        }.isSuccess
        if (!ok) { stopSelf(); return }
        alive = true
        WatchLog.started()
        ContextCompat.registerReceiver(
            this, screen, IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF) }, ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        if (getSystemService(PowerManager::class.java).isInteractive) startLoop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!app.prefs.watchOn) { stopSelf(); return START_NOT_STICKY }
        if (intent?.action == ACTION_DEMO) croak(Watched.entries.random(), WatchTimer.Croak(app.prefs.watchMinutes, 1, false))
        return START_STICKY
    }

    private fun startLoop() {
        if (loop?.isActive == true) return
        loop = scope.launch {
            var last = SystemClock.elapsedRealtime()
            var beatAt = 0L
            while (isActive) {
                val seen = withContext(Dispatchers.Default) { runCatching { look() }.getOrDefault(Front()) }
                val now = SystemClock.elapsedRealtime()
                val dt = now - last
                last = now
                // между проверками прошло намного больше, чем просили: телефон нас придержал
                if (dt > 60_000L) WatchLog.add(tr("ворон задремал на ${WatchLog.ago(dt)}", "the crow dozed off for ${WatchLog.ago(dt)}"))
                if (now - beatAt > 60_000L) { beatAt = now; WatchLog.beat() }
                val what = Watched.of(seen.pkg)?.takeIf { it.key in app.prefs.watchApps }
                timer.setLimit(app.prefs.watchMinutes * 60_000L)
                timer.tick(now, dt.coerceAtMost(3 * POLL_MS), what != null)?.let { c -> what?.let { croak(it, c) } }
                delay(POLL_MS)
            }
        }
    }

    /** Читает новые события телефона и запоминает, какое окно сейчас на экране. */
    private fun look(): Front {
        val usm = getSystemService(UsageStatsManager::class.java)
        val now = System.currentTimeMillis()
        // первый раз смотрим на час назад: приложение могли открыть до того, как ворон заступил
        val ev = usm.queryEvents(if (eventsFrom == 0L || eventsFrom > now) now - 3_600_000L else eventsFrom, now) ?: return front
        val e = UsageEvents.Event()
        while (ev.getNextEvent(e)) {
            eventsFrom = e.timeStamp + 1
            when (e.eventType) {
                UsageEvents.Event.MOVE_TO_FOREGROUND -> front = front.opened(e.packageName, e.className)
                UsageEvents.Event.MOVE_TO_BACKGROUND -> front = front.closed(e.packageName, e.className)
            }
        }
        return front
    }

    private fun croak(what: Watched, c: WatchTimer.Croak) {
        val ok = overlay.show(
            WatchSays.next(what, c),
            onLeave = {
                timer.promise()
                runCatching { startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            },
            onMore = { timer.snooze(5 * 60_000L) },
        )
        val name = tr(what.ru, what.en)
        WatchLog.add(if (ok) tr("каркнул: $name, ${c.minutes} мин", "cawed: $name, ${c.minutes} min") else tr("телефон не дал показаться поверх", "the phone didn't let the crow show up"))
    }

    override fun onDestroy() {
        alive = false
        overlay.hide()
        scope.cancel()
        runCatching { unregisterReceiver(screen) }
        super.onDestroy()
    }

    private fun note() = NotificationCompat.Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.ic_notify)
        .setContentTitle(tr("Ворон на посту", "The crow is on duty"))
        .setContentText(tr("Каркнет, если засидишься", "Will caw if you scroll too long"))
        .setOngoing(true)
        .setSilent(true)
        .setPriority(NotificationCompat.PRIORITY_MIN)
        .setContentIntent(
            PendingIntent.getActivity(
                this, 2, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        )
        .build()

    companion object {
        private const val CHANNEL = "crow-watch"
        private const val NOTE_ID = 7302
        private const val POLL_MS = 3000L
        private const val WORK = "crow-watch-revive"
        private const val ACTION_DEMO = "com.vladislavvest.crowbox.WATCH_DEMO"

        /** Служба работает в этом процессе. */
        @Volatile var alive = false; private set

        /** Привести службу в то состояние, что выбрано в настройках. Можно звать сколько угодно раз. */
        fun sync(ctx: Context) {
            if (!BuildConfig.CROW_WATCH) return
            val on = CrowApp.instance.prefs.watchOn
            val wm = WorkManager.getInstance(ctx)
            if (!on) {
                wm.cancelUniqueWork(WORK)
                ctx.stopService(Intent(ctx, CrowWatchService::class.java))
                WatchLog.stopBeat()
                return
            }
            // телефон закрыл ворона — раз в 15 минут проверяем и будим
            wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<Revive>(15, TimeUnit.MINUTES).build())
            if (!alive && WatchPerms.ok(ctx)) start(ctx, null)
        }

        /** «Пробный вылет» из настроек. */
        fun demo(ctx: Context) = start(ctx, ACTION_DEMO)

        private fun start(ctx: Context, action: String?) {
            runCatching { ContextCompat.startForegroundService(ctx, Intent(ctx, CrowWatchService::class.java).setAction(action)) }
        }
    }

    class Revive(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
        override suspend fun doWork(): Result { sync(applicationContext); return Result.success() }
    }

    /** Телефон включили или Crowbox обновили: ворон возвращается на пост, если его не отпускали. */
    class BootReceiver : BroadcastReceiver() {
        override fun onReceive(ctx: Context, i: Intent) {
            if (i.action == Intent.ACTION_BOOT_COMPLETED || i.action == Intent.ACTION_MY_PACKAGE_REPLACED) sync(ctx)
        }
    }
}
