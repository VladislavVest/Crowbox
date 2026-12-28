package com.vladislavvest.crowbox

import com.vladislavvest.crowbox.ai.Lessons
import com.vladislavvest.crowbox.ai.RuleAnalyzer
import com.vladislavvest.crowbox.data.Card
import com.vladislavvest.crowbox.data.Cat
import com.vladislavvest.crowbox.data.Category
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ворон учится на карточках, которые переложил хозяин. Все тексты выдуманы. */
class LessonsTest {
    private val cats = Category.entries.map(Cat::from)
    private val keys = cats.map { it.key }.toSet()
    private var next = 1L

    private fun card(text: String, cat: String, source: String = "rules", file: String = "") =
        Card(id = next++, takenAt = 0, category = cat, title = text.trim().lines().first(), ocrText = text.trim(), source = source, file = file)

    private fun screens() = javaClass.getResource("/screens.txt")!!.readText().split(Regex("(?m)^### ")).filter { it.isNotBlank() }
        .map { d -> d.lines().first().substringBefore(' ') to d.substringAfter('\n') }

    private fun match(text: String, l: List<Lessons.Lesson>) = Lessons.match(text, Lessons.kindOf(text, false), keys, lessons = l)?.to

    @org.junit.After fun forget() { Lessons.active = emptyList() }

    /** По одной переложенной карточке: похожие узнаёт, непохожие с общим словом почти никогда не трогает. */
    @Test fun oneMoveTeachesTheFamily() {
        var yes = 0; val lost = ArrayList<String>(); val extra = ArrayList<String>(); val foreign = ArrayList<String>()
        javaClass.getResource("/lessons.txt")!!.readText().split(Regex("(?m)^### ")).filter { it.isNotBlank() }.forEach { d ->
            val to = d.lines().first().substringBefore(' ')
            val parts = d.substringAfter('\n').split(Regex("(?m)^--- "))
            val c = card(parts[0], "OTHER")
            val lesson = listOf(Lessons.learn(c, "OTHER", to, screens().map { (k, t) -> card(t, k) }))
            val words = lesson[0].clues.map { it.word }
            parts.drop(1).forEach { p ->
                val m = match(p.substringAfter('\n'), lesson)
                if (p.startsWith("да")) { yes++; if (m != to) lost += "${p.lines()[1]} $words" } else if (m != null) extra += "${p.lines()[1]} $words"
            }
            screens().forEach { (k, t) -> if (match(t, lesson).let { it != null && it != k }) foreign += "${t.trim().lines().first()} ← ${c.title} $words" }
        }
        val all = "не узнал $lost из $yes, лишнее $extra, чужие $foreign"
        assertTrue(all, foreign.isEmpty() && extra.size <= 1 && lost.size * 10 <= yes)
    }

    private val gel = "Velmora\nГель для умывания\nСалициловая кислота 2%\nНиацинамид\nНовая серия\n237 мл"
    private val foam = "Пенка Sorelia\nСалициловая кислота\nНиацинамид 5%\n150 мл"

    @Test fun rulesListenToTheLesson() {
        val c = card(gel, "MOVIES")
        assertFalse(RuleAnalyzer.analyze(foam, cats).category == "SHOPPING")
        Lessons.active = listOf(Lessons.learn(c, "MOVIES", "SHOPPING", emptyList()))
        val r = RuleAnalyzer.analyze(foam, cats)
        assertEquals("SHOPPING", r.category)
        // ИИ с уроком не спорит
        assertEquals("SHOPPING", com.vladislavvest.crowbox.ai.LlmAnalyzer.pickCategory("MOVIES", r.category, r.confidence))
        // папку удалили: урок молчит
        assertFalse(RuleAnalyzer.analyze(foam, cats.filter { it.key != "SHOPPING" }).category == "SHOPPING")
        // одного слова мало
        assertNull(match("Ниацинамид: что это такое\nСтатья врача о витаминах", Lessons.active))
    }

    @Test fun saysWhatWentWrong() {
        assertEquals("сериал", Lessons.culprit(card("Плед с узором\nКак в сериале\nсериал", "MOVIES"), "MOVIES")?.take(6))
        assertNull(Lessons.culprit(card("Плед с узором", "MOVIES"), "MOVIES"))
    }

    /** Одно и то же слово в двух уроках про одну папку: дальше хватает его одного. */
    @Test fun repeatedWordIsEnough() {
        val a = Lessons.learn(card("Макраме\nУзел плоский", "OTHER"), "OTHER", "IDEAS", emptyList())
        val b = Lessons.learn(card("Панно макраме\nДеревянная палка", "OTHER"), "OTHER", "IDEAS", emptyList())
        val new = "Кашпо, макраме\nДля кухни"
        assertNull(match(new, listOf(a)))
        assertEquals("IDEAS", match(new, listOf(a, b)))
    }

    /** Человек положил похожую карточку в другую папку: прежний урок сужается, а не спорит. */
    @Test fun wrongLessonGetsNarrower() {
        val a = card(gel, "MOVIES"); val b = card(foam, "SHOPPING")
        val one = Lessons.add(emptyList(), a, "SHOPPING", Lessons.learn(a, "MOVIES", "SHOPPING", emptyList()))
        assertEquals("SHOPPING", match(foam, one))
        val two = Lessons.add(one, b, "USEFUL", Lessons.learn(b, "SHOPPING", "USEFUL", emptyList()))
        assertEquals("USEFUL", match(foam, two))
        assertFalse(two.first { it.to == "SHOPPING" }.clues.any { it.word.startsWith("ниацин") })
        // «Другое»: просто перестаём тянуть в «Покупки»
        assertNull(match(foam, Lessons.add(one, b, "OTHER", null)))
    }

    @Test fun pickedWordIsEnough() {
        val l = Lessons.Lesson(1, "OTHER", "IDEAS", Lessons.Kind.SCREEN, listOf(Lessons.Clue(Lessons.stem("кашпо"), "кашпо")), picked = true)
        assertEquals("IDEAS", match("Кашпо из бетона\nФорма и цемент", listOf(l)))
    }

    @Test fun chatDoesNotFollowScreenLessons() {
        val l = listOf(Lessons.learn(card(gel, "MOVIES"), "MOVIES", "SHOPPING", emptyList()))
        assertNull(match("Клара\nбыла в сети недавно\nВзяла пенку, там ниацинамид 14:20\nи салициловая кислота 14:21\nНапишите сообщение", l))
    }

    @Test fun survivesRestart() {
        val l = listOf(Lessons.learn(card(gel, "MOVIES"), "MOVIES", "SHOPPING", emptyList()), Lessons.Lesson(7, "A", "custom_1", Lessons.Kind.DOC, listOf(Lessons.Clue("дач", "дача \"Ёлки\"")), true))
        assertEquals(l, Lessons.fromJson(Lessons.toJson(l)))
        assertTrue(Lessons.fromJson("").isEmpty())
        assertTrue(Lessons.fromJson("[{}]").isEmpty())
    }
}
