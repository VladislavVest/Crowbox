package com.vladislavvest.crowbox

import com.vladislavvest.crowbox.ai.RewriteCheck
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RewriteCheckTest {
    private val ocr = """
        Популярные книги
        На Западном фронте
        без перемен
        Эрих Мария Ремарк
        4,8 · 23 тыс. оценок
        Читать
    """.trimIndent()

    @Test fun garbageTitleRejected() {
        assertFalse(RewriteCheck.titleOk("Ewé 23", "На Западном фронте без", ocr))
    }

    @Test fun realTitleAccepted() {
        assertTrue(RewriteCheck.titleOk("На Западном фронте без перемен", "На Западном фронте без", ocr))
        assertTrue(RewriteCheck.titleOk("На Западном фронте без перемен, Ремарк", "Популярные книги", ocr))
    }

    @Test fun inventedWordsRejected() {
        assertFalse(RewriteCheck.titleOk("Война и мир, Толстой", "На Западном фронте без", ocr))
    }

    @Test fun shorterPieceOfGoodTitleRejected() {
        assertFalse(RewriteCheck.titleOk("На Западном фронте", "На Западном фронте без перемен", ocr))
    }

    @Test fun cutSummaryRejected() {
        assertFalse(RewriteCheck.summaryOk("Популярные м"))
        assertFalse(RewriteCheck.summaryOk("Книга про войну и"))
        assertTrue(RewriteCheck.summaryOk("Роман Ремарка, прочитать позже"))
    }
}
