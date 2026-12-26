package com.vladislavvest.crowbox.watch

import android.content.Context
import com.vladislavvest.crowbox.CrowApp
import com.vladislavvest.crowbox.L
import com.vladislavvest.crowbox.data.CrowSays
import kotlin.random.Random

/** Фразы для слежки: assets/crow_watch.ru.txt и .en.txt. В каждом разделе без повторов, пока не скажет все. */
object WatchSays {
    private val loaded = HashMap<String, Map<String, List<String>>>()
    private val sp by lazy { CrowApp.instance.getSharedPreferences("crow_watch_says", Context.MODE_PRIVATE) }

    fun parse(text: String): Map<String, List<String>> =
        CrowSays.parse(text).filter { '|' in it }.groupBy({ it.substringBefore('|') }, { it.substringAfter('|') })

    /** Из какого раздела говорить. */
    fun section(app: Watched, croak: WatchTimer.Croak, hour: Int, rnd: Random): String = when {
        croak.promised -> "promise"
        hour < 5 && rnd.nextInt(2) == 0 -> "night"
        croak.visit > 1 && rnd.nextInt(2) == 0 -> "again"
        rnd.nextInt(2) == 0 -> app.key
        else -> "any"
    }

    fun next(app: Watched, croak: WatchTimer.Croak): String {
        val lang = if (L.en) "en" else "ru"
        val all = loaded.getOrPut(lang) {
            parse(CrowApp.instance.assets.open("crow_watch.$lang.txt").bufferedReader().use { it.readText() })
        }
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        val sec = section(app, croak, hour, Random)
        val key = "$lang.$sec"
        val (say, seen) = CrowSays.pick(all.getValue(sec), sp.getString(key, "").orEmpty().split(',').filter { it.isNotEmpty() }, Random)
        sp.edit().putString(key, seen.joinToString(",")).apply()
        return say.replace("{min}", "${croak.minutes}")
    }
}
