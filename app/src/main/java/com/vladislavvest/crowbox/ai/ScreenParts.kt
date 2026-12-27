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

    /** Чужая надпись вместо названия: кнопки уведомления, а в покупках ещё вывеска магазина и хвост фразы. */
    fun isAlien(title: String, shopping: Boolean): Boolean = isNotice(title) || shopping && (isTail(title) || isShopLine(title))

    /** Названия товара на скрине не нашлось: «Товар с Ozon» честнее, чем надпись с баннера. */
    fun someProduct(text: String): String {
        val shop = shops.find(text)?.value?.replaceFirstChar(Char::uppercase)
        return if (shop == null) tr("Товар из магазина", "Item from a shop") else tr("Товар: $shop", "Item: $shop")
    }

    private fun latin(c: Char) = c in 'a'..'z' || c in 'A'..'Z'
    private fun cyr(c: Char) = c in 'а'..'я' || c in 'А'..'Я' || c == 'ё' || c == 'Ё'
    private fun words(l: String) = l.split(Regex("\\s+")).filter { w -> w.any(Char::isLetter) }

    /**
     * Название товара: строка «марка + что это», а если такой нет, собираем с картинки
     * «ГЕЛЬ / ДЛЯ УМЫВАНИЯ / ПРОТИВ АКНЕ» и ставим впереди марку. Не вышло — null.
     * [good] — подходит ли строка в название вообще.
     */
    fun productTitle(text: String, good: (String) -> Boolean): String? {
        val lines = text.lines().map(RuleAnalyzer::tidy).filter { it.count(Char::isLetter) >= 3 }
        val own = lines.filterNot(::isShopLine)
        // «Lumira Крем для рук увлажняющий, 75 мл»
        own.firstOrNull { l -> good(l) && !isTail(l) && words(l).let { ws -> ws.size in 3..12 && ws.any { w -> w.count(Char::isLetter) >= 3 && w.all { !it.isLetter() || latin(it) } } && ws.count { w -> w.count(::cyr) >= 3 } >= 2 } }
            ?.let { return it.substringBefore(',').takeIf { t -> words(t).size >= 3 } ?: it }
        val whole = own.indices.firstOrNull { k -> k > 0 && isTail(own[k]) && !isTail(own[k - 1]) && words(own[k - 1]).size <= 3 && good(own[k - 1]) && own[k - 1].any(::cyr) }
        // начало («ГЕЛЬ») не прочиталось: тогда хотя бы «марка, для умывания против акне»
        val i = whole ?: own.indexOfFirst(::isTail).takeIf { it >= 0 } ?: return null
        val parts = if (whole != null) own.drop(i - 1).let { l -> l.take(1) + l.drop(1).takeWhile(::isTail).take(2) } else own.drop(i).takeWhile(::isTail).take(3)
        val what = parts.joinToString(" ").lowercase()
        val brand = own.filter { l -> words(l).size <= 2 && l.first().isUpperCase() && l.all { !it.isLetter() || latin(it) } && good(l) }
            .let { l -> l.firstOrNull { b -> l.count { it.equals(b, true) } > 1 } ?: own.take(i).lastOrNull { it in l } ?: l.firstOrNull() }
        return if (brand != null) "$brand, $what" else if (whole != null) what.replaceFirstChar(Char::uppercase) else null
    }
}
