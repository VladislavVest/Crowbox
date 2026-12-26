package com.vladislavvest.crowbox

import com.vladislavvest.crowbox.ai.Subscription
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar

class SubscriptionTest {
    private fun at(y: Int, m: Int, d: Int, h: Int = 12) = Calendar.getInstance().apply { clear(); set(y, m - 1, d, h, 0) }.timeInMillis
    private val now = at(2026, 12, 26)
    private fun ymd(ms: Long) = Calendar.getInstance().apply { timeInMillis = ms }.let { "%d-%02d-%02d".format(it.get(Calendar.YEAR), it.get(Calendar.MONTH) + 1, it.get(Calendar.DAY_OF_MONTH)) }
    private fun check(text: String, day: String, amount: String, service: String? = null) {
        val s = Subscription.find(text, now, now)
        assertNotNull(text, s)
        assertEquals(text, day, ymd(s!!.chargeAt))
        assertEquals(text, amount, s.amount)
        if (service != null) assertEquals(text, service, s.service)
    }
    private fun none(text: String) = assertNull(text, Subscription.find(text, now, now))

    @Test fun trialThenPrice() {
        check("7 дней бесплатно, потом 399 ₽", "2027-01-02", "399 ₽")
        check("Яндекс Плюс\n30 дней бесплатно,\nдалее 399 ₽ в месяц\nОтменить можно в любой момент", "2027-01-25", "399 ₽", "Яндекс Плюс")
        check("Первый месяц бесплатно, затем 299 руб./мес", "2027-01-26", "299 ₽")
        check("Бесплатно на 14 дней\nПосле 1 990 ₽ в год", "2027-01-09", "1 990 ₽")
        check("Пробный период 3 дня. После окончания пробного периода — 599 ₽ в месяц", "2026-12-29", "599 ₽")
        check("60 дней за 1 ₽, далее 399 ₽/мес", "2027-02-24", "399 ₽")
        check("Подписка Okko\n2 недели за 1 ₽\nзатем 399 ₽ в месяц", "2027-01-09", "399 ₽", "Okko")
    }

    @Test fun badRubleSign() {
        check("7 дней бесплатно, потом 399 Р", "2027-01-02", "399 ₽")
        check("7 дней бесплатно, потом 399 2 в месяц", "2027-01-02", "399 ₽")
    }

    /** Тексты дословно из распознавания (tesseract, словари приложения). */
    @Test fun asReadFromPicture() {
        for (c in listOf(" Р", " П", "")) {
            check("Яндекс Плюс\n30 дней бесплатно,\nдалее 399$c в месяц\nотменить можно в любой момент", "2027-01-25", "399 ₽", "Яндекс Плюс")
            check("Подписка Okko\n7 дней бесплатно,\nпотом 399$c\nПопробовать", "2027-01-02", "399 ₽", "Okko")
            check("Подписка активна\nСледующее списание 12 января\n299$c в месяц\nОтменить подписку", "2027-01-12", "299 ₽")
            check("Литрес Подписка\n14 дней за 1$c\nЗатем 449$c в месяц\nОформить подписку", "2027-01-09", "449 ₽", "Литрес")
        }
    }

    @Test fun english() {
        check("Start your 7-day free trial, then $9.99/month", "2027-01-02", "$9.99")
        check("Spotify Premium\nFree for 1 month, then 4.99 € per month", "2027-01-26", "4.99 €", "Spotify")
        check("Your subscription\nNext billing date: January 12, 2027\n$20.00 per month", "2027-01-12", "$20.00")
    }

    @Test fun chargeDate() {
        check("Подписка активна\nСледующее списание 12 января\n399 ₽ в месяц", "2027-01-12", "399 ₽")
        check("Подписка Иви оформлена\n12 января спишем 399 ₽", "2027-01-12", "399 ₽", "Иви")
        check("Бесплатно до 5 января, затем 399 ₽ в месяц. Подписка продлится автоматически", "2027-01-05", "399 ₽")
        check("Пробный период до 03.01.2027, дальше 249 ₽", "2027-01-03", "249 ₽")
        check("Подписка Premium\nЧерез 7 дней спишем 399 ₽", "2027-01-02", "399 ₽")
    }

    @Test fun activeWithoutPrice() = check("Подписка оформлена! 30 дней бесплатно", "2027-01-25", "")

    @Test fun notSubscriptions() {
        none("Попробуйте 30 дней бесплатно")
        none("Доставка бесплатно от 7 дней")
        none("Салем\n7.1 24K Salem\n2014 – 2017, ужасы, драма\n18+ 1 ч 02 мин\nВ главных ролях\n30 дней бесплатно, далее 399 ₽ в месяц")
        none("Кроссовки 4 990 ₽\nВ корзину\nАртикул 12345\nОтзывы 120\nПлюс: 30 дней бесплатно, потом 399 ₽")
        none("Кредит. Следующий платёж 12 января 5 000 ₽")
        none("Списание 12 декабря 399 ₽")
        none("Промокод до 31 декабря, скидка 20%")
    }

    @Test fun oldScreenshotIsSilent() = assertNull(Subscription.find("7 дней бесплатно, потом 399 ₽", at(2026, 11, 1), now))

    @Test fun remindsDayBefore() {
        val s = Subscription.find("7 дней бесплатно, потом 399 ₽", now, now)!!
        assertEquals(at(2027, 1, 1, 10), Subscription.remindAt(s, now))
        // списание завтра, а 10 утра уже прошло: напоминаем сегодня вечером
        val t = Subscription.find("1 день бесплатно, потом 399 ₽", now, now)!!
        assertEquals(at(2026, 12, 26, 20), Subscription.remindAt(t, now))
    }
}
