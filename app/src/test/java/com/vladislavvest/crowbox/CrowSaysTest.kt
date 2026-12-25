package com.vladislavvest.crowbox

import com.vladislavvest.crowbox.data.CrowSays
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

class CrowSaysTest {
    private fun read(lang: String) = CrowSays.parse(File("src/main/assets/crow_says.$lang.txt").readText())

    @Test fun phrasesBothLanguages() {
        val ru = read("ru"); val en = read("en")
        assertTrue(ru.size >= 100)
        assertEquals(ru.size, en.size)
        assertEquals(ru.size, ru.toSet().size)
        for (s in ru + en) {
            assertTrue(s, '—' !in s && "🐦" !in s)
            assertTrue(s, s.length <= 110)
        }
    }

    @Test fun noRepeatsUntilAllSaid() {
        val all = read("ru")
        var seen = emptyList<String>()
        val said = HashSet<String>()
        val rnd = Random(1)
        repeat(all.size) {
            val (s, now) = CrowSays.pick(all, seen, rnd)
            assertTrue("повтор: $s", said.add(s))
            seen = now
        }
        val last = all.first { CrowSays.id(it) == seen.last() }
        val (again, fresh) = CrowSays.pick(all, seen, rnd)
        assertNotEquals(last, again)
        assertEquals(1, fresh.size)
    }
}
