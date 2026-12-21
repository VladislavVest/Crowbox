package com.vladislavvest.crowbox

import com.vladislavvest.crowbox.ai.Deadline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar

class DeadlineTest {
    private fun at(y: Int, m: Int, d: Int, h: Int = 12) = Calendar.getInstance().apply { clear(); set(y, m - 1, d, h, 0) }.timeInMillis
    private val now = at(2026, 12, 20)
    private fun day(ms: Long) = Calendar.getInstance().apply { timeInMillis = ms }.let { Triple(it.get(Calendar.YEAR), it.get(Calendar.MONTH) + 1, it.get(Calendar.DAY_OF_MONTH)) }

    @Test fun promoUntilWordDate() {
        val d = Deadline.find("Промокод NEWYEAR действует до 31 декабря", now, now)
        assertEquals(Triple(2026, 12, 31), day(d!!))
    }

    @Test fun numericWithYear() {
        assertEquals(Triple(2027, 1, 5), day(Deadline.find("Скидка 20%, истекает 05.01.2027", now, now)!!))
    }

    @Test fun noYearRollsToNextYear() {
        assertEquals(Triple(2027, 1, 10), day(Deadline.find("Акция до 10 января", now, now)!!))
    }

    @Test fun pastDateIgnored() {
        assertNull(Deadline.find("Действует до 01.12.2026", now, now))
        // старый скрин прошлого года: срок давно прошёл
        assertNull(Deadline.find("Промокод до 31 декабря", at(2024, 12, 1), now))
    }

    @Test fun percentNotADate() {
        assertNull(Deadline.find("Скидки до 50% на всё", now, now))
        assertNull(Deadline.find("Цена до 12.5 тысяч", now, now))
    }

    @Test fun ticketDateWithoutKeyword() {
        assertNotNull(Deadline.find("Электронный билет\nКонцерт 15 января 2027, 19:00", now, now))
    }

    @Test fun english() {
        assertEquals(Triple(2026, 12, 31), day(Deadline.find("Promo code valid until Dec 31", now, now)!!))
        assertEquals(Triple(2027, 1, 3), day(Deadline.find("Offer expires 3 January 2027", now, now)!!))
    }

    @Test fun notInsideWord() {
        assertNull(Deadline.find("Погода 25 декабря", now, now))
    }

    @Test fun remindDayBefore() {
        val d = Deadline.find("до 31 декабря", now, now)!!
        val r = Deadline.remindAt(d, now)!!
        assertEquals(Triple(2026, 12, 30), day(r))
    }
}
