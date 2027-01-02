package com.vladislavvest.crowbox

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import com.vladislavvest.crowbox.data.Card
import com.vladislavvest.crowbox.data.Category
import com.vladislavvest.crowbox.data.Review
import com.vladislavvest.crowbox.data.SmartSearch
import com.vladislavvest.crowbox.scan.Dedup
import com.vladislavvest.crowbox.scan.Gone
import com.vladislavvest.crowbox.ui.pull
import com.vladislavvest.crowbox.watch.WatchSays
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Calendar
import java.util.GregorianCalendar
import kotlin.random.Random

class ReviewTest {
    private val day = 86_400_000L
    private fun date(y: Int, m: Int, d: Int, h: Int = 12) = GregorianCalendar(y, m - 1, d, h, 0).timeInMillis

    @Test fun showsOnlyUndecidedOldestFirst() {
        val cards = listOf(
            Card(id = 1, takenAt = 30), Card(id = 2, takenAt = 10), Card(id = 3, takenAt = 5, done = true),
            Card(id = 4, takenAt = 6, sorted = 99), Card(id = 5, takenAt = 7, category = "SECRET"), Card(id = 6, takenAt = 8),
        )
        assertEquals(listOf(2L, 1L), Review.waiting(cards, { it == "SECRET" }) { it == 6L }.map { it.id })
    }

    @Test fun laterOneCardPerDay() {
        val now = date(2026, 12, 30)
        val taken = mutableListOf<Long>()
        repeat(4) { taken += Review.laterAt(now, taken) }
        assertEquals(listOf(date(2027, 1, 2, 19), date(2027, 1, 3, 19), date(2027, 1, 4, 19), date(2027, 1, 5, 19)), taken)
        // чужое напоминание в тот же день, хоть и в другое время, день занимает
        assertEquals(date(2027, 1, 3, 19), Review.laterAt(now, listOf(date(2027, 1, 2, 10))))
    }

    @Test fun monthInPhrase() {
        val now = date(2026, 12, 27)
        assertEquals("Это ты сохранил в марте. Зачем?", Review.fill("Это ты сохранил {when}. Зачем?", date(2026, 3, 5), now))
        assertEquals("В мае 2025, помнишь?", Review.fill("{when}, помнишь?", date(2025, 5, 5), now))
        assertTrue(Review.old(now - 45 * day, now))
        assertTrue(!Review.old(now - 44 * day, now))
    }

    /** У каждого раздела, который ворон может выбрать, есть фразы на обоих языках. */
    @Test fun everySectionHasPhrases() {
        val now = date(2026, 12, 27)
        val picked = HashSet<String>()
        for (cat in Category.entries.map { it.name } + "C123") for (age in listOf(1, 200)) for (why in listOf("", "маме")) for (file in listOf("", "a.pdf")) for (seed in 0..30)
            picked += Review.section(Card(category = cat, takenAt = now - age * day, why = why, file = file), now, Random(seed))
        for (lang in listOf("ru", "en")) {
            val all = WatchSays.parse(File("src/main/assets/crow_deeds.$lang.txt").readText())
            (picked + "sort_end" + "sort_empty").forEach { assertTrue("$lang $it", !all[it].isNullOrEmpty()) }
            all.forEach { (k, v) -> v.forEach { assertEquals(it, k == "sort_old", "{when}" in it) } }
        }
        assertEquals(15, picked.size)
    }

    @Test fun swipeDirections() {
        val s = IntSize(1000, 1200)
        assertEquals(Review.Act.KEEP, pull(Offset(320f, -100f), s))
        assertEquals(Review.Act.DROP, pull(Offset(-320f, 50f), s))
        assertEquals(Review.Act.LATER, pull(Offset(100f, -260f), s))
        assertNull(pull(Offset(0f, 600f), s))
        assertNull(pull(Offset(250f, -200f), s))
    }

    @Test fun noteIsFoundAndProtects() {
        val text = "один два три четыре пять шесть семь восемь"
        val a = Card(id = 1, title = "Чайник", ocrText = text, createdAt = 1, mediaId = 5)
        val b = a.copy(id = 2, why = "Маме на подарок", createdAt = 2)
        assertEquals(listOf(2L), SmartSearch.filter(listOf(a, b), "подарок", emptyList()).map { it.id })
        // индекс нашёл другую карточку, а в заметке слово тоже есть
        assertEquals(listOf(1L, 2L), SmartSearch.filter(listOf(a, b), "подарок", emptyList(), setOf(1L)).map { it.id })
        assertTrue(Dedup.duplicates(listOf(a, b)).isEmpty())
        assertEquals(listOf(1L), Gone.pick(listOf(a, b), setOf(77L), emptySet()) { false }.map { it.id })
    }
}
