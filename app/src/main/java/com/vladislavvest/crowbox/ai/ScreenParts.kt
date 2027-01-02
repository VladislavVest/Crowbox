package com.vladislavvest.crowbox.ai

import com.vladislavvest.crowbox.tr

/**
 * Чужие части скрина, по которым нельзя судить о его сути: всплывшее поверх уведомление,
 * вывеска магазина. И сборка названия товара из кусков с картинки.
 */
object ScreenParts {
    /** «Имя • сейчас», «Почта - 5 мин»: шапка уведомления. */
    private val noticeHead = Regex("""(?iu)^.{1,40}\s[-–—·•*]\s*(?:сейчас|только что|now|\d{1,2}\s?(?:мин|м|ч|min|m|h)\.?(?:\s+назад)?)$""")

    private val fresh = Regex("(?iu)(?:сейчас|только что|now)\\s*$")

    /** Кнопки под уведомлением. Одна «Ответить» бывает и в комментариях, поэтому нужны две. */
    private val noticeButtons = listOf("ответить", "прочитан", "пометить", "отметить", "без звука", "выключить звук", "отключить звук", "архивировать", "reply", "mark as read", "mute", "archive")

    private fun isButtons(line: String): Boolean = com.vladislavvest.crowbox.scan.Ocr.unmix(line).lowercase().let { l -> l.split(Regex("\\s+")).size <= 7 && noticeButtons.count { it in l } >= 2 }

    /** Убрать уведомление, всплывшее поверх скрина. Если кроме уведомлений ничего нет, это и есть суть: оставляем. */
    fun dropNotice(text: String): String {
        val lines = text.lines()
        val drop = HashSet<Int>()
        lines.forEachIndexed { i, l ->
            if (isButtons(l)) {
                drop += i
                // от шапки до кнопок: имя, текст сообщения
                (i - 1 downTo maxOf(0, i - 5)).firstOrNull { noticeHead.matches(lines[it].trim()) }?.let { h -> drop += h..i }
            } else if (i < 4 && noticeHead.matches(l.trim())) {
                drop += i
                // «сейчас» пишут у уведомлений, а «5 мин» и под публикацией, там следующая строка — суть
                if (fresh.containsMatchIn(l) && (lines.getOrNull(i + 1)?.trim()?.split(' ')?.size ?: 9) <= 6) drop += i + 1
            }
        }
        if (drop.isEmpty()) return text
        val rest = lines.filterIndexed { i, _ -> i !in drop }.joinToString("\n")
        return if (rest.split(Regex("\\s+")).count { w -> w.count(Char::isLetter) >= 3 } >= 4) rest else text
    }

    fun isNotice(line: String): Boolean = isButtons(line) || noticeHead.matches(line.trim())

    /** Экран настроек: ползунки, переключатели, «по умолчанию». */
    private val settings = listOf("настройк", "по умолчанию", "сбросить", "включить", "выключить", "включен", "выключен", "параметр", "разрешени", "settings", "default", "reset", "enable", "disable")
    fun isSettings(lower: String): Boolean = settings.count { it in lower } >= 2

    private val shops = Regex("""(?iu)(?<!\p{L})(?:ozon|озон[ае]?|wildberries|вайлдберриз|wb|маркет[ае]?|мегамаркет[ае]?|aliexpress|алиэкспресс|avito|авито|lamoda|ламода|dns|temu|shein|ситилинк|эльдорадо|летуаль)(?!\p{L})""")
    private val shopNoise = Regex("""(?iu)(?:корзин|отзыв|доставк|доставим|в наличии|продавец|похож|рекоменд|вопрос|рассрочк|в избранн|избранное|благотворительн|оригинал|характеристик|артикул|осталось|купить|₽|(?<!\p{L})руб(?!\p{L}))""")

    /** Вывеска, баннер или кнопка магазина, а не сам товар. */
    fun isShopLine(line: String): Boolean = shops.containsMatchIn(line) || shopNoise.containsMatchIn(line)

    private val preposition = Regex("""(?iu)^(?:для|против|от|с|со|из|без|под|на|по|к)\s+\p{L}""")

    /** «Для умывания», «против акне»: хвост названия, начало осталось на другой строке. */
    fun isTail(line: String): Boolean = preposition.containsMatchIn(line.trim()) && line.trim().split(Regex("\\s+")).size <= 4

    val productWord: String get() = tr("Товар", "Item")

    /** «вакансию был изменен. Увидеть»: кусок с середины фразы. */
    fun isFragment(t: String): Boolean = t.trim().let { s -> s.firstOrNull()?.let { it.isLowerCase() && cyr(it) } == true && Regex("""[.!?]\s+\p{Lu}""").containsMatchIn(s) }

    /** Надписи, которые бывают только на экранах самого Crowbox. */
    private val ownMarks = listOf(
        "проверить скрины", "проверить новые скрины", "задания ворон", "дать задание", "ворон думает", "добавлено карточек", "уточнить с ии", "в планах (", "готово (",
        "перепроверь все папки", "перепроверь папку", "найди повторы", "что посмотреть сегодня", "гнездо ворона", "ворон нёс вот это", "посмотреть crowbox",
        "найти в интернете", "напомнить про эту", "не та категория", "поправить надписи", "только текст", "поделиться со скрином", "что увидел ворон", "скрин от ",
        "разобрал ии", "разобрано без ии", "новые документы буду находить", "просыпается ии", "ии проверяет", "запускаю ии", "разбирать скрины с помощью ии", "разрешить ии работать",
        "за период", "картинку вручную", "новых картинок с прошлой", "новых картинок за последние", "ворон запомнит", "запомнил приметы", "меня сбило слово", "нашёл ещё похожие", "новые названия", "уточнил описание",
        "секретные папки", "порядок папок", "настройки ворона", "размер карточек", "для продвинутых",
        "check screenshots", "tasks for the crow", "refine with ai", "to do (", "sorted by ai", "sorted without ai", "cards added",
        "by period", "find on the web", "crow remembers", "new titles", "crow's nest", "recheck all folders", "secret folders", "ai is checking",
    ).map(::looks)

    /** Плитка папки: «в планах 8 из 8», «to do: 8 of 8». */
    private val ownTile = Regex("""(?:в планах|to do:?)\s*\d+\s*(?:из|of)\s*\d+""")

    /** Округлые буквы «а» и «о» на скрине часто путаются («Добовить»), регистр и пробелы не важны. */
    private fun looks(t: String): String = t.lowercase().replace('ё', 'е').replace('а', 'о').replace(Regex("\\s+"), " ")

    /** Плитки и карточки на экране Crowbox называют чужие папки и скрины, по ним судить нельзя. */
    fun isOwnScreen(text: String): Boolean {
        val tiles = ownTile.findAll(text.lowercase().replace(Regex("\\s+"), " ")).count()
        return looks(text).let { t -> ownMarks.count { it in t } } + tiles.coerceAtMost(2) >= 2
    }

    private val ownTitle: String get() = tr("Экран Crowbox", "Crowbox screen")
    fun ownCard() = Analysis(
        category = com.vladislavvest.crowbox.data.Category.OTHER.name, title = ownTitle, summary = tr("Скриншот самого приложения", "A screenshot of the app itself"),
        action = com.vladislavvest.crowbox.data.Category.OTHER.defaultAction, details = "", link = "", source = "rules", confidence = 12,
    )
    fun isOwnCard(a: Analysis): Boolean = a.title == ownTitle && a.confidence >= 12

    private val counter = Regex("""\p{L}{3,}\s*\(\d{1,3}\)""")
    /** Меню или список разделов со счётчиками: «Фото (120)», «Видео (45)». */
    fun isMenu(text: String): Boolean = counter.findAll(text).count() >= 4

    private val advice = Regex("""(?iu)(?<!\p{L})(?:посмотри|глян|зацени|совет|рекоменд|почитай|прочитай|прочти|послушай|попробуй|сходи|сыграй|поиграй|купи|закажи|приготовь|watch|try|read|listen|recommend|check out)""")
    fun advises(phrase: String): Boolean = advice.containsMatchIn(phrase)

    private val timeTail = Regex("""\s*\d{1,2}:\d{2}\s*\S{0,3}$""")

    /** Фраза из переписки целиком: строки на экране рвут её посередине. Не вышло или длинная — null. */
    fun chatPhrase(text: String, has: (String) -> Boolean): String? {
        val lines = text.lines().map { it.trim() }
        val at = lines.indexOfFirst { it.count(Char::isLetter) >= 3 && has(it) }
        if (at < 0) return null
        fun ends(l: String) = l.isBlank() || timeTail.containsMatchIn(l) || l.last() in ".!?…:" || l.none(Char::isLetter)
        fun starts(l: String) = l.firstOrNull { it.isLetterOrDigit() }?.let { !it.isLowerCase() } ?: true
        var from = at
        while (from > 0 && at - from < 3 && !starts(lines[from]) && !ends(lines[from - 1])) from--
        // дальше одной строки продолжаем, только если фраза явно не закончилась
        var to = at
        while (to + 1 < lines.size && to - at < 2 && !ends(lines[to]) && !starts(lines[to + 1])) to++
        val whole = (from..to).joinToString(" ") { lines[it].replace(timeTail, "") }
        val phrase = whole.split(Regex("""(?<=[.!?…])\s+""")).firstOrNull(has) ?: return null
        val out = RuleAnalyzer.tidy(phrase).trimEnd('.', ' ')
        // начало фразы видно: заглавная буква, начало скрина или перед ней закончилось чужое сообщение
        val whole0 = phrase != whole.split(Regex("""(?<=[.!?…])\s+""")).first() || starts(lines[from]) || from == 0 || ends(lines[from - 1])
        return out.takeIf { it.length in 3..60 && whole0 }?.replaceFirstChar(Char::uppercase)
    }

    /** Чужая надпись вместо названия: кнопки уведомления, а в покупках ещё вывеска магазина и хвост фразы. */
    fun isAlien(title: String, shopping: Boolean): Boolean = isNotice(title) || isFragment(title) || shopping && (isTail(title) || isShopLine(title))

    /** Названия товара на скрине не нашлось: «Товар с Ozon» честнее, чем надпись с баннера. */
    fun someProduct(text: String): String {
        val shop = shops.find(text)?.value?.replaceFirstChar(Char::uppercase)
        return if (shop == null) "$productWord " + tr("из магазина", "from a shop") else "$productWord: $shop"
    }

    /** «Й | ДЛЯ УМЫВАНИЯ»: значок слева от строки прочитался буквой. */
    private val edge = Regex("""^(?:\S{1,2}\s+)*[|¦]\s*(?=\p{L}{3,})""")
    fun dropEdge(l: String): String = l.trim().replace(edge, "")

    /** «Made in ГЕЛЬ»: надпись с картинки слева приклеилась к названию справа. */
    private val glued = Regex("""^(?:[A-Za-z]+\s+){1,3}(\p{Lu}[\p{Lu}\s]{2,})$""")
    private fun russianEnd(l: String): String = glued.find(l)?.groupValues?.get(1)?.trim()?.takeIf { it.all { c -> !c.isLetter() || cyr(c) } } ?: l

    private fun latin(c: Char) = c in 'a'..'z' || c in 'A'..'Z'
    private fun cyr(c: Char) = c in 'а'..'я' || c in 'А'..'Я' || c == 'ё' || c == 'Ё'
    private fun words(l: String) = l.split(Regex("\\s+")).filter { w -> w.any(Char::isLetter) }

    private val notBrand = Regex("""(?iu)(?<!\p{L})(?:usa|made|new|sale|korea|china|france|germany|italy|japan|premium|original)(?!\p{L})""")

    /** «Гели и муссы › Lumira»: путь по разделам магазина заканчивается маркой. */
    private val crumb = Regex("""^[^>›»]*\p{L}{3,}[^>›»]*\s*[>›»→•·/|]{1,3}\s*(?:[^>›»]+[>›»]{1,3}\s*)*([A-Za-z][A-Za-z0-9'’&. -]{1,24})$""")
    /** Точку или стрелку между разделом и маркой чаще читает как мусор: «Гели и муссы e Velmora 9». Раздел узнаём по самим словам. */
    private val looseCrumb = Regex("""^(\p{L}{3,}(?:\s+(?:и|для)\s+\p{L}{3,})?)\s+(?:\S{1,2}\s+)*([A-Z][A-Za-z0-9'’&.-]{2,24}(?:\s[A-Z][A-Za-z0-9'’&.-]{2,24})?)(?:\s+\S{1,2})*$""")
    private fun crumbOf(line: String): Pair<String, String>? {
        val l = line.trim()
        val m = crumb.find(l)?.let { l.split(' ').first() to it.groupValues[1].trim() }
            ?: looseCrumb.find(l)?.takeIf { it.groupValues[1].lowercase().substringBefore(' ') in sections }?.let { it.groupValues[1].substringBefore(' ') to it.groupValues[2] }
        return m?.takeIf { (_, b) -> words(b).size in 1..3 && b.first().isUpperCase() && !shops.containsMatchIn(b) }
    }
    fun isSection(line: String): Boolean = crumbOf(line) != null
    private fun crumbIn(text: String) = text.lines().take(15).firstNotNullOfOrNull(::crumbOf)
    private fun crumbBrand(text: String): String? = crumbIn(text)?.second

    /** Обычные слова с упаковки: марками они не бывают. */
    private val packWords = ("acne control cleanser cleansing cream gel foam foaming facial face body hand hands skin hair care daily deep repair hydrating moisturizing moisturizer lotion shampoo conditioner " +
        "serum mask toner oil balm scrub soap wash clean fresh soft gentle natural organic professional advanced intensive active complex formula vitamin water fragrance free sensitive normal dry oily made in usa " +
        "wireless bluetooth smart mini max plus ultra super classic black white blue red green size").split(' ').toSet()

    private val sections = mapOf(
        "гели" to "гель", "кремы" to "крем", "шампуни" to "шампунь", "сыворотки" to "сыворотка", "маски" to "маска", "лосьоны" to "лосьон", "тоники" to "тоник",
        "пенки" to "пенка", "бальзамы" to "бальзам", "масла" to "масло", "скрабы" to "скраб", "спреи" to "спрей", "средства" to "средство", "наборы" to "набор",
    )

    /** «Гели и муссы › Velmora»: раздел подсказывает, что это гель. */
    private fun crumbNoun(text: String): String = crumbIn(text)?.first?.lowercase()?.let(sections::get)?.plus(" ").orEmpty()

    /** «Control, для умывания»: название, собранное вороном из кусков. Собралось лучше — можно заменить. */
    fun isAssembled(title: String): Boolean = title.contains(", ") && title.substringBefore(", ").all { !it.isLetter() || latin(it) } && isTail(title.substringAfter(", ").split(' ').take(4).joinToString(" "))

    /** Объём или вес отдельной строкой: «237 мл». */
    private val volume = Regex("""(?iu)^\d{1,4}(?:[.,]\d{1,2})?\s?(?:мл|л|г|гр|кг|шт|ml|g|kg)\.?$""")
    fun volumeOf(text: String): String? = text.lines().map { it.trim() }.firstOrNull(volume::matches)

    /**
     * Название товара: строка «марка + что это», а если такой нет, собираем с картинки
     * «ГЕЛЬ / ДЛЯ УМЫВАНИЯ / ПРОТИВ АКНЕ» и ставим впереди марку. Не вышло — null.
     * [good] — подходит ли строка в название вообще.
     */
    fun productTitle(text: String, good: (String) -> Boolean): String? {
        val lines = text.lines().map { RuleAnalyzer.tidy(dropEdge(it)) }.filter { it.count(Char::isLetter) >= 3 }
        val own = lines.filterNot { isShopLine(it) || crumb.matches(it) || crumbOf(it) != null }.map { l -> if (good(l)) l else russianEnd(l) }
        // «Lumira Крем для рук увлажняющий, 75 мл»
        val one = own.firstOrNull { l -> good(l) && !isTail(l) && words(l).let { ws -> ws.size in 3..12 && ws.any { w -> w.count(Char::isLetter) >= 3 && w.all { !it.isLetter() || latin(it) } && w.lowercase() !in packWords } && ws.count { w -> w.count(::cyr) >= 3 } >= 2 } }
            ?.let { l -> l.split(' ').joinToString(" ") { w -> if (w.length > 1 && w.none(::latin) && w.any(::cyr) && w == w.uppercase()) w.lowercase() else w } }
            ?.let { it.substringBefore(',').takeIf { t -> words(t).size >= 3 } ?: it }
        // марка известна из названия раздела: собираем с картинки, случайная строка с латиницей не нужна
        val known = crumbBrand(text)
        if (one != null && (known == null || one.contains(known, true))) return one
        val whole = own.indices.firstOrNull { k -> k > 0 && isTail(own[k]) && !isTail(own[k - 1]) && words(own[k - 1]).size <= 3 && good(own[k - 1]) && own[k - 1].any(::cyr) }
        // начало («ГЕЛЬ») не прочиталось: тогда хотя бы «марка, для умывания против акне»
        val i = whole ?: own.indexOfFirst(::isTail).takeIf { it >= 0 } ?: return one
        val parts = if (whole != null) own.drop(i - 1).let { l -> l.take(1) + l.drop(1).takeWhile(::isTail).take(2) } else own.drop(i).takeWhile(::isTail).take(3)
        // само слово «гель» не прочиталось, но оно есть в названии раздела
        val noun = if (whole != null) "" else crumbNoun(text)
        val what = (noun + parts.joinToString(" ")).lowercase()
        fun short(l: String) = words(l).size <= 2 && l.all { !it.isLetter() || latin(it) }
        // «Acne / Control / Cleanser» столбиком — надпись на упаковке, а не марка
        fun stacked(k: Int) = own.getOrNull(k - 1)?.let(::short) == true || own.getOrNull(k + 1)?.let(::short) == true
        // марка стоит над такой надписью: «Velmora / Acne / Control / Cleanser»
        fun onTop(k: Int) = stacked(k) && own.getOrNull(k - 1)?.let(::short) != true && words(own[k]).none { it.lowercase() in packWords }
        val names = own.indices.filter { k -> own[k].let { l -> short(l) && l.first().isUpperCase() && !notBrand.containsMatchIn(l) && good(l) } }
        val brand = known
            ?: names.map { own[it] }.let { l -> l.firstOrNull { b -> l.count { it.equals(b, true) } > 1 } }
            ?: names.filter { !stacked(it) && words(own[it]).none { w -> w.lowercase() in packWords } || onTop(it) }.let { l -> l.lastOrNull { it < i } ?: l.firstOrNull() }?.let { own[it] }
        return when {
            brand != null -> "$brand, $what"
            whole != null || noun.isNotEmpty() -> what.replaceFirstChar(Char::uppercase)
            else -> "$productWord $what"
        }
    }
}
