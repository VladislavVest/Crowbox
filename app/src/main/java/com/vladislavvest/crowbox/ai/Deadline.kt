package com.vladislavvest.crowbox.ai

import com.vladislavvest.crowbox.tr
import java.util.Calendar

/**
 * «Сроки сами»: ищем на скрине срок действия — «до 31 декабря», «действует до 25.12»,
 * «истекает 05.01.2027», «valid until Dec 31» — или дату у билета/промокода.
 * Возвращаем конец этого дня (23:59). Прошедшие даты не берём.
 */
object Deadline {
    private val ruMonths = listOf("январ", "феврал", "март", "апрел", "ма", "июн", "июл", "август", "сентябр", "октябр", "ноябр", "декабр")
    private val enMonths = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
    private const val RU_M = "(январ[яь]|феврал[яь]|марта?|апрел[яь]|ма[яй]|июн[яь]|июл[яь]|августа?|сентябр[яь]|октябр[яь]|ноябр[яь]|декабр[яь])"
    private const val EN_M = "(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)\\.?"

    /** Слова «срока» прямо перед датой. */
    private const val KEY = "(?<!\\p{L})(?:действ\\S*\\s+(?:до|по)|годе?н\\S*\\s+до|истека\\S*|сгора\\S*|срок\\S*(?:\\s+действия)?(?:\\s+до)?|только\\s+до|акция\\s+до|до|по|valid\\s+(?:until|till|through)|expires?(?:\\s+on)?|until|till|ends?(?:\\s+on)?|by)"

    private val wordRu = Regex("""(?iu)$KEY[\s:—-]*(?:\d{1,2}:\d{2}\s+)?(\d{1,2})\s+$RU_M(?:\s+(\d{4}))?""")
    private val wordEnDayFirst = Regex("""(?iu)$KEY[\s:—-]*(\d{1,2})\s+$EN_M(?:,?\s+(\d{4}))?""")
    private val wordEnMonthFirst = Regex("""(?iu)$KEY[\s:—-]*$EN_M\s+(\d{1,2})(?:st|nd|rd|th)?(?:,?\s+(\d{4}))?""")
    private val num = Regex("""(?iu)$KEY[\s:—-]*(?:\d{1,2}:\d{2}\s+)?(\d{1,2})[./](\d{1,2})(?:[./](\d{2,4}))?(?![\d.])""")

    /** Дата любого вида; разобрать найденное — [dayOf]. Группы: день, месяц словом, год | день, месяц, год | месяц (англ.), день, год | день, месяц (англ.), год. */
    const val DATE = "(?:(?<!\\d)(\\d{1,2})\\s+$RU_M(?:\\s+(\\d{4}))?|(?<![\\d.])(\\d{1,2})[./](\\d{2})(?:[./](\\d{4}|\\d{2}))?(?![\\d.]*\\d)|(?<!\\p{L})$EN_M\\s+(\\d{1,2})(?!\\d)(?:,?\\s+(\\d{4}))?|(?<!\\d)(\\d{1,2})\\s+$EN_M(?:,?\\s+(\\d{4}))?)"

    /** Конец дня по 12 группам [DATE]. */
    fun dayOf(g: List<String>, ref: Long): Long? {
        val year = { i: Int -> g[i].toIntOrNull() }
        return when {
            g[0].isNotEmpty() -> endOfDay(g[0].toInt(), ruMonth(g[1]), year(2), ref)
            g[3].isNotEmpty() -> endOfDay(g[3].toInt(), g[4].toInt() - 1, year(5), ref)
            g[6].isNotEmpty() -> endOfDay(g[7].toInt(), enMonth(g[6]), year(8), ref)
            g[9].isNotEmpty() -> endOfDay(g[9].toInt(), enMonth(g[10]), year(11), ref)
            else -> null
        }
    }

    /**
     * Срок карточки. В документе дат много (подписан, действует, приложение), поэтому берём только срок оплаты.
     */
    fun ofCard(c: com.vladislavvest.crowbox.data.Card): Long? {
        val text = if (c.file.isBlank()) c.ocrText else c.ocrText.lines().filter { payLine.containsMatchIn(it) }.joinToString("\n")
        find(text, ref = c.takenAt)?.let { return it }
        // билет файлом: напомним накануне отправления
        if (c.file.isNotBlank() && DocAnalyzer.isTicket(c.ocrText)) return departure.find(c.ocrText)?.let { dayOf(it.groupValues.drop(1), c.takenAt) }?.takeIf { it > System.currentTimeMillis() }
        return null
    }
    private val departure = Regex("""(?iu)(?:отправлени\p{L}*|вылет\p{L}*|departure|дата)[^\d]{0,40}?$DATE""")
    private val payLine = Regex("""(?iu)оплат\p{L}*[^\d]{0,30}(?:до|не позднее)|срок\s+оплаты|(?:сч[её]т|предложение)\s+действител|due\s+(?:date|by)|valid\s+until""")

    /** Билет, промокод, купон: тут дата в будущем — уже срок, даже без «до». */
    private val ticketRe = Regex("""(?iu)(билет|промокод|купон|сертификат|ваучер|бронь|бронирован|ticket|promo\s*code|coupon|voucher|booking)""")
    private val anyRu = Regex("""(?iu)(?<!\d)(\d{1,2})\s+$RU_M(?:\s+(\d{4}))?""")
    private val anyNum = Regex("""(?<![\d.])(\d{1,2})\.(\d{1,2})\.(\d{2,4})(?![\d.])""")

    /** Срок по тексту скрина. [ref] — когда сделан скрин (год без года считаем от него), [now] — сейчас. */
    fun find(text: String, ref: Long = System.currentTimeMillis(), now: Long = System.currentTimeMillis()): Long? {
        val found = ArrayList<Long>()
        fun add(day: Int, month: Int, year: Int?) {
            endOfDay(day, month, year, ref)?.let { if (it > now && it - now < 400L * 86_400_000) found += it }
        }
        wordRu.findAll(text).forEach { m -> add(m.groupValues[1].toInt(), ruMonth(m.groupValues[2]), m.groupValues[3].toIntOrNull()) }
        wordEnDayFirst.findAll(text).forEach { m -> add(m.groupValues[1].toInt(), enMonth(m.groupValues[2]), m.groupValues[3].toIntOrNull()) }
        wordEnMonthFirst.findAll(text).forEach { m -> add(m.groupValues[2].toInt(), enMonth(m.groupValues[1]), m.groupValues[3].toIntOrNull()) }
        num.findAll(text).forEach { m ->
            val y = m.groupValues[3].toIntOrNull()
            // «до 12.5» без года — скорее число, не дата
            if (y == null && m.groupValues[2].length < 2) return@forEach
            add(m.groupValues[1].toInt(), m.groupValues[2].toInt() - 1, y)
        }
        if (found.isEmpty() && ticketRe.containsMatchIn(text)) {
            anyRu.findAll(text).forEach { m -> add(m.groupValues[1].toInt(), ruMonth(m.groupValues[2]), m.groupValues[3].toIntOrNull()) }
            anyNum.findAll(text).forEach { m -> add(m.groupValues[1].toInt(), m.groupValues[2].toInt() - 1, m.groupValues[3].toIntOrNull()) }
        }
        return found.minOrNull()
    }

    private fun ruMonth(w: String): Int {
        val l = w.lowercase()
        if (l.startsWith("мар")) return 2
        return ruMonths.indexOfFirst { l.startsWith(it) }
    }

    private fun enMonth(w: String): Int = enMonths.indexOfFirst { w.lowercase().startsWith(it) }

    private fun endOfDay(day: Int, month: Int, yearIn: Int?, ref: Long): Long? {
        if (month !in 0..11 || day !in 1..31) return null
        val refDay = Calendar.getInstance().apply {
            timeInMillis = ref; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        val cal = Calendar.getInstance().apply {
            timeInMillis = refDay.timeInMillis
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.MONTH, month)
            if (yearIn != null) set(Calendar.YEAR, if (yearIn < 100) 2000 + yearIn else yearIn)
        }
        if (day > cal.getActualMaximum(Calendar.DAY_OF_MONTH)) return null
        cal.set(Calendar.DAY_OF_MONTH, day)
        // без года и уже прошло на момент скрина — значит, следующий год
        if (yearIn == null && cal.timeInMillis < refDay.timeInMillis) cal.add(Calendar.YEAR, 1)
        cal.set(Calendar.HOUR_OF_DAY, 23); cal.set(Calendar.MINUTE, 59)
        return cal.timeInMillis
    }

    /** Когда напомнить: накануне в 10:00; если накануне уже прошло — в день срока в 10:00; иначе не напоминаем. */
    fun remindAt(deadline: Long, now: Long = System.currentTimeMillis()): Long? {
        val day = Calendar.getInstance().apply { timeInMillis = deadline; set(Calendar.HOUR_OF_DAY, 10); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
        val before = day.timeInMillis - 86_400_000L
        return when {
            before > now -> before
            day.timeInMillis > now -> day.timeInMillis
            else -> null
        }
    }

    /** «⏳ до 31 дек» для карточки. */
    fun label(deadline: Long): String {
        val c = Calendar.getInstance().apply { timeInMillis = deadline }
        val d = c.get(Calendar.DAY_OF_MONTH)
        val m = c.get(Calendar.MONTH)
        val ru = listOf("янв", "фев", "мар", "апр", "мая", "июн", "июл", "авг", "сен", "окт", "ноя", "дек")
        val en = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
        return tr("⏳ до $d ${ru[m]}", "⏳ until ${en[m]} $d")
    }
}
