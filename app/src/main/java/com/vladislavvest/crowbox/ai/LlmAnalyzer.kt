package com.vladislavvest.crowbox.ai

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import com.vladislavvest.crowbox.data.Cat
import com.vladislavvest.crowbox.data.Category
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

/** Разбор скриншота маленькой языковой моделью прямо на телефоне. */
/** То, что умеет ИИ для карточек. */
interface Brain : AutoCloseable {
    var examples: List<Pair<String, String>>
    var titleExamples: List<Pair<String, String>>
    var similar: List<Pair<String, String>>
    var tuning: LlmAnalyzer.Tuning
    val lastAnswer: String
    fun analyze(ocrText: String, fallback: Analysis, cats: List<Cat>, headlines: List<String> = emptyList()): Analysis
}

class LlmAnalyzer private constructor(
    @Volatile private var engine: Engine,
    onGpu: Boolean = false,
    private val ctx: Context? = null,
    private val model: File? = null,
) : Brain {
    @Volatile var onGpu: Boolean = onGpu
        private set

    /** Исправления хозяина («название → папка»): ИИ видит их как примеры. */
    override var examples: List<Pair<String, String>> = emptyList()

    /** Настройки из «Для продвинутых». */
    data class Tuning(val temp: Float = 0.1f, val topK: Int = 1, val maxTokens: Int = 220)
    override var tuning = Tuning()

    /** Похожие карточки, которые хозяин уже разложил: (название, ключ папки). Задаётся перед каждым скрином. */
    override var similar: List<Pair<String, String>> = emptyList()

    private fun similarBlock(cats: List<Cat>): String {
        val ok = similar.filter { (_, k) -> cats.any { it.key == k } }.take(4)
        if (ok.isEmpty()) return ""
        return "\nПохожие скрины, которые хозяин уже разложил (название → папка), учти их:\n" +
            ok.joinToString("\n") { (t, k) -> "«${t.take(60)}» → $k" }
    }

    /** Как хозяин сам называл карточки: образцы для названия. */
    override var titleExamples: List<Pair<String, String>> = emptyList()

    private fun titlesBlock(): String {
        val ex = titleExamples.takeLast(5)
        if (ex.isEmpty()) return ""
        return "\nТак хозяин сам называет карточки (начало текста скрина → название), называй похоже:\n" +
            ex.joinToString("\n") { (t, n) -> "«${t.take(80)}» → «$n»" }
    }

    private fun examplesBlock(cats: List<Cat>): String {
        val ok = examples.filter { (_, k) -> cats.any { it.key == k } }
        if (ok.isEmpty()) return ""
        return "\nТак раскладывает хозяин телефона, следуй этому:\n" + ok.joinToString("\n") { (t, k) -> "«$t» → $k" }
    }

    /** Последний сырой ответ модели: для «Проверить ИИ» и честных сообщений об ошибке. */
    @Volatile override var lastAnswer: String = ""
        private set

    override fun analyze(ocrText: String, fallback: Analysis, cats: List<Cat>, headlines: List<String>): Analysis {
        val body = RuleAnalyzer.cleanForAi(ocrText).take(1200)
        if (body.isBlank()) return fallback.copy(source = "ai") // читать нечего: правила решили, больше не спрашиваем
        val heads = headlines.map(RuleAnalyzer::tidy).filter { it.count(Char::isLetter) >= 3 }.take(3)
        // крупные строки — почти всегда название; модели так проще не промахнуться
        val text = if (heads.isEmpty()) body
            else "Крупный шрифт (обычно это название, бери title отсюда): " + heads.joinToString(" / ") + "\n\n" + body
        fun ask(short: Boolean): String = send(if (short) shortConfig(cats) else fullConfig(cats), userPrompt(if (short) text.take(500) else text)).also { lastAnswer = it }
        return twoTries(::ask, fallback, cats)
    }

    /** Короткий вопрос: без примеров и без списков телефонов и сумм, на нём ответ не обрывается. */
    private fun shortConfig(cats: List<Cat>) = ConversationConfig(
        systemInstruction = Contents.of(shortSystem(cats)),
        samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0, seed = 1),
        maxOutputToken = 120,
    )

    private fun fullConfig(cats: List<Cat>) = ConversationConfig(
            systemInstruction = Contents.of(system(cats) + examplesBlock(cats) + similarBlock(cats) + titlesBlock() + if (com.vladislavvest.crowbox.L.en) "\nWrite \"summary\" in English. Keep \"title\" as written on the screen." else ""),
            samplerConfig = SamplerConfig(topK = tuning.topK, topP = 1.0, temperature = tuning.temp.toDouble(), seed = 1),
            maxOutputToken = tuning.maxTokens,
        )

    /** Короткий тестовый вопрос: жив ли ИИ и что он отвечает. */
    fun ping(question: String): String {
        val config = ConversationConfig(
            systemInstruction = Contents.of("Отвечай по-русски, коротко, одной фразой."),
            samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0, seed = 1),
            maxOutputToken = 40,
        )
        return send(config, question).trim()
    }

    /** Один запрос к модели. На видеочипе — с ограничением по времени: завис — сразу пересаживаемся на процессор. */
    private fun send(config: ConversationConfig, text: String): String {
        val call = { e: Engine ->
            e.createConversation(config).use { conv ->
                conv.sendMessage(text).contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }
            }
        }
        val prefs = com.vladislavvest.crowbox.CrowApp.instance.prefs
        if (!onGpu) {
            val out = call(engine)
            if (prefs.gpuTrying) prefs.gpuTrying = false // процессор после отката ответил — всё в порядке
            return out
        }
        val stuck = engine
        val out = withTimeoutOrGiveUp(GPU_ANSWER_SEC, { call(stuck) }, onLate = { runCatching { stuck.close() } })
        if (out != null) {
            prefs.gpuTrying = false // видеочип ответил — значит, работает
            return out
        }
        // Видеочип завис посреди ответа. Его движок закроем, когда он сам доделает; сейчас — на процессор.
        prefs.useGpu = false
        prefs.gpuFailed = com.vladislavvest.crowbox.tr("видеочип не ответил за $GPU_ANSWER_SEC с", "the GPU didn't answer in $GPU_ANSWER_SEC s")
        // gpuTrying оставляем: если на процессоре не хватит памяти и приложение закроется, ИИ не выключим
        val c = ctx; val m = model
        if (c == null || m == null) throw IllegalStateException(com.vladislavvest.crowbox.tr(
            "видеочип завис, ворон его выключил. Перезапусти Crowbox", "the GPU froze, the crow turned it off. Restart Crowbox"))
        engine = openCpu(c, m)
        onGpu = false
        return send(config, text)
    }

    override fun close() { engine.close() }

    companion object {
        /** Загружает модель (может занять 10–30 секунд). */
        private const val GPU_INIT_SEC = 150L
        private const val GPU_ANSWER_SEC = 120L

        /** Выполнить в отдельном потоке и ждать не дольше [sec]. Не успел — null; поток бросаем (нативный вызов не прервать),
         *  а когда он всё-таки доделает, его результат отдаём в [onLate] (чтобы закрыть и освободить память). */
        private fun <T> withTimeoutOrGiveUp(sec: Long, block: () -> T, onLate: (T) -> Unit = {}): T? {
            val gaveUp = java.util.concurrent.atomic.AtomicBoolean(false)
            val ex = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "crowbox-gpu").apply { isDaemon = true } }
            val f = ex.submit(java.util.concurrent.Callable {
                val r = block()
                synchronized(gaveUp) { if (gaveUp.get()) { onLate(r) } }
                r
            })
            ex.shutdown()
            return try {
                f.get(sec, java.util.concurrent.TimeUnit.SECONDS)
            } catch (e: java.util.concurrent.TimeoutException) {
                synchronized(gaveUp) {
                    gaveUp.set(true)
                    // мог успеть ровно сейчас
                    if (f.isDone) runCatching { f.get() }.getOrNull()?.let { return it }
                }
                null
            } catch (e: java.util.concurrent.ExecutionException) {
                throw e.cause ?: e
            }
        }

        private fun openCpu(ctx: Context, model: File): Engine =
            Engine(EngineConfig(modelPath = model.absolutePath, backend = Backend.CPU(), cacheDir = ctx.cacheDir.absolutePath))
                .also { it.initialize() }

        fun open(ctx: Context, model: File): LlmAnalyzer {
            val prefs = com.vladislavvest.crowbox.CrowApp.instance.prefs
            // «Считать на видеочипе»: пробуем GPU, не вышло — тихо назад на процессор и снимаем галочку
            if (prefs.useGpu) {
                // флаг: если приложение закроется, пока видеочип думает, при следующем запуске выключим его
                prefs.gpuTrying = true
                val gpu = runCatching {
                    withTimeoutOrGiveUp(GPU_INIT_SEC, {
                        Engine(EngineConfig(modelPath = model.absolutePath, backend = Backend.GPU(), cacheDir = ctx.cacheDir.absolutePath))
                            .also { it.initialize() }
                    }, onLate = { runCatching { it.close() } })
                }
                gpu.getOrNull()?.let { return LlmAnalyzer(it, onGpu = true, ctx = ctx, model = model) }
                prefs.useGpu = false
                if (gpu.isSuccess) {
                    // завис при запуске: сразу грузим на процессор. gpuTrying не снимаем, пока процессор не ответит:
                    // если памяти не хватит и приложение закроется, при запуске выключим только видеочип, а не ИИ
                    prefs.gpuFailed = com.vladislavvest.crowbox.tr("видеочип не запустился за $GPU_INIT_SEC с", "the GPU didn't start in $GPU_INIT_SEC s")
                } else {
                    prefs.gpuTrying = false
                    prefs.gpuFailed = gpu.exceptionOrNull()?.message?.take(120) ?: "видеочип не поддерживается"
                }
            }
            return LlmAnalyzer(openCpu(ctx, model), ctx = ctx, model = model)
        }

        private val json = Json { ignoreUnknownKeys = true; isLenient = true }

        private val HINTS = mapOf(
            Category.MOVIES to "фильмы и сериалы", Category.BOOKS to "книги", Category.MUSIC to "музыка и подкасты",
            Category.GAMES to "игры: видеоигры, шахматы, настольные, стримы игр",
            Category.FOOD to "еда, рецепты и места", Category.SHOPPING to "покупки и товары",
            Category.WORK to "работа и вакансии", Category.FINANCE to "реквизиты, переводы, оплата, счета",
            Category.USEFUL to "полезные советы и инструкции", Category.IDEAS to "идеи и вдохновение",
            Category.FUN to "только явно смешное: мемы, шутки, анекдоты", Category.OTHER to "всё остальное",
        )

        private fun system(cats: List<Cat>): String {
            val list = cats.joinToString(", ") { c ->
                val hint = Category.entries.firstOrNull { it.name == c.key }?.let { HINTS[it] } ?: (c.title + if (c.words.isNotBlank()) ": " + c.words else "")
                "${c.key} ($hint)"
            }
            return """
Ты помощник, который разбирает скриншоты с телефона. Тебе дают текст, распознанный с картинки
(в нём бывают ошибки распознавания). Пойми, что это и зачем человек это заскринил.
Отвечай ТОЛЬКО одним JSON-объектом без пояснений, по-русски, с полями:
"category": ровно один ключ из списка: $list,
"title": главное на скрине, до 50 символов: название фильма, песни, книги (с автором), товара, вакансии, места.
  Не бери рекламные строки («Акция», «Скидка», «Смотрите бесплатно», «Подписка» и т.п.), кнопки и надписи интерфейса
  («Читать без интернета», «Подписаться»). Только само название, без слов «фильм», «смотреть», «сезон», без годов и рейтингов,
"summary": очень коротко, 5–10 слов, зачем это сохранили; не пересказывай текст,
Если текста почти нет или это просто фото, ставь категорию OTHER.
Главное: пойми СУТЬ скрина, о чём он, а не из какого он приложения. Фильм или мультфильм — MOVIES, даже если это YouTube.
Такси, доставка, переписка, уведомления, настройки телефона — это не FUN.
Переписку из мессенджера клади по сути, только если в ней явно советуют фильм, книгу, место или присылают реквизиты или номера телефонов; иначе OTHER.
Название никогда не бери из кнопок и плашек («Войти», «Заблокировано», «Открыть в приложении»). Если сомневаешься, ставь OTHER, а не FUN.
"details": только важные данные (номера карт, счета, телефоны, суммы, адреса, даты, промокоды) через перевод строки; пустая строка "", если их нет,
"link": ссылка, если она есть в тексте, иначе пустая строка.
""".trimIndent()
        }

        private fun shortSystem(cats: List<Cat>) = """
Разложи скриншот по папкам: пойми, о чём он. Переписка без темы и всё непонятное — OTHER.
Папки: ${cats.joinToString(", ") { c -> c.key + " (" + (Category.entries.firstOrNull { it.name == c.key }?.let { HINTS[it] } ?: c.title) + ")" }}.
Ответь ТОЛЬКО одним коротким JSON: {"category": ключ папки, "title": главное со скрина до 50 символов, "summary": 5–10 слов, о чём это}
""".trimIndent()

        /** Обычный вопрос, а если ответа не вышло (сбой или каша) — ещё раз, коротко. Второй сбой отдаём наверх. */
        fun twoTries(ask: (short: Boolean) -> String, fallback: Analysis, cats: List<Cat>): Analysis {
            val first = try {
                combine(ask(false), fallback, cats)
            } catch (e: Exception) {
                fallback
            }
            return if (first.source == "ai") first else combine(ask(true), fallback, cats)
        }

        private fun userPrompt(text: String) = "Текст со скриншота:\n<<<\n$text\n>>>\nJSON:"

        fun looksBroken(t: String) = RuleAnalyzer.looksBroken(t)

        /** Ответ модели вместе с тем, что знают правила. */
        fun combine(answer: String, fallback: Analysis, cats: List<Cat>): Analysis {
            val res = parse(answer, fallback, cats) ?: return fallback
            val key = pickCategory(res.category, fallback.category, fallback.confidence)
            // переписку ИИ не переименовывает
            if (fallback.title.startsWith("💬")) return res.copy(category = key, title = fallback.title, summary = fallback.summary, action = fallback.action)
            return if (key == res.category) res else res.copy(category = key, action = fallback.action)
        }

        /**
         * Маленький ИИ любит кидать всё подряд в «Приколы».
         * «Приколы» от ИИ принимаем, только если и правила видят там смешное.
         * ИИ сдался («Другое»), а правила видят категорию — верим правилам.
         * Правила очень уверены — тоже верим правилам: маленький ИИ ошибается чаще.
         */
        fun pickCategory(ai: String, rules: String, rulesConfidence: Int = 0): String = when {
            rulesConfidence >= 9 && ai != rules -> rules
            ai == Category.FUN.name && rules != Category.FUN.name -> rules
            ai == Category.OTHER.name && rules != Category.OTHER.name -> rules
            else -> ai
        }

        /**
         * Ответ оборвался (длинный список телефонов не влез) или в нём лишние кавычки: берём поля, которые дописаны целиком.
         * Без папки ответа нет.
         */
        private fun salvage(broken: String): JsonObject? {
            val got = listOf("category", "title", "summary", "details", "link").mapNotNull { k ->
                Regex("(?s)\"$k\"\\s*:\\s*\"(.*?)\"\\s*(?=,\\s*\"[a-z]+\"\\s*:|,?\\s*\\}|,?\\s*$)").find(broken)
                    ?.let { k to kotlinx.serialization.json.JsonPrimitive(it.groupValues[1].replace("\\n", "\n").replace("\\\"", "\"").trim()) }
            }.toMap()
            return if ("category" in got) JsonObject(got) else null
        }

        fun parse(rawAnswer: String, fallback: Analysis, cats: List<Cat>): Analysis? {
            // у Qwen3.5 в начале ответа бывает пустой блок <think></think>
            val answer = rawAnswer.replace(Regex("(?s)<think>.*?</think>"), "")
            val start = answer.indexOf('{')
            val end = answer.lastIndexOf('}')
            if (start < 0) return null
            val obj: JsonObject = try {
                json.parseToJsonElement(answer.substring(start, end + 1)).jsonObject
            } catch (_: Exception) {
                salvage(answer.substring(start)) ?: return null
            }
            fun s(key: String): String {
                val el = obj[key] ?: return ""
                if (el is kotlinx.serialization.json.JsonNull) return ""
                val v = runCatching { el.jsonPrimitive.content }.getOrNull()?.trim().orEmpty()
                return if (v.equals("null", true) || v == "-" || v.equals("нет", true)) "" else v
            }
            val raw = s("category")
            val cat = cats.firstOrNull { it.key.equals(raw, ignoreCase = true) }
                ?: cats.firstOrNull { it.title.equals(raw, ignoreCase = true) }
                ?: Cat.OTHER
            return Analysis(
                category = cat.key,
                title = s("title").let(RuleAnalyzer::tidy).takeIf { RuleAnalyzer.isGoodTitle(it) }.orEmpty().ifBlank { fallback.title }.take(70),
                summary = s("summary").trimStart('·', '•', ' ').ifBlank { fallback.summary }.take(160),
                // действие берём из категории: ИИ тут часто путается («Посмотреть» для музыки)
                action = cat.action.ifBlank { s("action") },
                details = s("details").ifBlank { fallback.details },
                link = s("link").ifBlank { fallback.link },
                source = "ai",
            )
        }
    }
}
