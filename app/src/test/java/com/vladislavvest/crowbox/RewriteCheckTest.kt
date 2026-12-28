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

class WeakTitleTest {
    @org.junit.Test fun weak() {
        val w = com.vladislavvest.crowbox.ai.RewriteCheck::weakTitle
        org.junit.Assert.assertTrue(w("ИГРАЕМ"))
        org.junit.Assert.assertTrue(w("GM Hikaru (3226)"))
        org.junit.Assert.assertTrue(w("@klementysychev"))
        org.junit.Assert.assertTrue(w("Дюна"))
        org.junit.Assert.assertFalse(w("Накамура-первая кровь!"))
        org.junit.Assert.assertFalse(w("Мастер и Маргарита"))
        org.junit.Assert.assertFalse(w("Сырники как в детстве"))
    }

    @Test fun titleCutToLastWordIsRestoredFromSummary() {
        fun full(t: String, s: String, ocr: String, cat: String = "MOVIES") = com.vladislavvest.crowbox.ai.RewriteCheck.fullTitle(t, s, ocr, cat)
        org.junit.Assert.assertEquals("Уроки Фарси", full("Фарси", "Уроки Фарси", "Смотреть\nУРОКИ\nФАРСИ\n2020, драма"))
        org.junit.Assert.assertNull(full("Салем", "Сериал Салем", "Сериал Салем"))
        org.junit.Assert.assertNull(full("Салем", "Драма Салем", "драма Салем"))
        org.junit.Assert.assertNull(full("Фарси", "Уроки Фарси", "Фарси 2020"))
        org.junit.Assert.assertNull(full("Фарси", "Уроки Фарси", "Уроки Фарси", "USEFUL"))
        org.junit.Assert.assertNull(full("Уроки Фарси", "Уроки Фарси", "Уроки Фарси"))
    }
}
