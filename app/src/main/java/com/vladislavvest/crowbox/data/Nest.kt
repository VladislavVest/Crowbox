package com.vladislavvest.crowbox.data

/** Гнездо ворона: блестяшки за разобранные скрины и сделанные дела. */
object Nest {
    const val PER_CARD = 1
    const val PER_DONE = 3
    const val PER_LESSON = 2

    data class Level(val from: Int, val emoji: String, val name: String, val treasure: String)

    val levels = listOf(
        Level(0, "🪹", "Пустое гнездо", ""),
        Level(10, "🪺", "Уютное гнездо", "🪶 перо"),
        Level(30, "🪺", "Гнездо с сокровищами", "🪙 монетка"),
        Level(60, "🪺", "Богатое гнездо", "🔑 старинный ключик"),
        Level(100, "🪺", "Гнездо коллекционера", "💍 колечко"),
        Level(160, "🪺", "Волшебное гнездо", "🔮 светящийся шар"),
        Level(250, "🪺", "Гнездо хранителя леса", "🗝 ключ от леса"),
        Level(400, "🏰", "Воронья крепость", "👑 корона"),
        Level(700, "🏰", "Легенда леса", "🎃 золотая тыква"),
    )

    fun levelOf(shinies: Int): Int = levels.indexOfLast { shinies >= it.from }.coerceAtLeast(0)

    fun treasures(shinies: Int): List<String> = levels.take(levelOf(shinies) + 1).map { it.treasure }.filter { it.isNotBlank() }

    /** До следующего уровня: (сколько ещё, доля прогресса 0..1), или null — уровни кончились. */
    fun toNext(shinies: Int): Pair<Int, Float>? {
        val i = levelOf(shinies)
        val next = levels.getOrNull(i + 1) ?: return null
        val cur = levels[i].from
        return (next.from - shinies) to ((shinies - cur).toFloat() / (next.from - cur))
    }
}
