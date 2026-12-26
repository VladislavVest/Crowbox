package com.vladislavvest.crowbox

import com.vladislavvest.crowbox.data.CrowSays
import com.vladislavvest.crowbox.watch.Front
import com.vladislavvest.crowbox.watch.WatchSays
import com.vladislavvest.crowbox.watch.WatchTimer
import com.vladislavvest.crowbox.watch.Watched
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class WatchTest {
    private val min = 60_000L

    /** Гоняет счётчик с шагом 3 секунды, возвращает карканья. */
    private class Run(limitMin: Int) {
        val t = WatchTimer(limitMin * 60_000L)
        var now = 1_000_000L
        fun go(ms: Long, watching: Boolean = true): List<WatchTimer.Croak> {
            val out = mutableListOf<WatchTimer.Croak>()
            repeat((ms / 3000).toInt()) { now += 3000; t.tick(now, 3000, watching)?.let(out::add) }
            return out
        }
    }

    @Test fun cawsEveryLimit() {
        val r = Run(10)
        assertTrue(r.go(10 * min - 3000).isEmpty())
        assertEquals(listOf(WatchTimer.Croak(10, 1, false)), r.go(3000))
        assertEquals(listOf(20 to 2, 30 to 3), r.go(20 * min).map { it.minutes to it.visit })
    }

    @Test fun shortBreakContinuesLongBreakResets() {
        val r = Run(10)
        r.go(8 * min); r.go(3 * min, watching = false)
        assertEquals(1, r.go(2 * min).size)
        r.go(6 * min, watching = false)
        assertTrue(r.go(9 * min).isEmpty())
        assertEquals(listOf(WatchTimer.Croak(10, 1, false)), r.go(1 * min))
    }

    @Test fun moreAndPromise() {
        val r = Run(10)
        r.go(10 * min); r.t.snooze(5 * min)
        assertTrue(r.go(5 * min - 3000).isEmpty())
        assertEquals(15, r.go(3000).single().minutes)
        r.t.promise(); r.go(1 * min, watching = false)
        assertTrue(r.go(1 * min).single().promised)
        // честно ушёл: счёт с нуля и без упрёков
        r.t.promise(); r.go(6 * min, watching = false)
        assertTrue(!r.go(10 * min).single().promised)
    }

    @Test fun frontWindow() {
        var f = Front().opened("tt", "A")
        f = f.closed("tt", "A").opened("tt", "B")
        assertEquals("tt", f.pkg)
        // «открылось новое» пришло раньше, чем «закрылось старое»
        f = f.opened("tt", "C").closed("tt", "B")
        assertEquals("tt", f.pkg)
        assertNull(f.closed("tt", "C").pkg)
        assertEquals(Watched.TIKTOK, Watched.of("com.zhiliaoapp.musically"))
        assertNull(Watched.of("org.telegram.messenger"))
    }

    @Test fun phrases() {
        fun read(l: String) = File("src/main/assets/crow_watch.$l.txt").readText()
        val ru = WatchSays.parse(read("ru")); val en = WatchSays.parse(read("en"))
        assertEquals(ru.mapValues { it.value.size }, en.mapValues { it.value.size })
        for (k in Watched.entries.map { it.key } + listOf("any", "again", "promise", "night")) assertNotNull(k, ru[k])
        val home = CrowSays.parse(File("src/main/assets/crow_says.ru.txt").readText()).toSet()
        val all = ru.values.flatten()
        assertEquals(all.size, all.toSet().size)
        assertTrue(all.none { it in home })
        for ((k, list) in ru) list.zip(en.getValue(k)).forEach { (a, b) ->
            assertEquals(a, "{min}" in a, "{min}" in b)
            for (s in listOf(a, b)) assertTrue(s, '—' !in s && s.length <= 110 && '{' !in s.replace("{min}", ""))
        }
    }
}
