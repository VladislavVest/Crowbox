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
            "premiere", "movie", "series", "episode", "в ролях", "жанр", "триллер", "комедия", "драма", "ужасы",
            "боевик", "фантастик", "мелодрам", "детектив", "мультсериал", "хоррор", "озвучк", "смотреть онлайн",
            "продолжить просмотр", "в кино", "премьер", "рейтинг кинопоиска", "kinopoisk", "кинопоиск hd", "wink",
            "кион", "premier", "more.tv", "start.ru", "rezka", "lordfilm", "netflix", "hbo", "disney", "marvel",
            "сиквел", "приквел", "экранизац", "кинокомпан", "фильма", "сериала", "смотрите фильм", "длительность",
            "в главной роли", "в главных ролях", "dc ", "оскар", "кассов",
        ),
        Category.BOOKS to listOf(
            "книг", "роман", "автор", "читать", "прочитать", "литрес", "litres", "глава", "издательств",
            "аудиокниг", "book", "bookmate", "бестселлер", "перевод ", "переводчик", "читай-город", "читай город",
            "букмейт", "страниц", "обложк", "зарубежная классика", "классика", "повесть", "рассказ", "стихи",
            "по подписке", "электронная книга", "яндекс книги"
        ),
        Category.MUSIC to listOf(
            "песн", "трек", "альбом", "плейлист", "музык", "spotify", "яндекс музык", "подкаст", "podcast",
            "исполнител", "концерт", "song", "album", "soundcloud", "клип", "кавер", "текст песни", "припев",
            "feat", "ft.", "remix", "lyrics", "official audio", "official video", "official music", "music video",
            "youtube music", "topic", "♪", "♫", "🎵", "микс", "mix", "хиты", "хит", "топ треков", "slowed", "speed up", "sped up",
            "visualizer", "караоке", "acoustic", "acapella", "vk музык", "shazam", "слушать", "сингл", "рэп", "аудиозапис"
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

    /** «16+», «1 ч 52 мин», «2024 · драма» — так обычно выглядит страница фильма. */
    private val ageRe = Regex("""(?<![\d\w])(0|6|12|16|18)\+""")
    private val durationRe = Regex("""\b\d\s?ч\.?\s?\d{1,2}\s?мин""", RegexOption.IGNORE_CASE)
    private val minutesRe = Regex("""\b\d{2,3}\s?мин\b""", RegexOption.IGNORE_CASE)

    private val trackRe = Regex("""^\s*[\p{L}\d][^\n]{0,40}\s[-–—]\s[\p{L}\d][^\n]{1,60}$""")
    private val clipRe = Regex("""(?<!\d)\d{1,2}:\d{2}(?!\d)""")

    private val officialRe = Regex("""\s*[(\[][^)\]]*(official|video|audio|клип|lyric)[^)\]]*[)\]]?""", RegexOption.IGNORE_CASE)

    /** Подсказки для своих категорий с частыми названиями. */
    private val customHints = mapOf(
        "игр" to listOf("игра", "игру", "steam", "playstation", "xbox", "nintendo", "геймплей", "прохождени", "уровень", "dlc", "game", "gta", "minecraft", "epic games"),
        "машин" to listOf("авто", "пробег", "л.с.", "двигател", "коробка", "привод", "bmw", "toyota", "kia", "lada", "дром", "drom", "авито авто"),
        "авто" to listOf("машин", "пробег", "двигател", "коробка", "привод", "bmw", "toyota", "kia", "lada", "drom"),
        "спорт" to listOf("матч", "тренировк", "футбол", "хоккей", "фитнес", "спортзал", "упражнени"),
        "одежд" to listOf("размер", "куртк", "кроссовк", "футболк", "джинс", "платье", "lamoda", "ламода"),
        "путешеств" to listOf("билет", "отель", "рейс", "турпоезд", "aviasales", "booking", "ostrovok", "виза"),
        "учеб" to listOf("курс", "урок", "лекци", "экзамен", "домашн", "задани", "учител"),
        "аниме" to listOf("аниме", "anime", "манга", "серия", "сезон"),
    )

    /** Основа слова: «игры» → «игр», «машины» → «машин». */
    fun stem(w: String): String = when {
        w.length >= 7 -> w.dropLast(2)
        w.length >= 4 -> w.dropLast(1)
        else -> w
    }

    private val urlRe = Regex("""(https?://\S+|www\.\S+|\b[a-z0-9-]+\.(ru|com|org|net|io|me|рф|su|tv|app)(/\S*)?)""", RegexOption.IGNORE_CASE)
    private val cardRe = Regex("""\b(?:\d[ -]?){15,18}\d\b""")
    private val phoneRe = Regex("""(?:\+7|\b8)[\s(-]*\d{3}[\s)-]*\d{3}[\s-]*\d{2}[\s-]*\d{2}\b""")
    private val moneyRe = Regex("""\b\d[\d\s]{0,9}(?:[.,]\d{1,2})?\s?(?:₽|руб\.?|р\.|rub|\$|€|usdt)""", RegexOption.IGNORE_CASE)
    private val accountRe = Regex("""\b\d{20}\b""")
    private val quotedRe = Regex("""[«"]([^«»"\n]{2,60})[»"]""")

    /** [custom] — категории, созданные человеком: ищем слова из их названия. */
    fun analyze(text: String, custom: List<Cat> = emptyList()): Analysis {
        // Категорию считаем по сути: рекламу и кнопки приложения не учитываем
        val lower = text.lines().filterNot { isAdLine(it) || isUiLine(it) }.joinToString("\n").lowercase()
        val scores = HashMap<String, Int>()
        keywords.forEach { (cat, words) -> scores[cat.name] = words.sumOf { w -> countOf(lower, w) } }
        // признаки страницы фильма
        val movieSigns = ageRe.findAll(lower).count().coerceAtMost(2) + durationRe.findAll(lower).count() * 2 +
            minutesRe.findAll(lower).count().coerceAtMost(1)
        scores[Category.MOVIES.name] = (scores[Category.MOVIES.name] ?: 0) + movieSigns
        // Список треков: «Исполнитель - Песня» и длительности «3:45»
        val trackLines = text.lines().count { trackRe.containsMatchIn(it) }
        val clips = clipRe.findAll(text).count()
        if (trackLines >= 2 || (trackLines >= 1 && clips >= 2)) {
            scores[Category.MUSIC.name] = (scores[Category.MUSIC.name] ?: 0) + trackLines + clips.coerceAtMost(3)
        }
        custom.filter { !it.builtin }.forEach { c ->
            val titleWords = c.title.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 3 }
            val stems = titleWords.map(::stem)
            val extra = c.words.lowercase().split(',', ';', '\n').map { it.trim() }.filter { it.length >= 2 }
            val hints = titleWords.flatMap { w -> customHints.entries.filter { w.startsWith(it.key) }.flatMap { it.value } }
            // своя категория чуть важнее встроенных
            scores[c.key] = stems.sumOf { countOf(lower, it) * 2 } + extra.sumOf { countOf(lower, it) * 2 } +
                hints.sumOf { countOf(lower, it) }
        }
        val best = scores.maxByOrNull { it.value }
        val wordCount = text.split(Regex("\\s+")).count { w -> w.count { it.isLetter() } >= 3 }
        val categoryKey = when {
            best == null || best.value == 0 -> Category.OTHER.name
            wordCount < 3 -> Category.OTHER.name
            // «Приколы» только если смешное явно: одного случайного «лол» мало
            best.key == Category.FUN.name && best.value < 2 -> Category.OTHER.name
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

        // Для музыки название — первая строка вида «Исполнитель - Песня», без «(Official Video)»
        val trackTitle = if (categoryKey == Category.MUSIC.name) {
            text.lines().firstOrNull { trackRe.containsMatchIn(it) }
                ?.replace(officialRe, "")?.trim()?.take(60)
        } else null
        val title = trackTitle ?: quotedRe.find(text)?.groupValues?.get(1)?.trim()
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
        "смотрите", "читать без", "слушать без", "выгод", "кешбэк", "кэшбэк", "бонус", "первый месяц",
        "установи", "скачай", "в подарок", "только сегодня", "спецпредложен", "кликни", "нажми",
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
