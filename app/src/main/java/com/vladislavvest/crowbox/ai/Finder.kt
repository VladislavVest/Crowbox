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

    fun label(category: String) = when (category) {
        "MOVIES" -> "🔍 Найти на Кинопоиске"
        "BOOKS" -> "🔍 Найти книгу"
        "MUSIC" -> "🔍 Найти в Яндекс Музыке"
        "FOOD" -> "🔍 Найти на карте"
        "SHOPPING" -> "🔍 Найти на Ozon"
        "WORK" -> "🔍 Найти на hh.ru"
        else -> "🔍 Найти в интернете"
    }

    fun url(category: String, query: String): String {
        // пробел как %20: некоторые сайты «+» понимают буквально
        val e = URLEncoder.encode(query.trim(), "UTF-8").replace("+", "%20")
        return when (category) {
            "MOVIES" -> "https://www.kinopoisk.ru/index.php?kp_query=$e"
            "BOOKS" -> "https://www.litres.ru/search/?q=$e"
            "MUSIC" -> "https://music.yandex.ru/search?text=$e"
            "FOOD" -> "geo:0,0?q=$e"
            "SHOPPING" -> "https://www.ozon.ru/search/?text=$e"
            "WORK" -> "https://hh.ru/search/vacancy?text=$e"
            else -> "https://yandex.ru/search/?text=$e"
        }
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
