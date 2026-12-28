package com.vladislavvest.crowbox

import com.vladislavvest.crowbox.ai.RuleAnalyzer
import com.vladislavvest.crowbox.data.Cat
import com.vladislavvest.crowbox.data.Category
import com.vladislavvest.crowbox.scan.Ocr
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Уведомление поверх скрина, экраны настроек, товары. Все тексты выдуманы. */
class ScreenPartsTest {
    private fun a(t: String, heads: List<String> = emptyList()) = RuleAnalyzer.analyze(t, Category.entries.map(Cat::from), heads)

    @Test fun notificationOnTopIsNotTheTitle() {
        val phones = "Полезные номера города\nПоликлиника\n+79000000001\nАптека на Еловой\n+79000000002\nВетеринар\n+79000000003"
        for (n in listOf("Карл - сейчас\nТы скоро?\nОТВЕТИТЬ ПОМЕТИТЬ ПРОЧИТАННЫМ\n", "Почта • 5 мин\nПисьмо от Клары\nОтветить Архивировать\n", "Клара · now\nHi!\nReply Mark as read Mute\n")) {
            val r = a(n + phones, listOf(n.lines()[2]))
            assertEquals("USEFUL", r.category)
            assertEquals("Полезные номера города", r.title)
            assertFalse(r.summary, r.summary.contains("Карл") || r.summary.contains("сейчас"))
        }
        // уведомление без кнопок; а «Автор • 5 мин» над публикацией её текст не съедает
        assertEquals("Борщ за 40 минут", a("Доставка • сейчас\nКурьер рядом\nБорщ за 40 минут\nИнгредиенты: свёкла 300 г, капуста 200 г").title)
        assertEquals("Борщ за 40 минут", a("Кухня Клары • 5 мин\nБорщ за 40 минут\nИнгредиенты: свёкла 300 г, капуста 200 г").title)
        // уведомление посреди рецепта
        assertEquals("Тыквенные оладьи", a("Тыквенные оладьи\nКарл • сейчас\nПривет\nОтветить Без звука\nМука 200 г\nЯйцо 2 шт\nСахар 30 г").title)
    }

    @Test fun onlyNotificationsStay() = assertEquals("OTHER", a("Карл - сейчас\nТы скоро?\nОТВЕТИТЬ ПОМЕТИТЬ ПРОЧИТАННЫМ").category)

    @Test fun settingsAreNotShopping() {
        assertEquals("USEFUL", a("Экран\nРазмер шрифта\nСредний\nТёмная тема выключена\nСбросить по умолчанию").category)
        assertEquals("USEFUL", a("Параметры модели\nТемпература 0,5\nРазмер ответа\nСбросить по умолчанию\nСвоя модель").category)
        assertEquals("USEFUL", a("Настройки камеры\nМодель вспышки\nВключить сетку\nЦвет: тёплый").category)
        // а товар с теми же словами остаётся покупкой
        assertEquals("SHOPPING", a("Чайник «Пар»\nМодель П-13\nЦвет: белый\n2 490 ₽\nВ корзину").category)
        assertEquals("SHOPPING", a("Кроссовки беговые\nРазмер 42\nМатериал сетка\nКупить").category)
    }

    @Test fun productNameIsBrandAndKind() {
        val pic = a("Lumira\nLumira\nКРЕМ\nДЛЯ РУК\nПРОТИВ СУХОСТИ\n75 мл\nБлаготворительность на Ozon\nДобавить в корзину", listOf("ДЛЯ РУК"))
        assertEquals("SHOPPING", pic.category)
        assertEquals("Lumira, крем для рук против сухости", pic.title)
        assertFalse(pic.summary, "Ozon" in pic.summary)
        assertEquals("Tikvo Фонарик налобный аккумуляторный", a("Wildberries\nРаспродажа\nTikvo Фонарик налобный аккумуляторный, 300 лм\n890 ₽  1 200 ₽\nВ корзину").title)
        assertEquals("Шампунь для кошек", a("Яндекс Маркет\nШАМПУНЬ\nДЛЯ КОШЕК\n350 ₽\nВ корзину\nДоставка завтра").title)
        assertEquals("Диван угловой б/у", a("Авито\nДиван угловой б/у\n12 000 ₽\nПродавец Карл").title)
        assertEquals("Кофемашина Brewmax X200", a("Мегамаркет\nКофемашина Brewmax X200, чёрная\n24 990 ₽\nРассрочка 0-0-12").title)
        assertEquals("Плед вязаный", a("Ozon\nПлед вязаный\n1 990 ₽\nВ корзину").title)
    }

    /** «Перепроверь все папки»: старые карточки с испорченными надписями чинятся, хорошие не трогаем. */
    @Test fun oldCardsAreRepaired() {
        val R = com.vladislavvest.crowbox.ai.AiRefiner
        val shop = a("Lumira\nКРЕМ\nДЛЯ РУК\nПРОТИВ СУХОСТИ\n75 мл\nБлаготворительность на Ozon\nДобавить в корзину")
        assertEquals("Lumira, крем для рук против сухости" to "75 мл", R.repair("ДЛЯ РУК", "Благотворительность на Ozon", shop))
        // баннер уже стал названием
        assertEquals("Lumira, крем для рук против сухости", R.repair("Благотворительность на Ozon", "", shop).first)
        // начало названия не прочиталось; марки тоже нет
        assertEquals("Lumira, для рук против сухости", R.repair("Благотворительность на Ozon", "", a("Lumira\nДЛЯ РУК\nПРОТИВ СУХОСТИ\nБлаготворительность на Ozon\nДобавить в корзину")).first)
        assertEquals("Товар для рук", R.repair("Благотворительность на Ozon", "", a("ДЛЯ РУК\n75 мл\nБлаготворительность на Ozon\nДобавить в корзину", listOf("ДЛЯ РУК", "Благотворительность на Ozon"))).first)
        assertEquals("Рубашка мужская", a("Lamoda\nРубашка мужская\n1 990 ₽\nВ корзину").title)
        assertEquals(null to null, R.repair("Крем Lumira", "Для сухой кожи рук", shop))
        // текст прочитан старым чтением, латиница внутри русских слов осталась
        val phones = a("Карл - сейчас\nТы скоро?\nОТВЕТUТb ПОМЕТИТЬ ПРОЧИТАННЫМ\nПолезные номера города\nПоликлиника\n+79000000001\nАптека на Еловой\n+79000000002\nВетеринар\n+79000000003")
        val (t, s) = R.repair("ОТВЕТUТb ПОМЕТИТЬ ПРОЧИТАНН", "Карл - сейчас", phones)
        assertEquals("Полезные номера города", t)
        assertTrue("$s", s != null && "Карл" !in s)
    }

    /** Экран нашего же «Для продвинутых»: и правила, и ИИ оставляют его в «Полезном». */
    @Test fun ownAiSettingsScreen() {
        val r = a("Для продвинутых\nВлияет на разбор карточек и «Поправить ИИ». Если стало хуже, нажми «Сбросить».\nФантазия (temperature): 0,10\n0 — отвечает всегда одинаково и точнее. Больше — разнообразнее, но чаще ошибается.\nВыбор слов (top-k): 1\n1 — всегда самое вероятное слово, тогда фантазия не действует. Больше — из скольких слов выбирать.\nДлина ответа: 220 токенов\nМеньше — быстрее, но ответ может оборваться. Больше — медленнее.\nСбросить по умолчанию\nСвоя модель\nЛюбая модель в формате LiteRT-LM (файл .litertlm), например с Hugging Face (litert-community). Нужна память: файл модели плюс примерно столько же оперативки.")
        assertEquals("USEFUL", r.category)
        assertTrue("${r.confidence}", r.confidence >= 12)
    }

    /** Разные выдуманные экраны (screens.txt): папка по сути, а не по случайным словам. */
    @Test fun manyScreens() {
        val bad = javaClass.getResource("/screens.txt")!!.readText().split(Regex("(?m)^### ")).filter { it.isNotBlank() }.mapNotNull { d ->
            val r = a(d.substringAfter('\n').trim())
            if (d.startsWith(r.category)) null else d.lines()[0] + " → " + r.category
        }
        assertEquals(emptyList<String>(), bad)
    }

    @Test fun ownScreensAreNotSorted() {
        val home = "Crowbox\nПроверить скрины и файлы\nЗадания ворону\nФильмы и сериалы\nв планах 8 из 8\nМузык"
        assertEquals("Экран Crowbox", a(home).title)
        val (t, s) = com.vladislavvest.crowbox.ai.AiRefiner.repair("Музык", "За период + Картинка Поиск", a(home), "MOVIES", home)
        assertEquals("Экран Crowbox", t); assertEquals("Скриншот самого приложения", s)
        // настройки, лежавшие в «Покупках» по ошибке, товаром не становятся
        val set = "Для продвинутых\nВлияет на разбор\nСбросить по умолчанию"
        assertEquals(null to null, com.vladislavvest.crowbox.ai.AiRefiner.repair("Для продвинутых", "Влияет на разбор", a(set), "SHOPPING", set))
    }

    @Test fun chatTitleIsWholePhrase() {
        val r = a("смогу взять. 14:25\nКак вы обычно работаете? 14:26\n25 декабря\nСтатус вашего рассмотрения на\nвакансию был изменен. Увидеть\nстатус можно на jobs.lesnoy.ru\nСпасибо 14:30")
        assertEquals("Статус вашего рассмотрения на вакансию был изменен", r.title)
        assertEquals("💬 Из переписки", r.summary)
        assertEquals("jobs.lesnoy.ru", r.link)
        assertEquals("", a("Пишите на karl@lesnoy.ru завтра утром").link)
        assertEquals(listOf("https://jobs.lesnoy.ru"), com.vladislavvest.crowbox.ai.Actions.links("статус на jobs.lesnoy.ru", "lesnoy.ru"))
    }

    @Test fun progressLine() {
        val s = com.vladislavvest.crowbox.ai.AiRefiner.State(since = 1000, leftSec = 240, moved = listOf(Triple(1L, "A", "B")))
        assertEquals("Думает 25 с. Осталось примерно 4 мин. Уже переложил 1", com.vladislavvest.crowbox.ui.workLine(s, 26_000))
        assertTrue("памяти" in com.vladislavvest.crowbox.ui.aiTrouble(s.copy(checked = 3, noAi = "не хватило памяти")))
    }

    @Test fun latinLettersInsideRussianWords() {
        assertEquals("ОТВЕТИТЬ", Ocr.unmix("ОТВЕТUTb"))
        assertEquals("Hi, iPhone и ВКонтакте, USB-кабель", Ocr.unmix("Hi, iPhone и ВКонтакте, USB-кабель"))
        assertTrue(Ocr.unmix("Кoрзина") == "Корзина")
    }

    /** Марка: из пути «Раздел › Марка», а столбик английских слов на упаковке маркой не считаем. */
    @Test fun brandIsNotTheLabelOnTheBottle() {
        val t = "Гели и муссы › Velmora\nMade\nUSA\nГЕЛЬ\nДЛЯ УМЫВАНИЯ\nПРОТИВ АКНЕ\nКЕРАМИДЫ (1, 3, 6)\nDeep\nControl\nCleanser\n237 мл\nДобавить в корзину"
        val r = a(t)
        assertEquals("Velmora, гель для умывания против акне", r.title)
        assertTrue(r.summary, r.summary.endsWith("237 мл") && !r.summary.contains("КЕРАМИДЫ"))
        assertEquals("Гель для умывания против акне", a(t.substringAfter('\n')).title)
        // название, которое ворон собрал раньше хуже, перепроверка меняет
        val R = com.vladislavvest.crowbox.ai.AiRefiner
        assertEquals(r.title, R.repair("Control, для умывания против акне", "КЕРАМИДЫ (1, 3, 6)", r).first)
    }

    /** Главный экран Crowbox с отчётом ворона: слова с плиток и чужих карточек ничего не значат. */
    @Test fun ownHomeScreen() {
        val r = a("Проверить скрины и файлы\nЗа период + Картинка С Поиск\nНовых картинок с прошлой проверки нет. Можно\nГотово. Проверил 12, переименовал 1\n«туманами» -> «Лесной дозор 3» вернуть\nПонятно\nФильмы и Музыка и\nсериалы подкасты\nв планах 3 из 3 в планах 1 из 1")
        assertEquals("Экран Crowbox", r.title)
        assertEquals("OTHER", r.category)
    }

    /** Крупный заголовок из одного слова ИИ на фразу из описания не меняет, а испорченное так название возвращается. */
    @Test fun shortHeadlineBeatsThePhrase() {
        val R = com.vladislavvest.crowbox.ai.RewriteCheck
        val phrase = "Мрачная сказка о сбежавшем стороже"
        assertTrue(R.phraseInstead(phrase, "Маяк"))
        assertFalse(R.phraseInstead("Маяк на краю чёрной земли", "Маяк"))
        assertFalse(R.phraseInstead(phrase, "туманами"))
        assertTrue(R.isHeadline("Маяк", listOf("МАЯК.")))
        assertTrue(R.headInstead("Маяк", phrase, listOf("Маяк", "Подписаться")))
        assertFalse(R.headInstead("Маяк", phrase, listOf("Маяк", "Мрачная сказка о сбежавшем")))
        assertFalse(R.headInstead("Маяк", "На краю", listOf("Маяк")))
    }

    /** Марка над столбиком слов на упаковке, слово «гель» из названия раздела, замена «Товар для …». */
    @Test fun brandFromPoorReading() {
        assertEquals("Velmora, для умывания против акне", a("Velmora\nAcne\nControl\nCleanser\nДЛЯ УМЫВАНИЯ\nПРОТИВ АКНЕ\n237 мл\nДобавить в корзину").title)
        assertEquals("Товар для умывания против акне", a("Acne\nControl\nCleanser\nДЛЯ УМЫВАНИЯ\nПРОТИВ АКНЕ\n237 мл\nДобавить в корзину").title)
        val r = a("Гели и муссы › Velmora\nControl\nДЛЯ УМЫВАНИЯ\nПРОТИВ АКНЕ\n237 мл\nДобавить в корзину")
        assertEquals("Velmora, гель для умывания против акне", r.title)
        assertEquals(r.title, com.vladislavvest.crowbox.ai.AiRefiner.repair("Товар для умывания против акне", "237 мл", r).first)
    }

    /** Точка между разделом и маркой прочиталась мусором, а «Made in» с флага приклеилось к «ГЕЛЬ». */
    @Test fun messyShopPage() {
        for (dot in listOf("", "e ", "° ", "- ")) for (end in listOf("", " 9", " О ы")) {
            val t = "ozon.ru\nОткрыть в приложении Открыть\nБлаготворительность Ha Ozon\nГели и муссы ${dot}Velmora$end\nMade in ГЕЛЬ\nДЛЯ УМЫВАНИЯ\nПРОТИВ АКНЕ\nЦЕРАМИДЫ (1, 3, 6-1)\n2% САЛИЦИЛОВАЯ\nControl W ГЕКТОРИТОВАЯ ГЛИНА\nthe protective skin barrier\n237 мл\nДобавить в корзину"
            val r = a(t)
            assertTrue("237 мл" in Ocr.clean(t))
            assertEquals("SHOPPING", r.category)
            assertEquals("$dot|$end", "Velmora, гель для умывания против акне", r.title)
            assertEquals("Церамиды (1, 3, 6-1), 237 мл", r.summary)
        }
        // «Крем для рук Lumira» — это название, а не раздел
        assertTrue(a("Крем для рук Lumira\n1 990 ₽\nВ корзину").title.startsWith("Крем для рук Lumira"))
    }

    /** Фразу из слов со скрина (пусть и прочитанных с ошибкой) человек не писал: её можно чинить. А короткое своё название нельзя. */
    @Test fun aiPhraseIsNotTheOwnersTitle() {
        fun c(t: String) = com.vladislavvest.crowbox.data.Card(takenAt = 0, category = "MOVIES", title = t, ocrText = "Маяк\nМрачная сказкао сбежавшем стороже,\nкоторый живёт у моря", source = "manual")
        assertFalse(c("Мрачная сказка о сбежавшем стороже").titleByHand(emptyList()))
        assertTrue(c("Мрачная сказка о сбежавшем стороже").titleByHand(listOf("Мрачная сказка о сбежавшем стороже")))
        assertTrue(c("Посмотреть с Кларой").titleByHand(emptyList()))
        assertTrue(c("Кино на вечер пятницы").titleByHand(emptyList()))
    }
}
