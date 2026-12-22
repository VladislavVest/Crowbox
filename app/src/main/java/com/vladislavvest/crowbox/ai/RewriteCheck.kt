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
        return words < 2 || '@' in t || t.count(Char::isDigit) >= 3 ||
            (letters.length >= 4 && letters.count(Char::isUpperCase) * 10 >= letters.length * 7)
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
