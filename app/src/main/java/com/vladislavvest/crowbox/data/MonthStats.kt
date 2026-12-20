package com.vladislavvest.crowbox.data

import java.util.Calendar

/** Итоги месяца от ворона (только по кнопке). */
object MonthStats {
    data class Row(val key: String, val added: Int, val done: Int)

    fun monthStart(now: Long = System.currentTimeMillis()): Long = Calendar.getInstance().apply {
        timeInMillis = now; set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    fun rows(cards: List<Card>, now: Long = System.currentTimeMillis()): List<Row> {
        val from = monthStart(now)
        return cards.filter { it.createdAt >= from }.groupBy { it.category }
            .map { (k, v) -> Row(k, v.size, v.count { it.done }) }
            .sortedByDescending { it.added }
    }

    /** Шутка ворона по итогам. */
    fun verdict(rows: List<Row>): String {
        val added = rows.sumOf { it.added }
        val done = rows.sumOf { it.done }
        val movies = rows.firstOrNull { it.key == Category.MOVIES.name }
        return when {
            added == 0 -> "В этом месяце скринов не было. Ворон скучает 🐦‍⬛"
            movies != null && movies.added >= 5 && movies.done * 3 < movies.added ->
                "Наскринил ${movies.added} фильмов, посмотрел ${movies.done}. Не стыдно? 😄"
            done == 0 -> "Всё отложено на потом. Ворон верит, что «потом» наступит 😏"
            done * 2 >= added -> "Больше половины уже сделано. Ворон гордится! 🏆"
            else -> "Сделано $done из $added. Есть куда расти 💪"
        }
    }
}
