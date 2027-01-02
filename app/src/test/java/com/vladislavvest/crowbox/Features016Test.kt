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
        assertTrue(MonthStats.verdict(rows).contains("В планах было 6 фильмов, посмотрено 1"))
    }

    @Test fun pin() {
        assertTrue(Secret.validPin("1234"))
        assertFalse(Secret.validPin("12a4"))
        assertEquals(Secret.hash("1234", "s"), Secret.hash("1234", "s"))
        assertNotEquals(Secret.hash("1234", "s"), Secret.hash("1234", "t"))
    }

    // окно обновления в 0.2.1 (shortNotes) должно показать спасибо целиком
    @Test fun thanksLineFitsOldDialog() {
        val thanks = "🧡 Огромное спасибо за поддержку, донаты и идеи! Вы лучшие, без вас так круто бы не получилось"
        val body = "✨ **Что нового**\n- $thanks\n- 🎨 **Новые картинки**: папки\n\n📦 **Также недавно**\n- x"
        assertEquals("• $thanks", com.vladislavvest.crowbox.update.Updater.shortNotes(body).lines().first())
    }

    @Test fun updateNotesFull() {
        val body = "📥 **Как установить**\n1. x\n\n✨ **Что нового**\n- ✏️ **Ворон говорит**: длинное пояснение целиком\n- 🔳 QR\n\n📦 **Также недавно**\n- x"
        assertEquals("• ✏️ Ворон говорит: длинное пояснение целиком\n\n• 🔳 QR", com.vladislavvest.crowbox.update.Updater.fullNotes(body))
    }

    @Test fun updateNotesLong() {
        val body = "✨ **Что нового**\n- ✏️ **Ворон говорит, что переименовал**: в облачке теперь длинное пояснение\n- 🔳 **QR-коды**: кнопка\n\n📦 **Также недавно**\n- x"
        assertEquals("• ✏️ Ворон говорит, что переименовал\n• 🔳 QR-коды", com.vladislavvest.crowbox.update.Updater.shortNotes(body))
    }

    // картинка в описании релиза не должна показываться текстом
    @Test fun updateNotesSkipPictures() {
        val body = "✨ **Что нового**\n<img width=\"1200\" src=\"https://x/y.png\" />\n![скрин](https://x/z.png)\n\n- 🔳 QR"
        assertEquals("• 🔳 QR", com.vladislavvest.crowbox.update.Updater.shortNotes(body))
        assertEquals("• 🔳 QR", com.vladislavvest.crowbox.update.Updater.fullNotes(body))
    }

    // старый стиль включают кнопкой, в списке тем его нет; незнакомая тема не роняет приложение
    @Test fun oldStyleIsNotATheme() {
        val look = com.vladislavvest.crowbox.ui.Look
        assertEquals(com.vladislavvest.crowbox.ui.Look.OLD, look.of("old"))
        assertEquals(4, look.themes.size)
        assertFalse(com.vladislavvest.crowbox.ui.Look.OLD in look.themes)
        assertEquals(com.vladislavvest.crowbox.ui.Look.FOREST, look.of("что-то"))
    }

    @Test fun updateNotes() {
        val body = "## Crowbox 0.1.17\n\n📥 **Как установить**\n1. Скачай\n\n✨ **Что нового**\n- 🔒 Папка закрывается\n- 🐦 **Ворон** умнее\n\n📦 **Также недавно**\n- старое"
        assertEquals("• 🔒 Папка закрывается\n• 🐦 Ворон умнее", com.vladislavvest.crowbox.update.Updater.shortNotes(body))
    }

    @Test fun linkPreview() {
        val L = com.vladislavvest.crowbox.scan.LinkPreview
        val url = "https://youtube.com/post/Ugkxs9VJb7FOjBmj_IkKrIo5oVh_fn-6SULR?surface=shorts&si=CAKV"
        assertEquals(url, L.onlyLink(url))
        assertEquals(url, L.onlyLink("Смотри! $url"))
        assertEquals(null, L.onlyLink("Купить молоко, хлеб и сыр в магазине у дома. " + "Не забыть ещё зайти на почту, забрать посылку и оплатить интернет за месяц вперёд, потом позвонить маме и узнать как дела https://x.ru"))
        assertEquals("https://youtube.com/post/Ugkxs9VJb7FOjBmj_IkKrIo5oVh_fn-6SULR", L.tidyUrl(url))
        assertEquals("https://www.youtube.com/watch?v=abc", L.tidyUrl("https://www.youtube.com/watch?v=abc&si=zz"))
        assertEquals("Видео с YouTube", L.placeholder(url))
        val html = """<html><head><title>x - YouTube</title><meta property="og:title" content="Домашка для троих &amp; Гарри Поттер - YouTube">
            <meta name="description" content="Режиссёр франшизы «Гарри Поттер» задал трём актёрам домашнюю работу.">
            <meta property="og:image" content="https://i.ytimg.com/a.jpg"></head></html>"""
        val p = L.parseMeta(html, url)!!
        assertEquals("Домашка для троих & Гарри Поттер", p.title)
        assertTrue(p.description.startsWith("Режиссёр"))
        assertEquals("https://i.ytimg.com/a.jpg", p.image)
        val o = L.parseOembed("""{"title":"Kukryniksy - \u0427\u0451\u0440\u043d\u0430\u044f","author_name":"Band","thumbnail_url":"https:\/\/i.ytimg.com\/b.jpg"}""", "https://youtu.be/x")!!
        assertEquals("Kukryniksy - Чёрная", o.title)
        assertEquals("https://i.ytimg.com/b.jpg", o.image)
        val a = com.vladislavvest.crowbox.ai.RuleAnalyzer.analyze(p.title + "\n" + p.description, emptyList(), listOf(p.title))
        assertEquals("MOVIES", a.category)
    }

    @Test fun noDuplicateLinks() {
        val acts = Actions.of("t", "", "https://youtube.com/post/Ugk_fn-6SUL https://youtube.com/post/Ugk_fn-6SUL?surface=shorts", "")
        assertEquals(1, acts.count { it is Actions.Act.Link })
    }

    @Test fun sharedCaption() {
        val L = com.vladislavvest.crowbox.scan.LinkPreview
        assertEquals("https://youtu.be/abc" to "Kukryniksy - Чёрная невеста", L.sharedLink("Kukryniksy - Чёрная невеста\nhttps://youtu.be/abc"))
        assertEquals("https://youtube.com/shorts/x?si=1" to "", L.sharedLink("https://youtube.com/shorts/x?si=1"))
        // общая заглушка YouTube без названия ролика — не превью
        assertEquals(null, L.parseMeta("<meta property=\"og:title\" content=\"YouTube\"><meta property=\"og:description\" content=\"Смотрите любимые видео\">", "https://youtube.com/shorts/x"))
    }
}
