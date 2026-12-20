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

    private fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    fun sameTitle(a: String, b: String): Boolean {
        val na = norm(a)
        val nb = norm(b)
        if (na.length < 4 || nb.length < 4) return false
        if (listOf("скриншот", "картинка").any { na.contains(it) || nb.contains(it) }) return false
        return na == nb
    }

    /** Повторы: все карточки, кроме самой ранней, и кроме поправленных руками. */
    fun duplicates(cards: List<com.vladislavvest.crowbox.data.Card>): List<com.vladislavvest.crowbox.data.Card> {
        val keep = ArrayList<com.vladislavvest.crowbox.data.Card>()
        val dups = ArrayList<com.vladislavvest.crowbox.data.Card>()
        for (c in cards.sortedBy { it.createdAt }) {
            val dup = keep.any { k ->
                sameText(k.ocrText, c.ocrText) || (sameTitle(k.title, c.title) && k.category == c.category)
            }
            if (dup && c.source != "manual") dups += c else keep += c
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
