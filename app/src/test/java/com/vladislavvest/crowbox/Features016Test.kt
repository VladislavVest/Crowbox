package com.vladislavvest.crowbox

import com.vladislavvest.crowbox.ai.Actions
import com.vladislavvest.crowbox.data.Card
import com.vladislavvest.crowbox.data.MonthStats
import com.vladislavvest.crowbox.data.Nest
import com.vladislavvest.crowbox.data.Secret
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class Features016Test {
    private val now = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 20, 12, 0, 0) }.timeInMillis

    @Test fun phonesAndLinks() {
        val t = "Запись по телефону +7 (912) 345-67-89\nСайт: clinic-zdorovie.ru/zapis\nЦена 12.50"
        assertEquals(listOf("+7 (912) 345-67-89"), Actions.phones(t))
        assertEquals(listOf("https://clinic-zdorovie.ru/zapis"), Actions.links(t))
        assertTrue(Actions.dates(t, now).isEmpty())
    }

    @Test fun address() {
        val a = Actions.addresses("Кафе «Ворон»\nг. Москва, ул. Тверская, д. 12\nОткрыто до 23:00")
        assertEquals(1, a.size)
        assertTrue(a[0], a[0].contains("Тверская") && a[0].contains("12"))
    }

    @Test fun datesWords() {
        val d = Actions.dates("Концерт 25 декабря в 19:00, билеты", now)
        assertEquals(1, d.size)
        assertEquals("25 декабря, 19:00", d[0].shown)
        assertFalse(d[0].allDay)
        // прошедшая дата без года — следующий год
        val past = Actions.dates("Премьера 3 марта", now)
        assertEquals(2027, Calendar.getInstance().apply { timeInMillis = past[0].atMs }.get(Calendar.YEAR))
        assertTrue(past[0].allDay)
    }

    @Test fun datesNumbers() {
        val d = Actions.dates("Приём 15.01.2027 в 10:30", now)
        assertEquals("15 января, 10:30", d.single().shown)
        assertTrue(Actions.dates("Было 01.02.2020", now).isEmpty())
    }

    @Test fun nest() {
        assertEquals(0, Nest.levelOf(0))
        assertEquals(1, Nest.levelOf(10))
        assertEquals(listOf("🪶 перо", "🪙 монетка"), Nest.treasures(35))
        assertEquals(25, Nest.toNext(35)!!.first)
        assertEquals(null, Nest.toNext(10_000))
    }

    @Test fun month() {
        val c = { cat: String, done: Boolean -> Card(category = cat, done = done, createdAt = now) }
        val rows = MonthStats.rows(List(6) { c("MOVIES", it == 0) } + c("BOOKS", true) + Card(createdAt = now - 60L * 86_400_000), now)
        assertEquals(6, rows.first { it.key == "MOVIES" }.added)
        assertEquals(7, rows.sumOf { it.added })
        assertTrue(MonthStats.verdict(rows).contains("Наскринил 6 фильмов, посмотрел 1"))
    }

    @Test fun pin() {
        assertTrue(Secret.validPin("1234"))
        assertFalse(Secret.validPin("12a4"))
        assertEquals(Secret.hash("1234", "s"), Secret.hash("1234", "s"))
        assertNotEquals(Secret.hash("1234", "s"), Secret.hash("1234", "t"))
    }

    @Test fun updateNotes() {
        val body = "## Crowbox 0.1.17\n\n📥 **Как установить**\n1. Скачай\n\n✨ **Что нового**\n- 🔒 Папка закрывается\n- 🐦 **Ворон** умнее\n\n📦 **Также недавно**\n- старое"
        assertEquals("• 🔒 Папка закрывается\n• 🐦 Ворон умнее", com.vladislavvest.crowbox.update.Updater.shortNotes(body))
    }
}
