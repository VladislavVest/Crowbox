package com.vladislavvest.crowbox.scan

import android.content.Context
import android.graphics.Bitmap
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File

/** Распознавание текста на картинке (русский + английский), всё на телефоне. */
class Ocr(private val ctx: Context) : AutoCloseable {
    private var api: TessBaseAPI? = null

    private fun ensure(): TessBaseAPI {
        api?.let { return it }
        val base = File(ctx.filesDir, "ocr")
        val dir = File(base, "tessdata").apply { mkdirs() }
        for (lang in listOf("rus", "eng")) {
            val f = File(dir, "$lang.traineddata")
            if (!f.exists() || f.length() == 0L) {
                ctx.assets.open("tessdata/$lang.traineddata").use { input ->
                    f.outputStream().use { input.copyTo(it) }
                }
            }
        }
        val t = TessBaseAPI()
        check(t.init(base.absolutePath, "rus+eng")) { "Не получилось запустить распознавание текста" }
        t.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO)
        api = t
        return t
    }

    /** Самые крупные строки последнего скрина: обычно это заголовок (название фильма, товара). */
    var headlines: List<String> = emptyList()
        private set

    private class Line(var text: String, val height: Int, val rect: android.graphics.Rect?)

    /** Строки из последнего распознавания: неуверенные слова (кракозябры) выкидываем, значки по краям строки тоже. */
    private fun collect(t: TessBaseAPI): List<Line> {
        val out = ArrayList<Line>()
        val it = t.resultIterator ?: return out
        val words = ArrayList<String>()
        var rect: android.graphics.Rect? = null
        fun flush() {
            while (words.isNotEmpty() && words.last().none(Char::isLetterOrDigit)) words.removeAt(words.size - 1)
            while (words.isNotEmpty() && words.first().none(Char::isLetterOrDigit)) words.removeAt(0)
            val line = words.joinToString(" ").trim()
            if (line.isNotEmpty()) out += Line(line, rect?.height() ?: 0, rect)
            words.clear()
        }
        it.begin()
        do {
            if (it.isAtBeginningOf(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE)) {
                flush()
                rect = runCatching { it.getBoundingRect(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE) }.getOrNull()
            }
            val w = it.getUTF8Text(TessBaseAPI.PageIteratorLevel.RIL_WORD)?.trim().orEmpty()
            val conf = it.confidence(TessBaseAPI.PageIteratorLevel.RIL_WORD)
            val need = if (w.any(Char::isDigit)) 45f else 60f
            if (w.isNotEmpty() && conf >= need) words += w
        } while (it.next(TessBaseAPI.PageIteratorLevel.RIL_WORD))
        flush()
        it.delete()
        return out
    }

    /**
     * Читаем скрин в несколько проходов (проверено на стенде из 42 скринов: слов прочитано 80% → 93%):
     * 1) обычное чтение;
     * 2) крупные строки (заголовки) читаем ещё раз, уменьшив до размера обычного текста: так OCR видит их лучше;
     * 3) светлые буквы на тёмном или цветном (кнопки, пузыри переписки, надписи поверх картинки);
     * 4) на тёмных экранах — крупные светлые слова витым шрифтом («Апостол»).
     */
    fun read(bitmap: Bitmap): String {
        val t = ensure()
        // Верхняя полоска — часы, значки сети и батареи. Её не читаем: там только мусор.
        val top = (bitmap.height * 0.045f).toInt()
        t.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO)
        t.setImage(bitmap)
        t.setRectangle(0, top, bitmap.width, bitmap.height - top)
        t.getUTF8Text() // само распознавание
        val found = collect(t)
        t.clear()
        val texty = found.filter { it.text.count(Char::isLetter) >= 3 }.map { it.height }.sorted()
        val median = if (texty.isEmpty()) 20 else texty[texty.size / 2]
        found.filter { it.height >= median * 1.5 && it.rect != null && cleanLine(it.text) && it.text.count(Char::isLetter) >= 2 }
            .sortedByDescending { it.height }.take(4)
            .forEach { l -> runCatching { reread(t, bitmap, l.rect!!) }.getOrNull()?.let { l.text = splitGlued(it, l.text) } }
        // все строки потом раскладываем сверху вниз: подпись под заголовком идёт сразу за ним
        val items = found.map { Triple(it.rect?.top ?: 0, it.text, it.height) }.toMutableList()
        val known = HashSet<String>()
        fun remember(l: String) = l.lowercase().split(' ').map { it.trim('.', ',', '!', '?', ':', ';', '«', '»', '"', '(', ')') }.filter { it.length >= 3 }.forEach { known += it }
        fun isNew(w: String) = known.none { k -> k.startsWith(w) || w.startsWith(k) }
        items.forEach { remember(it.second) }
        val dark = runCatching { isDark(bitmap) }.getOrDefault(false)
        runCatching { lightLines(t, bitmap, top) }.getOrDefault(emptyList()).forEach { (y, l, h) ->
            val ws = l.lowercase().split(' ').map { it.trim('.', ',', '!', '?', ':', ';', '«', '»', '"', '(', ')') }.filter { w -> w.count(Char::isLetter) >= 2 }
            val fresh = ws.filter { it.length >= 3 && isNew(it) }
            if (ws.isNotEmpty() && fresh.size >= maxOf(1, ws.size / 2)) { items += Triple(y, l, h); remember(l) }
        }
        if (dark && found.size < 30) {
            val cyr = items.sumOf { i -> i.second.count { it in 'а'..'я' || it in 'А'..'Я' } } > items.sumOf { i -> i.second.count { it in 'a'..'z' || it in 'A'..'Z' } }
            runCatching { brightTitles(t, bitmap, top, median) }.getOrDefault(emptyList()).forEach { b ->
                val l = b.words.joinToString(" ") { if (cyr) lookRussian(it) else it }
                // эту же надпись прошлые проходы могли прочитать с ошибкой («лее», «Волшебный ле»): такие строки заменяем
                val old = items.filter { (y, s, h) ->
                    h >= b.height * 0.6 && minOf(y + h, b.lineBottom) - maxOf(y, b.top) >= 0.5 * minOf(h, b.lineBottom - b.top) && s.split(' ').size <= b.words.size
                }
                val flat = { s: String -> s.lowercase().filter(Char::isLetterOrDigit) }
                if (old.none { flat(l) in flat(it.second) } && (old.isNotEmpty() || l.lowercase().split(' ').any(::isNew))) {
                    items.removeAll(old); items += Triple(b.top, l, b.height); remember(l)
                }
            }
        }
        // заголовки ищем в порядке проходов (иначе одна надпись из двух проходов склеится сама с собой),
        // а текст отдаём сверху вниз
        headlines = pickHeadlines(items.map { fixD(unmix(it.second)) }, items.map { it.third })
        items.sortBy { it.first }
        val lines = items.map { it.second }
        return clean(lines.joinToString("\n"))
    }

    /** Крупную строку уменьшаем до 64 точек в высоту и читаем как одну строку. */
    private fun reread(t: TessBaseAPI, bitmap: Bitmap, r: android.graphics.Rect): String? {
        val pad = (r.height() * 0.15f).toInt()
        val x0 = (r.left - pad).coerceAtLeast(0); val y0 = (r.top - pad).coerceAtLeast(0)
        val x1 = (r.right + pad).coerceAtMost(bitmap.width); val y1 = (r.bottom + pad).coerceAtMost(bitmap.height)
        if (x1 - x0 < 8 || y1 - y0 < 8) return null
        val box = Bitmap.createBitmap(bitmap, x0, y0, x1 - x0, y1 - y0)
        val k = 64f / box.height
        val small = Bitmap.createScaledBitmap(box, (box.width * k).toInt().coerceAtLeast(1), 64, true)
        if (box !== bitmap) box.recycle()
        val words = ArrayList<Pair<String, Float>>()
        try {
            t.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_LINE)
            t.setImage(small)
            t.getUTF8Text()
            val it = t.resultIterator
            if (it != null) {
                it.begin()
                do {
                    val w = it.getUTF8Text(TessBaseAPI.PageIteratorLevel.RIL_WORD)?.trim().orEmpty()
                    // значки («©», «®») по краям не в счёт
                    if (w.any(Char::isLetterOrDigit)) words += w to it.confidence(TessBaseAPI.PageIteratorLevel.RIL_WORD)
                } while (it.next(TessBaseAPI.PageIteratorLevel.RIL_WORD))
                it.delete()
            }
        } finally {
            t.clear()
            t.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO)
            small.recycle()
        }
        if (words.isEmpty() || words.minOf { it.second } < 60f || words.map { it.second }.average() < 75) return null
        val text = words.joinToString(" ") { it.first }
        return text.takeIf { it.count(Char::isLetter) >= 2 }
    }

    /** Светлые буквы там, где вокруг темно или цветно: чёрным по белому, и читаем вразброс. */
    private fun lightLines(t: TessBaseAPI, bitmap: Bitmap, top: Int): List<Triple<Int, String, Int>> {
        val w = bitmap.width; val h = bitmap.height
        val sw = (w / 8).coerceAtLeast(1); val sh = (h / 8).coerceAtLeast(1)
        val small = Bitmap.createScaledBitmap(bitmap, sw, sh, true)
        val sp = IntArray(sw * sh)
        small.getPixels(sp, 0, sw, 0, 0, sw, sh)
        if (small !== bitmap) small.recycle()
        val local = boxBlur(IntArray(sp.size) { lum(sp[it]) }, sw, sh, 3)
        val px = IntArray(w * h)
        bitmap.getPixels(px, 0, w, 0, 0, w, h)
        for (y in 0 until h) {
            val row = (y / 8).coerceAtMost(sh - 1) * sw
            for (x in 0 until w) {
                val i = y * w + x
                px[i] = if (lum(px[i]) > 165 && local[row + (x / 8).coerceAtMost(sw - 1)] < 150) 0xFF000000.toInt() else -1
            }
        }
        val mask = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
        try {
            t.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT)
            t.setImage(mask)
            t.setRectangle(0, top, w, h - top)
            t.getUTF8Text()
            return collect(t).map { Triple(it.rect?.top ?: 0, it.text, it.height) }
        } finally {
            t.clear()
            t.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO)
            mask.recycle()
        }
    }

    private fun boxBlur(src: IntArray, w: Int, h: Int, r: Int): IntArray {
        val tmp = IntArray(src.size); val out = IntArray(src.size)
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0; var n = 0
            for (k in -r..r) { val xx = x + k; if (xx in 0 until w) { s += src[y * w + xx]; n++ } }
            tmp[y * w + x] = s / n
        }
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0; var n = 0
            for (k in -r..r) { val yy = y + k; if (yy in 0 until h) { s += tmp[yy * w + x]; n++ } }
            out[y * w + x] = s / n
        }
        return out
    }

    /** Экран в основном тёмный (средняя яркость низкая). */
    private fun isDark(bitmap: Bitmap): Boolean {
        val small = Bitmap.createScaledBitmap(bitmap, 36, 80, true)
        val px = IntArray(36 * 80)
        small.getPixels(px, 0, 36, 0, 0, 36, 80)
        if (small !== bitmap) small.recycle()
        return px.map { lum(it) }.average() < 90
    }

    private fun lum(c: Int) = ((c shr 16 and 255) * 3 + (c shr 8 and 255) * 6 + (c and 255)) / 10

    /** Крупная светлая надпись: где стоит и что написано. */
    private class Bright(val words: MutableList<String>, var height: Int, val top: Int, var lineTop: Int, var lineBottom: Int, var right: Int)

    /**
     * Крупные уверенные светлые слова, сложенные в строки (заголовок в две строки — одна строка).
     * Картинку уменьшаем: огромные буквы («Волшебный лес») распознавание читает лучше, когда они размером с обычные.
     */
    private fun brightTitles(t: TessBaseAPI, bitmap: Bitmap, top: Int, median: Int): List<Bright> {
        val w = bitmap.width; val h = bitmap.height
        val k = 0.35f
        val px = IntArray(w * h)
        bitmap.getPixels(px, 0, w, 0, 0, w, h)
        for (i in px.indices) px[i] = if (lum(px[i]) > 190) 0xFF000000.toInt() else -1
        val full = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
        val bw = Bitmap.createScaledBitmap(full, (w * k).toInt(), (h * k).toInt(), true)
        full.recycle()
        val out = ArrayList<Bright>()
        try {
            t.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT)
            t.setImage(bw)
            val y0 = (top * k).toInt()
            t.setRectangle(0, y0, bw.width, bw.height - y0)
            t.getUTF8Text()
            val it = t.resultIterator
            if (it != null) {
                it.begin()
                do {
                    val word = it.getUTF8Text(TessBaseAPI.PageIteratorLevel.RIL_WORD)?.trim().orEmpty().trim { !it.isLetter() }
                    val conf = it.confidence(TessBaseAPI.PageIteratorLevel.RIL_WORD)
                    val r = runCatching { it.getBoundingRect(TessBaseAPI.PageIteratorLevel.RIL_WORD) }.getOrNull() ?: continue
                    val x0 = (r.left / k).toInt(); val x1 = (r.right / k).toInt()
                    val a = (r.top / k).toInt(); val b = (r.bottom / k).toInt()
                    val g = out.lastOrNull()
                    val sameLine = g != null && a < g.lineBottom && b > g.lineTop
                    if (brightWordOk(word, conf, b - a, median)) {
                        when {
                            sameLine -> { g!!.words += word; g.lineTop = minOf(g.lineTop, a); g.lineBottom = maxOf(g.lineBottom, b); g.right = x1 }
                            g != null && kotlin.math.abs(g.height - (b - a)) <= (b - a) * 0.35 && a - g.lineTop < (b - a) * 2.2 -> { g.words += word; g.lineTop = a; g.lineBottom = b; g.right = x1 }
                            else -> out += Bright(mutableListOf(word), b - a, a, a, b, x1)
                        }
                    } else if (sameLine && x0 > g!!.right - 5 && brightTailOk(word, conf, b - a, median)) {
                        g.words += word; g.right = x1
                    }
                } while (it.next(TessBaseAPI.PageIteratorLevel.RIL_WORD))
                it.delete()
            }
        } finally {
            t.clear()
            t.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO)
            bw.recycle()
        }
        return out
    }

    override fun close() {
        api?.recycle()
        api = null
    }

    companion object {
        fun clean(raw: String): String = raw.lines()
            .map { it.trim() }
            .filter { line -> line.count { it.isLetterOrDigit() } >= 2 && !isGarbage(line) }
            .joinToString("\n") { fixD(unmix(it)) }

        private const val mixLat = "ABCEHKMOPTXYUaceopxyub"
        private const val mixCyr = "АВСЕНКМОРТХУИасеорхуиь"

        /** «ОТВЕТUTb» → «ОТВЕТИТЬ»: в русское слово попали похожие латинские буквы. */
        fun unmix(line: String): String = word.replace(line) { m ->
            val w = m.value
            val lat = w.count { it in 'a'..'z' || it in 'A'..'Z' }
            if (lat == 0 || lat * 2 > w.length || w.length < 4 || w.any { (it in 'a'..'z' || it in 'A'..'Z') && it !in mixLat }) w
            else w.map { c -> mixLat.indexOf(c).let { i -> if (i >= 0) mixCyr[i] else c } }.joinToString("")
                .let { r -> if (r.count(Char::isUpperCase) * 2 > r.length) r.uppercase() else r }
        }

        /**
         * В округлых шрифтах «д» читается как «о»: «Когоа», «С онём рождения». Правим только частые слова,
         * которые с «о» на месте «д» ничего не значат («для» нельзя: есть имя Оля).
         */
        private val dWords = ("когда тогда всегда иногда никогда день дня днём днем дней сегодня где везде года году годы один одна одно " +
            "дело дела делать сделать дома дом друг друга друзья друзей другой другие другое надо буду будет будут будем деньги денег " +
            "дата даты добавить удалить найди выбери сюда туда вода воды еда еды рождения ждать жду подарок подарки ещё идея идеи неделя неделю неделе")
            .split(' ').filter { 'д' in it }.associateBy { it.replace('д', 'о') }
        private val word = Regex("\\p{L}+")

        fun fixD(line: String): String = word.replace(line) { m ->
            val w = m.value
            val right = dWords[w.lowercase()] ?: return@replace w
            when {
                w.length > 1 && w.all(Char::isUpperCase) -> right.uppercase()
                w[0].isUpperCase() -> right.replaceFirstChar(Char::uppercase)
                else -> right
            }
        }

        /** Слово со второго прохода годится в заголовок: уверенное, из букв и намного крупнее текста. */
        fun brightWordOk(word: String, conf: Float, height: Int, median: Int): Boolean =
            word.length >= 4 && word.all { it.isLetter() || it == '-' } && conf >= 70f && height >= median * 2.5 &&
                !isGarbage(word)

        /** Продолжение крупной надписи на той же строке: короткое слово («лес») тоже берём. */
        fun brightTailOk(word: String, conf: Float, height: Int, median: Int): Boolean =
            word.length >= 2 && word.all { it.isLetter() || it == '-' } && conf >= 70f && height >= median * 1.6

        /** «XAOCA» латинскими двойниками на русском экране — это «ХАОСА». */
        fun lookRussian(w: String): String =
            if (w.isNotEmpty() && w.all { it in lookLat }) w.map { lookCyr[lookLat.indexOf(it)] }.joinToString("") else w

        private const val lookLat = "ABCEHKMOPTXYaceopxy"
        private const val lookCyr = "АВСЕНКМОРТХУасеорху"

        /**
         * Уменьшенная строка иногда читается слитно: «Накрючке». Если в первом прочтении было короткое
         * отдельное слово («Ha»), это подсказка, где пробел: «На крючке».
         */
        fun splitGlued(alt: String, orig: String): String {
            val hints = orig.split(Regex("\\s+")).filter { w -> w.isNotEmpty() && w.all(Char::isLetter) && w.length <= 3 }
                .map { w -> w.map { c -> lookLat.indexOf(c).let { i -> if (i >= 0) lookCyr[i] else c } }.joinToString("").lowercase() }
            return alt.split(' ').joinToString(" ") { w ->
                val lw = w.lowercase()
                val h = hints.firstOrNull { lw.startsWith(it) && lw.length >= it.length + 3 }
                if (h != null) w.substring(0, h.length) + " " + w.substring(h.length) else w
            }
        }

        /** В строке нет значков интерфейса, которые OCR читает как «{ } _ > ©». */
        fun cleanLine(l: String) = l.none { it in "{}[]<>|_=©®@#" }

        /** Строки заметно крупнее обычного текста, от самой крупной. */
        fun pickHeadlines(lines: List<String>, heights: List<Int>): List<String> {
            if (lines.size != heights.size || lines.isEmpty()) return emptyList()
            // средний размер считаем только по настоящему тексту: значки и обрывки («= Qa ®») крупные и сбивают его
            val texty = lines.indices.filter { lines[it].count(Char::isLetter) >= 3 && !isGarbage(lines[it]) }.map { heights[it] }.sorted()
            val median = (if (texty.isNotEmpty()) texty[texty.size / 2] else heights.sorted()[heights.size / 2]).coerceAtLeast(1)
            fun big(i: Int) = heights[i] >= median * 1.3 && lines[i].count(Char::isLetter) >= 2 && !isGarbage(lines[i]) && cleanLine(lines[i])
            // Крупный заголовок в две строки («ПОСТУПЬ / ХАОСА», «Волшебный / лес») склеиваем
            val merged = ArrayList<Pair<String, Int>>()
            var i = 0
            while (i < lines.size) {
                if (!big(i)) { i++; continue }
                var text = lines[i].trim()
                var h = heights[i]
                var j = i + 1
                while (j < lines.size && big(j) && kotlin.math.abs(heights[j] - h) <= h * 0.25 && j - i < 3) {
                    text += " " + lines[j].trim(); h = maxOf(h, heights[j]); j++
                }
                merged += text to h
                i = j
            }
            return merged.filter { it.first.count(Char::isLetter) >= 3 }
                .sortedByDescending { it.second }
                .take(4)
                .map { it.first }
        }

        private val vowels = "аеёиоуыэюяaeiouy"

        /** «B So (J $ atl atl Ys ZS» — набор обрывков без нормальных слов. */
        fun isGarbage(line: String): Boolean {
            val tokens = line.split(Regex("\\s+")).filter { it.isNotBlank() }
            if (tokens.isEmpty()) return true
            if (line.count { it.isDigit() } >= 4) return false // номера, телефоны
            if (line.any { it.isDigit() } && line.none { it.isLetter() }) return false // суммы вроде 0.92
            if (com.vladislavvest.crowbox.ai.ScreenParts.volumeOf(line) != null) return false // «237 мл»
            val wordLike = tokens.count { tok ->
                val letters = tok.filter { it.isLetter() }
                letters.length >= 3 && letters.length >= tok.length * 0.7 &&
                    letters.any { it.lowercaseChar() in vowels } &&
                    !(letters.any { it in 'a'..'z' || it in 'A'..'Z' } && letters.any { it in 'а'..'я' || it in 'А'..'Я' })
            }
            val shortJunk = tokens.count { tok -> tok.length <= 2 || tok.none { it.isLetterOrDigit() } }
            return wordLike == 0 || (tokens.size >= 4 && shortJunk * 2 > tokens.size && wordLike * 3 < tokens.size)
        }
    }
}
