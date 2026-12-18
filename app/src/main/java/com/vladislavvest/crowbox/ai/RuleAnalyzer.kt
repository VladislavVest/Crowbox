package com.vladislavvest.crowbox.ai

import com.vladislavvest.crowbox.data.Cat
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
            "аудиокниг", "book", "bookmate", "бестселлер", "перевод ", "переводчик", "читай-город", "читай город",
            "букмейт", "страниц", "обложк", "зарубежная классика", "классика", "повесть", "рассказ", "стихи",
            "по подписке", "электронная книга", "яндекс книги"
        ),
        Category.MUSIC to listOf(
            "песн", "трек", "альбом", "плейлист", "музык", "spotify", "яндекс музык", "подкаст", "podcast",
            "исполнител", "концерт", "song", "album", "soundcloud", "клип", "кавер", "текст песни", "припев"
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

    /** Надписи видеоприложений: YouTube, Shorts, TikTok, Reels, VK Клипы. */
    private val videoMarkers = listOf(
        "youtube", "ютуб", "shorts", "подписаться", "подписан", "просмотр", "комментари", "ремикс", "remix",
        "tiktok", "тикток", "тик ток", "reels", "клипы", "лайк", "дизлайк", "в рекомендациях", "подписчик",
        "subscribe", "views", "comments", "для вас", "оригинальный звук", "original sound",
    )

    private val urlRe = Regex("""(https?://\S+|www\.\S+|\b[a-z0-9-]+\.(ru|com|org|net|io|me|рф|su|tv|app)(/\S*)?)""", RegexOption.IGNORE_CASE)
    private val cardRe = Regex("""\b(?:\d[ -]?){15,18}\d\b""")
    private val phoneRe = Regex("""(?:\+7|\b8)[\s(-]*\d{3}[\s)-]*\d{3}[\s-]*\d{2}[\s-]*\d{2}\b""")
    private val moneyRe = Regex("""\b\d[\d\s]{0,9}(?:[.,]\d{1,2})?\s?(?:₽|руб\.?|р\.|rub|\$|€|usdt)""", RegexOption.IGNORE_CASE)
    private val accountRe = Regex("""\b\d{20}\b""")
    private val quotedRe = Regex("""[«"]([^«»"\n]{2,60})[»"]""")

    /** [custom] — категории, созданные человеком: ищем слова из их названия. */
    fun analyze(text: String, custom: List<Cat> = emptyList()): Analysis {
        val lower = text.lowercase()
        val scores = HashMap<String, Int>()
        keywords.forEach { (cat, words) -> scores[cat.name] = words.sumOf { w -> countOf(lower, w) } }
        custom.filter { !it.builtin }.forEach { c ->
            val stems = c.title.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 3 }
                .map { if (it.length > 5) it.take(it.length - 2) else it }
            // своя категория чуть важнее встроенных
            scores[c.key] = stems.sumOf { countOf(lower, it) * 2 }
        }
        // Скрин из видеоприложения без явной другой темы — скорее всего прикол
        val video = videoMarkers.count { lower.contains(it) }
        val strongest = scores.filterKeys { it != Category.FUN.name }.values.maxOrNull() ?: 0
        if (video >= 2 && strongest < 3) scores[Category.FUN.name] = (scores[Category.FUN.name] ?: 0) + 3
        val best = scores.maxByOrNull { it.value }
        val wordCount = text.split(Regex("\\s+")).count { w -> w.count { it.isLetter() } >= 3 }
        val categoryKey = when {
            best == null || best.value == 0 -> Category.OTHER.name
            wordCount < 3 && video < 2 -> Category.OTHER.name
            else -> best.key
        }
        val builtin = Category.entries.firstOrNull { it.name == categoryKey }
        val action = builtin?.defaultAction ?: custom.firstOrNull { it.key == categoryKey }?.action ?: ""
        val emoji = builtin?.emoji ?: custom.firstOrNull { it.key == categoryKey }?.emoji ?: "📦"

        val details = buildList {
            cardRe.findAll(text).map { it.value.filter(Char::isDigit) }
                .filter { it.length in 16..19 }.distinct().forEach { add("Карта: ${groupCard(it)}") }
            accountRe.findAll(text).map { it.value }.distinct().forEach { add("Счёт: $it") }
            phoneRe.findAll(text).map { it.value.trim() }.distinct().take(3).forEach { add("Телефон: $it") }
            moneyRe.findAll(text).map { it.value.trim() }.distinct().take(3).forEach { add("Сумма: $it") }
        }.joinToString("\n")

        val link = urlRe.find(text)?.value?.trimEnd('.', ',', ')', ';') ?: ""

        val title = quotedRe.find(text)?.groupValues?.get(1)?.trim()
            ?: text.lines().firstOrNull { line ->
                val words = line.split(Regex("\\s+")).count { w -> w.count { it.isLetter() } >= 3 }
                (words >= 2 || line.count { it.isLetter() } >= 8 || line.trim().matches(Regex("[А-ЯЁ][а-яё]{4,}"))) && !urlRe.containsMatchIn(line) && !isUiLine(line) && !isAdLine(line)
            }?.trim(' ', '<', '>', '&', '|', '-', '—')?.take(60)
            ?: text.lines().firstOrNull { line -> line.count { it.isLetter() } >= 4 && !urlRe.matches(line) }
                ?.take(60)
            ?: if (wordCount < 3) "🖼 Картинка" else "$emoji Скриншот"

        // Коротко: первая содержательная строка после заголовка, а не весь текст
        val summary = text.lines()
            .map { it.trim() }
            .filter { it.count(Char::isLetter) >= 8 && !it.startsWith(title) && !urlRe.containsMatchIn(it) }
            .firstOrNull()?.let { if (it.length > 90) it.take(90).substringBeforeLast(' ') + "…" else it }
            ?: ""

        return Analysis(
            category = categoryKey,
            title = title,
            summary = if (wordCount < 3) "Картинка почти без текста" else summary,
            action = action,
            details = details,
            link = link,
            source = "rules",
        )
    }

    /** Строка-кнопка интерфейса («Подписаться», «Поделиться», «1,2 тыс. просмотров»). */
    private val uiWords = setOf(
        "подписаться", "поделиться", "ремикс", "скачать", "сохранить", "комментарии", "главная", "shorts",
        "подписки", "библиотека", "вы", "навигатор", "лайк", "дизлайк", "ответить", "подписан", "просмотров",
        "назад", "тыс", "млн", "share", "subscribe", "remix", "download", "save", "like", "comments",
    )

    /** Рекламная строка: «Акция», «Скидка 30%», «Смотрите бесплатно», «Подписка» и т.п. */
    private val adWords = listOf(
        "акци", "скидк", "реклам", "промокод", "бесплатн", "подписк", "подпишись", "оформи", "попробуй",
        "смотрите", "смотреть", "читать без", "слушать без", "купить", "выгод", "кешбэк", "кэшбэк", "бонус",
        "%", "₽", " руб", "первый месяц", "приложени", "установи", "скачай", "реклама",
        "в подарок", "только сегодня", "спецпредложен", "предложени", "кликни", "нажми",
    )

    fun isAdLine(line: String): Boolean {
        val l = line.lowercase()
        return adWords.any { l.contains(it) }
    }

    private fun isUiLine(line: String): Boolean {
        val words = line.lowercase().split(Regex("[^\\p{L}]+")).filter { it.length >= 2 }
        return words.isNotEmpty() && words.all { it in uiWords }
    }

    private fun countOf(hay: String, needle: String): Int {
        var i = hay.indexOf(needle)
        var n = 0
        while (i >= 0 && n < 5) { n++; i = hay.indexOf(needle, i + needle.length) }
        return n
    }

    private fun groupCard(d: String) = d.chunked(4).joinToString(" ")
}
