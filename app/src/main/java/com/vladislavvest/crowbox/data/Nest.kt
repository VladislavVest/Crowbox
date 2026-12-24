package com.vladislavvest.crowbox.data

import com.vladislavvest.crowbox.tr

/** Гнездо ворона: блестяшки за разобранные скрины и сделанные дела. */
object Nest {
    const val PER_CARD = 1
    const val PER_DONE = 3
    const val PER_LESSON = 2

    data class Level(val from: Int, val emoji: String, val name: String, val treasure: String)

    val levels get() = listOf(
        Level(0, "🪹", tr("Пустое гнездо", "Empty nest"), ""),
        Level(10, "🪺", tr("Уютное гнездо", "Cozy nest"), tr("🪶 перо", "🪶 feather")),
        Level(30, "🪺", tr("Гнездо с сокровищами", "Nest with treasures"), tr("🪙 монетка", "🪙 coin")),
        Level(60, "💎", tr("Богатое гнездо", "Rich nest"), tr("🔑 старинный ключик", "🔑 old key")),
        Level(100, "💎", tr("Гнездо коллекционера", "Collector's nest"), tr("💍 колечко", "💍 ring")),
        Level(160, "💎", tr("Волшебное гнездо", "Magic nest"), tr("🔮 светящийся шар", "🔮 glowing orb")),
        Level(250, "💎", tr("Гнездо хранителя леса", "Forest keeper's nest"), tr("🗝 ключ от леса", "🗝 forest key")),
        Level(400, "🏰", tr("Воронья крепость", "Crow fortress"), tr("👑 корона", "👑 crown")),
        Level(700, "🏰", tr("Легенда леса", "Forest legend"), tr("🎃 золотая тыква", "🎃 golden pumpkin")),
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
