package com.vladislavvest.crowbox

import com.vladislavvest.crowbox.ai.Finder
import com.vladislavvest.crowbox.ai.RuleAnalyzer
import com.vladislavvest.crowbox.data.Card
import com.vladislavvest.crowbox.data.Cat
import com.vladislavvest.crowbox.data.Category
import com.vladislavvest.crowbox.data.SmartSearch
import com.vladislavvest.crowbox.notify.Reminder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Features015Test {
    private val cats = Category.entries.map(Cat::from)
    private fun card(id: Long, cat: String, title: String, done: Boolean = false, ocr: String = "") =
        Card(id = id, category = cat, title = title, summary = "", ocrText = ocr, done = done, takenAt = id)

    @Test fun finder() {
        val (label, url) = Finder.of("MOVIES", "🎬 Дюна: Часть вторая")!!
        assertTrue(label.contains("интернете"))
        assertTrue(url.startsWith("https://yandex.ru/search/") && url.contains("%D0%94%D1%8E%D0%BD%D0%B0"))
        assertNull(Finder.of("FINANCE", "Реквизиты"))
        assertNull(Finder.of("OTHER", "🖼 Картинка"))
        assertTrue(Finder.of("BOOKS", "Мастер и Маргарита")!!.second.contains("%D0%BA%D0%BD%D0%B8%D0%B3%D0%B0"))
    }

    @Test fun smartSearch() {
        val all = listOf(
            card(1, "MOVIES", "Дюна"),
            card(2, "BOOKS", "Мастер и Маргарита", done = true),
            card(3, "FINANCE", "Перевод Ивану", ocr = "Карта 2202 2020 1234 5678"),
            card(4, "OTHER", "Заметка", ocr = "купить молоко"),
        )
        assertEquals(listOf(1L), SmartSearch.filter(all, "фильм", cats).map { it.id })
        assertEquals(listOf(2L), SmartSearch.filter(all, "книга", cats).map { it.id })
        assertEquals(listOf(3L), SmartSearch.filter(all, "реквизиты", cats).map { it.id })
        assertEquals(listOf(1L, 3L, 4L), SmartSearch.filter(all, "в планах", cats).map { it.id })
        assertEquals(listOf(2L), SmartSearch.filter(all, "МАРГАРИТА", cats).map { it.id })
        assertEquals(listOf(4L), SmartSearch.filter(all, "молоко", cats).map { it.id })
    }

    @Test fun reminderText() {
        assertNull(Reminder.text(listOf(Triple("🎬", "Фильмы", 0))))
        assertEquals(
            "🎬 Фильмы: в планах 3. Загляни в Crowbox 🐦‍⬛",
            Reminder.text(listOf(Triple("📚", "Книги", 1), Triple("🎬", "Фильмы", 3))),
        )
    }

    @Test fun bookWithAdLine() {
        val text = "Скидка 30% на подписку\nЛев Толстой\nВойна и мир\nЧитать бесплатно 14 дней\nроман классика"
        assertEquals("BOOKS", RuleAnalyzer.analyze(text, cats).category)
    }

    @Test fun youtubeTitleWithoutButtons() {
        val text = "Shorts\nКогда кот увидел огурец\n@котики_дня\nПодписаться\n1,2 тыс. просмотров\nКомментарии 340\nРемикс Поделиться"
        assertEquals("Когда кот увидел огурец", RuleAnalyzer.analyze(text, cats).title)
    }

    @Test fun youtubeMovieTrailerStaysMovie() {
        val text = "YouTube\nДюна: Часть вторая — официальный трейлер фильма\nПодписаться\n2 млн просмотров\nфильм в кино с 29 февраля, режиссёр Вильнёв"
        assertEquals("MOVIES", RuleAnalyzer.analyze(text, cats).category)
    }

    @Test fun adLineNotTitle() {
        val text = "Акция: 3 месяца подписки за 1 рубль\nСмотрите бесплатно\nАншлаг\nфильм, 2024, комедия, режиссёр"
        val a = RuleAnalyzer.analyze(text, cats)
        assertEquals("Аншлаг", a.title)
        assertEquals("MOVIES", a.category)
        assertEquals("https://yandex.ru/search/?text=%D0%94%D1%8E%D0%BD%D0%B0%202%20%D1%84%D0%B8%D0%BB%D1%8C%D0%BC", Finder.url("MOVIES", "Дюна 2"))
    }

    @Test fun taxiIsNotFun() {
        val text = "Водитель ожидает\nHyundai Sonata, цвет серый\nА 123 ВС 77\nПодписаться на скидки\nлол"
        assertTrue(RuleAnalyzer.analyze(text, cats).category != "FUN")
    }

    @Test fun brokenTitle() {
        assertTrue(com.vladislavvest.crowbox.ai.LlmAnalyzer.looksBroken("Катамаа raniatca № плоды о"))
        assertTrue(!com.vladislavvest.crowbox.ai.LlmAnalyzer.looksBroken("Hyundai Sonata, цвет серый"))
        assertTrue(!com.vladislavvest.crowbox.ai.LlmAnalyzer.looksBroken("The Jester 2"))
    }

    @Test fun aiFunNeedsProof() {
        val pick = { a: String, r: String -> com.vladislavvest.crowbox.ai.LlmAnalyzer.pickCategory(a, r) }
        assertEquals("MOVIES", pick("FUN", "MOVIES"))
        assertEquals("OTHER", pick("FUN", "OTHER"))
        assertEquals("FUN", pick("FUN", "FUN"))
        assertEquals("MUSIC", pick("MUSIC", "MOVIES"))
        assertEquals("BOOKS", pick("OTHER", "BOOKS"))
        assertEquals("MUSIC", com.vladislavvest.crowbox.ai.LlmAnalyzer.pickCategory("BOOKS", "MUSIC", 12))
    }

    @Test fun gamesCustomCategory() {
        val all = cats + Cat("C9", "Игры", "🎮", "", 30, false)
        assertEquals("C9", RuleAnalyzer.analyze("Elden Ring\nКупить в Steam\nЛучшая игра года, открытый мир", all).category)
        val withWords = cats + Cat("C9", "Хочу пройти", "🎮", "", 30, false, words = "steam, playstation")
        assertEquals("C9", RuleAnalyzer.analyze("Hollow Knight\nPlayStation Store\nметроидвания про жука", withWords).category)
    }

    @Test fun moviePageWithoutWordFilm() {
        val text = "Аншлаг\n2024, Россия\n16+  1 ч 38 мин\nкомедия, мелодрама\nВ главных ролях: Иван Петров"
        assertEquals("MOVIES", RuleAnalyzer.analyze(text, cats).category)
    }

    @Test fun youtubeTrackList() {
        val text = "Мой микс\nКино - Группа крови\n4:46\nScriptonite - Космос\n3:12\nМонеточка - Каждый раз\n3:30\nПодписаться"
        assertEquals("MUSIC", RuleAnalyzer.analyze(text, cats).category)
        val text2 = "Imagine Dragons - Believer (Official Music Video)\n2,1 млрд просмотров\nПодписаться"
        assertEquals("MUSIC", RuleAnalyzer.analyze(text2, cats).category)
    }

    @Test fun kukryniksyScreen() {
        val text = "кукрыниксы отр\n4:01\nКукрыниксы - З.Л.О. (Official Video)\nГОРШЕНЕВ 560 тыс. 14 л. назад\n4:27\nКукрыниксы - Дорогая (Official\nVideo)\nГОРШЕНЕВ 6,3 млн 13 л. назад"
        val a = RuleAnalyzer.analyze(text, cats)
        assertEquals("MUSIC", a.category)
        assertEquals("Кукрыниксы - З.Л.О.", a.title)
    }

    @Test fun parseShortAiAnswer() {
        val p = com.vladislavvest.crowbox.ai.LlmAnalyzer.Companion::parseKey
        assertEquals("MOVIES", p("MOVIES", cats))
        assertEquals("MUSIC", p(" music.", cats))
        assertEquals("BOOKS", p("Книги", cats))
        assertNull(p("не знаю", cats))
    }
}
