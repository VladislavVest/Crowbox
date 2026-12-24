package com.vladislavvest.crowbox

import com.vladislavvest.crowbox.ai.RuleAnalyzer
import com.vladislavvest.crowbox.data.Cat
import com.vladislavvest.crowbox.data.Category
import org.junit.Assert.assertTrue
import org.junit.Test

/** Много типичных скринов: текст примерно как его читает распознавание. */
class CorpusTest {
    private val cats = Category.entries.map(Cat::from)

    private val samples = listOf(
        // ФИЛЬМЫ И СЕРИАЛЫ
        "MOVIES" to "Кинопоиск\nАншлаг\n2024 · Россия · 1 ч 38 мин\n16+\nСмотреть\nТрейлер",
        "MOVIES" to "Дюна: Часть вторая\nDune: Part Two, 2024\nфантастика, боевик\nВ ролях: Тимоти Шаламе, Зендея",
        "MOVIES" to "Очень странные дела\n4 сезон, 9 серия\nПродолжить просмотр\nNetflix",
        "MOVIES" to "Иви\nСмотреть сериал Слово пацана\nКриминал, драма\n18+",
        "MOVIES" to "Шрэк 2\nмультфильм, 2004\nРейтинг 8.2\nСмотреть онлайн в хорошем качестве",
        "MOVIES" to "The Jester 2\n2025 · ужасы · 1 ч 30 мин\n18+\nСмотреть фильм",
        "MOVIES" to "Что посмотреть вечером: 10 лучших триллеров\n1. Остров проклятых\n2. Исчезнувшая\n3. Пленницы",
        "MOVIES" to "Киноафиша\nСеансы сегодня\nКаро 10 Октябрь\n19:30 21:00\nМастер и Маргарита 18+",
        // МУЗЫКА
        "MUSIC" to "кукрыниксы отр\n4:01\nКукрыниксы - З.Л.О. (Official Video)\nГОРШЕНЕВ 560 тыс. 14 л. назад\n4:27\nКукрыниксы - Дорогая (Official\nVideo)",
        "MUSIC" to "Яндекс Музыка\nМоя волна\nМонеточка - Каждый раз\nСлушать",
        "MUSIC" to "Shazam\nBelieve\nCher\nОткрыть в Apple Music",
        "MUSIC" to "Плейлист Дорога\n24 трека · 1 ч 20 мин\nКино - Группа крови\nScriptonite - Космос",
        "MUSIC" to "Imagine Dragons - Believer (Official Music Video)\n2,1 млрд просмотров",
        "MUSIC" to "VK Музыка\nНовый альбом Земфиры\nТрек 1. Крым\nТрек 2. Таблетки",
        "MUSIC" to "Подкаст «Жизнь и смерть»\nВыпуск 12\n48 мин\nСлушать на всех платформах",
        "MUSIC" to "Текст песни\nПрипев:\nА я иду, шагаю по Москве",
        // КНИГИ
        "BOOKS" to "Литрес\nМастер и Маргарита\nМихаил Булгаков\nЧитать фрагмент\nКупить и скачать",
        "BOOKS" to "Скидка 30% на подписку\nЛев Толстой\nВойна и мир\nЧитать бесплатно 14 дней\nроман классика",
        "BOOKS" to "Что почитать: 5 книг, которые меняют мышление\n1. Атомные привычки — Джеймс Клир",
        "BOOKS" to "Аудиокнига\nГарри Поттер и философский камень\nЧитает Александр Клюквин\n10 ч 30 мин",
        "BOOKS" to "Читай-город\nПеснь льда и пламени. Игра престолов\nДжордж Мартин\nИздательство АСТ\nISBN 978-5-17",
        // ЕДА И МЕСТА
        "FOOD" to "Сырники как в детстве\nИнгредиенты:\nТворог 500 г\nЯйцо 1 шт\nМука 3 ст. л\nСахар 2 ст. л",
        "FOOD" to "Яндекс Карты\nКофейня Даблби\nул. Пятницкая, 23\nОткрыто до 22:00\nПостроить маршрут",
        "FOOD" to "2ГИС\nРесторан Пхали-Хинкали\nГрузинская кухня\nСредний чек 1500 ₽\nОтзывы 4.8",
        "FOOD" to "Паста карбонара за 15 минут\nСпагетти 200 г\nБекон 100 г\nСливки 100 мл\nПармезан",
        "FOOD" to "Самые красивые места Москвы\nМузей-заповедник Царицыно\nПарк Зарядье",
        // ПОКУПКИ
        "SHOPPING" to "OZON\nКроссовки Nike Air Max\n7 990 ₽ 12 990 ₽\nВ корзину\nДоставка завтра",
        "SHOPPING" to "Wildberries\nПлатье летнее\nРазмер 44\nАртикул 123456789\nПродавец: Мода\n1 290 ₽",
        "SHOPPING" to "Яндекс Маркет\nНаушники Sony WH-1000XM5\nХарактеристики\nОтзывов: 1240\nКупить",
        "SHOPPING" to "Авито\nВелосипед горный\n15 000 ₽\nМосква, м. Сокол\nНаписать продавцу",
        "SHOPPING" to "AliExpress\nЧехол для телефона\n199 ₽\nБесплатная доставка\nДобавить в корзину",
        // РАБОТА
        "WORK" to "hh.ru\nВакансия: Android-разработчик\nот 200 000 ₽ на руки\nОпыт работы 3–6 лет\nОткликнуться",
        "WORK" to "Требования:\nопыт от 1 года\nОбязанности:\nвыкладка товара\nУсловия: график 2/2, оформление по ТК",
        "WORK" to "Приглашение на собеседование\nКомпания Яндекс\nзавтра в 15:00\nHR Анна",
        // ФИНАНСЫ
        "FINANCE" to "Реквизиты для перевода\nПолучатель: Иванов Иван Иванович\nНомер счёта: 40817810099910004312\nБИК: 044525225\nБанк: ПАО Сбербанк",
        "FINANCE" to "Перевод по номеру телефона\n+7 916 123-45-67\nТ-Банк\n1 500 ₽\nПеревод выполнен",
        "FINANCE" to "Карта для перевода\n2202 2063 1234 5678\nСбер\nАнна К.",
        "FINANCE" to "Чек № 1234\nОплата картой\nК оплате: 3 450 ₽\nКассир Петрова",
        "FINANCE" to "Сбер Онлайн\nБаланс 12 345,67 ₽\nПополнить\nПеревести",
        // ПОЛЕЗНОЕ
        "USEFUL" to "Как настроить двухфакторную защиту в Telegram\nШаг 1. Откройте Настройки\nШаг 2. Конфиденциальность\nШаг 3. Облачный пароль",
        "USEFUL" to "Лайфхак: как быстро очистить кэш на Android\nНастройки → Приложения → Хранилище",
        "USEFUL" to "Расписание автобусов\nМаршрут 101\n6:30 7:15 8:00 9:00",
        "USEFUL" to "Пароль от Wi-Fi\nСеть: Home_5G\nПароль: qwerty12345",
        // ИДЕИ
        "IDEAS" to "Pinterest\nИдеи для маленькой кухни\nДекор своими руками",
        "IDEAS" to "Что подарить парню на день рождения: 30 идей подарков",
        "IDEAS" to "Интерьер в скандинавском стиле\nидеи для ремонта спальни",
        // ПРИКОЛЫ
        "FUN" to "Когда пятница, а завтра на работу 😂😂\nахахах жиза",
        "FUN" to "Анекдот дня\nВстречаются два программиста…\nхахаха",
        "FUN" to "Лучшие мемы недели\nкот в шоке\nору 🤣",
        // ИГРЫ (своя категория)
        "GAMES" to "Steam\nElden Ring\nКупить 3 999 ₽\nМетки: ролевая игра, открытый мир",
        "GAMES" to "PlayStation Store\nGod of War Ragnarök\nДобавить в корзину",
        "GAMES" to "Прохождение Hollow Knight\nКак победить босса\nуровень 3",
        // короткие видео: суть по кадру и подписи, а не по имени канала
        "GAMES" to "GM Hikaru (3226)\n3:00\n2,7 тыс.\nGM Sychev_on_YouTube (2902)\n82\nИГРАЕМ\n181\nПоделит...\nРемикс\n@klementysychev Подписаться\nНакамура-первая кровь!",
        "GAMES" to "Шахматы\nХод белых\nМат в 2 хода\nРешить задачу",
        "GAMES" to "Brawl Stars\nНовый боец\nКубки 12 000\nИграть",
        "GAMES" to "Minecraft\nКак построить дом за 5 минут\nГайд для новичков",
        "MOVIES" to "А вы помните эту легендарную\nрекламу Гарри Поттера?\nМУЗЕЙ ГАРРИ ПОТТЕРА\n12+\n2,3 тыс.\n54\nПоделит...\nРемикс\n@МузейГарриПоттера Подписаться\n«Синенькая мантия, шрам на голове» — ...",
        // НЕ ПРИКОЛЫ: переписка и такси
        "!FUN" to "Водитель ожидает\nHyundai Sonata, цвет серый\nА 123 ВС 77",
        "!FUN" to "Мама\nбыла в сети недавно\nЯ на Казанцева\nДа\nЕсли не приедет я пешком побегу быстро\nСообщение",
        "!FUN" to "Заблокировано\nРазблокируйте этого отправителя, чтобы получать сообщения",
    )

    /** Случаи с телефона vlad (18.12): переписки, баннеры, кнопки, статьи. Ожидаемая категория и название. */
    private val real = listOf(
        Triple("OTHER", "💬 Переписка", "Заблокировано\nРазблокируйте этого отправителя, чтобы получать от него сообщения\nЯ на казанцева 18:21\nДа 18:21\nЕсли не приедет я пешком побегу быстро 18:22\nНу столько там сидеть будешь?"),
        Triple("OTHER", "💬 Переписка", "Сегодня\nПошли поедим в кафе после работы? 13:02\nДавай, я голодная 13:05\nТолько я до 7 работаю 13:06\nЗаблокировано\nРазблокируйте этого отправителя, чтобы"),
        Triple("OTHER", "💬 Переписка", "Ники Ники\nбыла в сети недавно\nПривет, как дела? 21:01\nНормально, песню новую пишу 21:02\nКруто, скинь потом 21:03\nНапишите сообщение"),
        Triple("OTHER", "💬 Переписка", "4 участника\nИспользуется сквозное шифрование\nкто завтра идёт? 10:15\nя 10:16\nи я 10:20"),
        Triple("MOVIES", "Посмотри фильм Остров проклятых, очень крутой", "Рома\nв сети\nПривет 20:01\nПосмотри фильм Остров проклятых, очень крутой 20:02\nОк, гляну 20:05"),
        Triple("USEFUL", "📞 Номера телефонов", "Мама\nв сети\nВот номера больниц 12:01\nГорбольница +7 (3452) 50-12-34 12:01\nДетская +7 (3452) 39-11-22 12:02\nСкорая платная 8 800 555-35-35 12:02\nСпасибо 12:05"),
        Triple("SHOPPING", "CeraVe Гель для умывания против акне", "520%\nОткрыть в приложении\nCeraVe Гель для умывания против акне\n1 299 ₽ 1 899 ₽\nВ корзину\nБлаготворительность на Ozon"),
        Triple("BOOKS", "Гамлет", "В приложении можно читать без интернета\nГамлет\nУильям Шекспир\nКлассика\nЧитать"),
    )

    @Test fun realScreens() {
        val wrong = real.mapNotNull { (cat, title, text) ->
            val a = RuleAnalyzer.analyze(text, cats)
            if (a.category == cat && a.title == title) null else "ждал $cat «$title», получил ${a.category} «${a.title}»"
        }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }

    @Test fun round19dec() {
        val vac = RuleAnalyzer.analyze("Team Force\nВакансия в архиве\nРазметчик данных\nУдалённая работа, частичная занятость\nТребования: внимательность\nОбязанности: разметка текстов, разговор с командой сериала", cats, headlines = listOf("Вакансия в архиве"))
        assertTrue(vac.category, vac.category == "WORK")
        val story = RuleAnalyzer.analyze("\"Однажды, прихожу домой, а там\nзавален стол подарками друзей\nи все поют. Оказалось, мой день рождения перепутали\nс днём рождения соседа", cats)
        assertTrue(story.category, story.category != "IDEAS")
        val chat = RuleAnalyzer.analyze("Я хочу с животными уехать\nЗабери меня\nТы где?\nЯ у мамы\nХорошо", cats)
        assertTrue(chat.category, chat.category != "IDEAS")
        val heads = com.vladislavvest.crowbox.scan.Ocr.pickHeadlines(
            listOf("19K Chaos Walking", "ПОСТУПЬ", "ХАОСА", "2021, фантастика", "Смотреть"), listOf(30, 90, 88, 30, 30))
        assertTrue(heads.toString(), heads.first() == "ПОСТУПЬ ХАОСА")
        val add = RuleAnalyzer.analyze("Добавить\nМедиа, ссылки и файлы 936\nУведомления\nВключены", cats)
        assertTrue(add.title, add.title != "Добавить")
    }

    @Test fun headlineWinsOverUi() {
        val a = RuleAnalyzer.analyze("= ЕИНОПОИСК войти\n19K The Jester 2\nДжестер 2\n2025, ужасы\n18+\nСмотреть фильм", cats, headlines = listOf("ДЖЕСТЕР 2"))
        assertTrue(a.category, a.category == "MOVIES")
        assertTrue(a.title, a.title == "Джестер 2")
    }

    @Test fun notMusic() {
        val texts = listOf(
            "Antifraud scoring — это система оценки риска мошенничества\nОна анализирует десятки признаков операции и выставляет балл.\nсегодня в 01:41",
            "Стоимость для разметки — индивидуально, пишите в Team Force\nМы размечаем данные для обучения моделей",
            "Новости для вас\nПенсионеры и ЖДУЩИХ — прямо на месте помогут оформить документы",
        )
        texts.forEach { t -> val c = RuleAnalyzer.analyze(t, cats).category; assertTrue("$c: $t", c != "MUSIC") }
        val game = RuleAnalyzer.analyze("Я играю в Ведьмак 3 с вопросиками на карте\nКаждый вопросик — это клад или монстр", Category.entries.map(Cat::from)).category
        assertTrue(game, game != "BOOKS")
    }

    @Test fun corpus() {
        val wrong = samples.mapNotNull { (expected, text) ->
            val got = RuleAnalyzer.analyze(text, cats).category
            val ok = if (expected.startsWith("!")) got != expected.drop(1) else got == expected
            if (ok) null else "ждал $expected, получил $got: ${text.lineSequence().first()}"
        }
        println("Верно: ${samples.size - wrong.size} из ${samples.size}")
        wrong.forEach(::println)
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }

    @Test fun kinopoiskPosters22dec() {
        // «Поступь хаоса»: заголовок в две строки капсом, ниже рейтинг и оригинальное название
        val chaosText = "ПОСТУПЬ\nХАОСА\n6.5 225K Chaos Walking\n2021, фантастика, фэнтези, боевик\nСША, 1 ч 49 мин, 16+\nОценить Буду смотреть"
        val heads = com.vladislavvest.crowbox.scan.Ocr.pickHeadlines(chaosText.lines(), listOf(77, 80, 26, 28, 26, 24))
        val chaos = RuleAnalyzer.analyze(chaosText, cats, heads)
        assertTrue(chaos.title, chaos.title == "Поступь хаоса")
        assertTrue(chaos.summary, chaos.summary == "Chaos Walking · 2021, фантастика, фэнтези, боевик")
        assertTrue(chaos.category, chaos.category == "MOVIES")
        // «Любовь и монстры»: крупное название, рейтинг в суть не попадает
        val loveText = "Любовь и монстры\n6.7 75K Love and Monsters\n2020, комедия, фантастика, боевик\nКанада, 1 ч 49 мин, 12+\nОценить Буду смотреть Добавить Еще\nСемь лет назад человечество взорвало подлетавший к Земле астероид"
        val love = RuleAnalyzer.analyze(loveText, cats, listOf("Любовь и монстры"))
        assertTrue(love.title, love.title == "Любовь и монстры")
        assertTrue(love.summary, !love.summary.contains("75K") && !love.summary.startsWith("6.7"))
        // «Апостол»: второй проход по светлым буквам дал крупное слово — оно и есть название
        val apText = "Апостол\nКукольный хоррор о беглом преступнике,\nкоторый попадает в глухую деревню, где тайны\nживут дольше людей."
        val ap = RuleAnalyzer.analyze(apText, cats, listOf("Апостол"))
        assertTrue(ap.title, ap.title == "Апостол")
        assertTrue(ap.summary, ap.summary.startsWith("Кукольный хоррор"))
    }

    @Test fun brightPassWords() {
        val ok = com.vladislavvest.crowbox.scan.Ocr::brightWordOk
        assertTrue(ok("Апостол", 74f, 127, 23))
        assertTrue(!ok("Кукольный", 95f, 30, 23)) // обычный текст, не крупный
        assertTrue(!ok("ЕСИ", 90f, 120, 23)) // коротко
        assertTrue(!ok("Апостол", 40f, 127, 23)) // неуверенно
    }

    @Test fun handEditedTitles() {
        val ocr = "ПОСТУПЬ\nХАОСА\n6.5 225K Chaos Walking"
        // старая карточка «manual»: папку меняли руками, а название взято со скрина — его можно улучшить
        assertTrue(!com.vladislavvest.crowbox.data.Card(title = "ХАОСА", ocrText = ocr, source = "manual").titleByHand(emptyList()))
        // своё название, которого нет на скрине, не трогаем никогда
        assertTrue(com.vladislavvest.crowbox.data.Card(title = "Посмотреть с Лёшей", ocrText = ocr, source = "manual").titleByHand(emptyList()))
        assertTrue(com.vladislavvest.crowbox.data.Card(title = "ХАОСА", ocrText = ocr, source = "manual").titleByHand(listOf("Хаоса")))
        // выбрал только папку: название остаётся за вороном, папка за человеком
        val f = com.vladislavvest.crowbox.data.Card(title = "ХАОСА", ocrText = ocr, source = "folder")
        assertTrue(f.folderByHand && !f.titleByHand(emptyList()))
        assertTrue(com.vladislavvest.crowbox.data.Card(source = "rules").movedByHand() == "folder")
        assertTrue(com.vladislavvest.crowbox.data.Card(source = "manual").movedByHand() == "manual")
    }

    /** Строки и высоты, как их отдаёт чтение, со своих картинок из стенда (tools/ocr-bench). */
    @Test fun ocrBench22dec() {
        val pick = com.vladislavvest.crowbox.scan.Ocr::pickHeadlines
        // значки интерфейса («= Qa ®») крупные: средний размер текста по ним не считаем, двухстрочный заголовок склеиваем
        val l1 = listOf("x kinotека.ru", "= Qa ®", ">", "» “", "ПРИЗРАЧНЫЙ", "БЕРЕГ", "8.5 73K Ghost Shore", "2019, мультфильм, триллер", "США, 1 ч 47 мин, 18+", "Подписка Плюс", "30 дней бесплатно, далее 399 Р в месяц")
        val h1 = listOf(41, 83, 88, 173, 84, 86, 34, 34, 30, 30, 32)
        val heads1 = pick(l1, h1)
        assertTrue(heads1.toString(), heads1.first() == "ПРИЗРАЧНЫЙ БЕРЕГ")
        val a1 = RuleAnalyzer.analyze(l1.joinToString("\n"), cats, heads1)
        assertTrue(a1.title, a1.title == "Призрачный берег")
        assertTrue(a1.summary, a1.summary == "Ghost Shore · 2019, мультфильм, триллер")
        // кнопка с мусором по краям не склеивается с заголовком
        val heads2 = pick(listOf("= КИНОТЕКА Войти", "_ Смотреть бесплатно }> Онлайн-кинотеатр", "Седьмой", "этаж", "7.1 12K Seventh Floor", "2022, драма, фантастика", "США, 1 ч 50 мин, 18+", "Подписка Плюс", "30 дней бесплатно, далее 399 Р в месяц"), listOf(51, 86, 105, 109, 31, 36, 33, 30, 33))
        assertTrue(heads2.toString(), heads2.first() == "Седьмой этаж")
        // «ТЕНИ HAA РЕКОЙ»: русские буквы прочитаны латинскими двойниками — берём другое прочтение
        assertTrue(RuleAnalyzer.homoglyphMix("ТЕНИ HAA РЕКОЙ"))
        assertTrue(!RuleAnalyzer.homoglyphMix("Тени над рекой"))
        val a3 = RuleAnalyzer.analyze("ТЕНИ HAA РЕКОЙ\n8.4 53K Shadows Over River\n2021, драма, фантастика", cats, listOf("ТЕНИ HAA РЕКОЙ", "ТЕНИ НАД РЕКОЙ"))
        assertTrue(a3.title, a3.title == "Тени над рекой")
        // продолжение: «2» в крупном заголовке потерялась, но есть в оригинальном названии
        val a4 = RuleAnalyzer.analyze("ПУСТОШЬ\n12K Wasteland 2\n2024, ужасы", cats, listOf("ПУСТОШЬ"))
        assertTrue(a4.title, a4.title == "Пустошь 2")
        // рилс: крупное название в кадре важнее подписи под видео, рубрика вразрядку — не суть
        val reel = "+ Reels Друзья\nCINEMA CLUB / AUTUMN\nВолчья тропа\nДевушка получает письмо от сестры, пропавшей десять лет назад\n@cinema_club Подписаться\n7 атмосферных фильмов на осень, после которых хочется чаю\nПоделиться"
        val a5 = RuleAnalyzer.analyze(reel, cats, listOf("Волчья тропа"))
        assertTrue(a5.title, a5.title == "Волчья тропа")
        assertTrue(a5.summary, a5.summary.startsWith("Девушка получает письмо"))
        assertTrue(RuleAnalyzer.isLabelLine("CINEMA CLUB / AUTUMN"))
        // плашка «Популярный» перед названием
        assertTrue(RuleAnalyzer.dropBadge("Популярный Город ветров") == "Город ветров")
        // время в шапке переписки — не название
        val chat = RuleAnalyzer.analyze("Лёша был(а) недавно\nПривет! Ты видел трейлер?\nДа, давай посмотрим «Дом у озера» в субботу\nДоговорились", cats)
        assertTrue(chat.title, !chat.title.contains("был(а)"))
    }

    @Test fun titlesKept22dec() {
        val ocr = com.vladislavvest.crowbox.scan.Ocr
        assertTrue(ocr.splitGlued("Накрючке", "Ha") == "На крючке")
        assertTrue(ocr.splitGlued("Волшебный лес", "Волшебный лее") == "Волшебный лес")
        // обрывок фразы — не название
        assertTrue(RuleAnalyzer.cutOff("Город Салем XVII века становится т"))
        assertTrue(!RuleAnalyzer.titleLike("Город Салем XVII века становится т"))
        assertTrue(RuleAnalyzer.titleLike("Салем"))
        val a = RuleAnalyzer.analyze("Салем\nГород Салем XVII века становится т\nместом страшных событий", cats, listOf("Город Салем XVII века становится т", "Салем"))
        assertTrue(a.title, a.title == "Салем")
    }

    @Test fun twins22dec() {
        val D = com.vladislavvest.crowbox.scan.Dedup
        fun c(id: Long, t: String, s: String = "", cat: String = "MOVIES") = com.vladislavvest.crowbox.data.Card(id = id, title = t, summary = s, category = cat)
        assertTrue(D.sameThing(c(1, "Поступь хаоса"), c(2, "ПОСТУПЬ ХАОСА")))
        assertTrue(D.sameThing(c(1, "Поступь хаоса", "Chaos Walking · 2021, фантастика"), c(2, "Chaos Walking")))
        assertTrue(D.sameThing(c(1, "Апостол"), c(2, "АПОСТОЛ.")))
        assertTrue(!D.sameThing(c(1, "Джестер"), c(2, "Джестер 2")))
        assertTrue(!D.sameThing(c(1, "Дом"), c(2, "Дом у озера")))
        assertTrue(!D.sameThing(c(1, "Сбер реквизиты", cat = "FINANCE"), c(2, "Сбер реквизиты", cat = "FINANCE")))
        assertTrue(D.twinOf(c(2, "Апостол"), listOf(c(1, "Апостол"), c(2, "Апостол")), setOf("1-2")) == null)
    }

    @Test fun repairOld22dec() {
        val R = com.vladislavvest.crowbox.ai.AiRefiner
        val a = RuleAnalyzer.analyze("Салем\nГород Салем XVII века становится т\nместом страшных событий", cats, listOf("Город Салем XVII века становится т", "Салем"))
        assertTrue(R.repair("Город Салем XVII века становится т", "Сериал ужасов о ведьмах", a).first == "Салем")
        assertTrue(R.repair("Салем", "Сериал ужасов о ведьмах", a) == (null to null))
        assertTrue(R.summaryBroken("WORLD LIBRARY / HALLOWEEN 04", "Волшебный лес"))
        assertTrue(!R.summaryBroken("Мальчик с суровым отцом вдали от людей", "Волшебный лес"))
        val D = com.vladislavvest.crowbox.scan.Dedup
        fun c(id: Long, t: String) = com.vladislavvest.crowbox.data.Card(id = id, title = t, category = "MOVIES")
        assertTrue(D.sameThing(c(1, "Вышка 2"), c(2, "Bышка 2")))
    }

    @Test fun movieSummaryFromScreen22dec() {
        val R = com.vladislavvest.crowbox.ai.AiRefiner
        val text = "ПОСТУПЬ\nХАОСА\n6.5 225K Chaos Walking\n2021, фантастика, фэнтези, боевик\nСША, 1 ч 49 мин, 16+\nПодключить и смотреть"
        val a = RuleAnalyzer.analyze(text, cats, listOf("ПОСТУПЬ ХАОСА"))
        assertTrue(a.summary, a.summary.startsWith("Chaos Walking · 2021"))
        val (t, s) = R.repair("ХАОСА", "Кино бесплатно", a)
        assertTrue("$s", s == a.summary)
    }

    @Test fun test16fixes22dec() {
        assertTrue(!RuleAnalyzer.isGoodTitle("Плюс Онлайн-кинотеатр"))
        val a = RuleAnalyzer.analyze("Салем\n7.4 41K Salem\n2014 – 2017, ужасы, драма, фэнтези\nСША, 3 сезона, 18+", cats, listOf("Салем"))
        assertTrue(a.summary, a.summary.startsWith("Salem · 2014"))
    }

    // дословно, как прочитал телефон vlad (test-0.2.1-16, «Что увидел ворон»)
    @Test fun phoneReadKinopoisk22dec() {
        val chaos = "xX kinopoisk.ru\nсмотреть кино бесплатно\nОнлайн-кинотеат\nПОСТУПЬ\nХАОСА\n6.5 225K Chaos Walking\n2021, фантастика, фэнтези, боевик\nСША, 14 49 мин, 18+\nЧИТЬ И\nПодписка Яндекс Плюс\n30 дней бесплатно, далее 399 Р в месяц\n4 Открыть в приложении"
        val a = RuleAnalyzer.analyze(chaos, cats, listOf("смотреть кино бесплатно Онлайн-кинотеат ПОСТУПЬ ХАОСА", "4 Открыть в приложении", "xX kinopoisk.ru"))
        assertTrue(a.title, a.title == "Поступь хаоса")
        assertTrue(a.summary, a.summary == "Chaos Walking · 2021, фантастика, фэнтези, боевик")
        assertTrue(com.vladislavvest.crowbox.ai.AiRefiner.moviePage(a, chaos)?.first == "Поступь хаоса")
        val hook = "kinopoisk.ru\nПопробовать Плюс Онлайн-кинотеатр\nаТЬ Плюс\nНа крючке\n7.4 146K Eagle Eye\n2008, фантастика, боевик, триллер\nГермания, 1 ч 58 мин, 18+\nОткрыть в приложении\nЕще"
        val b = RuleAnalyzer.analyze(hook, cats, listOf("Попробовать Плюс Онлайн-кинотеатр", "На крючке"))
        assertTrue(b.title, b.title == "На крючке")
        assertTrue(b.summary, b.summary == "Eagle Eye · 2008, фантастика, боевик, триллер")
        assertTrue(!RuleAnalyzer.isGoodTitle("2021, фантастика, фэнтези, боевик"))
    }

    @Test fun salemOrigMisread22dec() {
        val text = "kinopoisk.ru\nСалем\n7.4 41K Зает\n2014 - 2017, ужасы, драма, фэнтези\nСША, 3 сезона, 18+"
        val a = RuleAnalyzer.analyze(text, cats, listOf("Салем"))
        assertTrue(a.title, a.title == "Салем")
        assertTrue(a.summary, a.summary == "2014 - 2017, ужасы, драма, фэнтези")
        val (_, s) = com.vladislavvest.crowbox.ai.AiRefiner.repair("Салем", "Зает · 2014 - 2017, ужасы, драма, фэнтези", a)
        assertTrue("$s", s == a.summary)
        assertTrue(com.vladislavvest.crowbox.ai.AiRefiner.moviePage(a, text) != null)
    }

    @Test fun fixes022() {
        val now = java.util.Calendar.getInstance().apply { set(2026, 11, 24, 12, 0) }.timeInMillis
        // время под комментарием — не событие
        assertTrue(com.vladislavvest.crowbox.ai.Actions.dates("Отличный фильм!\n3 декабря в 12:40 Ответить", now).isEmpty())
        assertTrue(com.vladislavvest.crowbox.ai.Actions.dates("Хороший\n20 декабря в 18:22", now).isEmpty())
        assertTrue(com.vladislavvest.crowbox.ai.Actions.dates("Концерт 15 марта в 19:00", now).size == 1)
        assertTrue(com.vladislavvest.crowbox.ai.AiRefiner.summaryBroken("· 2014 - 2017, ужасы", "Салем"))
    }
}
