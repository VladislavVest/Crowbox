package com.vladislavvest.crowbox

import com.vladislavvest.crowbox.data.Card
import com.vladislavvest.crowbox.data.CrowDeeds
import com.vladislavvest.crowbox.scan.Gone
import com.vladislavvest.crowbox.ui.Cheese
import com.vladislavvest.crowbox.watch.WatchSays
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CrowLifeTest {
    private fun deeds(lang: String) = WatchSays.parse(File("src/main/assets/crow_deeds.$lang.txt").readText())

    @Test fun deedPhrases() {
        val ru = deeds("ru")
        val en = deeds("en")
        assertEquals(ru.keys.toList(), en.keys.toList())
        // всё, про что ворон умеет говорить, есть в обоих файлах
        for (k in listOf("scan", "read", "think", "dups", "dups0", "new", "none", "docs", "ai", "done", "order", "folder", "gone", "cheese1", "cheese2", "cheese3", "poke", "support", "snow", "you", "cheese0")) assertTrue(k, k in ru)
        ru.forEach { (k, v) -> assertEquals(k, v.size, en.getValue(k).size); v.zip(en.getValue(k)).forEach { (a, b) -> assertEquals(a, CrowDeeds.CARDS in a, CrowDeeds.CARDS in b); assertEquals(a, "{when}" in a, "{when}" in b) } }
        for (all in listOf(ru, en)) {
            val lines = all.values.flatten()
            assertEquals(lines.size, lines.toSet().size)
            lines.forEach { assertTrue(it, it.length in 5..110 && '—' !in it && '{' !in it.replace(CrowDeeds.CARDS, "").replace("{when}", "")) }
        }
    }

    @Test fun supportAskedRarely() {
        val day = 86_400_000L
        val t = 1000 * day
        fun may(installedAgo: Int, askedAgo: Int, openedAgo: Int) = CrowDeeds.mayAskSupport(t, t - installedAgo * day, t - askedAgo * day, t - openedAgo * day)
        assertTrue(may(5, 1000, 1000))
        assertFalse(may(4, 1000, 1000))
        assertFalse(may(100, 6, 1000))
        assertTrue(may(100, 7, 1000))
        assertFalse(may(100, 30, 89))
    }

    @Test fun goneOnlyDeletedShots() {
        val shot = Card(id = 1, mediaId = 10)
        val cards = listOf(
            shot, Card(id = 2, mediaId = 11), Card(id = 3, mediaId = 0), Card(id = 4, mediaId = 12, file = "a.pdf"),
            Card(id = 5, mediaId = 13, source = "manual"), Card(id = 6, mediaId = 14), Card(id = 7, mediaId = 15),
        )
        // 11 жив, 6 с напоминанием, 7 человек уже возвращал
        assertEquals(listOf(shot), Gone.pick(cards, setOf(11L), setOf("7")) { it == 6L })
    }

    @Test fun manyGoneAtOnceAsks() {
        assertFalse(Gone.suspicious(9, 9))
        assertFalse(Gone.suspicious(20, 100))
        assertTrue(Gone.suspicious(60, 100))
    }

    @Test fun cheeseAngerGrowsAndCools() {
        val t = 1_000_000L
        assertEquals(listOf(1, 1, 2, 2, 2, 2, 3, 3), (0 until 8).map { Cheese.anger(t + it * 1000) })
        repeat(9) { Cheese.bite(0) }
        assertEquals(Cheese.CRUMBS, Cheese.bites[0])
        Cheese.refill(t + 20_000)
        assertEquals(Cheese.CRUMBS, Cheese.bites[0])
        Cheese.refill(t + 90_000)
        assertEquals(Cheese.WHOLE, Cheese.bites[0])
        assertEquals(1, Cheese.anger(t + 100_000))
    }
}
