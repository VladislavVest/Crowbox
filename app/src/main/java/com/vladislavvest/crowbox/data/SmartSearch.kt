package com.vladislavvest.crowbox.data

/**
 * Поиск по карточкам. Понимает и обычные слова со скрина,
 * и «служебные» запросы: «в планах», «готово», «фильм», «реквизиты».
 */
object SmartSearch {
    private val synonyms = mapOf(
        "фильм" to "MOVIES", "кино" to "MOVIES", "сериал" to "MOVIES",
        "книг" to "BOOKS", "читат" to "BOOKS",
        "музык" to "MUSIC", "песн" to "MUSIC", "трек" to "MUSIC",
        "еда" to "FOOD", "рецепт" to "FOOD", "кафе" to "FOOD", "ресторан" to "FOOD",
        "покупк" to "SHOPPING", "товар" to "SHOPPING", "купить" to "SHOPPING",
        "работ" to "WORK", "ваканс" to "WORK",
        "реквизит" to "FINANCE", "деньг" to "FINANCE", "карт" to "FINANCE", "счет" to "FINANCE", "счёт" to "FINANCE",
        "идея" to "IDEAS", "идеи" to "IDEAS",
        "прикол" to "FUN", "мем" to "FUN", "смешн" to "FUN",
        "movie" to "MOVIES", "film" to "MOVIES", "series" to "MOVIES", "book" to "BOOKS", "music" to "MUSIC", "song" to "MUSIC",
        "food" to "FOOD", "recipe" to "FOOD", "cafe" to "FOOD", "restaurant" to "FOOD", "shop" to "SHOPPING", "buy" to "SHOPPING",
        "job" to "WORK", "work" to "WORK", "bank" to "FINANCE", "money" to "FINANCE", "idea" to "IDEAS", "funny" to "FUN", "meme" to "FUN",
    )

    /** Запрос к поисковому индексу: каждое слово как начало слова («фронт*»). null — искать нечего. */
    fun ftsQuery(query: String, any: Boolean = false): String? {
        val words = query.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 2 }.distinct().take(8)
        if (words.isEmpty()) return null
        return words.joinToString(if (any) " OR " else " ") { "$it*" }
    }

    /**
     * Поиск с индексом: [ftsIds] — что нашёл индекс (null — индекс не спрашивали).
     * Нашёл — берём его (плюс папки по смыслу запроса); не нашёл ничего — ищем по-старому, перебором.
     */
    fun filter(cards: List<Card>, query: String, cats: List<Cat>, ftsIds: Set<Long>?): List<Card> {
        if (ftsIds == null || ftsIds.isEmpty()) return filter(cards, query, cats)
        val q = query.trim().lowercase()
        if (q in service) return filter(cards, query, cats)
        val keys = catKeys(q, cats)
        return cards.filter { it.id in ftsIds || it.category in keys || (it.why.isNotBlank() && words(q).all(it.why.lowercase()::contains)) }
    }

    private fun words(q: String) = q.split(Regex("\\s+")).filter { it.isNotBlank() }

    private val service = setOf("в планах", "планы", "в план", "to do", "todo", "готово", "сделано", "готовые", "done")

    private fun catKeys(q: String, cats: List<Cat>): Set<String> {
        val catKeys = mutableSetOf<String>()
        synonyms.forEach { (stem, key) -> if (q.startsWith(stem)) catKeys += key }
        if (q.length >= 3) {
            val stem = q.take(maxOf(3, q.length - 2))
            cats.forEach { c ->
                if (c.title.lowercase().split(' ', ',').any { it.startsWith(stem) }) catKeys += c.key
            }
        }
        return catKeys
    }

    fun filter(cards: List<Card>, query: String, cats: List<Cat>): List<Card> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        if (q == "в планах" || q == "планы" || q == "в план" || q == "to do" || q == "todo") return cards.filter { !it.done }
        if (q == "готово" || q == "сделано" || q == "готовые" || q == "done") return cards.filter { it.done }

        val catKeys = catKeys(q, cats)
        val words = words(q)
        return cards.filter { card ->
            if (card.category in catKeys) return@filter true
            val text = (card.title + "\n" + card.summary + "\n" + card.details + "\n" + card.why + "\n" + card.link + "\n" + card.ocrText).lowercase()
            text.contains(q) || words.all { text.contains(it) }
        }
    }
}
