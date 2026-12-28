package com.vladislavvest.crowbox

import com.vladislavvest.crowbox.ai.LlmAnalyzer
import com.vladislavvest.crowbox.ai.RuleAnalyzer
import com.vladislavvest.crowbox.data.Cat
import com.vladislavvest.crowbox.data.Category
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

/** ИИ отвечает криво: обрывает список телефонов, ставит лишние кавычки, молчит. Тексты выдуманы. */
class AiAnswerTest {
    private val cats = Category.entries.map(Cat::from)
    private val rules = RuleAnalyzer.analyze("Больницы города\nТравмпункт\n+79000000001\nРегистратура\n+79000000002\nДетская\n+79000000003", cats)
    private fun parse(s: String) = LlmAnalyzer.parse(s, rules, cats)

    @Test fun cutOffInDetails() {
        val r = parse("{\"category\": \"USEFUL\", \"title\": \"Телефоны больниц\", \"summary\": \"номера врачей\", \"details\": \"Травмпункт +79000000001\\nРегистратура +7900")!!
        assertEquals("USEFUL", r.category); assertEquals("Телефоны больниц", r.title); assertEquals("номера врачей", r.summary)
        assertEquals(rules.details, r.details)
    }

    @Test fun oddJson() {
        parse("{\"category\": \"MOVIES\", \"title\": \"Фильм \"Тихая бухта\"\", \"summary\": \"посмотреть вечером\"}")!!.let { assertEquals("MOVIES", it.category); assertEquals("посмотреть вечером", it.summary) }
        assertEquals("USEFUL", parse("{\"category\": \"USEFUL\", \"title\": \"Телефоны\", \"details\": \"раз\nдва\",}")!!.category)
        assertEquals("FOOD", parse("```json\n{\"category\": \"FOOD\", \"title\": \"Борщ\"")!!.category)
        assertNull(parse("не знаю")); assertNull(parse("{\"title\": \"Борщ\"")); assertNull(parse("}{"))
    }

    @Test fun secondShortTry() {
        val asked = ArrayList<Boolean>()
        fun run(first: () -> String, second: () -> String) = LlmAnalyzer.twoTries({ s -> asked += s; if (s) second() else first() }, rules, cats)
        val ok = "{\"category\": \"USEFUL\", \"title\": \"Телефоны больниц\", \"summary\": \"номера\"}"
        assertEquals("ai", run({ ok }, { error("не нужен") }).source)
        assertEquals("ai", run({ "" }, { ok }).source)
        assertEquals("ai", run({ error("слишком длинно") }, { ok }).source)
        assertEquals("rules", run({ "каша" }, { "каша" }).source)
        assertThrows(IllegalStateException::class.java) { run({ error("сбой") }, { error("сбой") }) }
        assertEquals(listOf(false, false, true, false, true, false, true, false, true), asked)
    }
}
