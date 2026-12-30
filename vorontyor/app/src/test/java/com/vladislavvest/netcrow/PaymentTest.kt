package com.vladislavvest.netcrow

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PaymentTest {
    private var now = LocalDate.of(2027, 1, 5)
    private val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("t", 0)
    private val pay = Payment(prefs) { now }

    @Test fun month() {
        assertEquals(null, pay.overdue())
        pay.day = 31
        assertEquals("до настройки не обвиняем", null, pay.overdue())
        now = LocalDate.of(2027, 1, 30); assertEquals("Завтра", pay.soon())
        now = LocalDate.of(2027, 1, 31); assertEquals("Сегодня", pay.soon()); assertEquals(null, pay.overdue())
        now = LocalDate.of(2027, 2, 3); assertEquals("31 января", pay.overdue())
        pay.paid(); assertEquals(null, pay.overdue())
        now = LocalDate.of(2027, 2, 27); assertEquals("Завтра", pay.soon())
        pay.paid(); assertEquals("заплатили заранее", null, pay.soon())
        now = LocalDate.of(2027, 3, 2); assertEquals(null, pay.overdue())
        now = LocalDate.of(2027, 4, 1); assertEquals("31 марта", pay.overdue())
    }

    @Test fun reminder() {
        pay.day = 10
        now = LocalDate.of(2027, 1, 5)
        assertEquals(LocalDateTime.of(2027, 1, 9, 11, 0), PayReminder.moment(pay, now.atTime(12, 0)))
        now = LocalDate.of(2027, 1, 9)
        assertEquals("второй раз за месяц не напоминаем", LocalDateTime.of(2027, 2, 9, 11, 0), PayReminder.moment(pay, now.atTime(11, 1)))
        now = LocalDate.of(2027, 1, 6); pay.paid()
        assertEquals(LocalDateTime.of(2027, 2, 9, 11, 0), PayReminder.moment(pay, now.atTime(11, 1)))
        pay.day = 0
        assertEquals(null, PayReminder.moment(pay, now.atTime(11, 1)))
    }
}
