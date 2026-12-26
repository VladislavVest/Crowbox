package com.vladislavvest.crowbox

import com.vladislavvest.crowbox.ai.DocAnalyzer
import com.vladislavvest.crowbox.data.Card
import com.vladislavvest.crowbox.data.Cat
import com.vladislavvest.crowbox.data.Category
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Документы разных видов: счета, анализы, билеты, договоры, учёба… Новый вид добавляй сюда, а признаки в DocKinds. */
class DocKindsTest {
    @Test fun corpus() {
        val cats = Category.entries.map(Cat::from)
        val docs = javaClass.getResource("/docs/kinds.txt")!!.readText().substringAfter('\n').split(Regex("(?m)^### ")).filter { it.isNotBlank() }
        val wrong = ArrayList<String>()
        val wrongSure = ArrayList<String>()
        for (d in docs) {
            val head = d.lineSequence().first()
            val a = DocAnalyzer.analyze(d.substringAfter('\n').trim(), head.substringAfter(' '), 1, cats)
            if (a.category !in head.substringBefore(' ').split('|')) {
                wrong += "$head → ${a.category}"
                if (a.source == Card.SURE) wrongSure += head
            }
        }
        // ошибаться уверенно нельзя: такую карточку ИИ уже не поправит
        assertEquals(emptyList<String>(), wrongSure)
        assertTrue("${docs.size - wrong.size} из ${docs.size}\n" + wrong.joinToString("\n"), wrong.size * 20 <= docs.size)
        println("DocKinds: ${docs.size - wrong.size} из ${docs.size} $wrong")
    }
}
