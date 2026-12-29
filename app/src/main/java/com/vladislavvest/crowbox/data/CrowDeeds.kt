package com.vladislavvest.crowbox.data

import android.content.Context
import com.vladislavvest.crowbox.CrowApp
import com.vladislavvest.crowbox.L
import com.vladislavvest.crowbox.watch.WatchSays
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.random.Random

/**
 * Что ворон говорит за работой и после дела: assets/crow_deeds.ru.txt и .en.txt.
 * В каждом разделе без повторов, пока не скажет все. Болтовня выключена — молчит.
 */
object CrowDeeds {
    class Say(val text: String, val deed: String) { var shown = false }

    private val loaded = HashMap<String, Map<String, List<String>>>()
    private val sp by lazy { CrowApp.instance.getSharedPreferences("crow_deeds", Context.MODE_PRIVATE) }

    /** Последняя фраза о сделанном: её показывает облачко на главном, а «Готово» — ворон в углу. */
    val last = MutableStateFlow<Say?>(null)

    /** О какой проверке уже сказано, чтобы не повторять её итог при каждом возвращении на главный. */
    var toldScan: Any? = null
    var toldAi: String? = null

    /** Сколько карточек у человека: ворон подставляет это в шутки вместо {cards}. */
    var cards = 0

    /** Просто болтовня на главном: чаще всего про того, кто смотрит, и про сыр, остальное мудрости. */
    fun chat(rnd: Random = Random): String? = when (rnd.nextInt(10)) {
        in 0..3 -> next("you")
        in 4..6 -> next("cheese0")
        else -> runCatching { CrowSays.next() }.getOrNull()
    }

    fun next(deed: String): String? = runCatching {
        val lang = if (L.en) "en" else "ru"
        val all = loaded.getOrPut(lang) {
            WatchSays.parse(CrowApp.instance.assets.open("crow_deeds.$lang.txt").bufferedReader().use { it.readText() })
        }
        val key = "$lang.$deed"
        val (say, seen) = CrowSays.pick(all.getValue(deed).filter { cards >= FEW || CARDS !in it }, sp.getString(key, "").orEmpty().split(',').filter { it.isNotEmpty() }, Random)
        sp.edit().putString(key, seen.joinToString(",")).apply()
        val n = cards.toLong()
        say.replace(CARDS, if (L.en) "$n cards" else "$n " + com.vladislavvest.crowbox.scan.ruForm(n, "карточка", "карточки", "карточек"))
    }.getOrNull()

    /**
     * Пора ли попросить поддержать автора: не в первые дни после установки, не чаще раза в неделю,
     * а тех, кто уже открывал страницу поддержки, ворон не трогает три месяца.
     */
    fun mayAskSupport(now: Long, installed: Long, asked: Long, opened: Long): Boolean =
        now - installed >= 5 * DAY && now - asked >= 7 * DAY && now - opened >= 90 * DAY

    const val CARDS = "{cards}"
    private const val FEW = 5
    private const val DAY = 86_400_000L

    /** Дело сделано: сказать про него. */
    fun say(deed: String) {
        if (CrowApp.instance.prefs.crowTalk) next(deed)?.let { last.value = Say(it, deed) }
    }
}
