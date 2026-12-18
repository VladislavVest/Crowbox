package com.vladislavvest.crowbox.scan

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
        if (na.contains("скриншот") || nb.contains("скриншот")) return false
        return na == nb
    }
}
