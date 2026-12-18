package com.vladislavvest.crowbox.ai

import java.net.URLEncoder

/** Куда отправить кнопку «🔍 Найти» на карточке. */
object Finder {
    /** Подпись кнопки и адрес поиска, или null, если искать нечего. */
    fun of(category: String, title: String): Pair<String, String>? {
        val q = clean(title)
        if (q.length < 2 || category == "FINANCE") return null
        val e = URLEncoder.encode(q, "UTF-8")
        return when (category) {
            "MOVIES" -> "🔍 Найти на Кинопоиске" to "https://www.kinopoisk.ru/index.php?kp_query=$e"
            "BOOKS" -> "🔍 Найти книгу" to "https://www.litres.ru/search/?q=$e"
            "MUSIC" -> "🔍 Найти в Яндекс Музыке" to "https://music.yandex.ru/search?text=$e"
            "FOOD" -> "🔍 Найти на карте" to "geo:0,0?q=$e"
            "SHOPPING" -> "🔍 Найти на Ozon" to "https://www.ozon.ru/search/?text=$e"
            "WORK" -> "🔍 Найти на hh.ru" to "https://hh.ru/search/vacancy?text=$e"
            else -> "🔍 Найти в интернете" to "https://yandex.ru/search/?text=$e"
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
