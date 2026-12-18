package com.vladislavvest.crowbox.ai

import java.net.URLEncoder

/** Куда отправить кнопку «🔍 Найти» на карточке. */
object Finder {
    /** Подпись кнопки и адрес поиска, или null, если искать нечего. */
    fun of(category: String, title: String): Pair<String, String>? {
        val q = clean(title)
        if (q.length < 2 || category == "FINANCE") return null
        return label(category) to url(category, q)
    }

    fun label(category: String) = if (category == "FOOD") "🔍 Найти на карте" else "🔍 Найти в интернете"

    fun url(category: String, query: String): String {
        // пробел как %20: некоторые сайты «+» понимают буквально
        val e = URLEncoder.encode(query.trim(), "UTF-8").replace("+", "%20")
        if (category == "FOOD") return "geo:0,0?q=$e"
        // Обычный поиск Яндекса с подсказкой, что ищем: так находится почти всё
        val hint = when (category) { "MOVIES" -> " фильм"; "BOOKS" -> " книга"; "MUSIC" -> " слушать"; else -> "" }
        val h = URLEncoder.encode(hint, "UTF-8").replace("+", "%20")
        return "https://yandex.ru/search/?text=$e$h"
    }

    /** Убираем эмодзи, кавычки и служебные слова из названия. */
    fun clean(title: String): String {
        if (title.contains("Картинка", true) || title.contains("скриншот", true)) return ""
        return title
            .replace(Regex("[^\\p{L}\\p{N}\\s.,:!?'\"«»&-]"), " ")
            .replace(Regex("[«»\"]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
