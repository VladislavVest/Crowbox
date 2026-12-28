package com.vladislavvest.crowbox.ai

import com.vladislavvest.crowbox.data.Card
import com.vladislavvest.crowbox.data.Category
import com.vladislavvest.crowbox.scan.Ocr
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Уроки ворона. Человек переложил карточку руками: ищем на ней слова, которые выдают нужную папку,
 * и дальше похожие скрины кладём туда сразу, ещё до ИИ.
 * Одно слово примета слабая, поэтому на новом скрине должны найтись хотя бы два.
 * Хватит и одного, если оно повторилось в двух уроках про эту папку или его выбрал сам человек.
 */
object Lessons {
    /** Скрин, переписка и документ учатся отдельно: слова из разговора ничего не говорят о товаре. */
    enum class Kind { SCREEN, CHAT, DOC }

    /** [stem] — основа для поиска, [word] — слово, как оно стояло на скрине. */
    data class Clue(val stem: String, val word: String)

    data class Lesson(
        val cardId: Long,
        val from: String,
        val to: String,
        val kind: Kind,
        val clues: List<Clue>,
        /** Слова выбрал человек. */
        val picked: Boolean = false,
    )

    data class Match(val to: String, val lesson: Lesson, val hits: Int)

    const val MAX = 60
    private const val CLUES = 8

    @Volatile var active: List<Lesson> = emptyList()

    /** Слова, которые есть на любых скринах: по ним папку не узнать. */
    private val common = (
        "этот этого этом эта эту эти этих такой такая такое такие такого который которая которое которые которого которых которой какой какая какие каком каждый каждая каждого " +
            "весь всего всем всеми всех свой своя свои своего своих наш наша наши наших ваш ваша ваши вашего ваших мой моего моих твой твоего самый самая самые сам сама само сами себя себе " +
            "когда тогда всегда никогда иногда сейчас сегодня завтра вчера теперь потом после перед раньше позже скоро снова опять быстро просто очень более менее больше меньше много мало несколько " +
            "только также тоже чтобы если пока хотя потому поэтому почему зачем между через около кроме вместо внутри против можно нужно надо нельзя будет будут была было были быть есть нету стать стал стало " +
            "один одна одно одного первый первая первые второй вторая третий два две три четыре пять новый новая новые новое нового старый большой большая маленький хороший хорошо лучший лучшие другой другие другое " +
            "человек люди людей день дня дней дню неделя недели неделю месяц месяца месяцев год года году лет время времени час часа часов минут минуты минуту раз раза " +
            "январь января февраль февраля март марта апрель апреля май мая июнь июня июль июля август августа сентябрь сентября октябрь октября ноябрь ноября декабрь декабря " +
            "понедельник вторник среда четверг пятница суббота воскресенье утро утром вечер вечером ночь " +
            "сделать делать сделай идти пойти прийти взять дать дает знать знаю хочу хочешь хотите может могут мочь смотреть посмотреть посмотри читать писать написать сказать говорить работает работать получить получите " +
            "открыть закрыть войти выйти скачать загрузить добавить удалить сохранить отправить поделиться изменить выбрать выберите нажать нажми нажмите продолжить отмена готово назад далее вперед меню поиск найти искать " +
            "показать скрыть настройки главная главное страница профиль аккаунт приложение приложении приложения сайт ссылка ссылки кнопка экран скриншот картинка фото фотография видео файл файлы текст " +
            "подписаться подписка подписчики подписчиков лайк лайки комментарии комментарий комментариев просмотров репост канал группа автор пост сообщение сообщения ответить уведомления уведомление " +
            "купить корзина корзину заказ заказать доставка доставим доставят товар товары товара цена скидка скидки акция отзывы отзывов отзыв вопросов вопросы вопрос наличии рублей руб похожие рекомендуем бесплатно бонус магазин продавец " +
            "интернет онлайн телефон номер адрес почта имя дата название описание подробнее информация данные список часть место места начало конец всё россия москва " +
            "http https www com net org html html5 the and for you your with this that from are was have has not all can will more new day time today open close save share like view home menu search back next free app apps " +
            "reels shorts tiktok youtube instagram telegram whatsapp android ios store google play release windows version update music library halloween follow " +
            "made usa ooo лайков подписок смотрите включить выключить обновить обновление версия помощь поддержка условия правила спасибо привет пожалуйста"
        ).split(' ').map { it.replace('ё', 'е') }.toSet()

    private val split = Regex("[^\\p{L}\\p{N}]+")
    /** «@ivan_ivanov», «world_library»: чей-то канал, а не суть. */
    private val handle = Regex("""\S*[@_]\S*""")
    /** «Восстанавливает», «посадить»: действия встречаются где угодно, предмет говорит о папке больше. */
    private val verb = Regex("""(?:ть|ться|тся|ает|яет|ует|ишь|ешь|ите|йте|вать|ала|али|ило|или)$""")
    private fun norm(w: String) = w.lowercase().replace('ё', 'е')
    private fun latin(w: String) = w.all { it in 'a'..'z' }

    /** Основа слова: «салициловая» → «салицилов». Латиницу не режем: это названия. */
    fun stem(word: String): String = norm(word).let { w -> if (latin(w)) w else w.take(maxOf(4, w.length - 2)) }

    private fun useful(w: String): Boolean {
        val n = norm(w)
        if (n in common || n.any(Char::isDigit)) return false
        if (latin(n)) return n.length >= 4
        // «Кулaк» из русских и латинских букв вперемешку: прочитано неверно
        return n.length >= 4 && n.all { it in 'а'..'я' }
    }

    private fun tokens(text: String): List<String> = Ocr.unmix(text).split(split).filter { it.isNotEmpty() }

    /** Слова скрина по первым четырём буквам: так основу ищем сразу, а не перебором. */
    private class Words(text: String) {
        val all: Set<String> = tokens(text).mapTo(HashSet(), ::norm)
        private val by = all.filter { it.length >= 4 }.groupBy { it.take(4) }
        fun has(stem: String): Boolean =
            if (latin(stem)) stem in all else by[stem.take(4)]?.any { it.startsWith(stem) && it.length <= stem.length + 3 } == true
    }

    fun kindOf(text: String, doc: Boolean): Kind = if (doc) Kind.DOC else if (RuleAnalyzer.isChat(text)) Kind.CHAT else Kind.SCREEN

    /** Текст карточки, по которому ворон судит о папке. У документа важно и имя файла. */
    fun textOf(c: Card): String =
        if (c.file.isNotBlank()) (DocAnalyzer.niceName(c.file.substringAfterLast('/')) + "\n" + c.ocrText).take(3000) else ScreenParts.dropNotice(c.ocrText)

    fun kindOf(c: Card): Kind = kindOf(c.ocrText, c.file.isNotBlank())

    /**
     * Подходит ли скрин под какой-нибудь урок. [keys] — папки, которые есть сейчас.
     * [ruled], [sure] — что решили обычные правила и насколько они уверены.
     */
    fun match(text: String, kind: Kind, keys: Set<String>, ruled: String = "", sure: Int = 0, lessons: List<Lesson> = active): Match? {
        if (lessons.isEmpty()) return null
        val words = Words(text)
        // на длинном тексте два слова совпадут и случайно
        val base = if (words.all.size > 150) 3 else 2
        val fit = lessons.filter { it.kind == kind && it.to in keys }
        val repeated = fit.filter { !it.picked }.groupBy { it.to }.mapValues { (_, l) ->
            l.flatMap { x -> x.clues.map { it.stem }.distinct() }.groupingBy { it }.eachCount().filter { it.value >= 2 }.keys
        }
        return fit.withIndex().mapNotNull { (i, l) ->
            val found = l.clues.filter { words.has(it.stem) }
            val strong = found.count { it.stem in repeated[l.to].orEmpty() }
            val enough = when {
                l.picked -> found.size >= minOf(2, l.clues.size)
                base == 2 && strong >= 1 -> true
                else -> found.size >= base
            }
            // правила уверены в третьей папке, а примет всего две: верим правилам. Если они повторяют ту же ошибку, верим уроку
            val against = sure >= 9 && ruled != l.to && ruled != l.from && found.size < 3 && !l.picked
            if (enough && !against) Triple(Match(l.to, l, found.size), found.size + strong + if (l.picked) 1 else 0, i) else null
        }.maxWithOrNull(compareBy({ it.second }, { it.third }))?.first
    }

    /**
     * Слова карточки, которые могут выдавать папку [to], лучшие первыми.
     * [others] — остальные карточки: слово, которое встречается и в других папках, приметой не считаем.
     */
    fun candidates(card: Card, to: String, others: List<Card>, max: Int = 10): List<Clue> {
        val doc = card.file.isNotBlank()
        val text = textOf(card)
        val kind = kindOf(card)
        val lines = if (doc) text.lines() else RuleAnalyzer.cleanForAi(text).lines().filterNot { ScreenParts.isShopLine(it) || RuleAnalyzer.isLabelLine(it) || it.trim().startsWith("@") }.map { it.replace(handle, " ") }
        val titleStems = tokens(card.title).filter(::useful).map(::stem).toSet()
        val seen = LinkedHashMap<String, MutableList<String>>()
        lines.forEach { l -> tokens(l).filter(::useful).forEach { w -> seen.getOrPut(stem(w)) { ArrayList() } += w } }
        // признаки чужих папок («фильм» в «Покупках») приметой быть не могут
        val alien = Markers.byCategory.filterKeys { it.name != to }.values.flatMap { it.strong + it.normal }
            .map { it.removePrefix("=").trim() }.filter { ' ' !in it && it.length >= 3 }.map(::norm)
        val same = others.filter { it.id != card.id && it.ocrText.isNotBlank() && kindOf(it) == kind }.map { it to Words(textOf(it)) }
        val shared = same.map { (_, w) -> seen.keys.count { w.has(it) } }
        val scored = seen.mapNotNull { (stem, ws) ->
            if (alien.any { m -> stem.startsWith(m) || (m.length >= 4 && m.startsWith(stem)) }) return@mapNotNull null
            var score = minOf(ws.size, 3) + if (stem in titleStems) 4 else 0
            if (ws.any { it[0].isUpperCase() } && latin(stem)) score += 2
            if (stem.length >= 7) score += 1
            if (ws.all { verb.containsMatchIn(norm(it)) }) score -= 2
            var bad = 0
            same.forEachIndexed { i, (o, w) ->
                if (!w.has(stem)) return@forEachIndexed
                when {
                    o.category == to -> score += 3
                    // очень похожая карточка в чужой папке, скорее всего, лежит там по той же ошибке
                    !o.folderByHand && shared[i] >= 3 && shared[i] * 3 >= seen.size -> Unit
                    else -> bad++
                }
            }
            if (bad > 0) null else Triple(Clue(stem, nice(ws)), score, stem)
        }
        return scored.sortedByDescending { it.second }.take(max).map { it.first }
    }

    /** Из «УМЫВАНИЯ» и «умывания» показываем обычное; название с большой буквы так и оставляем. */
    private fun nice(ws: List<String>): String {
        val w = ws.firstOrNull { it != it.uppercase() } ?: ws.first()
        return if (norm(w).any { it in 'а'..'я' }) w.lowercase() else w
    }

    fun learn(card: Card, from: String, to: String, others: List<Card>): Lesson =
        Lesson(card.id, from, to, kindOf(card), candidates(card, to, others, CLUES))

    /**
     * Новый урок вместо старого про ту же карточку. Если другой урок тянет эту карточку в чужую папку,
     * он понят слишком широко: слова, которые подвели, из него убираем.
     */
    fun add(all: List<Lesson>, card: Card, to: String, new: Lesson?): List<Lesson> {
        val words = Words(textOf(card))
        val kind = kindOf(card)
        val rest = all.filter { it.cardId != card.id }.mapNotNull { l ->
            if (l.to == to || l.kind != kind) return@mapNotNull l
            val left = l.clues.filterNot { words.has(it.stem) }
            when {
                left.size == l.clues.size -> l
                match(textOf(card), kind, setOf(l.to), lessons = listOf(l)) == null -> l
                left.isEmpty() -> null
                else -> l.copy(clues = left)
            }
        }
        return (rest + listOfNotNull(new?.takeIf { it.clues.isNotEmpty() })).takeLast(MAX)
    }

    /** Какое слово на скрине увело правила в папку [from]: «серия» → «Фильмы и сериалы». */
    fun culprit(card: Card, from: String): String? {
        val set = Category.entries.firstOrNull { it.name == from }?.let { Markers.byCategory[it] } ?: return null
        val lower = textOf(card).lowercase()
        val best = (set.strong.map { it to Markers.count(lower, it) * 3 } + set.normal.map { it to Markers.count(lower, it) })
            .filter { it.second > 0 }.maxByOrNull { it.second }?.first?.removePrefix("=") ?: return null
        // признак бывает обрывком («серчал»): показываем слово целиком
        val i = lower.indexOf(best)
        if (i < 0) return best
        var a = i; var b = i + best.length
        while (a > 0 && lower[a - 1].isLetterOrDigit()) a--
        while (b < lower.length && lower[b].isLetterOrDigit()) b++
        return lower.substring(a, b).takeIf { it.length <= 30 && it.any(Char::isLetter) }
    }

    fun toJson(l: List<Lesson>): String = JsonArray(l.map { x ->
        JsonObject(mapOf(
            "id" to JsonPrimitive(x.cardId), "from" to JsonPrimitive(x.from), "to" to JsonPrimitive(x.to), "kind" to JsonPrimitive(x.kind.name), "picked" to JsonPrimitive(x.picked),
            "stems" to JsonArray(x.clues.map { JsonPrimitive(it.stem) }), "words" to JsonArray(x.clues.map { JsonPrimitive(it.word) }),
        ))
    }).toString()

    fun fromJson(s: String): List<Lesson> = runCatching {
        kotlinx.serialization.json.Json.parseToJsonElement(s).jsonArray.map { e ->
            val o = e.jsonObject
            fun str(k: String) = o.getValue(k).jsonPrimitive.content
            Lesson(
                str("id").toLong(), str("from"), str("to"), Kind.valueOf(str("kind")),
                o.getValue("stems").jsonArray.zip(o.getValue("words").jsonArray) { a, b -> Clue(a.jsonPrimitive.content, b.jsonPrimitive.content) },
                o["picked"]?.jsonPrimitive?.booleanOrNull == true,
            )
        }
    }.getOrDefault(emptyList())
}
