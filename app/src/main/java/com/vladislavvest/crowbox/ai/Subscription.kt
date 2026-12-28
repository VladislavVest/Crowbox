package com.vladislavvest.crowbox.ai

import com.vladislavvest.crowbox.data.Card
import com.vladislavvest.crowbox.tr
import java.util.Calendar

/**
 * «Ловец подписок»: на скрине «7 дней бесплатно, потом 399 ₽» находим день списания и сумму.
 * Пробный срок считаем от дня, когда сделан скрин. Баннер «30 дней бесплатно» на странице фильма
 * или товара — это реклама, а не подписка хозяина: её не берём.
 */
object Subscription {
    /** [chargeAt] — конец дня списания; [amount] — «399 ₽» или пусто, если суммы на скрине нет. */
    data class Sub(val chargeAt: Long, val amount: String, val service: String)

    private const val UNIT = """(дн\p{L}*|день|сут\p{L}*|недел\p{L}*|месяц\p{L}*|мес(?!\p{L})|days?|weeks?|months?)"""
    private const val NUM = """(\d{1,3}|один|одна|одну|два|две|три|четыре|пять|шесть|семь|one|two|three|seven)"""
    private const val FREE = """(?:бесплатн\p{L}*|пробн\p{L}*|тестов\p{L}*|в\s+подарок|(?:за|по)\s+[01]\s*(?:₽|руб\p{L}*|\p{L}(?!\p{L})|\n)|(?<![\d.,])0\s*₽|free|trial)"""

    /** Срок, а рядом «бесплатно»: «7 дней бесплатно», «3 месяца за 1 ₽», «14-day free trial». */
    private val termFree = Regex("""(?iu)(?<![\d.,])$NUM[\s-]*(?:\p{L}{0,3}[\s-]+)?$UNIT[^\d₽]{0,25}?$FREE""")
    /** «Бесплатно на 30 дней», «Пробный период — 14 дней», «free for 7 days». */
    private val freeTerm = Regex("""(?iu)$FREE[^\d₽]{0,30}?(?<![\d.,])$NUM[\s-]*$UNIT""")
    /** «Первый месяц бесплатно», «неделя бесплатно», «free month». */
    private val oneFree = Regex("""(?iu)(?<!\p{L})(?:перв\p{L}+\s+)?(недел[яюи]|месяц|week|month)\s+(?:подписки\s+)?$FREE|(?:first|free)\s+(week|month)(?!\p{L})""")
    /** «Через 7 дней спишем 399 ₽». */
    private val inTerm = Regex("""(?iu)(?:через|in)\s+$NUM\s+$UNIT""")

    /** Знак ₽ распознаётся как «Р», «П» или теряется совсем (проверено на картинках). */
    private const val MONEY = """((?:[$€]\s?)?\d{1,3}(?:[ \u00A0]\d{3})+(?:[.,]\d{1,2})?|(?:[$€]\s?)?\d{1,6}(?:[.,]\d{1,2})?)\s*(₽|руб\p{L}*\.?|[рpпn](?!\p{L})\.?|[$€]|rub|usd|eur)?"""
    /** Число — не срок и не дата: «далее 30 дней», «списание 12 января», «12.01.2027» — не сумма. */
    private const val NOT_DATE = """(?!\d|\s*(?:дн|день|сут|недел|месяц|мес(?!\p{L})|days?|weeks?|months?|[.,/:]\d|январ|феврал|март|апрел|ма[яй](?!\p{L})|июн|июл|август|сентябр|октябр|ноябр|декабр))"""
    /** Цена после пробного срока: «потом 399 ₽», «далее — 299 ₽ в месяц», «then $9.99/month». */
    private val then = Regex("""(?iu)(?<!\p{L})(?:потом|далее|дальше|затем|после(?:\s+(?:окончания|этого|пробного)[^\d₽\n]{0,30})?|then|after(?:wards|\s+(?:that|trial))?)[^\d₽$€]{0,40}$MONEY$NOT_DATE""")
    /** «Спишем 399 ₽», «к списанию 399 ₽», «продление: 399 ₽», «you'll be charged $9.99». */
    private val charge = Regex("""(?iu)(?:спиш\p{L}*|списани\p{L}*|продлени\p{L}*|charged?|billed)[^\d₽$€]{0,30}$MONEY$NOT_DATE""")
    /** «399 ₽ в месяц», «299 ₽/мес». */
    private val perMonth = Regex("""(?iu)$MONEY\s*(?:/|в|per|a)\s*(?:мес|месяц|год|month|mo|year)""")

    /** Рядом с датой: день, когда деньги уйдут. */
    private const val PAYDAY = """(?:следующ\p{L}+\s+(?:списани\p{L}*|плат[её]ж|оплата)|дата\s+(?:следующ\p{L}+\s+)?(?:списани\p{L}*|плат[её]жа|продлени\p{L}*)|спиш\p{L}*|автопродл\p{L}*|продл(?:ится|ение|ена|им)\p{L}*|пробн\p{L}+\s+период\p{L}*\s+(?:до|заканчива\p{L}*|закончится|истека\p{L}*|действ\p{L}+\s+до)|бесплатн\p{L}*\s+до|next\s+(?:billing|payment|charge)(?:\s+date)?|renews?(?:\s+on)?|trial\s+ends?(?:\s+on)?)"""
    private val dateAfter = Regex("""(?iu)$PAYDAY[^\d]{0,30}?${Deadline.DATE}""")
    /** «12 января спишем 399 ₽». */
    private val dateBefore = Regex("""(?iu)${Deadline.DATE}[^\d\n]{0,25}(?:спиш\p{L}*|будет\s+списан\p{L}*|начн\p{L}+\s+списани\p{L}*|you.ll\s+be\s+(?:charged|billed))""")

    /** Речь вообще о подписке (а не о кредите или ЖКХ). */
    private val about = Regex("""(?iu)подписк|подписан|пробн|premium|премиум|автопродл|тариф|subscri|trial|\bплюс\b|\bplus\b|\bpro\b""")
    /** Подписка точно оформлена: сумму можно и не найти. */
    private val active = Regex("""(?iu)подписка\s+(?:успешно\s+)?(?:оформлена|активна|подключена|активирована)|пробный\s+период\s+(?:активирован|начался|подключ[её]н|оформлен)|вы\s+подписались|you.re\s+subscribed|trial\s+(?:started|activated)""")
    /** Признаки страницы, где подписка — только баннер: фильм, товар, рецепт. */
    private val otherPage = listOf(
        """(?<![\d\p{L}])(?:0|6|12|16|18)\+""", """\d\s?ч\.?\s?\d{1,2}\s?мин""", """в\s+(?:главных\s+)?ролях""", """режисс[её]р""", """трейлер""",
        """\d\s?сезон|сезон\s?\d""", """(?:19|20)\d\d,\s*(?:сериал|драма|ужасы|триллер|фантастика|фэнтези|комедия|боевик|мультфильм|мелодрама|детектив|криминал|приключения|аниме)""",
        """в\s+корзину""", """артикул""", """ингредиент""", """отзыв""",
    ).map { Regex("(?iu)$it") }

    private val services = listOf(
        "Яндекс Плюс" to "яндекс\\p{L}*\\s+плюс", "Яндекс 360" to "яндекс\\p{L}*\\s+360", "Яндекс Музыка" to "яндекс\\p{L}*\\s+музык",
        "Кинопоиск" to "кинопоиск", "Иви" to "иви(?!\\p{L})|ivi(?!\\p{L})", "Okko" to "okko|окко", "Wink" to "wink", "KION" to "kion|кион",
        "PREMIER" to "premier(?!e)", "START" to "start\\.ru|подписк\\p{L}*\\s+start", "Amediateka" to "amediateka|амедиатек",
        "СберПрайм" to "сберпрайм|сбер\\s*прайм", "Ozon Premium" to "ozon\\s+premium", "VK Музыка" to "(?:vk|вк)\\s+музык", "МТС Premium" to "мтс\\s+(?:premium|премиум)",
        "Литрес" to "литрес|litres", "Букмейт" to "букмейт|bookmate", "Строки" to "мтс\\s+строки", "Storytel" to "storytel",
        "Telegram Premium" to "telegram\\s+premium", "YouTube Premium" to "youtube\\s+(?:premium|music)", "Spotify" to "spotify", "Netflix" to "netflix",
        "Apple Music" to "apple\\s+music", "iCloud+" to "icloud", "Google One" to "google\\s+one", "ChatGPT" to "chatgpt", "Claude" to "claude\\s+(?:pro|max)",
        "Duolingo" to "duolingo", "Canva" to "canva", "CapCut" to "capcut", "PlayStation Plus" to "(?:playstation|ps)\\s+plus", "Xbox Game Pass" to "game\\s+pass",
    ).map { (n, r) -> n to Regex("(?iu)(?<!\\p{L})(?:$r)") }

    /** [ref] — когда сделан скрин, [now] — сейчас. Списание уже прошло — null. */
    fun find(text: String, ref: Long = System.currentTimeMillis(), now: Long = System.currentTimeMillis()): Sub? {
        if (text.isBlank() || otherPage.count { it.containsMatchIn(text) } >= 2 || RuleAnalyzer.isChat(text)) return null
        val price = then.find(text)
        val sure = active.containsMatchIn(text)
        val dated = if (!about.containsMatchIn(text)) null else (dateAfter.findAll(text) + dateBefore.findAll(text)).firstNotNullOfOrNull { m ->
            Deadline.dayOf(m.groupValues.drop(1), ref)?.takeIf { it - ref < (if (m.groupValues.drop(1).any { g -> g.length == 4 && g.all(Char::isDigit) }) 400L else 100L) * DAY }
        }
        val at = dated ?: run {
            // срок без «потом столько-то» и без «подписка оформлена» — просто реклама
            if (price == null && !sure && !charge.containsMatchIn(text)) return null
            term(text)?.let { (n, unit) -> plus(ref, n, unit) }
        } ?: return null
        if (at < now) return null
        val money = price ?: charge.find(text) ?: perMonth.find(text)
        return Sub(at, money?.let(::amount).orEmpty(), service(text))
    }

    fun ofCard(c: Card, now: Long = System.currentTimeMillis()): Sub? = if (c.file.isNotBlank()) null else find(c.ocrText, c.takenAt, now)

    private const val DAY = 86_400_000L

    private fun term(text: String): Pair<Int, String>? {
        val m = termFree.find(text) ?: freeTerm.find(text)
        if (m != null) return (number(m.groupValues[1]) ?: return null) to m.groupValues[2].lowercase()
        oneFree.find(text)?.let { o -> return 1 to o.groupValues.drop(1).first { it.isNotEmpty() }.lowercase() }
        if (charge.containsMatchIn(text) && about.containsMatchIn(text)) inTerm.find(text)?.let { i -> return (number(i.groupValues[1]) ?: return null) to i.groupValues[2].lowercase() }
        return null
    }

    private fun number(s: String): Int? = (s.toIntOrNull() ?: when (s.lowercase()) {
        "один", "одна", "одну", "one" -> 1; "два", "две", "two" -> 2; "три", "three" -> 3
        "четыре" -> 4; "пять" -> 5; "шесть" -> 6; "семь", "seven" -> 7; else -> null
    })?.takeIf { it in 1..365 }

    private fun plus(ref: Long, n: Int, unit: String): Long = Calendar.getInstance().apply {
        timeInMillis = ref
        when {
            unit.startsWith("нед") || unit.startsWith("week") -> add(Calendar.DAY_OF_YEAR, n * 7)
            unit.startsWith("мес") || unit.startsWith("month") -> add(Calendar.MONTH, n)
            else -> add(Calendar.DAY_OF_YEAR, n)
        }
        set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun amount(m: MatchResult): String {
        val raw = m.groupValues[1].replace('\u00A0', ' ').trim()
        val cur = m.groupValues[2].lowercase()
        return when {
            raw.startsWith("$") || raw.startsWith("€") -> raw.replace(" ", "")
            cur == "$" || cur == "usd" -> "$$raw"
            cur == "€" || cur == "eur" -> "$raw €"
            // знак ₽ распознаётся плохо («399 Р», «399 2»), поэтому по умолчанию рубли
            else -> "$raw ₽"
        }
    }

    private fun service(text: String): String = services.filter { it.second.containsMatchIn(text) }
        .minByOrNull { it.second.find(text)!!.range.first }?.first.orEmpty()

    /** Накануне в 10:00; если это время прошло — накануне в 20:00, а потом уже в сам день. */
    fun remindAt(s: Sub, now: Long = System.currentTimeMillis()): Long? {
        fun at(shift: Int, hour: Int) = Calendar.getInstance().apply {
            timeInMillis = s.chargeAt; add(Calendar.DAY_OF_YEAR, shift)
            set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        return listOf(at(-1, 10), at(-1, 20), at(0, 9)).firstOrNull { it > now }
    }

    fun day(s: Sub): String {
        val c = Calendar.getInstance().apply { timeInMillis = s.chargeAt }
        val ru = listOf("января", "февраля", "марта", "апреля", "мая", "июня", "июля", "августа", "сентября", "октября", "ноября", "декабря")
        val en = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")
        val d = c.get(Calendar.DAY_OF_MONTH); val m = c.get(Calendar.MONTH)
        return tr("$d ${ru[m]}", "${en[m]} $d")
    }

    /** «2 января спишут 399 ₽». */
    fun line(s: Sub): String = if (s.amount.isBlank()) tr("${day(s)} начнутся списания", "Charges start on ${day(s)}")
        else tr("${day(s)} спишут ${s.amount}", "${s.amount} will be charged on ${day(s)}")

    fun title(s: Sub): String = if (s.service.isBlank()) tr("Подписка", "Subscription") else tr("Подписка ${s.service}", "${s.service} subscription")
}
