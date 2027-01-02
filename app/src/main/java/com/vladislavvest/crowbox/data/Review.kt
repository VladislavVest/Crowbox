package com.vladislavvest.crowbox.data

import com.vladislavvest.crowbox.tr
import java.util.Calendar
import java.util.Locale
import kotlin.random.Random

/** Разбор карточек смахиванием: какие показывать, когда напомнить «потом» и что скажет ворон. */
object Review {
    enum class Act { KEEP, DROP, LATER }

    /** Сколько карточек за один подход: у разбора должен быть виден конец. */
    const val PACK = 20

    /** Кого ещё не решали. Сначала старые: про них решать легче всего. Сделанные, секретные и с напоминанием не трогаем. */
    fun waiting(cards: List<Card>, locked: (String) -> Boolean, reminded: (Long) -> Boolean): List<Card> =
        cards.filter { !it.done && it.sorted == 0L && !locked(it.category) && !reminded(it.id) }.sortedBy { it.takenAt }

    /**
     * Когда напомнить про «потом»: через три дня в 19:00. Если на тот день уже что-то есть, то на день позже,
     * чтобы десять отложенных карточек не пришли десятью уведомлениями сразу.
     */
    fun laterAt(now: Long, taken: Collection<Long>): Long {
        val busy = taken.map(::day).toSet()
        val c = Calendar.getInstance().apply {
            timeInMillis = now
            add(Calendar.DAY_OF_YEAR, 3)
            set(Calendar.HOUR_OF_DAY, 19); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        while (day(c.timeInMillis) in busy) c.add(Calendar.DAY_OF_YEAR, 1)
        return c.timeInMillis
    }

    private fun day(t: Long) = Calendar.getInstance().apply { timeInMillis = t }.let { it.get(Calendar.YEAR) * 1000 + it.get(Calendar.DAY_OF_YEAR) }

    private const val OLD = 45L * 86_400_000

    fun old(takenAt: Long, now: Long): Boolean = now - takenAt >= OLD

    /** «в марте», а если год другой, то «в марте 2025». */
    fun month(takenAt: Long, now: Long): String {
        val t = Calendar.getInstance().apply { timeInMillis = takenAt }
        val m = t.get(Calendar.MONTH)
        val year = t.get(Calendar.YEAR).takeIf { it != Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.YEAR) }
        return tr("в " + RU[m], "in " + t.getDisplayName(Calendar.MONTH, Calendar.LONG, Locale.ENGLISH)) + (year?.let { " $it" } ?: "")
    }

    private val RU = listOf("январе", "феврале", "марте", "апреле", "мае", "июне", "июле", "августе", "сентябре", "октябре", "ноябре", "декабре")

    /** Разделы crow_deeds для папок, про которые ворону есть что сказать. */
    val ABOUT = setOf("MOVIES", "BOOKS", "MUSIC", "GAMES", "FOOD", "SHOPPING", "WORK", "FINANCE", "USEFUL", "IDEAS", "FUN")

    fun section(c: Card, now: Long, rnd: Random): String = when {
        c.why.isNotBlank() && rnd.nextInt(2) == 0 -> "sort_why"
        old(c.takenAt, now) && rnd.nextInt(2) == 0 -> "sort_old"
        c.file.isNotBlank() -> "sort_doc"
        c.category in ABOUT && rnd.nextInt(4) > 0 -> "sort_" + c.category.lowercase()
        else -> "sort_any"
    }

    fun fill(phrase: String, takenAt: Long, now: Long): String =
        phrase.replace("{when}", month(takenAt, now)).replaceFirstChar { it.uppercase() }

    /** Что ворон скажет про карточку. Болтовня выключена — молчит. */
    fun comment(c: Card, now: Long = System.currentTimeMillis()): String? = say(section(c, now, Random))?.let { fill(it, c.takenAt, now) }

    fun say(section: String): String? = if (com.vladislavvest.crowbox.CrowApp.instance.prefs.crowTalk) CrowDeeds.next(section) else null
}
