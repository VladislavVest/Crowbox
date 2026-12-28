package com.vladislavvest.crowbox

import com.vladislavvest.crowbox.data.Card
import com.vladislavvest.crowbox.notify.Reminder
import com.vladislavvest.crowbox.scan.Dedup
import com.vladislavvest.crowbox.scan.ruForm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/** Похожие, но разные карточки не должны пропадать как повторы. */
class DedupTest {
    private var id = 0L
    private fun card(text: String, title: String = "", cat: String = "OTHER", link: String = "", details: String = "", source: String = "rules") =
        Card(id = ++id, title = title, category = cat, ocrText = text, link = link, details = details, source = source, takenAt = 1_700_000_000_000 + id * 60_000, createdAt = id)

    private fun transfer(sum: String, who: String, day: String) = card(
        "Перевод клиенту Сбербанка\nСумма $sum\nПолучатель $who\n$day декабря 2026\nКомиссия 0 ₽\nОперация выполнена\nСохранить чек", "Перевод клиенту Сбербанка", "FINANCE")

    private fun parcel(code: String) = card("Ваш заказ доставлен\nОжидает в пункте выдачи\nКод получения $code\nWildberries", "Ваш заказ доставлен", "SHOPPING")

    @Test fun differentTransfersStay() {
        assertFalse(Dedup.same(transfer("1 500 ₽", "Иван П.", "12"), transfer("7 200 ₽", "Мария К.", "20")))
        assertFalse("та же сумма в другой день", Dedup.same(transfer("1 500 ₽", "Иван П.", "12"), transfer("1 500 ₽", "Иван П.", "20")))
        assertFalse("другой человек, всё остальное то же", Dedup.same(transfer("1 500 ₽", "Иван", "12"), transfer("1 500 ₽", "Мария", "12")))
        assertTrue(Dedup.same(transfer("1 500 ₽", "Иван П.", "12"), transfer("1 500 ₽", "Иван П.", "12")))
    }

    @Test fun differentCodesStay() {
        assertFalse(Dedup.same(parcel("4821"), parcel("1177")))
        assertTrue(Dedup.same(parcel("4821"), parcel("4821")))
    }

    @Test fun sameTitleIsNotEnough() {
        val a = card("Апостол\nApostle\n2018, ужасы, детектив\nСмотреть бесплатно по подписке", "Апостол", "MOVIES")
        val b = card("Друзья советуют\nАпостол\nочень страшно, но концовка сильная\nпосмотрим в субботу вместе", "Апостол", "MOVIES")
        assertFalse(Dedup.same(a, b))
        // это работа мягкой подсказки на карточке: человек решает сам
        assertTrue(Dedup.sameThing(a, b))
    }

    /** Тот же экран снят ещё раз: часы, просмотры и лайки другие, а вещь та же. */
    @Test fun sameScreenTwice() {
        val text = "Поступь хаоса\n6.5 225K Chaos Walking\n2021, фантастика, фэнтези, боевик\nСША, 1 ч 49 мин, 16+\nПодключить подписку и смотреть"
        assertTrue(Dedup.same(card("12:31 74%\n$text\n1 204 просмотра", "Поступь хаоса", "MOVIES"), card("18:05 12%\n$text\n1 377 просмотров", "Поступь хаоса", "MOVIES")))
        // пролистали чуть ниже: добавилась цена, но спорить ей не с чем
        assertTrue(Dedup.same(card(text, "Поступь хаоса", "MOVIES"), card("$text\n399 ₽ в месяц", "Поступь хаоса", "MOVIES")))
    }

    @Test fun subscriptionsWithOtherPriceStay() {
        fun sub(price: String) = card("Подписка на кино оформлена\nпервые дни бесплатно, потом $price в месяц\nотменить можно в любой момент", "Подписка", source = Card.SURE)
        assertFalse(Dedup.same(sub("399 ₽"), sub("599 ₽")))
        assertTrue(Dedup.same(sub("399 ₽"), sub("399 ₽")))
    }

    @Test fun factsFromText() {
        assertEquals(setOf("1500", "д12 дек", "2026", "4821"), Dedup.facts("Сумма 1 500 ₽ 12 декабря 2026 в 14:30, код 4821, 75%"))
        assertEquals(setOf("99.9", "д31.12"), Dedup.facts("99,90 руб. до 31.12.2026".replace("99,90", "99,9")))
        assertEquals("число не склеивается с соседней строкой", setOf("1500", "300"), Dedup.facts("300\n1 500 ₽"))
        assertEquals(emptySet<String>(), Dedup.facts("41K оценок, 12 000 просмотров, 3 тыс. лайков"))
    }

    @Test fun emptyTextsCompareEverything() {
        assertFalse(Dedup.same(card("", "Рецепт", link = "https://a.ru/1"), card("", "Рецепт", link = "https://a.ru/2")))
        assertFalse(Dedup.same(card("", "Мастер", details = "Карта: 1"), card("", "Мастер", details = "Карта: 2")))
        assertTrue(Dedup.same(card("", "Рецепт", link = "https://a.ru/1"), card("", "Рецепт", link = "https://a.ru/1")))
    }

    @Test fun earliestStaysAndHandMadeIsSafe() {
        val a = parcel("4821"); val b = parcel("4821"); val byHand = parcel("4821").copy(source = "folder")
        assertEquals(listOf(b.id), Dedup.duplicates(listOf(byHand, b, a)).map { it.id })
    }

    @Test fun endings() {
        fun w(n: Long) = ruForm(n, "скрин уже есть", "скрина уже есть", "скринов уже есть").substringBefore(' ')
        assertEquals(listOf("скрин", "скрина", "скринов", "скринов", "скрин"), listOf(1L, 3L, 5L, 11L, 21L).map(::w))
    }

    @Test fun weeklyReminderWaitsForMorning() {
        fun at(h: Int, m: Int = 0) = Calendar.getInstance().apply { set(2026, 11, 28, h, m, 0); set(Calendar.MILLISECOND, 0) }
        val hour = 3_600_000L
        assertEquals(0L, Reminder.untilMorning(at(9)))
        assertEquals(0L, Reminder.untilMorning(at(21, 59)))
        assertEquals(7 * hour, Reminder.untilMorning(at(3)))
        assertEquals(11 * hour, Reminder.untilMorning(at(23)))
    }
}
