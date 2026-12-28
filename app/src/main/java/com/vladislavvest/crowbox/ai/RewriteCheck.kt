package com.vladislavvest.crowbox.ai

/**
 * Проверка ответа ИИ при «Поправить надписи».
 * Лёгкая модель иногда выдумывает мусор («Ewé 23») или обрывает фразу («Популярные м»).
 * Такое не ставим: оставляем старые надписи.
 */
object RewriteCheck {

    private val shortOk = setOf("и", "в", "с", "к", "о", "у", "я", "а", "на", "по", "из", "за", "от", "до", "не", "но", "же", "ли")

    private fun words(t: String): List<String> =
        t.lowercase().replace('ё', 'е').split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

    private fun hasCyr(t: String) = t.any { it in 'а'..'я' || it in 'А'..'Я' || it == 'ё' || it == 'Ё' }

    /** Слово есть на скрине: целиком или по началу (окончания у ИИ и OCR бывают разные). */
    private fun grounded(word: String, screen: Set<String>, screenText: String): Boolean {
        if (word in screen) return true
        if (word.all(Char::isDigit)) return screenText.contains(word)
        val stem = word.take(maxOf(4, word.length - 2))
        return word.length >= 4 && screen.any { it.startsWith(stem) || (it.length >= 4 && word.startsWith(it.take(maxOf(4, it.length - 2)))) }
    }

    /** Доля слов названия, которые реально есть на скрине (0..1). */
    fun groundedShare(title: String, ocr: String): Double {
        val screenText = ocr.lowercase().replace('ё', 'е')
        val screen = words(ocr).toSet()
        val ws = words(title).filter { it !in shortOk }
        if (ws.isEmpty()) return 0.0
        return ws.count { grounded(it, screen, screenText) }.toDouble() / ws.size
    }

    /** Название от ИИ годится: читаемое, из слов со скрина и не хуже старого. */
    fun titleOk(new: String, old: String, ocr: String): Boolean {
        val t = new.trim()
        if (t.isBlank() || t == old.trim()) return false
        val cyrScreen = hasCyr(ocr)
        if (!RuleAnalyzer.isGoodTitle(t, cyrScreen)) return false
        // на русском скрине название латиницей, которой нет на скрине — выдумка
        if (cyrScreen && !hasCyr(t) && groundedShare(t, ocr) < 1.0) return false
        if (groundedShare(t, ocr) < 0.6) return false
        // старое название было нормальным, а новое — его обрывок
        val oldW = words(old)
        val newW = words(t)
        if (newW.size < oldW.size && oldW.containsAll(newW) && RuleAnalyzer.isGoodTitle(old, cyrScreen)) return false
        return true
    }

    /** Название от правил слабое: одно слово, КАПС (надпись из кадра), @канал, много цифр. */
    fun weakTitle(t: String): Boolean {
        val words = t.split(Regex("\\s+")).count { w -> w.count(Char::isLetter) >= 2 }
        val letters = t.filter(Char::isLetter)
        return words < 2 || ScreenParts.isTail(t) || '@' in t || t.count(Char::isDigit) >= 3 ||
            (letters.length >= 4 && letters.count(Char::isUpperCase) * 10 >= letters.length * 7)
    }

    private fun flat(t: String) = words(t).joinToString(" ")

    /** Название и есть крупная надпись на скрине («Апостол»): вернее уже не будет, даже если это одно слово. */
    fun isHeadline(title: String, heads: List<String>): Boolean = flat(title).let { t -> t.length >= 4 && heads.any { flat(it) == t } }

    /** Новое название — фраза из описания вместо короткого верного: «Апостол» → «Кукольный хоррор о беглом преступнике». */
    fun phraseInstead(new: String, old: String): Boolean {
        val o = words(old); val n = words(new)
        return n.size >= 4 && o.size in 1..3 && old.trim().first().isUpperCase() && RuleAnalyzer.isGoodTitle(old) && !n.containsAll(o)
    }

    /** Наоборот: стоит фраза, а на скрине есть короткий крупный заголовок, и фразы среди крупных строк нет. */
    fun headInstead(head: String, current: String, heads: List<String>): Boolean {
        val h = words(head); val c = words(current)
        return h.size in 1..3 && c.size >= 4 && !c.containsAll(h) && isHeadline(head, heads) &&
            heads.none { flat(it).startsWith(c.take(3).joinToString(" ")) }
    }

    private val notTitle = setOf(
        "фильм", "фильмы", "сериал", "сериалы", "мультфильм", "аниме", "дорама", "книга", "роман", "игра", "игры", "автор", "режиссер",
        "драма", "комедия", "триллер", "ужасы", "боевик", "фантастика", "фэнтези", "детектив", "мелодрама", "криминал", "приключения", "биография",
        "смотреть", "посмотреть", "смотри", "читать", "почитать", "прочитать", "играть", "скачать", "купить", "советую", "совет", "трейлер", "сезон", "серия",
        "movie", "film", "series", "book", "game", "watch", "read", "play", "drama", "comedy", "thriller", "horror", "action", "trailer", "season",
    )

    /**
     * В названии осталось одно последнее слово, а целиком оно ушло в суть: «Фарси» и «Уроки Фарси».
     * @return полное название, если оно именно так стоит на скрине.
     */
    fun fullTitle(title: String, summary: String, ocr: String, category: String): String? {
        if (category !in setOf("MOVIES", "BOOKS", "GAMES", "MUSIC")) return null
        val full = summary.trim().trimEnd('.')
        if (full.any { it in ",·:;!?…\n" }) return null
        val t = words(title); val f = words(full)
        if (t.size != 1 || f.size !in 2..4 || f.last() != t[0]) return null
        if (f.dropLast(1).any { it in notTitle || it.all(Char::isDigit) }) return null
        return full.takeIf { (" " + words(ocr).joinToString(" ") + " ").contains(" " + f.joinToString(" ") + " ") }
    }

    /** Описание не оборвано на полуслове и не пустое. */
    fun summaryOk(new: String): Boolean {
        val t = new.trim()
        if (t.count(Char::isLetter) < 6) return false
        val ws = t.split(Regex("\\s+")).filter { it.any(Char::isLetter) }
        if (ws.size < 2) return false
        val last = ws.last().lowercase().trimEnd { !it.isLetter() }
        if (last.length <= 2 && last !in shortOk) return false
        if (last in shortOk && !t.endsWith(".") ) return false // «… и» / «… на» — оборвано
        if (RuleAnalyzer.looksBroken(t)) return false
        return true
    }
}
