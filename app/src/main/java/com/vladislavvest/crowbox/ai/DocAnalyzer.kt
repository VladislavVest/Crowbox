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
    /** Вид документа узнаём по имени файла и началу текста. */
    private val money = Regex("""(?iu)(?<!\p{L})(сч[её]т(?:а|у|ом)?(?:[\s-]+(?:на\s+оплату|фактур\p{L}*|№|n))|квитанци\p{L}*|плат[её]жн\p{L}+\s+поручени\p{L}*|реквизит\p{L}*|накладн\p{L}*|акт\s+сверки|смет[аы]|расч[её]т(?:ы)?|прайс(?:-лист)?|выписк[аи]|кассовый\s+чек|чек|invoice|receipt)(?!\p{L})""")
    private val work = Regex("""(?iu)(?<!\p{L})(резюме|коммерческ\p{L}+\s+предложени\p{L}*|кп|договор\p{L}*|контракт|соглашени[ея]|техническ\p{L}+\s+задани\p{L}*|тз|акт\s+(?:вы|об|при)\p{L}*|доверенност\p{L}*|заявлени[ея]|должностн\p{L}+\s+инструкци\p{L}*|contract|agreement|proposal|resume|cv)(?!\p{L})""")

    /** Заголовка нет или он не прочитался: документ узнаём по словам внутри. */
    private val moneyInside = Regex("""(?iu)(?<!\p{L})(?:итого|к\s+оплате|ИНН|БИК|КПП|р/с|расч[её]тный\s+сч[её]т|поставщик|покупатель|плательщик|получатель\s+плат\p{L}*|НДС)(?!\p{L})""")
    private val workInside = Regex("""(?iu)(?<!\p{L})(?:арендодател\p{L}*|арендатор\p{L}*|заказчик\p{L}*|исполнител\p{L}*|стороны|работодател\p{L}*|опыт\s+работы|обязанности|образование|навыки|должность|зарплат\p{L}*)(?!\p{L})""")

    private fun kinds(re: Regex, text: String) = re.findAll(text).map { it.value.lowercase().take(6) }.distinct().count()

    /** Два разных слова одного вида: случайно так почти не бывает. */
    private fun inside(text: String): Category? {
        val m = kinds(moneyInside, text); val w = kinds(workInside, text)
        return when {
            maxOf(m, w) < 2 -> null
            m >= w -> Category.FINANCE
            else -> Category.WORK
        }
    }

    /** Имена, которые ничего не говорят: «scan0001», «Документ (3)». */
    private val dullName = Regex("""(?iu)^(?:document|документ|doc|scan|скан|file|файл|img|image|untitled|без имени|без названия|новый документ|новая таблица|книга|лист|print|download|pdf|word|excel)?[\s\d().№-]*$""")

    fun analyze(text: String, file: String, pages: Int, cats: List<Cat>): Analysis {
        val kind = DocText.Kind.ofFile(file)
        val name = niceName(file)
        val head = text.lines().take(12).joinToString("\n").take(600)
        val byRules = RuleAnalyzer.analyze((name + "\n" + text).take(3000), cats, listOf(name), doc = true)
        // имя файла важнее текста: «Смета» остаётся сметой, даже если внутри есть слово «договор»
        val sure = listOf(name, head).firstNotNullOfOrNull { s ->
            val m = money.find(s); val w = work.find(s)
            when {
                m == null && w == null -> null
                w == null || (m != null && m.range.first <= w.range.first) -> Category.FINANCE
                else -> Category.WORK
            }
        }
        // своя папка хозяина («Дача», «Учёба») важнее догадки по виду документа
        val own = cats.firstOrNull { !it.builtin && it.key == byRules.category }
        val guess = if (byRules.category == Category.OTHER.name) inside(text)?.name else null
        val category = own?.key ?: sure?.name ?: guess ?: byRules.category
        val title = (name.takeUnless { dullName.matches(it) || hash(it) } ?: heading(text) ?: tr("Документ ", "Document ") + (kind?.label ?: "")).trim().take(80)
        val size = if (pages > 0) tr(", $pages стр.", ", $pages p.") else ""
        val first = heading(text)?.takeIf { !it.equals(title, true) }
        return byRules.copy(
            category = category,
            title = title,
            summary = (kind?.label ?: tr("Файл", "File")) + size + (first?.let { (if (pages > 0) " " else ". ") + it } ?: ""),
            action = cats.firstOrNull { it.key == category }?.action ?: byRules.action,
            details = details(text),
            source = if (own != null || sure != null) Card.SURE else "rules",
        )
    }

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
    private val account = Regex("""(?<!\d)\d{20}(?!\d)""")
    private fun labeled(word: String, digits: String) = Regex("""(?iu)(?<!\p{L})$word(?!\p{L})[^\d\n]{0,12}($digits)(?!\d)""")
    private val inn = labeled("ИНН(?:/КПП)?", """\d{12}|\d{10}""")
    private val bik = labeled("БИК", """\d{9}""")
    private val phone = Regex("""(?:\+7|(?<!\d)8)[\s(-]*\d{3,5}[\s)-]*\d{1,3}[\s-]*\d{2}[\s-]*\d{2}(?!\d)""")

    /** То, что хочется скопировать: сумма, ИНН, БИК, счёт, телефон. */
    private fun details(text: String): String = buildList {
        total.findAll(text).lastOrNull()?.let { add(tr("Итого: ", "Total: ") + it.groupValues[1]) }
        inn.find(text)?.let { add(tr("ИНН: ", "INN: ") + it.groupValues[1]) }
        bik.find(text)?.let { add(tr("БИК: ", "BIC: ") + it.groupValues[1]) }
        account.findAll(text).map { it.value }.distinct().take(2).forEach { add(tr("Счёт: ", "Account: ") + it) }
        phone.findAll(text).map { it.value.trim() }.filter { it.count(Char::isDigit) == 11 }.distinct().take(2).forEach { add(tr("Телефон: ", "Phone: ") + it) }
    }.joinToString("\n")
}
