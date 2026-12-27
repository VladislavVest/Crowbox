package com.vladislavvest.crowbox.ai

import com.vladislavvest.crowbox.tr

import java.util.Calendar

/**
 * «Скрин сразу в дело»: что можно сделать прямо с карточки.
 * Номер телефона — позвонить, адрес — открыть на карте, дата — в календарь, ссылка — открыть.
 */
object Actions {
    sealed class Act(val label: String) {
        class Call(val phone: String) : Act(tr("📞 Позвонить ", "📞 Call ") + phone)
        class Map(val address: String) : Act(tr("🗺 На карте: ", "🗺 On the map: ") + address.take(32))
        class Event(val atMs: Long, val allDay: Boolean, val shown: String) : Act(tr("📅 В календарь: ", "📅 To calendar: ") + shown)
        class Link(val url: String) : Act(tr("🔗 Открыть ", "🔗 Open ") + "${url.removePrefix("https://").removePrefix("http://").take(32)}")
    }

    private val phoneRe = Regex("""(?:\+7|(?<!\d)8)[\s(-]*\d{3,5}[\s)-]*\d{1,3}[\s-]*\d{2}[\s-]*\d{2}(?!\d)""")
    private val urlRe = Regex("""(?i)\b(?:https?://[^\s<>"«»]+|(?:[a-z0-9-]+\.)*[a-z0-9-]{2,}\.(?:ru|com|рф|net|org|io|me|su|info|tv|by|kz|ua|app|dev)(?![\p{L}\d-])(?:/[^\s<>"«»]*)?)""")
    private val addrRe = Regex(
        """(?iu)(?:(?:г\.|город)\s*[А-ЯЁ][а-яё-]+,?\s*)?(?:ул\.|улица|пр-т|пр\.|проспект|пер\.|переулок|бульвар|б-р|наб\.|набережная|шоссе|ш\.|площадь|пл\.|проезд|мкр\.?|микрорайон)\s*[А-ЯЁA-Z0-9][^\n,;]{1,40}?,?\s*(?:д\.|дом)?\s*\d{1,4}[а-яА-Я]?(?:\s*(?:к|корп\.?|стр\.?)\s*\d{1,3})?"""
    )
    private val months = listOf(
        "январ", "феврал", "март", "апрел", "ма", "июн", "июл", "август", "сентябр", "октябр", "ноябр", "декабр",
    )
    private val monthWords = "(январ[яь]|феврал[яь]|марта?|апрел[яь]|ма[яй]|июн[яь]|июл[яь]|августа?|сентябр[яь]|октябр[яь]|ноябр[яь]|декабр[яь])"
    private val dateWordRe = Regex("""(?iu)(?<!\d)(\d{1,2})\s+$monthWords(?:\s+(\d{4}))?(?:\s*(?:г\.?|года)?)?(?:[\s,]*(?:в|с|начало(?:\s+в)?)?\s*(\d{1,2})[:.](\d{2}))?""")
    private val dateNumRe = Regex("""(?<![\d.])(\d{1,2})\.(\d{1,2})(?:\.(\d{2,4}))?(?![\d.])(?:[\s,]*(?:в\s*)?(\d{1,2}):(\d{2}))?""")

    fun phones(text: String): List<String> =
        phoneRe.findAll(text).map { it.value.trim() }.filter { it.count(Char::isDigit) == 11 }.distinct().take(3).toList()

    /** Ссылка без протокола, www, хвоста с метками и «/» в конце — чтобы сравнивать. */
    fun normLink(url: String): String =
        url.lowercase().removePrefix("https://").removePrefix("http://").removePrefix("www.").removePrefix("m.")
            .substringBefore('?').substringBefore('#').trimEnd('/')

    fun links(text: String, cardLink: String = ""): List<String> {
        val raw = (listOf(cardLink) + urlRe.findAll(text).map { it.value }).map { it.trim().trimEnd('.', ',', ')', '!', '?') }
        return raw.filter { it.length >= 5 && !it.contains('@') }
            .map { if (it.startsWith("http", true)) it else "https://$it" }
            .distinctBy { normLink(it) }
            // «site.ru» — это обрезанный «jobs.site.ru», если на скрине есть полный адрес
            .let { all -> all.filter { u -> all.none { o -> o !== u && normLink(o).substringBefore('/').endsWith("." + normLink(u)) } } }
            .take(2)
    }

    fun addresses(text: String): List<String> =
        addrRe.findAll(text).map { it.value.trim().trimEnd(',', ' ') }.distinct().take(2).toList()

    /** Даты в будущем (или сегодня). now — для тестов. */
    fun dates(text: String, now: Long = System.currentTimeMillis()): List<Act.Event> {
        val today = Calendar.getInstance().apply { timeInMillis = now; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
        val out = ArrayList<Act.Event>()
        fun add(day: Int, month: Int, yearIn: Int?, h: Int?, m: Int?) {
            if (day !in 1..31 || month !in 0..11) return
            if (h != null && (h !in 0..23 || m == null || m !in 0..59)) return
            val cal = Calendar.getInstance().apply {
                timeInMillis = today.timeInMillis
                isLenient = false
                set(Calendar.DAY_OF_MONTH, 1)
                set(Calendar.MONTH, month)
                if (yearIn != null) set(Calendar.YEAR, if (yearIn < 100) 2000 + yearIn else yearIn)
                set(Calendar.DAY_OF_MONTH, minOf(day, getActualMaximum(Calendar.DAY_OF_MONTH)))
                if (day > getActualMaximum(Calendar.DAY_OF_MONTH)) return
                set(Calendar.HOUR_OF_DAY, h ?: 0); set(Calendar.MINUTE, m ?: 0)
            }
            // без года и уже прошло: недавнее (до полугода) — это время сообщения или комментария, а не событие;
            // давно прошедшее — значит, следующий год
            if (yearIn == null && cal.timeInMillis < today.timeInMillis) {
                if (today.timeInMillis - cal.timeInMillis < 183L * 86_400_000) return
                cal.add(Calendar.YEAR, 1)
            }
            if (cal.timeInMillis < today.timeInMillis) return
            if (cal.timeInMillis - now > 400L * 86_400_000) return
            val shown = "%d %s%s".format(
                cal.get(Calendar.DAY_OF_MONTH), (if (com.vladislavvest.crowbox.L.en) monthEn else monthGen)[cal.get(Calendar.MONTH)],
                if (h != null) ", %d:%02d".format(h, m) else "",
            )
            if (out.none { it.atMs == cal.timeInMillis }) out += Act.Event(cal.timeInMillis, h == null, shown)
        }
        // строки-подписи под сообщениями и комментариями («3 дек в 12:40 · Ответить») — не события
        val text = text.lines().filterNot { metaLineRe.containsMatchIn(it) }.joinToString("\n")
        dateWordRe.findAll(text).forEach { r ->
            val g = r.groupValues
            val month = months.indexOfFirst { g[2].lowercase().startsWith(it) }.let { if (g[2].lowercase().startsWith("мар")) 2 else it }
            add(g[1].toInt(), month, g[3].toIntOrNull(), g[4].toIntOrNull(), g[5].toIntOrNull())
        }
        dateNumRe.findAll(text).forEach { r ->
            val g = r.groupValues
            // «12.50» — это цена, а не дата: требуем год или время, или день.месяц в разумных пределах
            val year = g[3].toIntOrNull()
            if (year == null && g[4].isEmpty() && g[2].length < 2) return@forEach
            add(g[1].toInt(), g[2].toInt() - 1, year, g[4].toIntOrNull(), g[5].toIntOrNull())
        }
        return out.sortedBy { it.atMs }.take(2)
    }

    private val metaLineRe = Regex("""(?iu)ответить|изменено|отредакт|прочитано|отправлено|нравится|\bлайк|reply|edited""")

    private val monthEn = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")
    private val monthGen = listOf("января", "февраля", "марта", "апреля", "мая", "июня", "июля", "августа", "сентября", "октября", "ноября", "декабря")

    /** Всё, что можно сделать с карточкой. */
    fun of(title: String, details: String, ocr: String, link: String, now: Long = System.currentTimeMillis()): List<Act> {
        val text = listOf(title, details, ocr).joinToString("\n")
        return buildList {
            phones(text).forEach { add(Act.Call(it)) }
            addresses(text).forEach { add(Act.Map(it)) }
            dates(text, now).forEach { add(it) }
            links(text, link).forEach { add(Act.Link(it)) }
        }
    }
}
