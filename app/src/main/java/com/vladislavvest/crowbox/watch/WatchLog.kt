package com.vladislavvest.crowbox.watch

import android.content.Context
import android.os.SystemClock
import com.vladislavvest.crowbox.CrowApp
import com.vladislavvest.crowbox.tr
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Дневник ворона: когда заступил, когда телефон его усыпил, когда каркал. Хранится только на телефоне, последние 40 строк. */
object WatchLog {
    private val sp by lazy { CrowApp.instance.getSharedPreferences("crow_watch_log", Context.MODE_PRIVATE) }

    fun lines(): List<String> = sp.getString("log", "").orEmpty().lines().filter { it.isNotBlank() }

    fun add(text: String) {
        val t = SimpleDateFormat("dd.MM HH:mm", Locale.ROOT).format(Date())
        sp.edit().putString("log", (lines() + "$t  $text").takeLast(40).joinToString("\n")).apply()
    }

    fun beat() = sp.edit().putLong("beat", System.currentTimeMillis()).apply()
    fun stopBeat() = sp.edit().remove("beat").apply()

    /** Служба запустилась заново, хотя её не выключали: значит, телефон её закрыл. */
    fun started() {
        val beat = sp.getLong("beat", 0L)
        val now = System.currentTimeMillis()
        val bootAt = now - SystemClock.elapsedRealtime()
        when {
            beat == 0L -> add(tr("ворон заступил на пост", "the crow is on duty"))
            beat < bootAt -> add(tr("телефон перезагрузили, ворон снова на посту", "phone rebooted, the crow is back"))
            beat < updatedAt() -> add(tr("Crowbox обновили, ворон снова на посту", "Crowbox was updated, the crow is back"))
            else -> add(tr("телефон закрывал ворона, последний раз был жив ${ago(now - beat)} назад", "the phone closed the crow, last alive ${ago(now - beat)} ago"))
        }
        beat()
    }

    private fun updatedAt() = CrowApp.instance.run { runCatching { packageManager.getPackageInfo(packageName, 0).lastUpdateTime }.getOrDefault(0L) }

    fun ago(ms: Long): String = (ms / 60_000).let { m ->
        if (m < 60) tr("$m мин", "$m min") else tr("${m / 60} ч ${m % 60} мин", "${m / 60} h ${m % 60} min")
    }
}
