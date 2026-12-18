package com.vladislavvest.crowbox.ai

import com.vladislavvest.crowbox.data.Category

/**
 * Запасной разбор без ИИ: ищем ключевые слова, ссылки, номера карт и телефонов.
 * Работает на любом телефоне мгновенно.
 */
object RuleAnalyzer {

    private val keywords: Map<Category, List<String>> = mapOf(
        Category.MOVIES to listOf(
            "фильм", "сериал", "кино", "сезон", "серия", "режисс", "трейлер", "кинопоиск", "imdb",
            "netflix", "ivi", "okko", "кинотеатр", "смотреть", "актёр", "актер", "мультфильм", "аниме",
            "premiere", "movie", "series", "episode"
        ),
        Category.BOOKS to listOf(
            "книг", "роман", "автор", "читать", "прочитать", "литрес", "litres", "глава", "издательств",
            "аудиокниг", "book", "bookmate", "бестселлер"
        ),
        Category.MUSIC to listOf(
            "песн", "трек", "альбом", "плейлист", "музык", "spotify", "яндекс музык", "подкаст", "podcast",
            "исполнител", "концерт", "song", "album", "soundcloud"
        ),
        Category.FOOD to listOf(
            "рецепт", "ресторан", "кафе", "бар ", "кофейн", "ингредиент", "готовить", "блюдо", "доставк",
            "меню", "столик", "вкусн", "пицц", "суши", "бургер", "адрес:", "2гис", "яндекс карт", "отзывы"
        ),
        Category.SHOPPING to listOf(
            "купить", "цена", "скидк", "в корзину", "заказ", "ozon", "wildberries", "вайлдберриз", "озон",
            "aliexpress", "маркет", "доставка", "артикул", "размер", "в наличии", "акция", "промокод"
        ),
        Category.WORK to listOf(
            "ваканси", "резюме", "зарплат", "опыт работы", "hh.ru", "headhunter", "собеседован", "работодател",
            "требования", "обязанности", "удалённ", "удаленн", "откликнуться", "junior", "middle", "senior", "hr"
        ),
        Category.FINANCE to listOf(
            "реквизит", "перевод", "карта", "счёт", "счет", "бик", "инн", "кпп", "получатель", "сбп",
            "оплат", "сбербанк", "тинькофф", "т-банк", "альфа", "втб", "₽", "руб", "пополн", "баланс",
            "кошел", "iban", "swift", "usdt", "квитанц", "чек"
        ),
        Category.USEFUL to listOf(
            "совет", "лайфхак", "инструкц", "как сделать", "шаг ", "настройк", "важно", "запомни",
            "полезн", "гайд", "памятк", "расписани", "телефон", "пароль", "код "
        ),
        Category.IDEAS to listOf(
            "идея", "идеи", "вдохновен", "проект", "попробовать", "дизайн", "подарок", "путешеств", "хочу"
        ),
        Category.FUN to listOf(
            "ахах", "хаха", "лол", "мем", "прикол", "😂", "🤣", "смешн", "шутк", "анекдот", "кринж", "ржу"
        ),
    )

    private val urlRe = Regex("""(https?://\S+|www\.\S+|\b[a-z0-9-]+\.(ru|com|org|net|io|me|рф|su|tv|app)(/\S*)?)""", RegexOption.IGNORE_CASE)
    private val cardRe = Regex("""\b(?:\d[ -]?){15,18}\d\b""")
    private val phoneRe = Regex("""(?:\+7|\b8)[\s(-]*\d{3}[\s)-]*\d{3}[\s-]*\d{2}[\s-]*\d{2}\b""")
    private val moneyRe = Regex("""\b\d[\d\s]{0,9}(?:[.,]\d{1,2})?\s?(?:₽|руб\.?|р\.|rub|\$|€|usdt)""", RegexOption.IGNORE_CASE)
    private val accountRe = Regex("""\b\d{20}\b""")
    private val quotedRe = Regex("""[«"]([^«»"\n]{2,60})[»"]""")

    fun analyze(text: String): Analysis {
        val lower = text.lowercase()
        val scores = keywords.mapValues { (_, words) -> words.sumOf { w -> countOf(lower, w) } }
        val best = scores.maxByOrNull { it.value }
        val category = if (best == null || best.value == 0) {
            if (text.isBlank()) Category.FUN else Category.OTHER
        } else best.key

        val details = buildList {
            cardRe.findAll(text).map { it.value.filter(Char::isDigit) }
                .filter { it.length in 16..19 }.distinct().forEach { add("Карта: ${groupCard(it)}") }
            accountRe.findAll(text).map { it.value }.distinct().forEach { add("Счёт: $it") }
            phoneRe.findAll(text).map { it.value.trim() }.distinct().take(3).forEach { add("Телефон: $it") }
            moneyRe.findAll(text).map { it.value.trim() }.distinct().take(3).forEach { add("Сумма: $it") }
        }.joinToString("\n")

        val link = urlRe.find(text)?.value?.trimEnd('.', ',', ')', ';') ?: ""

        val title = quotedRe.find(text)?.groupValues?.get(1)?.trim()
            ?: text.lines().firstOrNull { line -> line.count { it.isLetter() } >= 4 && !urlRe.matches(line) }
                ?.take(60)
            ?: "${category.emoji} Скриншот"

        val summary = text.lines().filter { it.count(Char::isLetter) >= 3 }
            .joinToString(" ").take(220).let { if (it.length == 220) "$it…" else it }

        return Analysis(
            category = category,
            title = title,
            summary = summary.ifBlank { "Текста на картинке почти нет" },
            action = category.defaultAction,
            details = details,
            link = link,
            source = "rules",
        )
    }

    private fun countOf(hay: String, needle: String): Int {
        var i = hay.indexOf(needle)
        var n = 0
        while (i >= 0 && n < 5) { n++; i = hay.indexOf(needle, i + needle.length) }
        return n
    }

    private fun groupCard(d: String) = d.chunked(4).joinToString(" ")
}
