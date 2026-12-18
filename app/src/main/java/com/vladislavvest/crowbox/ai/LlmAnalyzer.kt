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
class LlmAnalyzer private constructor(private val engine: Engine) : AutoCloseable {

    fun analyze(ocrText: String, fallback: Analysis, cats: List<Cat>): Analysis {
        val text = ocrText.take(1200)
        if (text.isBlank()) return fallback
        val config = ConversationConfig(
            systemInstruction = Contents.of(system(cats)),
            samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.1, seed = 1),
            maxOutputToken = 220,
        )
        val answer = engine.createConversation(config).use { conv ->
            val msg = conv.sendMessage(userPrompt(text))
            msg.contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }
        }
        val res = parse(answer, fallback, cats) ?: return fallback
        val key = pickCategory(res.category, fallback.category, fallback.confidence)
        return if (key == res.category) res else res.copy(category = key, action = fallback.action)
    }

    override fun close() = engine.close()

    companion object {
        /** Загружает модель (может занять 10–30 секунд). */
        fun open(ctx: Context, model: File): LlmAnalyzer {
            val engine = Engine(
                EngineConfig(
                    modelPath = model.absolutePath,
                    backend = Backend.CPU(),
                    cacheDir = ctx.cacheDir.absolutePath,
                )
            )
            engine.initialize()
            return LlmAnalyzer(engine)
        }

        private val json = Json { ignoreUnknownKeys = true; isLenient = true }

        private val HINTS = mapOf(
            Category.MOVIES to "фильмы и сериалы", Category.BOOKS to "книги", Category.MUSIC to "музыка и подкасты",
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
Такси, доставка, переписка, уведомления, настройки телефона — это не FUN. Если сомневаешься, ставь OTHER, а не FUN.
"details": только важные данные (номера карт, счета, телефоны, суммы, адреса, даты, промокоды) через перевод строки; пустая строка "", если их нет,
"link": ссылка, если она есть в тексте, иначе пустая строка.
""".trimIndent()
        }

        private fun userPrompt(text: String) = "Текст со скриншота:\n<<<\n$text\n>>>\nJSON:"

        /** «Катамаа raniatca № плоды о» — кракозябры: русские и латинские обрывки вперемешку. */
        fun looksBroken(t: String): Boolean {
            val words = t.split(Regex("\\s+")).filter { it.any(Char::isLetter) }
            val lat = words.count { w -> w.all { !it.isLetter() || it in 'a'..'z' || it in 'A'..'Z' } }
            val cyr = words.count { w -> w.any { it in 'а'..'я' || it in 'А'..'Я' || it == 'ё' } }
            val lowerLat = words.count { w -> w.first().isLowerCase() && w.all { !it.isLetter() || it in 'a'..'z' } }
            val tiny = words.count { w -> w.count(Char::isLetter) <= 1 }
            return (lat > 0 && cyr > 0 && lowerLat > 0) || (words.size >= 3 && tiny * 2 > words.size)
        }

        /**
         * Маленький ИИ любит кидать всё подряд в «Приколы».
         * «Приколы» от ИИ принимаем, только если и правила видят там смешное.
         * ИИ сдался («Другое»), а правила видят категорию — верим правилам.
         * Правила очень уверены — тоже верим правилам: маленький ИИ ошибается чаще.
         */
        fun pickCategory(ai: String, rules: String, rulesConfidence: Int = 0): String = when {
            // правила видят много явных признаков (приложение, «в ролях», реквизиты) — верим им
            rulesConfidence >= 9 && ai != rules -> rules
            ai == Category.FUN.name && rules != Category.FUN.name -> rules
            ai == Category.OTHER.name && rules != Category.OTHER.name -> rules
            else -> ai
        }

        fun parse(answer: String, fallback: Analysis, cats: List<Cat>): Analysis? {
            val start = answer.indexOf('{')
            val end = answer.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            val obj: JsonObject = try {
                json.parseToJsonElement(answer.substring(start, end + 1)).jsonObject
            } catch (_: Exception) {
                return null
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
                title = s("title").takeUnless { RuleAnalyzer.isAdLine(it) || com.vladislavvest.crowbox.scan.Ocr.isGarbage(it) || looksBroken(it) }.orEmpty().ifBlank { fallback.title }.take(70),
                summary = s("summary").ifBlank { fallback.summary }.take(160),
                // действие берём из категории: ИИ тут часто путается («Посмотреть» для музыки)
                action = cat.action.ifBlank { s("action") },
                details = s("details").ifBlank { fallback.details },
                link = s("link").ifBlank { fallback.link },
                source = "ai",
            )
        }
    }
}
