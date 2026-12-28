package com.vladislavvest.crowbox.ai

import com.vladislavvest.crowbox.data.Card
import com.vladislavvest.crowbox.data.Cat
import com.vladislavvest.crowbox.data.Category
import com.vladislavvest.crowbox.scan.DocText
import com.vladislavvest.crowbox.tr

/**
 * Присланный файл (PDF, Word, Excel): куда положить, как назвать, что показать.
 * Документ не похож на скрин: у него есть имя файла и заголовок, а кнопок и рекламы нет.
 */
object DocAnalyzer {
    private val ticket = Regex("""(?iu)(?<!\p{L})(электронн\p{L}+\s+(?:\p{L}+\s+)?билет\p{L}*|посадочн\p{L}+\s+талон\p{L}*|маршрут\p{L}*[\s/-]+квитанци\p{L}*|e-?ticket|boarding\s+pass)(?!\p{L})""")

    fun isTicket(text: String) = ticket.containsMatchIn(text.lines().take(12).joinToString("\n"))

    /** Строка, которая сама называет документ: «Справка по операции», «Заявление». У реферата и инструкции важнее тема. */
    private fun typeLine(text: String, kind: DocKinds.Kind?): String? {
        if (kind?.topic == true) return null
        val lines = text.lines().take(12).map(RuleAnalyzer::tidy).filter { it.length in 3..70 }
        // «Заявление» отдельной строкой — заголовок, даже если папку выбрали по другим словам
        val line = lines.firstOrNull { l -> kind != null && DocKinds.names(kind, l) } ?: lines.firstOrNull { l -> ' ' !in l && DocKinds.all.any { !it.topic && DocKinds.names(it, l) } }
        return line?.substringBefore(" / ")?.let(RuleAnalyzer::calmCaps)
    }

    /** Имена, которые ничего не говорят: «scan0001», «Документ (3)». */
    private val dullName = Regex("""(?iu)^(?:document|документ|doc|scan|скан|file|файл|img|image|operation|statement|transfer|receipt|ticket|order|untitled|без имени|без названия|новый документ|новая таблица|книга|лист|print|download|pdf|word|excel)?[\s\d().№-]*$""")

    fun analyze(text: String, file: String, pages: Int, cats: List<Cat>): Analysis {
        val kind = DocText.Kind.ofFile(file)
        val name = niceName(file)
        val byRules = RuleAnalyzer.analyze((name + "\n" + text).take(3000), cats, listOf(name), doc = true)
        val guess = DocKinds.guess(name, text)
        // своя папка хозяина («Дача», «Учёба») важнее догадки по виду документа
        val own = cats.firstOrNull { !it.builtin && it.key == byRules.category }
        // правила для скринов в документах часто ошибаются: слушаем их, только если они уверены
        // хозяин сам перекладывал похожие документы: это важнее догадок
        val taught = Lessons.match((name + "\n" + text).take(3000), Lessons.Kind.DOC, cats.map { it.key }.toSet(), guess?.category?.name ?: "", if (guess?.sure == true) 9 else 0)?.to
        val category = taught ?: own?.key ?: guess?.category?.name ?: byRules.category.takeIf { byRules.confidence >= 4 } ?: Category.OTHER.name
        val sure = taught != null || own != null || guess?.sure == true
        // имя латиницей («dov», «kvit_12») у русского документа ничего не говорит, в самом документе название лучше
        val weakName = dullName.matches(name) || hash(name) || (name.none(::cyr) && text.count(::cyr) > 20)
        val title = (name.takeUnless { weakName } ?: typeLine(text, guess?.kind) ?: heading(text) ?: name.takeUnless { dullName.matches(it) || hash(it) } ?: tr("Документ ", "Document ") + (kind?.label ?: "")).trim().take(80)
        val size = if (pages > 0) tr(", $pages стр.", ", $pages p.") else ""
        val first = heading(text)?.takeIf { !it.equals(title, true) && !it.startsWith("$title / ", true) }
        return byRules.copy(
            category = category,
            title = title,
            summary = (kind?.label ?: tr("Файл", "File")) + size + (first?.let { (if (pages > 0) " " else ". ") + it } ?: ""),
            action = cats.firstOrNull { it.key == category }?.action ?: byRules.action,
            details = details(text),
            source = if (sure) Card.SURE else "rules",
            // не уверены — решает ИИ, если он включён
            confidence = if (sure) 12 else 3,
        )
    }

    private fun cyr(c: Char) = c in 'а'..'я' || c in 'А'..'Я' || c == 'ё' || c == 'Ё'

    /** Разобрать заново карточку, сделанную из файла. */
    fun ofCard(c: Card, cats: List<Cat>): Analysis = analyze(c.ocrText, c.file.substringAfterLast('/'), 0, cats)

    /** «КП_Ромашка_2026 (1).docx» → «КП Ромашка 2026». */
    fun niceName(file: String): String = decoded(file).substringBeforeLast('.').replace(Regex("[_+]+"), " ")
        .replace(Regex("""\s*\(\d{1,2}\)\s*$"""), "").replace(Regex("""(?iu)\s*[-–—]\s*копия\s*$"""), "")
        .replace(Regex("\\s+"), " ").trim()

    /** Браузер иногда сохраняет русское имя кодами («%D0%A1%D1%87…»), а «ё» и «й» двумя знаками. */
    private fun decoded(file: String): String {
        val plain = if (Regex("(?:%[0-9A-Fa-f]{2}){2}").containsMatchIn(file)) runCatching { java.net.URLDecoder.decode(file.replace("+", "%2B"), "UTF-8") }.getOrDefault(file) else file
        return java.text.Normalizer.normalize(if ('\uFFFD' in plain) file else plain, java.text.Normalizer.Form.NFC)
    }

    /** «3f2a9c81d0e4…»: набор знаков вместо имени. */
    private fun hash(n: String) = ' ' !in n && n.length >= 16 && n.count(Char::isDigit) * 3 >= n.length

    private fun heading(text: String): String? = text.lines().take(25).map(RuleAnalyzer::tidy).firstOrNull { l ->
        l.count(Char::isLetter) >= 5 && l.count(Char::isLetter) * 2 >= l.length && l.split(' ').size >= 2 && !l.contains('@') && !l.contains("www.", true)
    }?.let(RuleAnalyzer::calmCaps)?.let { if (it.length > 80) it.take(80).substringBeforeLast(' ') + "…" else it }

    private const val NUM = """(\d{1,3}(?:[ \u00A0]\d{3})+(?:[.,]\d{2})?|\d+(?:[.,]\d{2})?)"""
    private val total = Regex("""(?iu)(?:всего\s+к\s+оплате|итого\s+к\s+оплате|к\s+оплате|итого(?:\s+с\s+ндс)?|всего|total(?:\s+due)?)[^\d\n]{0,25}$NUM""")
    /** В чеке о переводе: «Сумма 2 350,00 ₽» (со знаком рубля, чтобы не взять столбец таблицы). */
    private val paid = Regex("""(?iu)(?<!\p{L})сумма(?!\p{L})[^\d\n]{0,15}$NUM\s*(?:₽|руб|р\.|RUB)""")
    private val account = Regex("""(?<!\d)\d{20}(?!\d)""")
    private fun labeled(word: String, digits: String) = Regex("""(?iu)(?<!\p{L})$word(?!\p{L})[^\d\n]{0,12}($digits)(?!\d)""")
    private val inn = labeled("ИНН(?:/КПП)?", """\d{12}|\d{10}""")
    private val bik = labeled("БИК", """\d{9}""")
    private val phone = Regex("""(?:\+7|(?<!\d)8)[\s(-]*\d{3,5}[\s)-]*\d{1,3}[\s-]*\d{2}[\s-]*\d{2}(?!\d)""")

    /** То, что хочется скопировать: сумма, ИНН, БИК, счёт, телефон. */
    private fun details(text: String): String = buildList {
        val sum = total.findAll(text).lastOrNull()
        if (sum != null) add(tr("Итого: ", "Total: ") + sum.groupValues[1])
        else paid.find(text)?.let { add(tr("Сумма: ", "Amount: ") + it.groupValues[1]) }
        inn.find(text)?.let { add(tr("ИНН: ", "INN: ") + it.groupValues[1]) }
        bik.find(text)?.let { add(tr("БИК: ", "BIC: ") + it.groupValues[1]) }
        account.findAll(text).map { it.value }.distinct().take(2).forEach { add(tr("Счёт: ", "Account: ") + it) }
        phone.findAll(text).map { it.value.trim() }.filter { it.count(Char::isDigit) == 11 }.distinct().take(2).forEach { add(tr("Телефон: ", "Phone: ") + it) }
    }.joinToString("\n")
}
