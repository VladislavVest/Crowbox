package com.vladislavvest.crowbox.data

import android.content.Context
import com.vladislavvest.crowbox.CrowApp
import com.vladislavvest.crowbox.L
import kotlin.random.Random

/**
 * Что ворон иногда говорит на главном: assets/crow_says.ru.txt и .en.txt, одна строка — одна фраза.
 * Пока не скажет все, ни одна не повторится, даже после перезапуска.
 */
object CrowSays {
    private val loaded = HashMap<String, List<String>>()
    private val sp by lazy { CrowApp.instance.getSharedPreferences("crow_says", Context.MODE_PRIVATE) }
    private fun file() = if (L.en) "crow_says.en" else "crow_says.ru"

    fun all(): List<String> = loaded.getOrPut(file()) {
        parse(CrowApp.instance.assets.open("${file()}.txt").bufferedReader().use { it.readText() })
    }

    fun next(): String? {
        val list = all().ifEmpty { return null }
        val key = file()
        val (say, seen) = pick(list, sp.getString(key, "").orEmpty().split(',').filter { it.isNotEmpty() }, Random)
        sp.edit().putString(key, seen.joinToString(",")).apply()
        return say
    }

    /** Сколько секунд держать фразу, чтобы её успели прочитать. */
    fun seconds(text: String): Float = (2f + text.length * 0.06f).coerceIn(3.5f, 9f)

    fun parse(text: String): List<String> = text.replace("\r", "").lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }

    /** Помним сами фразы, а не номера: список можно править, и круг не собьётся. */
    fun id(s: String): String = Integer.toHexString(s.hashCode())

    /** [seen] — что уже сказано в этом круге, последняя в конце. */
    fun pick(all: List<String>, seen: List<String>, rnd: Random): Pair<String, List<String>> {
        val here = all.map(::id).toSet()
        val past = seen.filter { it in here }
        val left = all.filter { id(it) !in past }
        if (left.isNotEmpty()) return left.random(rnd).let { it to past + id(it) }
        // круг пройден: новый, но не с той, что была последней
        val s = all.filter { id(it) != past.lastOrNull() }.ifEmpty { all }.random(rnd)
        return s to listOf(id(s))
    }
}
