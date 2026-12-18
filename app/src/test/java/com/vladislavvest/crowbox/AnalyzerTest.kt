package com.vladislavvest.crowbox

import com.vladislavvest.crowbox.ai.LlmAnalyzer
import com.vladislavvest.crowbox.ai.RuleAnalyzer
import com.vladislavvest.crowbox.data.Cat
import com.vladislavvest.crowbox.data.Category
import com.vladislavvest.crowbox.update.Updater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnalyzerTest {
    @Test fun movie() {
        val a = RuleAnalyzer.analyze("Посмотрите фильм «Начало» Нолана\nрежиссёр Кристофер Нолан, трейлер на кинопоиске")
        assertEquals(Category.MOVIES.name, a.category)
        assertEquals("Начало", a.title)
    }

    @Test fun requisites() {
        val a = RuleAnalyzer.analyze("Перевод по реквизитам\nПолучатель Иван И.\nКарта 4276 3800 1234 5675\nСумма 1 500 ₽\n+7 912 345-67-89")
        assertEquals(Category.FINANCE.name, a.category)
        assertTrue(a.details, a.details.contains("Карта: 4276 3800 1234 5675"))
        assertTrue(a.details, a.details.contains("Телефон"))
    }

    @Test fun vacancy() {
        val a = RuleAnalyzer.analyze("Вакансия: Android-разработчик\nТребования: опыт работы от 2 лет\nЗарплата от 200 000\nhh.ru/vacancy/123")
        assertEquals(Category.WORK.name, a.category)
        assertEquals("hh.ru/vacancy/123", a.link)
    }

    @Test fun llmJson() {
        val fb = RuleAnalyzer.analyze("что-то")
        val a = LlmAnalyzer.parse("Вот ответ:\n```json\n{\"category\":\"BOOKS\",\"title\":\"Мастер и Маргарита\",\"summary\":\"Совет прочитать\",\"action\":\"Прочитать\",\"details\":\"\",\"link\":\"\"}\n```", fb, Category.entries.map(Cat::from))!!
        assertEquals(Category.BOOKS.name, a.category)
        assertEquals("Мастер и Маргарита", a.title)
        assertEquals("ai", a.source)
    }

    @Test fun customCategory() {
        val cats = Category.entries.map(Cat::from) + Cat("C1", "Машины", "🚗", "Присмотреться", 20, false)
        val a = RuleAnalyzer.analyze("Продаётся машина BMW, пробег 50 000 км, машину смотреть в Москве", cats)
        assertEquals("C1", a.category)
        assertEquals("Присмотреться", a.action)
    }

    @Test fun dedup() {
        val a = "Фильм Интерстеллар Нолана смотреть всем обязательно космос черная дыра"
        val b = "Фильм Интерстеллар Нолана смотреть всем обязательно космос чёрная дыра!"
        assertTrue(com.vladislavvest.crowbox.scan.Dedup.sameText(a, b))
        assertFalse(com.vladislavvest.crowbox.scan.Dedup.sameText(a, "Вакансия Android разработчик зарплата опыт работы удалённо"))
        assertTrue(com.vladislavvest.crowbox.scan.Dedup.sameTitle("Интерстеллар", "интерстеллар!"))
        assertFalse(com.vladislavvest.crowbox.scan.Dedup.sameTitle("📦 Скриншот", "📦 Скриншот"))
    }

    @Test fun garbageStatusBar() {
        val raw = "B So (J $ atl atl Ys ZS\nWiFi\n< Платеж\nТРИНИТИ ТЕЛЕКОММУНИКАЦИИ &\nДетали\nЛицевой счет\n311218\nФИО\nСВЕТЛАНА ВИКТОРОВНА\nБаланс\n0.92"
        val text = com.vladislavvest.crowbox.scan.Ocr.clean(raw)
        assertFalse(text, text.contains("atl"))
        assertTrue(text, text.contains("0.92"))
        val a = RuleAnalyzer.analyze(text)
        assertEquals("ТРИНИТИ ТЕЛЕКОММУНИКАЦИИ", a.title)
    }

    @Test fun photoWithoutText() {
        val a = RuleAnalyzer.analyze("")
        assertEquals(Category.OTHER.name, a.category)
    }

    @Test fun llmNullAndAction() {
        val fb = RuleAnalyzer.analyze("что-то")
        val a = LlmAnalyzer.parse("{\"category\":\"MUSIC\",\"title\":\"История о мёртвой женщине\",\"summary\":\"Любимая песня\",\"action\":\"Посмотреть\",\"details\":null,\"link\":\"null\"}", fb, Category.entries.map(Cat::from))!!
        assertEquals("", a.details)
        assertEquals("", a.link)
        assertEquals("Послушать", a.action)
    }

    @Test fun versions() {
        assertTrue(Updater.isNewer("1.0.1", "1.0.0"))
        assertTrue(Updater.isNewer("1.10.0", "1.9.9"))
        assertFalse(Updater.isNewer("1.0.0", "1.0.0"))
        assertFalse(Updater.isNewer("0.9.0", "1.0.0"))
        assertTrue(Updater.isNewer("v.0.1.2", "0.1.1"))
        assertEquals("0.1.2", Updater.cleanVersion("V.0.1.2"))
    }
}
