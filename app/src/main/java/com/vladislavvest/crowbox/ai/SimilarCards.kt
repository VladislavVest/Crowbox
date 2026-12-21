package com.vladislavvest.crowbox.ai

import com.vladislavvest.crowbox.data.Card

/** Подбор похожих карточек для подсказки ИИ. */
object SimilarCards {
    private val stop = setOf(
        "это", "как", "что", "для", "так", "все", "всё", "или", "уже", "его", "она", "они", "при", "без", "тут", "там",
        "когда", "чтобы", "только", "можно", "если", "есть", "был", "была", "было", "будет", "очень", "ещё", "еще",
        "the", "and", "for", "with", "you", "your", "this", "that", "from", "are", "was",
    )

    /** Значимые слова текста: длиннее 3 букв, без служебных, самые длинные первыми. */
    fun keywords(text: String, max: Int = 8): List<String> =
        text.lowercase().replace('ё', 'е').split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length >= 4 && it.any(Char::isLetter) && it !in stop }
            .distinct()
            .sortedByDescending { it.length }
            .take(max)
            .map { it.take(maxOf(4, it.length - 2)) } // основа слова: «ремарка» → «ремар»

    /** Лучшие кандидаты: у кого больше общих слов (минимум 2). */
    fun pick(words: List<String>, cands: List<Card>, n: Int = 4): List<Card> =
        cands.map { c ->
            val t = (c.title + " " + c.summary + " " + c.ocrText).lowercase().replace('ё', 'е')
            c to words.count { w -> Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(w)).containsMatchIn(t) }
        }.filter { it.second >= 2 }.sortedByDescending { it.second }.take(n).map { it.first }
}
