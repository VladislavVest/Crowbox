package com.vladislavvest.crowbox.ai

import com.vladislavvest.crowbox.tr

import com.vladislavvest.crowbox.data.Cat
import com.vladislavvest.crowbox.data.Category

/**
 * Запасной разбор без ИИ: ищем ключевые слова, ссылки, номера карт и телефонов.
 * Работает на любом телефоне мгновенно.
 */
object RuleAnalyzer {

    /** «16+», «1 ч 52 мин», «2024 · драма» — так обычно выглядит страница фильма. */
    private val ageRe = Regex("""(?<![\d\w])(0|6|12|16|18)\+""")
    private val durationRe = Regex("""\b\d\s?ч\.?\s?\d{1,2}\s?мин""", RegexOption.IGNORE_CASE)
    private val minutesRe = Regex("""\b\d{2,3}\s?мин\b""", RegexOption.IGNORE_CASE)

    private val seasonRe = Regex("""(\d+\s?сезон|сезон\s?\d+|\d+\s?серия|серия\s?\d+|\bs\d{1,2}\s?e\d{1,2}\b)""")
    private val gramsRe = Regex("""(?<![\p{L}\d])\d+\s?(г|гр|мл|ст\.\s?л|ч\.\s?л|шт)(?![\p{L}])""")
    private val priceRe = Regex("""\d[\d\s]{1,8}\s?₽""")
    private val salaryRe = Regex("""(от|до)\s\d[\d\s]{2,8}\s?(₽|руб)""")

    private val trackRe = Regex("""^\s*[\p{L}\d][^\n]{0,40}\s[-–—]\s[\p{L}\d][^\n]{1,60}$""")
    private val clipRe = Regex("""(?<!\d)\d{1,2}:\d{2}(?!\d)""")

    private val officialRe = Regex("""\s*[(\[][^)\]]*(official|video|audio|клип|lyric)[^)\]]*[)\]]?""", RegexOption.IGNORE_CASE)

    /** Подсказки для своих категорий с частыми названиями. */
    private val customHints = mapOf(
        "игр" to listOf("игра", "игру", "играем", "шахмат", "chess", "гроссмейстер", "шашк", "lichess", "дебют", "steam", "playstation", "xbox", "nintendo", "геймплей", "прохождени", "уровень", "dlc", "game", "gta", "minecraft", "epic games"),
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

    private val urlRe = Regex("""(https?://\S+|www\.\S+|(?<![@\w.-])(?:[a-z0-9-]+\.)+(?:ru|com|org|net|io|me|рф|su|tv|app)(?![\p{L}\d-])(/\S*)?)""", RegexOption.IGNORE_CASE)
    private val howToRe = Regex("""(?m)^\s*как \p{L}+ть(?:ся)?\s""")
    private val stepRe = Regex("""(?m)^\s*\d[.)]\s+\p{L}""")
    private val weatherRe = Regex("""(?s)погода.*[-+−–]?\d{1,2}\s?°""")
    private val saleRe = Regex("""\d\s?(?:₽|руб|р\.)?\s*вместо\s*\d""")
    private val adRe = Regex("""(?:состояние|торг |торг$|самовывоз|б/у|объявлени)""")
    private val cardRe = Regex("""\b(?:\d[ -]?){15,18}\d\b""")
    private val phoneRe = Regex("""(?:\+7|(?<!\d)8)[\s(-]*\d{3,5}[\s)-]*\d{1,3}[\s-]*\d{2}[\s-]*\d{2}(?!\d)""")
    private val moneyRe = Regex("""\b\d[\d\s]{0,9}(?:[.,]\d{1,2})?\s?(?:₽|руб\.?|р\.|rub|\$|€|usdt)""", RegexOption.IGNORE_CASE)
    private val accountRe = Regex("""\b\d{20}\b""")
    private val quotedRe = Regex("""[«"]([^«»"\n]{2,60})[»"]""")

    /** [lessons] — чему ворона научил хозяин, перекладывая карточки: это важнее обычных признаков. */
    /** [custom] — категории, созданные человеком: ищем слова из их названия. */
    /** [doc] — это файл, а не скрин: перепиской он не бывает («участник», «сообщение» в договоре). */
    /** [headlines] — самые крупные строки скрина (из распознавания), лучшие кандидаты в название. */
    fun analyze(text: String, custom: List<Cat> = emptyList(), headlines: List<String> = emptyList(), doc: Boolean = false, lessons: List<Lessons.Lesson> = Lessons.active): Analysis =
        if (doc) analyzeClean(text, custom, headlines, true, lessons)
        else if (ScreenParts.isOwnScreen(text)) ScreenParts.ownCard()
        else {
            // уведомление, всплывшее поверх скрина, к его сути не относится
            val clean = ScreenParts.dropNotice(text)
            analyzeClean(clean, custom, if (clean == text) headlines else headlines.filterNot(ScreenParts::isNotice), false, lessons)
        }

    private fun analyzeClean(text: String, custom: List<Cat>, headlines: List<String>, doc: Boolean, lessons: List<Lessons.Lesson>): Analysis {
        // Категорию считаем по сути: рекламу и кнопки приложения не учитываем
        // крупные строки (заголовок) считаем дважды: суть скрина обычно там
        // строки «@автор» (имя канала) тоже не суть: «@МузейГарриПоттера» не делает скрин «местом»
        val lower = (text.lines() + headlines).filterNot { isAdLine(it) || isUiLine(it) || isLabelLine(it) || it.trim().startsWith("@") }.joinToString("\n").lowercase()
        val scores = HashMap<String, Int>()
        Markers.byCategory.forEach { (cat, set) -> scores[cat.name] = Markers.score(lower, set) }
        fun add(c: Category, n: Int) { scores[c.name] = (scores[c.name] ?: 0) + n }
        // Страница фильма: «16+», «1 ч 38 мин», «2 сезон», «серия 5»
        add(Category.MOVIES, ageRe.findAll(lower).count().coerceAtMost(2) + durationRe.findAll(lower).count() * 3 +
            minutesRe.findAll(lower).count().coerceAtMost(1) + seasonRe.findAll(lower).count().coerceAtMost(2) * 2)
        // Карточка фильма: строка «2021, фантастика, боевик» и «6.5 225K Chaos Walking»
        if (text.lines().any { genreLineRe.containsMatchIn(it.trim().lowercase()) }) add(Category.MOVIES, 4)
        if (text.lines().any { ratingRe.containsMatchIn(it) && it.count(Char::isLetter) >= 3 }) add(Category.MOVIES, 3)
        // Список треков: «Исполнитель - Песня» и длительности «3:45»
        val trackLines = text.lines().count { isTrackLine(it) }
        val clips = clipRe.findAll(text).count()
        val music = scores[Category.MUSIC.name] ?: 0
        if ((trackLines >= 2 && (clips >= 1 || music > 0)) || (trackLines >= 1 && music >= 3)) {
            add(Category.MUSIC, trackLines * 2 + clips.coerceAtMost(3))
        }
        // Рецепт: граммы, ложки, минуты
        add(Category.FOOD, gramsRe.findAll(lower).count().coerceAtMost(4))
        // Реквизиты: номер карты, счёт, БИК
        if (cardRe.containsMatchIn(text) || accountRe.containsMatchIn(text)) add(Category.FINANCE, 6)
        // Цена со старой ценой или «₽» рядом с «купить»: магазин
        if (priceRe.findAll(text).count() >= 2) add(Category.SHOPPING, 2)
        // «Модель», «размер», «материал» без цены и магазина — ещё не покупка
        val shopSet = Markers.byCategory.getValue(Category.SHOPPING)
        if (Markers.strongHits(lower, shopSet) == 0 && !priceRe.containsMatchIn(text) &&
            listOf("купить", "=цена", "товар", "=заказ", "доставк", "распродаж").none { Markers.count(lower, it) > 0 }
        ) scores[Category.SHOPPING.name] = 0
        // Экран настроек любого приложения
        val settings = ScreenParts.isSettings(lower)
        if (settings) add(Category.USEFUL, 3)
        // Инструкция: «Как снять накипь» и пронумерованные шаги
        if (howToRe.containsMatchIn(lower) && stepRe.findAll(lower).count() >= 2) add(Category.USEFUL, 3)
        if (weatherRe.containsMatchIn(lower)) add(Category.USEFUL, 3)
        // Листовка: «Сыр 199 ₽ вместо 289 ₽». Объявление: цена, описание и «Позвонить»
        if (saleRe.findAll(lower).count() >= 2) add(Category.SHOPPING, 5)
        if (priceRe.containsMatchIn(text) && adRe.containsMatchIn(lower) && Markers.strongHits(lower, Markers.byCategory.getValue(Category.FINANCE)) == 0) add(Category.SHOPPING, 3)
        // Зарплата «от 80 000 ₽»
        if (salaryRe.containsMatchIn(lower)) add(Category.WORK, 4)
        // Переписка и уведомления — не «Приколы»
        val chat = !doc && isChat(text)
        if (chat) scores[Category.FUN.name] = ((scores[Category.FUN.name] ?: 0) - 4).coerceAtLeast(0)
        custom.filter { !it.builtin }.forEach { c ->
            val titleWords = c.title.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 3 }
            val stems = titleWords.map(::stem)
            val extra = c.words.lowercase().split(',', ';', '\n').map { it.trim() }.filter { it.length >= 2 }
            val hints = titleWords.flatMap { w -> customHints.entries.filter { w.startsWith(it.key) }.flatMap { it.value } }
            // своя категория чуть важнее встроенных
            // признаки без повторов («игр» и «игра» — одно и то же)
            val markers = (stems + extra + hints).distinct().let { all -> all.filter { m -> all.none { o -> o != m && m.startsWith(o) } } }
            val hits = markers.sumOf { countOf(lower, it) }
            // свою категорию человек завёл сам: каждый признак как сильный, плюс бонус
            scores[c.key] = if (hits == 0) 0 else hits * 3 + 3
        }
        val phones = phoneRe.findAll(text).count { m -> m.value.count(Char::isDigit) == 11 }
        // Список номеров (больницы, службы) — полезное
        if (phones >= 3) add(Category.USEFUL, 4 + phones)
        // при равенстве побеждает своя категория
        val best = scores.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }
            .thenBy { e -> if (Category.entries.any { it.name == e.key }) 1 else 0 }).firstOrNull()
        val hasRequisites = cardRe.containsMatchIn(text) || accountRe.containsMatchIn(text)
        fun chatHasPoint(key: String): Boolean {
            if (key == Category.USEFUL.name && phones >= 3) return true
            if (key == Category.FUN.name || key == Category.OTHER.name) return false
            val set = Category.entries.firstOrNull { it.name == key }?.let { Markers.byCategory[it] }
                ?: return (scores[key] ?: 0) >= 6 // своя категория: нужен явный признак
            return Markers.strongHits(lower, set) >= 1
        }
        // меню со счётчиками «Фото (120)  Видео (45)»: слова на плитках ничего не говорят о сути
        val menu = !doc && ScreenParts.isMenu(text) && !priceRe.containsMatchIn(text) && !hasRequisites
        val wordCount = text.split(Regex("\\s+")).count { w -> w.count { it.isLetter() } >= 3 }
        val ruled = when {
            best == null || best.value == 0 -> Category.OTHER.name
            wordCount < 3 -> Category.OTHER.name
            menu -> Category.OTHER.name
            // переписку раскладываем только по явной сути: «посмотри фильм …», реквизиты, список телефонов.
            // Случайные слова из разговора («поесть», «работа») не считаются.
            chat && !hasRequisites && !chatHasPoint(best.key) -> Category.OTHER.name
            // «Приколы» только если смешное явно: одного случайного «лол» мало
            best.key == Category.FUN.name && best.value < 4 -> Category.OTHER.name
            else -> best.key
        }
        val kind = if (doc) Lessons.Kind.DOC else if (chat) Lessons.Kind.CHAT else Lessons.Kind.SCREEN
        val lesson = Lessons.match(text, kind, custom.map { it.key }.toSet(), ruled, best?.value ?: 0, lessons)
        val categoryKey = lesson?.to ?: ruled
        val builtin = Category.entries.firstOrNull { it.name == categoryKey }
        val action = builtin?.defaultAction ?: custom.firstOrNull { it.key == categoryKey }?.action ?: ""
        val emoji = builtin?.emoji ?: custom.firstOrNull { it.key == categoryKey }?.emoji ?: "📦"

        val details = buildList {
            cardRe.findAll(text).map { it.value.filter(Char::isDigit) }
                .filter { it.length in 16..19 }.distinct().forEach { add(tr("Карта: ", "Card: ") + groupCard(it)) }
            accountRe.findAll(text).map { it.value }.distinct().forEach { add(tr("Счёт: ", "Account: ") + it) }
            phoneRe.findAll(text).map { it.value.trim() }.distinct().take(3).forEach { add(tr("Телефон: ", "Phone: ") + it) }
            moneyRe.findAll(text).map { it.value.trim() }.distinct().take(3).forEach { add(tr("Сумма: ", "Amount: ") + it) }
        }.joinToString("\n")

        val link = urlRe.find(text)?.value?.trimEnd('.', ',', ')', ';') ?: ""

        // Для музыки название — первая строка вида «Исполнитель - Песня», без «(Official Video)»
        val trackTitle = if (categoryKey == Category.MUSIC.name) {
            text.lines().firstOrNull { isTrackLine(it) }?.replace(officialRe, "")?.let(::tidy)?.take(60)
        } else null
        val cyrillic = text.count { it in 'а'..'я' || it in 'А'..'Я' || it == 'ё' } > text.count { it in 'a'..'z' || it in 'A'..'Z' }
        fun good(l: String) = isGoodTitle(l, cyrillic)
        // В переписке с сутью название — реплика, где эта суть («Посмотри фильм Дюна»)
        val chatPoint = if (chat && categoryKey != Category.OTHER.name) {
            if (categoryKey == Category.USEFUL.name && phones >= 3) tr("📞 Номера телефонов", "📞 Phone numbers")
            else Category.entries.firstOrNull { it.name == categoryKey }?.let { Markers.byCategory[it] }?.let { set ->
                ScreenParts.chatPhrase(text) { l -> set.strong.any { m -> Markers.count(l.lowercase(), m) > 0 } }
                    ?: (tr("💬 Переписка: ", "💬 Chat: ") + (builtin?.title ?: "").lowercase()).takeIf { text.lines().any { l -> set.strong.any { m -> Markers.count(l.lowercase(), m) > 0 } } }
            }
        } else null
        // Shorts / Reels / TikTok: название — подпись под видео (строка после «@автор»), а не надписи в кадре
        // Крупный заголовок в кадре («Апостол») важнее подписи под видео
        // «Авито», «Благотворительность на Ozon» — вывеска магазина, а не товар
        fun shopSign(l: String) = categoryKey == Category.SHOPPING.name && !doc && ScreenParts.isAlien(l, true)
        val pageTitle = if (categoryKey == Category.MOVIES.name && !chat) moviePageTitle(text) else null
        val headTitle = pageTitle ?: headlines.map(::tidy).map(::dropBadge).firstOrNull { good(it) && !isLabelLine(it) && titleLike(it) && !shopSign(it) }?.let(::calmCaps)?.let { fixSequelMark(it, text) }
        val caption = if (headTitle != null) null else shortCaption(text)?.takeIf(::good)
        val product = if (categoryKey == Category.SHOPPING.name && !chat && !doc) ScreenParts.productTitle(text, ::good) else null
        val title = when {
            product != null -> product
            chat && categoryKey == Category.OTHER.name -> tr("💬 Переписка", "💬 Chat")
            chatPoint != null -> chatPoint
            chat && lesson != null -> tr("💬 Переписка: ", "💬 Chat: ") + (custom.firstOrNull { it.key == categoryKey }?.title ?: "").lowercase()
            caption != null -> caption
            trackTitle != null && trackTitle.isNotBlank() -> trackTitle
            else -> headTitle
                ?: quotedRe.find(text)?.groupValues?.get(1)?.let(::tidy)?.takeIf { good(it) && !shopSign(it) }
                ?: text.lines().filterNot { isBackHeader(it) || isLabelLine(it) || ratingRe.containsMatchIn(it) || shopSign(it) }.map(::tidy).firstOrNull { l ->
                    val words = l.split(Regex("\\s+")).count { w -> w.count { it.isLetter() } >= 3 }
                    (words >= 2 || l.count { it.isLetter() } >= 8 || l.matches(Regex("[А-ЯЁ][а-яё]{4,}"))) && good(l)
                }
                ?: text.lines().map(::tidy).firstOrNull { l -> l.count { it.isLetter() } >= 4 && good(l) && !shopSign(l) }
                ?: (if (categoryKey == Category.SHOPPING.name && !doc) ScreenParts.someProduct(text) else null)
                ?: if (wordCount < 3) tr("🖼 Картинка", "🖼 Picture") else "$emoji " + tr("Скриншот", "Screenshot")
        }.take(60)

        // Коротко: первая содержательная строка (не заголовок, не кнопка, не баннер)
        // Страница фильма: суть — оригинальное название, год и жанры («Chaos Walking · 2021, фантастика, боевик»)
        val movieCard = if (categoryKey == Category.MOVIES.name) {
            val genre = text.lines().map { tidy(it) }.firstOrNull { genreLineRe.containsMatchIn(it.lowercase()) }
            val orig = text.lines().firstOrNull { ratingRe.containsMatchIn(it) }?.replace(ratingRe, "")?.let(::tidy)
                ?.takeIf { it.count(Char::isLetter) >= 3 && !it.equals(title, true) && origOk(it) }
            genre?.let { g -> listOfNotNull(orig, g).joinToString(" · ") }
        } else null
        // переписка с сутью («посмотри фильм …»): название — из реплики, описание простое и без выдумок
        val chatSummary = if (chatPoint == null || chatPoint.startsWith("📞")) null
            else if (ScreenParts.advises(chatPoint)) tr("💬 Советуют в переписке", "💬 Recommended in a chat") else tr("💬 Из переписки", "💬 From a chat")
        val summary = movieCard ?: chatSummary ?: text.lines()
            .filterNot(::isLabelLine)
            .filterNot { categoryKey == Category.SHOPPING.name && !doc && (ScreenParts.isShopLine(it) || ScreenParts.isTail(ScreenParts.dropEdge(it)) || product != null && ScreenParts.isSection(it) || product != null && tidy(it).startsWith(product, true)) }
            .map { tidy(it.replace(ratingRe, "")) }
            .filter { it.count(Char::isLetter) >= 8 && !it.equals(title, true) && !title.startsWith(it, true) && good(it) }
            // на русском постере строка-оригинальное название («Chaos Walking») — не суть, жанр и год полезнее
            .filterNot { l -> cyrillic && l.none { it in 'а'..'я' || it in 'А'..'Я' } && l.split(' ').size <= 4 && headlines.isNotEmpty() }
            .firstOrNull()?.let(::calmCaps)?.let { if (it.length > 90) it.take(90).substringBeforeLast(' ') + "…" else it }
            // у товара важен объём: «Керамиды, 237 мл»
            .let { s -> if (product == null) s else listOfNotNull(s, ScreenParts.volumeOf(text)).joinToString(", ").ifBlank { null } }
            ?: ""

        return Analysis(
            category = categoryKey,
            title = title,
            summary = if (wordCount < 3) tr("Картинка почти без текста", "Picture with almost no text") else summary.trimStart('·', '•', ' '),
            action = action,
            details = details,
            link = link,
            source = "rules",
            confidence = when {
                // так научил хозяин: ИИ не спорит
                lesson != null -> 12
                menu -> 12
                chat && categoryKey == Category.OTHER.name -> 12 // переписка: ИИ её не перекладывает
                categoryKey == Category.OTHER.name -> 0
                // явный экран настроек: других признаков почти нет, ИИ его тоже не перекладывает
                settings && categoryKey == Category.USEFUL.name && scores.none { (k, v) -> k != categoryKey && v >= 3 } -> 12
                else -> best?.value ?: 0
            },
        )
    }

    /** Текст для ИИ: без рекламы, кнопок и мусора — модели меньше читать и меньше путаться. */
    fun cleanForAi(text: String): String = ScreenParts.dropNotice(text).lines()
        .map(::tidy)
        .filter { l -> l.count(Char::isLetterOrDigit) >= 2 && !isAdLine(l) && !isUiLine(l) && uiPhrases.none { l.lowercase() == it } }
        .joinToString("\n")

    /** Переписка: баннеры мессенджеров, «в сети», много строк со временем сообщений. */
    /** Экран коротких видео (Shorts, Reels, TikTok, VK Клипы): есть «@автор» и кнопки «Подписаться»/«Ремикс»/«Поделиться». */
    fun isShortVideo(text: String): Boolean {
        val l = text.lowercase()
        val handle = text.lines().any { it.trim().matches(Regex("@[\\p{L}\\p{N}_.]{3,}.*")) }
        val ui = listOf("подписаться", "ремикс", "remix", "subscribe", "shorts", "reels", "клипы", "поделит").count { it in l }
        return handle && ui >= 2
    }

    /** Подпись под коротким видео: первая содержательная строка после строки «@автор». */
    fun shortCaption(text: String): String? {
        if (!isShortVideo(text)) return null
        val lines = text.lines().map { it.trim() }
        val i = lines.indexOfLast { it.matches(Regex("@[\\p{L}\\p{N}_.]{3,}.*")) }
        if (i < 0) return null
        return lines.drop(i + 1).map { tidy(it.replace(Regex("\\s*[—–-]?\\s*(\\.\\.\\.|…)\\s*$"), "")) }
            .firstOrNull { it.count(Char::isLetter) >= 5 && !isUiLine(it) }
            ?.trim('«', '»', '"', ' ')
            ?.take(60)
    }

    fun isChat(text: String): Boolean {
        val lower = text.lowercase()
        // окошко «Когда напомнить?» самого Crowbox: время в строках есть, а переписки нет
        if ("когда напомнить" in lower && "не напоминать" in lower) return false
        var score = Markers.chat.sumOf { Markers.count(lower, it) }
        if (lower.contains("разблокируйте") || lower.contains("этого отправителя")) score += 3
        // время сообщения стоит после текста («Да 18:21»); одинокое «3:45» — это длительность трека
        val timeLines = text.lines().count { l -> timeEndRe.containsMatchIn(l.trim()) && l.count(Char::isLetter) >= 2 }
        if (timeLines >= 2) score += 2
        // три сообщения со временем «19:20» (у песен «3:45»): это уже точно разговор
        if (text.lines().count { l -> clockEndRe.containsMatchIn(l.trim()) && l.count(Char::isLetter) >= 2 } >= 3) score += 1
        // много коротких реплик подряд
        val lines = text.lines().filter { it.isNotBlank() }
        val short = lines.count { it.trim().split(Regex("\\s+")).size in 1..6 }
        if (lines.size >= 6 && short * 3 >= lines.size * 2 && timeLines >= 1) score += 1
        return score >= 3
    }

    private val sentenceRe = Regex("[\\p{Ll}]{3,}\\. \\p{L}")

    /** «< Платеж», «← Назад»: заголовок экрана со стрелкой назад — не название. */
    private fun isBackHeader(line: String) = line.trim().let { it.startsWith("<") || it.startsWith("←") || it.startsWith("‹") }

    private val clockEndRe = Regex("""\s(?:[01]\d|2[0-3]):[0-5]\d$""")
    private val timeEndRe = Regex("""(^|\s)\d{1,2}:\d{2}$""")

    /** «Исполнитель - Песня»: короткая строка, слева 1–4 слова. */
    private fun isTrackLine(line: String): Boolean {
        val l = line.trim()
        if (l.length > 60 || isAdLine(l) || !trackRe.containsMatchIn(l)) return false
        val left = l.split(Regex("\\s[-–—]\\s"), limit = 2)[0]
        val words = l.split(Regex("\\s+")).size
        return left.split(Regex("\\s+")).size <= 4 && words <= 10 && !sentenceRe.containsMatchIn(l)
    }

    /** Убираем обрывки по краям: «© Заблокировано», «= ЕИНОПОИСК», «+ Reels»». */
    /** Рейтинг и число оценок в начале строки («6.5 225K Chaos Walking»). */
    private val ratingRe = Regex("^\\s*(\\d[.,]\\d\\s+\\d+([.,]\\d+)?\\s*[KКMМkк]?|\\d+([.,]\\d+)?[KКMМ])\\s+")

    /** Строка года и жанров на странице фильма: «2021, фантастика, фэнтези, боевик». */
    private val genreLineRe = Regex("^(19|20)\\d\\d(\\s*[–—-]\\s*((19|20)\\d\\d|\\.\\.\\.|…))?,\\s*(сериал,\\s*)?(драма|ужасы|триллер|фантастика|фэнтези|комедия|боевик|мультфильм|мелодрама|детектив|криминал|приключения|аниме|документальный|семейный|военный|история|биография|мюзикл|вестерн|спорт)")

    private const val lookalike = "ABCEHKMOPTXYaceopxy"
    fun homoglyphMix(l: String): Boolean {
        // «X200», «A5» — модель, а не русская буква латиницей
        val tokens = l.split(Regex("\\s+")).filterNot { t -> t.any(Char::isDigit) }.map { t -> t.filter(Char::isLetter) }.filter { it.isNotEmpty() }
        val cyr = tokens.count { t -> t.all { it in 'а'..'я' || it in 'А'..'Я' || it == 'ё' || it == 'Ё' } }
        val fake = tokens.count { t -> t.length <= 4 && t.all { it in lookalike } }
        return cyr >= 1 && fake >= 1
    }

    /** Мелкая подпись-рубрика вразрядку: «WORLD LIBRARY / HALLOWEEN». Не название и не суть. */
    fun isLabelLine(line: String): Boolean {
        val l = line.trim()
        val letters = l.filter(Char::isLetter)
        if (letters.length < 4 || '/' !in l) return false
        val latinCaps = letters.count { it in 'A'..'Z' }
        return latinCaps * 10 >= letters.length * 8
    }

    /** Плашки перед названием: «Популярный», «Новинка», «Хит», «Эксклюзив». */
    private val badgeRe = Regex("^(популярн\\S*|новинка|новое|хит|эксклюзив\\S*|премьера|в тренде|топ\\s*\\d+)\\s+", RegexOption.IGNORE_CASE)
    /**
     * Страница фильма (Кинопоиск, Иви и т.п.): название стоит прямо над строкой «рейтинг + оригинальное название»,
     * за которой идёт «год, жанры». Двухстрочное название капсом («ПОСТУПЬ / ХАОСА») склеиваем.
     * Шапку сайта и кнопки сервиса не берём. Нет такого строения — null.
     */
    fun moviePageTitle(text: String): String? {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val cyr = text.count { it in 'а'..'я' || it in 'А'..'Я' || it == 'ё' } > text.count { it in 'a'..'z' || it in 'A'..'Z' }
        val i = lines.indices.firstOrNull { k ->
            k > 0 && ratingRe.containsMatchIn(lines[k]) &&
                (1..2).any { d -> lines.getOrNull(k + d)?.let { genreLineRe.containsMatchIn(tidy(it).lowercase()) } == true }
        } ?: return null
        fun ok(l: String) = isGoodTitle(l, cyr) && !isLabelLine(l) && !genreLineRe.containsMatchIn(l.lowercase()) && !ratingRe.containsMatchIn(l)
        fun caps(l: String) = l.filter(Char::isLetter).let { it.length >= 2 && it == it.uppercase() }
        // на русской странице название русское: латиница над рейтингом — это криво прочитанные буквы
        fun latin(l: String) = l.filter(Char::isLetter).all { it in 'a'..'z' || it in 'A'..'Z' }
        val one = dropBadge(tidy(lines[i - 1])).takeIf { ok(it) && !(cyr && latin(it)) } ?: return null
        val two = lines.getOrNull(i - 2)?.let { dropBadge(tidy(it)) }
        // вторая строка названия: обе капсом («ПОСТУПЬ / ХАОСА») или нижняя продолжает верхнюю с маленькой буквы
        val joined = two != null && ok(two) && !(cyr && latin(two)) && ok("$two $one") &&
            ((caps(one) && caps(two)) || one.first().isLowerCase())
        val t = if (joined) "$two $one" else one
        return fixSequelMark(calmCaps(t), text).take(60)
    }

    /**
     * Оригинальное название под рейтингом пишется латиницей («Salem»). Если там кириллица («Зает»),
     * его прочитало неверно — лучше не показывать, оставить год и жанры.
     */
    fun origOk(o: String): Boolean = o.none { it in 'а'..'я' || it in 'А'..'Я' || it == 'ё' || it == 'Ё' } && !homoglyphMix(o)

    fun isGenreLine(l: String): Boolean = genreLineRe.containsMatchIn(tidy(l).lowercase())

    fun dropBadge(t: String): String = t.replace(badgeRe, "").let { if (it.count(Char::isLetter) >= 3) it else t }

    /** «Джестер?» → «Джестер 2», если оригинальное название рядом кончается цифрой (OCR путает «2» и «?»). */
    private fun fixSequelMark(t: String, text: String): String {
        val d = text.lines().firstNotNullOfOrNull { l -> if (ratingRe.containsMatchIn(l)) Regex("\\s(\\d)\\s*$").find(l.trim())?.groupValues?.get(1) else null }
            ?: return t
        // у продолжения номер есть и в оригинальном названии («The Jester 2»), а крупную «2» OCR часто теряет
        if (t.endsWith("?")) return t.dropLast(1).trimEnd() + " " + d
        if (t.last().isDigit()) return t
        return "$t $d"
    }

    /** «ПОСТУПЬ ХАОСА» → «Поступь хаоса»: крупный заголовок капсом пишем обычно. */
    fun calmCaps(t: String): String {
        val letters = t.filter(Char::isLetter)
        if (letters.length < 4 || letters.count(Char::isUpperCase) * 10 < letters.length * 9) return t
        val low = t.lowercase()
        return low.replaceFirstChar { it.uppercaseChar() }
    }

    fun tidy(line: String): String = line.trim().replace(Regex("\\s+\\d{1,2}:\\d{2}$"), "")
        .trimStart { !it.isLetterOrDigit() && it != '«' && it != '"' }
        .trimEnd { !it.isLetterOrDigit() && it != '»' && it != '"' && it != ')' && it != '!' && it != '?' && it != '.' }
        .trim()

    /** Надписи интерфейса, баннеры и кнопки, которые не бывают названием. */
    private val uiPhrases = listOf(
        "войти", "google play", "rustore", "app store", "читать онлайн", "входящие", "привет", "в приложении", "открыть в приложе", "попробовать плюс", "reels", "друзья", "заблокир",
        "разблокир", "отправител", "участник", "сквозное", "шифрован", "в сети", "печатает", "режим ии",
        "все видео", "главная", "настройки", "уведомлен", "сегодня в", "вчера в", "написать сообщение",
        "сообщени", "ответить", "переслать", "подписаться", "поделиться", "скачать", "установить", "обратная связь",
        "смотреть все", "показать все", "ещё", "еще", "назад", "далее", "отмена", "готово", "поиск",
        "добавить", "медиа, ссылки", "ссылки и файлы", "файлы", "избранное", "изменить", "редактировать",
        "онлайн-кино", "онлайн кино", "кинотеат", "смотреть кино", "кино бесплатно", "яндекс плюс", "подписка", "кинотеатр с", "смотреть по подписке", "подключить и смотреть",
        "был(а)", "была в сети", "был в сети", "был недавно", "была недавно", "написать продавцу", "позвонить", "в корзину", "купить сейчас", "оформить заказ",
    )

    /** Подходит ли строка в название карточки. */
    fun isGoodTitle(line: String, cyrillicScreen: Boolean = true): Boolean {
        val l = line.trim()
        val low = l.lowercase()
        if (l.count(Char::isLetter) < 3 || l.length > 70 || l.endsWith(":")) return false
        // «ТЕНИ HAA РЕКОЙ»: русские буквы прочитаны латинскими двойниками — строка прочитана неверно
        if (homoglyphMix(l) || ScreenParts.isNotice(l)) return false
        if (genreLineRe.containsMatchIn(l.lowercase())) return false
        if (urlRe.containsMatchIn(l) || isUiLine(l) || isAdLine(l)) return false
        // однословные кнопки («назад», «далее», «поиск») ищем только в коротких строках: «десять лет назад» — не кнопка
        val wordsN = l.split(Regex("\\s+")).size
        if (uiPhrases.any { p -> low.contains(p) && (' ' in p || '(' in p || wordsN <= 4) }) return false
        if (com.vladislavvest.crowbox.scan.Ocr.isGarbage(l) || looksBroken(l) || cutOff(l)) return false
        // на русском экране строка из латинских обрывков («dam Un aaa», «undstein») — мусор распознавания
        val words = l.split(Regex("\\s+")).filter { w -> w.any(Char::isLetter) }
        val allLatin = words.all { w -> w.all { !it.isLetter() || it in 'a'..'z' || it in 'A'..'Z' } }
        if (cyrillicScreen && allLatin && words.any { it.first().isLowerCase() }) return false
        return true
    }

    /** «Катамаа raniatca № плоды о» — кракозябры: русские и латинские обрывки вперемешку. */
    private val tailOk = setOf("и", "в", "с", "к", "о", "у", "я", "а", "2", "3", "4", "5")

    /** Строка оборвана на полуслове: «…века становится т». */
    fun cutOff(t: String): Boolean {
        val ws = t.trim().split(Regex("\\s+"))
        val letters = ws.last().filter(Char::isLetterOrDigit)
        if ('/' in ws.last()) return false // «б/у», «ч/б»
        // «25 л», «500 г» — единицы после числа, не обрыв
        if (ws.size >= 2 && ws[ws.size - 2].any(Char::isDigit)) return false
        return ws.size >= 3 && letters.length in 1..2 && letters.lowercase() !in tailOk && letters.first().isLowerCase()
    }

    /** Заголовок похож на название, а не на фразу из описания: короткий и не оборван. */
    fun titleLike(t: String): Boolean {
        val words = t.trim().split(Regex("\\s+")).filter { w -> w.any(Char::isLetterOrDigit) }
        return words.size in 1..8 && !cutOff(t) && t.length <= 60
    }

    fun looksBroken(t: String): Boolean {
        val words = t.split(Regex("\\s+")).filter { it.any(Char::isLetter) }
        val lat = words.count { w -> w.all { !it.isLetter() || it in 'a'..'z' || it in 'A'..'Z' } }
        val cyr = words.count { w -> w.any { it in 'а'..'я' || it in 'А'..'Я' || it == 'ё' } }
        val lowerLat = words.count { w -> w.first().isLowerCase() && w.all { !it.isLetter() || it in 'a'..'z' } }
        val tiny = words.count { w -> w.count(Char::isLetter) <= 1 }
        return (lat > 0 && cyr > 0 && lowerLat > 0) || (words.size >= 3 && tiny * 2 > words.size)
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
