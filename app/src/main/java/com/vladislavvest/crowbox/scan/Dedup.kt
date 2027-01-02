package com.vladislavvest.crowbox.scan

import com.vladislavvest.crowbox.CrowApp

/** Поиск повторов: на скрине тот же текст, и суммы, коды и даты не спорят. */
object Dedup {
    private fun words(s: String): Set<String> =
        s.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 3 }.toSet()

    private fun likeness(a: Set<String>, b: Set<String>): Double {
        val common = a.intersect(b).size
        return if (common == 0) 0.0 else common.toDouble() / (a.size + b.size - common)
    }

    fun sameText(a: String, b: String, least: Double = 0.8): Boolean {
        val wa = words(a)
        val wb = words(b)
        if (wa.size < 6 || wb.size < 6) return false // слишком мало текста, чтобы судить
        return likeness(wa, wb) >= least
    }

    private const val MONTHS = "янв|фев|мар|апр|мая|май|июн|июл|авг|сен|окт|ноя|дек|jan|feb|apr|may|jun|jul|aug|sep|oct|nov|dec"
    /** Пробел внутри числа. Границы слов задаём сами: \b на разных версиях Java по-разному видит русские буквы. */
    private const val GAP = " \u00A0\u202F"
    private const val END = "(?![\\p{L}\\d])"
    private val TIME = Regex("(?<!\\d)\\d{1,2}:\\d{2}(:\\d{2})?(?!\\d)")
    private val DATE = Regex("(?<!\\d)(\\d{1,2})[./](\\d{2})(?:[./](\\d{2,4}))?(?!\\d)|(?<!\\d)(\\d{1,2})[$GAP]+($MONTHS)\\p{L}*")
    private val MONEY = Regex("(\\d[\\d$GAP]*(?:[.,]\\d{1,2})?)[$GAP]*(?:₽|руб\\p{L}*|р$END|\\\$|€|usd|eur)")
    /** Просмотры и лайки меняются сами, повтор от этого не перестаёт быть повтором. */
    private val COUNTER = Regex("(?:\\d{1,3}(?:[$GAP]\\d{3})+|\\d+)(?:[.,]\\d+)?[$GAP]*(?:%|[kmкм]$END|тыс|млн|просм|лайк|подпис|коммент|отзыв|оцен|view|like|follow|subscr|review|мб$END|гб$END|mb$END|gb$END)\\p{L}*")
    private val NUMBER = Regex("\\d{1,3}(?:[$GAP]\\d{3})+(?!\\d)|\\d{3,}")

    /** Суммы, коды, даты и длинные номера: то, чем отличаются два перевода или две посылки. */
    internal fun facts(text: String): Set<String> {
        var s = text.lowercase().replace(TIME, " ").replace(COUNTER, " ")
        val out = HashSet<String>()
        s = DATE.replace(s) { m ->
            val g = m.groupValues
            out += if (g[5].isNotEmpty()) "д${g[4].toInt()} ${g[5]}" else "д${g[1].toInt()}.${g[2].toInt()}"
            " "
        }
        s = MONEY.replace(s) { m -> out += m.groupValues[1].replace(',', '.').filter { it.isDigit() || it == '.' }.removeSuffix(".00").trimEnd('.'); " " }
        NUMBER.findAll(s).forEach { m -> out += m.value.filter(Char::isDigit) }
        return out
    }

    /** На каждом скрине есть своя сумма, код или дата, которых нет на другом: это разные вещи. */
    fun differs(a: String, b: String): Boolean {
        val fa = facts(a); val fb = facts(b)
        return (fa - fb).isNotEmpty() && (fb - fa).isNotEmpty()
    }

    /**
     * Документы и подписки похожи по шаблону (два счёта от одной фирмы, та же подписка через год),
     * поэтому повтор документа — только слово в слово, у подписки похожий текст за те же дни.
     */
    fun strict(c: com.vladislavvest.crowbox.data.Card) = c.file.isNotBlank() || c.source == com.vladislavvest.crowbox.data.Card.SURE

    fun same(a: com.vladislavvest.crowbox.data.Card, b: com.vladislavvest.crowbox.data.Card): Boolean = when {
        a.file.isNotBlank() || b.file.isNotBlank() -> a.file.isNotBlank() && b.file.isNotBlank() && a.ocrText == b.ocrText && (a.ocrText.isNotBlank() || a.title == b.title)
        strict(a) || strict(b) -> sameText(a.ocrText, b.ocrText) && !differs(a.ocrText, b.ocrText) && kotlin.math.abs(a.takenAt - b.takenAt) < 3 * 86_400_000L
        a.ocrText.isBlank() && b.ocrText.isBlank() -> sameTitle(a.title, b.title) && a.category == b.category && a.link == b.link && a.details == b.details
        differs(a.ocrText, b.ocrText) -> false
        // чеки и реквизиты похожи по шаблону: лучше лишняя карточка, чем потерянный перевод
        FINANCE in setOf(a.category, b.category) -> sameWords(a.ocrText, b.ocrText) || sameText(a.ocrText, b.ocrText, 0.92)
        else -> sameWords(a.ocrText, b.ocrText) || sameText(a.ocrText, b.ocrText) ||
            (sameTitle(a.title, b.title) && a.category == b.category && likeness(words(a.ocrText), words(b.ocrText)) >= 0.6)
    }

    private val FINANCE = com.vladislavvest.crowbox.data.Category.FINANCE.name

    /** Короткий текст, но слово в слово. */
    private fun sameWords(a: String, b: String): Boolean = words(a).let { it.size >= 2 && it == words(b) }

    private fun norm(s: String) = core(s)

    fun sameTitle(a: String, b: String): Boolean {
        val na = norm(a)
        val nb = norm(b)
        if (na.length < 4 || nb.length < 4) return false
        if (listOf("скриншот", "картинка").any { na.contains(it) || nb.contains(it) }) return false
        return na == nb
    }

    // латинские буквы-двойники (OCR путает «В» и «B») считаем русскими
    private fun core(s: String) = s.lowercase().replace('ё', 'е').map { ch ->
        val i = "aceopxykmtbh".indexOf(ch); if (i >= 0) "асеорхукмтвн"[i] else ch
    }.joinToString("").filter { it.isLetterOrDigit() }

    /** Оригинальное название из сути фильма: «Chaos Walking · 2021, фантастика» → «Chaos Walking». */
    private fun original(c: com.vladislavvest.crowbox.data.Card): String? =
        c.summary.substringBefore(" · ", "").takeIf { it.isNotBlank() && it.length <= 60 }

    /**
     * Одно и то же (фильм, книга, игра) на двух разных скринах: одинаковое название или оригинальное название,
     * или одно название целиком внутри другого («Апостол» и «Апостол (фильм)»). Номер продолжения различает: «Джестер» ≠ «Джестер 2».
     */
    fun sameThing(a: com.vladislavvest.crowbox.data.Card, b: com.vladislavvest.crowbox.data.Card): Boolean {
        if (a.id == b.id || a.category != b.category) return false
        if (strict(a) || strict(b)) return false
        if (a.category in setOf("OTHER", "FINANCE", "FUN", "USEFUL")) return false
        val ta = core(a.title); val tb = core(b.title)
        if (ta.length < 4 || tb.length < 4) return false
        if (listOf("скриншот", "картинка", "переписка").any { ta.contains(it) || tb.contains(it) }) return false
        if (ta == tb) return true
        val oa = original(a)?.let(::core); val ob = original(b)?.let(::core)
        if (oa != null && oa.length >= 4 && (oa == ob || oa == tb)) return true
        if (ob != null && ob.length >= 4 && ob == ta) return true
        val (s, l) = if (ta.length <= tb.length) ta to tb else tb to ta
        if (s.length >= 5 && l.startsWith(s)) {
            val rest = l.removePrefix(s)
            return rest.none(Char::isDigit) && s.length * 10 >= l.length * 6
        }
        return false
    }

    /** Двойник карточки среди остальных (самый ранний), если хозяин не сказал «это разное». */
    fun twinOf(card: com.vladislavvest.crowbox.data.Card, all: List<com.vladislavvest.crowbox.data.Card>, notTwins: Set<String>): com.vladislavvest.crowbox.data.Card? =
        all.filter { sameThing(card, it) && pairKey(card.id, it.id) !in notTwins }.minByOrNull { it.createdAt }

    fun pairKey(a: Long, b: Long) = if (a < b) "$a-$b" else "$b-$a"

    /** Повторы: все карточки, кроме самой ранней, и кроме поправленных руками или с заметкой. */
    fun duplicates(cards: List<com.vladislavvest.crowbox.data.Card>): List<com.vladislavvest.crowbox.data.Card> {
        val keep = ArrayList<com.vladislavvest.crowbox.data.Card>()
        val dups = ArrayList<com.vladislavvest.crowbox.data.Card>()
        for (c in cards.sortedBy { it.createdAt }) {
            val dup = keep.any { k -> same(k, c) }
            if (dup && !c.folderByHand && c.why.isBlank()) dups += c else keep += c
        }
        return dups
    }

    /** Повтор и карточка, которая останется. */
    data class Twin(val extra: com.vladislavvest.crowbox.data.Card, val stays: com.vladislavvest.crowbox.data.Card)

    /** Ищет повторы и только показывает: удаляет человек. В секретные папки не заглядывает. */
    suspend fun find(app: CrowApp): List<Twin> {
        val cards = app.db.cards().allOnce().filter { !app.isLocked(it.category) }
        val dups = duplicates(cards)
        val stay = cards.sortedBy { it.createdAt } - dups.toSet()
        return dups.mapNotNull { d -> stay.firstOrNull { same(it, d) }?.let { Twin(d, it) } }
    }
}
