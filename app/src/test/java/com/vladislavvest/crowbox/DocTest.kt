package com.vladislavvest.crowbox

import com.vladislavvest.crowbox.ai.Deadline
import com.vladislavvest.crowbox.ai.DocAnalyzer
import com.vladislavvest.crowbox.data.Card
import com.vladislavvest.crowbox.data.Cat
import com.vladislavvest.crowbox.data.Category
import com.vladislavvest.crowbox.scan.Dedup
import com.vladislavvest.crowbox.scan.DocText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Файлы в test/resources/docs выдуманные, сделаны специально для проверки. */
class DocTest {
    private val cats = Category.entries.map(Cat::from)
    private fun f(n: String) = File(javaClass.getResource("/docs/$n")!!.toURI())
    private fun read(n: String) = f(n).let { DocText.kind(it) to DocText.read(it, DocText.kind(it)) }

    @Test fun word() {
        for (n in listOf("kp.docx", "kp.doc")) {
            val (k, t) = read(n)
            assertEquals("Word", k.label)
            for (s in listOf("Коммерческое предложение", "Тыква 10 1 500 ₽", "40702810000000000001", "ИНН 7700000000")) assertTrue("$n: нет «$s» в\n$t", s in t)
        }
    }

    @Test fun excel() {
        val (k, t) = read("raschet.xlsx")
        assertEquals(DocText.Kind.XLSX, k)
        assertTrue(t, "Плитка 12 1499.99" in t && "+7 900 000-00-00" in t)
    }

    @Test fun pdfKind() = assertEquals(DocText.Kind.PDF, DocText.kind(f("kp.pdf")))

    @Test fun oldExcelExplained() {
        val e = runCatching { DocText.kind(f("raschet.xls")) }.exceptionOrNull() as DocText.Unsupported
        assertEquals(DocText.Reason.OLD_EXCEL, e.reason)
    }

    @Test fun brokenFileIsNotCrash() {
        val b = f("kp.doc").readBytes()
        val t = File.createTempFile("broken", ".doc")
        for (n in listOf(3, 600, 3000, b.size / 2)) {
            t.writeBytes(b.copyOf(n))
            runCatching { DocText.read(t, DocText.kind(t)) }.exceptionOrNull()?.let { assertTrue("$it", it is Exception) }
        }
    }

    @Test fun offer() {
        val a = DocAnalyzer.analyze(read("kp.docx").second, "КП_Ромашка_2026 (1).docx", 0, cats)
        assertEquals("WORK", a.category)
        assertEquals("КП Ромашка 2026", a.title)
        assertTrue(a.summary, a.summary.startsWith("Word. "))
        for (s in listOf("Итого: 15 000,00", "ИНН: 7700000000", "БИК: 044525000", "Счёт: 40702810000000000001")) assertTrue("нет «$s» в\n${a.details}", s in a.details)
        assertEquals(Card.SURE, a.source)
    }

    @Test fun namesAndFolders() {
        fun cat(name: String, text: String = "") = DocAnalyzer.analyze(text, name, 1, cats).category
        assertEquals("FINANCE", cat("Счет на оплату 45.pdf"))
        assertEquals("FINANCE", cat("Реквизиты ООО.docx"))
        assertEquals("FINANCE", cat("Смета.xlsx", "Договор подряда"))
        assertEquals("FINANCE", cat("raschet.xlsx", read("raschet.xlsx").second))
        assertEquals("USEFUL", cat("scan0001.pdf", "ДОГОВОР аренды № 5"))
        assertEquals("FOOD", cat("борщ.docx", "Рецепт борща\nИнгредиенты: свёкла 2 шт, вода 2 л"))
        assertEquals("OTHER", cat("заметка.docx", "просто несколько слов ни о чём"))
        assertEquals("Договор аренды № 5", DocAnalyzer.analyze("ДОГОВОР АРЕНДЫ № 5\nг. Город", "scan0001.pdf", 1, cats).title)
    }

    @Test fun similarInvoicesAreNotDuplicates() {
        val text = "Счёт на оплату от фирмы Ромашка за услуги доставки тыкв по городу номер "
        fun c(id: Long, n: String) = Card(id = id, file = "$id/счёт.pdf", title = "счёт", category = "FINANCE", ocrText = text + n)
        assertFalse(Dedup.same(c(1, "11"), c(2, "12")))
        assertTrue(Dedup.same(c(1, "11"), c(2, "11")))
        assertTrue(Dedup.duplicates(listOf(c(1, "11"), c(2, "12"))).isEmpty())
    }

    @Test fun onlyPaymentDeadlineInDocs() {
        val y = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) + 1
        fun c(t: String) = Card(file = "a/b.pdf", ocrText = t)
        assertNull(Deadline.ofCard(c("Договор действует до 31.01.$y")))
        assertNotNull(Deadline.ofCard(c("Оплатить до 31.01.$y")))
    }

    @Test fun documentWithoutHeadingOrName() {
        fun cat(t: String, n: String) = com.vladislavvest.crowbox.ai.DocAnalyzer.analyze(t, n, 1, com.vladislavvest.crowbox.data.Category.entries.map(com.vladislavvest.crowbox.data.Cat::from))
        org.junit.Assert.assertEquals("USEFUL", cat("Арендодатель передаёт, а арендатор принимает гараж.\nСтороны обязуются беречь гараж", "scan0001.pdf").category)
        org.junit.Assert.assertEquals("FINANCE", cat("Тыква большая 10\nПоставщик: Двор\nИтого 5 700,00", "file.pdf").category)
        org.junit.Assert.assertEquals("OTHER", cat("Просто заметка про ворона", "file.pdf").category)
        val coded = cat("", "%D0%A1%D1%87%D1%91%D1%82_%D0%BD%D0%B0_%D0%BE%D0%BF%D0%BB%D0%B0%D1%82%D1%83_45.pdf")
        org.junit.Assert.assertEquals("FINANCE" to "Счёт на оплату 45", coded.category to coded.title)
        org.junit.Assert.assertEquals("FINANCE", cat("", java.text.Normalizer.normalize("Счёт_на_оплату_45.pdf", java.text.Normalizer.Form.NFD)).category)
    }

    @Test fun everydayDocuments() {
        fun a(t: String, n: String) = com.vladislavvest.crowbox.ai.DocAnalyzer.analyze(t, n, 1, com.vladislavvest.crowbox.data.Category.entries.map(com.vladislavvest.crowbox.data.Cat::from))
        val bank = a("Банк «Воронье гнездо»\nСправка по операции\n26 декабря 2026\nСумма 2 350,00 ₽", "operation_26122026.pdf")
        org.junit.Assert.assertEquals(listOf("FINANCE", "Справка по операции", "Сумма: 2 350,00"), listOf(bank.category, bank.title, bank.details))
        val year = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) + 1
        val text = "ЭЛЕКТРОННЫЙ БИЛЕТ / E-TICKET\nПассажир ВОРОНОВ КАРЛ\nПоезд 013Ч\nОтправление 14.01.$year 21:35, Лесногорск\nПрибытие 15.01.$year 06:10\nТариф 3 480,00 ₽"
        val ticket = a(text, "77041-013.pdf")
        org.junit.Assert.assertEquals("USEFUL" to "Электронный билет", ticket.category to ticket.title)
        val day = com.vladislavvest.crowbox.ai.Deadline.ofCard(com.vladislavvest.crowbox.data.Card(file = "77041-013.pdf", ocrText = text, takenAt = java.util.GregorianCalendar(year - 1, 11, 26).timeInMillis))
        org.junit.Assert.assertEquals("14.01.$year", java.text.SimpleDateFormat("dd.MM.yyyy").format(day))
        val school = a("Директору школы № 0\nот родителя ученика 3 класса\nЗаявление\nПрошу разрешить сыну отсутствовать на занятиях, темы обязуемся изучить", "Новый документ.doc")
        org.junit.Assert.assertEquals("USEFUL" to "Заявление", school.category to school.title)
        org.junit.Assert.assertEquals("WORK", a("Директору ООО «Двор»\nЗаявление\nПрошу предоставить отпуск", "Новый документ.doc").category)
        org.junit.Assert.assertEquals("SHOPPING", a("ГАРАНТИЙНЫЙ ТАЛОН № 318\nПокупатель, чек", "IMG_0417.pdf").category)
        val essay = a("Почему вороны собирают блестящие предметы\nРеферат по окружающему миру", "document(3).pdf")
        org.junit.Assert.assertEquals("USEFUL" to "Почему вороны собирают блестящие предметы", essay.category to essay.title)
        org.junit.Assert.assertEquals("WORK", a("Должностная инструкция кладовщика", "file.pdf").category)
        org.junit.Assert.assertEquals("FINANCE", a("Счёт на оплату № 45\nЭлектронный билет, 2 шт.", "file.pdf").category)
    }

    @Test fun letterDReadAsO() {
        fun f(s: String) = com.vladislavvest.crowbox.scan.Ocr.fixD(s)
        org.junit.Assert.assertEquals("С днём рождения, Pumpky", f("С онём рождения, Pumpky"))
        org.junit.Assert.assertEquals("Когда напомнить?", f("Когоа напомнить?"))
        org.junit.Assert.assertEquals("Оля пьёт молоко дома", f("Оля пьёт молоко оома"))
    }
}
