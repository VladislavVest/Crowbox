package com.vladislavvest.crowbox

import com.vladislavvest.crowbox.ai.SimilarCards
import com.vladislavvest.crowbox.data.Card
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SimilarCardsTest {
    @Test fun keywordsAreStems() {
        val w = SimilarCards.keywords("Эрих Мария Ремарк. На Западном фронте без перемен")
        assertTrue(w.contains("западн"))
        assertTrue(w.none { it.length < 4 })
    }

    @Test fun picksByOverlap() {
        val words = SimilarCards.keywords("Ремарк Три товарища роман читать")
        val a = Card(id = 1, title = "На Западном фронте без перемен", summary = "Роман Ремарка", category = "BOOKS")
        val b = Card(id = 2, title = "Дюна", summary = "Фильм", category = "MOVIES")
        assertEquals(listOf(1L), SimilarCards.pick(words, listOf(a, b)).map { it.id })
    }
}
