package com.vladislavvest.netcrow

import android.content.Context

/** Что ворон говорит, если на него нажать: две смешные, одна тёплая. Повторов нет, пока не кончится весь список. */
class Talk(private val prefs: android.content.SharedPreferences, private val lists: Map<String, List<String>>) {
    fun next(): String {
        val n = prefs.getInt("talk_n", 0)
        prefs.edit().putInt("talk_n", (n + 1) % 3).apply()
        return take(if (n % 3 == 2) "warm" else "fun")
    }

    private fun take(kind: String): String {
        val all = lists.getValue(kind)
        val key = "talk_$kind"
        var left = prefs.getString(key, "")!!.split(",").mapNotNull { it.toIntOrNull() }.filter { it in all.indices }
        if (left.isEmpty()) {
            val last = prefs.getInt("${key}_last", -1)
            left = all.indices.shuffled()
            if (left.first() == last && left.size > 1) left = left.drop(1) + last
        }
        val i = left.first()
        prefs.edit().putString(key, left.drop(1).joinToString(",")).putInt("${key}_last", i).apply()
        return all[i]
    }

    companion object {
        fun from(ctx: Context) = Talk(
            ctx.getSharedPreferences("crow", Context.MODE_PRIVATE),
            listOf("fun", "warm").associateWith { k -> ctx.assets.open("$k.txt").bufferedReader().readLines().filter { it.isNotBlank() } },
        )
    }
}
