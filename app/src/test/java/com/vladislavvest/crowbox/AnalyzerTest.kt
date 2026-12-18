package com.vladislavvest.crowbox

import com.vladislavvest.crowbox.ai.LlmAnalyzer
import com.vladislavvest.crowbox.ai.RuleAnalyzer
import com.vladislavvest.crowbox.data.Category
import com.vladislavvest.crowbox.update.Updater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnalyzerTest {
    @Test fun movie() {
        val a = RuleAnalyzer.analyze("Посмотрите фильм «Начало» Нолана\nрежиссёр Кристофер Нолан, трейлер на кинопоиске")
        assertEquals(Category.MOVIES, a.category)
        assertEquals("Начало", a.title)
    }

    @Test fun requisites() {
        val a = RuleAnalyzer.analyze("Перевод по реквизитам\nПолучатель Иван И.\nКарта 4276 3800 1234 5675\nСумма 1 500 ₽\n+7 912 345-67-89")
        assertEquals(Category.FINANCE, a.category)
        assertTrue(a.details, a.details.contains("Карта: 4276 3800 1234 5675"))
        assertTrue(a.details, a.details.contains("Телефон"))
    }

    @Test fun vacancy() {
        val a = RuleAnalyzer.analyze("Вакансия: Android-разработчик\nТребования: опыт работы от 2 лет\nЗарплата от 200 000\nhh.ru/vacancy/123")
        assertEquals(Category.WORK, a.category)
        assertEquals("hh.ru/vacancy/123", a.link)
    }

    @Test fun llmJson() {
        val fb = RuleAnalyzer.analyze("что-то")
        val a = LlmAnalyzer.parse("Вот ответ:\n```json\n{\"category\":\"BOOKS\",\"title\":\"Мастер и Маргарита\",\"summary\":\"Совет прочитать\",\"action\":\"Прочитать\",\"details\":\"\",\"link\":\"\"}\n```", fb)!!
        assertEquals(Category.BOOKS, a.category)
        assertEquals("Мастер и Маргарита", a.title)
        assertEquals("ai", a.source)
    }

    @Test fun versions() {
        assertTrue(Updater.isNewer("1.0.1", "1.0.0"))
        assertTrue(Updater.isNewer("1.10.0", "1.9.9"))
        assertFalse(Updater.isNewer("1.0.0", "1.0.0"))
        assertFalse(Updater.isNewer("0.9.0", "1.0.0"))
    }
}
