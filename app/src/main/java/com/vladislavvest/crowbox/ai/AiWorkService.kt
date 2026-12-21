package com.vladislavvest.crowbox.ai

import com.vladislavvest.crowbox.tr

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
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.vladislavvest.crowbox.CrowApp
import com.vladislavvest.crowbox.MainActivity
import com.vladislavvest.crowbox.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Пока ИИ думает, приложение держит уведомление «Ворон думает… N из M».
 * С ним телефон (особенно Xiaomi) не выгружает Crowbox из памяти, когда его свернули.
 */
class AiWorkService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var wake: PowerManager.WakeLock? = null
    private var started = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as CrowApp
        if (intent?.action == ACTION_STOP) {
            app.refiner.stop()
            app.refiner.stopSelfTest()
        }
        if (!started) {
            started = true
            channel(this)
            runCatching {
                ServiceCompat.startForeground(
                    this, NOTE_ID, build(tr("Просыпается ИИ…", "AI is waking up…"), 0, 0),
                    if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
                )
            }.onFailure { stopSelf(); return START_NOT_STICKY }
            // экран погас — процессор всё равно не засыпает, пока ворон думает (не дольше 3 часов)
            wake = (getSystemService(POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "crowbox:ai").apply { setReferenceCounted(false); acquire(3 * 3_600_000L) }
            scope.launch {
                val nm = getSystemService(NotificationManager::class.java)
                var idle = 0
                var last = ""
                while (true) {
                    val s = app.refiner.state.value
                    val busy = app.refiner.busy || s.running
                    if (!busy) { if (++idle >= 3) break } else idle = 0
                    val text = when {
                        s.running && s.total > 0 -> tr("${minOf(s.done + 1, s.total)} из ${s.total}", "${minOf(s.done + 1, s.total)} of ${s.total}")
                        else -> app.refiner.check.value.text.ifBlank { tr("Ворон думает…", "The crow is thinking…") }
                    }
                    if (text != last) {
                        last = text
                        runCatching { nm.notify(NOTE_ID, build(text, s.done, s.total)) }
                    }
                    delay(1000)
                }
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15+: dataSync не дольше 6 часов в сутки
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        runCatching { wake?.release() }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private fun build(text: String, done: Int, total: Int) = NotificationCompat.Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.ic_notify)
        .setContentTitle(tr("Ворон думает…", "The crow is thinking…"))
        .setContentText(text)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setSilent(true)
        .setProgress(total, done, total <= 0)
        .setContentIntent(
            PendingIntent.getActivity(
                this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        )
        .addAction(
            0, tr("Остановить", "Stop"),
            PendingIntent.getService(
                this, 1, Intent(this, AiWorkService::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ),
        )
        .build()

    companion object {
        private const val CHANNEL = "ai-work"
        private const val NOTE_ID = 7301
        private const val ACTION_STOP = "com.vladislavvest.crowbox.AI_STOP"

        private fun channel(ctx: Context) {
            if (Build.VERSION.SDK_INT >= 26) {
                ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(
                    NotificationChannel(CHANNEL, tr("Ворон думает (работа ИИ)", "The crow is thinking (AI work)"), NotificationManager.IMPORTANCE_LOW)
                )
            }
        }

        /** Запустить из приложения, которое сейчас на экране. Из фона Android может не дать — тогда ИИ просто работает без уведомления. */
        fun start(ctx: Context) {
            runCatching { androidx.core.content.ContextCompat.startForegroundService(ctx, Intent(ctx, AiWorkService::class.java)) }
        }
    }
}
