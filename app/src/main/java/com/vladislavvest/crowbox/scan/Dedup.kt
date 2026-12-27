package com.vladislavvest.crowbox.scan

import com.vladislavvest.crowbox.CrowApp

/** Поиск повторов: тот же текст на скрине или то же название в той же категории. */
object Dedup {
    private fun words(s: String): Set<String> =
        s.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 3 }.toSet()

    fun sameText(a: String, b: String): Boolean {
        val wa = words(a)
        val wb = words(b)
        if (wa.size < 6 || wb.size < 6) return false // слишком мало текста, чтобы судить
        val common = wa.intersect(wb).size
        return common.toDouble() / (wa.size + wb.size - common) >= 0.8
    }

    /**
     * Документы и подписки похожи по шаблону (два счёта от одной фирмы, та же подписка через год),
     * поэтому повтор документа — только слово в слово, у подписки похожий текст за те же дни.
     */
    fun strict(c: com.vladislavvest.crowbox.data.Card) = c.file.isNotBlank() || c.source == com.vladislavvest.crowbox.data.Card.SURE

    fun same(a: com.vladislavvest.crowbox.data.Card, b: com.vladislavvest.crowbox.data.Card): Boolean = when {
        a.file.isNotBlank() || b.file.isNotBlank() -> a.file.isNotBlank() && b.file.isNotBlank() && a.ocrText == b.ocrText && (a.ocrText.isNotBlank() || a.title == b.title)
        strict(a) || strict(b) -> sameText(a.ocrText, b.ocrText) && kotlin.math.abs(a.takenAt - b.takenAt) < 3 * 86_400_000L
        else -> sameText(a.ocrText, b.ocrText) || (sameTitle(a.title, b.title) && a.category == b.category)
    }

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

    /** Удаляет уже существующие повторы: оставляет самую раннюю карточку. @return сколько удалено. */
    suspend fun removeExisting(app: CrowApp): Int {
        val dao = app.db.cards()
        val dups = duplicates(dao.allOnce())
        dups.forEach { dao.delete(it) }
        return dups.size
    }
}
