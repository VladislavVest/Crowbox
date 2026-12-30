package com.vladislavvest.netcrow

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Одно тихое напоминание накануне оплаты, в 11 утра. Больше ни о чём не напоминает. */
class PayReminder : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val pay = Payment(Prefs(c).p)
        when (i.action) {
            PAID -> {
                pay.paid()
                c.getSystemService(NotificationManager::class.java).cancel(1)
            }
            REMIND -> if (pay.day > 0 && pay.soon() != null) show(c, pay.soon()!!)
        }
        schedule(c)
    }

    private fun show(c: Context, whenPay: String) {
        channel(c)
        val open = PendingIntent.getActivity(c, 1, Intent(c, MainActivity::class.java), FLAGS)
        val n = Notification.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_note)
            .setContentTitle("$whenPay платить за домашний интернет")
            .setContentText(Prefs(c).contract.let { if (it.isEmpty()) "Оплатили? Нажмите кнопку, чтобы я знал" else "Договор $it" })
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(Notification.Action.Builder(null, "Оплатили", intent(c, PAID)).build())
            .build()
        c.getSystemService(NotificationManager::class.java).notify(1, n)
    }

    companion object {
        private const val CHANNEL = "pay"
        private const val PAID = "com.vladislavvest.netcrow.PAID"
        private const val REMIND = "com.vladislavvest.netcrow.REMIND"
        private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

        private fun intent(c: Context, action: String) =
            PendingIntent.getBroadcast(c, 0, Intent(c, PayReminder::class.java).setAction(action), FLAGS)

        fun channel(c: Context) = c.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Оплата интернета", NotificationManager.IMPORTANCE_DEFAULT),
        )

        /** Когда напомнить: накануне ближайшего неоплаченного срока. */
        fun moment(pay: Payment, now: LocalDateTime): LocalDateTime? {
            if (pay.day == 0) return null
            var due: LocalDate = pay.next()
            val eve = due.minusDays(1).atTime(11, 0)
            if (!eve.isAfter(now) || pay.isPaid(due)) {
                val m = due.withDayOfMonth(1).plusMonths(1)
                due = m.withDayOfMonth(minOf(pay.day, m.lengthOfMonth()))
            }
            return due.minusDays(1).atTime(11, 0)
        }

        fun schedule(c: Context) {
            val am = c.getSystemService(AlarmManager::class.java)
            val pi = intent(c, REMIND)
            val at = moment(Payment(Prefs(c).p), LocalDateTime.now())
            if (at == null) am.cancel(pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), pi)
        }
    }
}
