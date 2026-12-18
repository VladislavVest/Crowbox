package com.vladislavvest.crowbox.ai

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import com.vladislavvest.crowbox.data.Category
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

/** Разбор скриншота маленькой языковой моделью прямо на телефоне. */
class LlmAnalyzer private constructor(private val engine: Engine) : AutoCloseable {

    fun analyze(ocrText: String, fallback: Analysis): Analysis {
        val text = ocrText.take(1800)
        if (text.isBlank()) return fallback
        val config = ConversationConfig(
            systemInstruction = Contents.of(SYSTEM),
            samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.1, seed = 1),
        )
        val answer = engine.createConversation(config).use { conv ->
            val msg = conv.sendMessage(userPrompt(text))
            msg.contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }
        }
        return parse(answer, fallback) ?: fallback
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

        private val SYSTEM = """
Ты помощник, который разбирает скриншоты с телефона. Тебе дают текст, распознанный с картинки
(в нём бывают ошибки распознавания). Пойми, что это и зачем человек это заскринил.
Отвечай ТОЛЬКО одним JSON-объектом без пояснений, по-русски, с полями:
"category": одно из ${Category.entries.joinToString(", ") { it.name }}
  (MOVIES фильмы и сериалы, BOOKS книги, MUSIC музыка и подкасты, FOOD еда, рецепты и места,
   SHOPPING покупки и товары, WORK работа и вакансии, FINANCE реквизиты, переводы, оплата, счета,
   USEFUL полезные советы и инструкции, IDEAS идеи и вдохновение, FUN мемы и приколы, OTHER всё остальное),
"title": короткое название (название фильма, книги, товара, вакансии и т.п.), до 60 символов,
"summary": суть в 1–2 предложениях,
"action": что человек, скорее всего, собирался сделать (например «Посмотреть», «Прочитать», «Откликнуться», «Оплатить», «Посмеяться»),
"details": важные данные списком через перевод строки: номера карт, счета, телефоны, суммы, адреса, даты, цены, промокоды; пустая строка, если нет,
"link": ссылка, если она есть в тексте, иначе пустая строка.
""".trimIndent()

        private fun userPrompt(text: String) = "Текст со скриншота:\n<<<\n$text\n>>>\nJSON:"

        fun parse(answer: String, fallback: Analysis): Analysis? {
            val start = answer.indexOf('{')
            val end = answer.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            val obj: JsonObject = try {
                json.parseToJsonElement(answer.substring(start, end + 1)).jsonObject
            } catch (_: Exception) {
                return null
            }
            fun s(key: String) = runCatching { obj[key]?.jsonPrimitive?.content }.getOrNull()?.trim().orEmpty()
            val cat = Category.of(s("category"))
            return Analysis(
                category = cat,
                title = s("title").ifBlank { fallback.title }.take(80),
                summary = s("summary").ifBlank { fallback.summary },
                action = s("action").ifBlank { cat.defaultAction },
                details = s("details").ifBlank { fallback.details },
                link = s("link").ifBlank { fallback.link },
                source = "ai",
            )
        }
    }
}
