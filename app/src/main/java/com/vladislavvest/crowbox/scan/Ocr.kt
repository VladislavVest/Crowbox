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

    fun read(bitmap: Bitmap): String {
        val t = ensure()
        // Верхняя полоска — часы, значки сети и батареи. Её не читаем: там только мусор.
        val top = (bitmap.height * 0.045f).toInt()
        t.setImage(bitmap)
        t.setRectangle(0, top, bitmap.width, bitmap.height - top)
        t.getUTF8Text() // само распознавание
        val lines = ArrayList<String>()
        val heights = ArrayList<Int>()
        val it = t.resultIterator
        if (it != null) {
            // Идём по словам: неуверенно прочитанные слова (кракозябры) выкидываем,
            // а строку собираем из оставшихся
            val words = ArrayList<String>()
            var height = 0
            fun flush() {
                val line = words.joinToString(" ").trim()
                if (line.isNotEmpty()) { lines += line; heights += height }
                words.clear()
            }
            it.begin()
            do {
                if (it.isAtBeginningOf(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE)) {
                    flush()
                    height = runCatching { it.getBoundingRect(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE).height() }.getOrDefault(0)
                }
                val w = it.getUTF8Text(TessBaseAPI.PageIteratorLevel.RIL_WORD)?.trim().orEmpty()
                val conf = it.confidence(TessBaseAPI.PageIteratorLevel.RIL_WORD)
                val need = if (w.any(Char::isDigit)) 45f else 60f
                if (w.isNotEmpty() && conf >= need) words += w
            } while (it.next(TessBaseAPI.PageIteratorLevel.RIL_WORD))
            flush()
            it.delete()
        }
        t.clear()
        // Тёмный постер или кадр из видео: крупная светлая надпись витым шрифтом («Апостол»)
        // часто не читается с первого раза. Читаем ещё раз только светлые буквы.
        val extra = runCatching { if (lines.size < 30 && isDark(bitmap)) brightTitles(t, bitmap, top, heights, lines) else emptyList() }.getOrDefault(emptyList())
        headlines = extra + pickHeadlines(lines, heights).filterNot { h -> extra.any { h.equals(it, true) } }
        return clean((extra + lines).joinToString("\n"))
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

    /** Второй проход по светлым буквам: крупные уверенные слова, которых нет в обычном тексте. */
    private fun brightTitles(t: TessBaseAPI, bitmap: Bitmap, top: Int, heights: List<Int>, lines: List<String>): List<String> {
        val w = bitmap.width; val h = bitmap.height
        val px = IntArray(w * h)
        bitmap.getPixels(px, 0, w, 0, 0, w, h)
        for (i in px.indices) px[i] = if (lum(px[i]) > 170) 0xFF000000.toInt() else -1
        val bw = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
        val known = lines.joinToString(" ").lowercase()
        val median = heights.filter { it > 0 }.sorted().let { if (it.isEmpty()) 20 else it[it.size / 2] }
        val found = ArrayList<Pair<String, Int>>()
        try {
            t.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT)
            t.setImage(bw)
            t.setRectangle(0, top, w, h - top)
            t.getUTF8Text()
            val it = t.resultIterator
            if (it != null) {
                it.begin()
                do {
                    val word = it.getUTF8Text(TessBaseAPI.PageIteratorLevel.RIL_WORD)?.trim().orEmpty().trim { !it.isLetter() }
                    val conf = it.confidence(TessBaseAPI.PageIteratorLevel.RIL_WORD)
                    val wh = runCatching { it.getBoundingRect(TessBaseAPI.PageIteratorLevel.RIL_WORD).height() }.getOrDefault(0)
                    if (brightWordOk(word, conf, wh, median) && word.lowercase() !in known) found += word to wh
                } while (it.next(TessBaseAPI.PageIteratorLevel.RIL_WORD))
                it.delete()
            }
        } finally {
            t.clear()
            t.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO)
            bw.recycle()
        }
        return found.sortedByDescending { it.second }.map { it.first }.distinct().take(2)
    }

    override fun close() {
        api?.recycle()
        api = null
    }

    companion object {
        fun clean(raw: String): String = raw.lines()
            .map { it.trim() }
            .filter { line -> line.count { it.isLetterOrDigit() } >= 2 && !isGarbage(line) }
            .joinToString("\n")

        /** Слово со второго прохода годится в заголовок: уверенное, из букв и намного крупнее текста. */
        fun brightWordOk(word: String, conf: Float, height: Int, median: Int): Boolean =
            word.length >= 4 && word.all { it.isLetter() || it == '-' } && conf >= 70f && height >= median * 2.5 &&
                !isGarbage(word)

        /** Строки заметно крупнее обычного текста, от самой крупной. */
        fun pickHeadlines(lines: List<String>, heights: List<Int>): List<String> {
            if (lines.size != heights.size || lines.isEmpty()) return emptyList()
            val median = heights.sorted()[heights.size / 2].coerceAtLeast(1)
            fun big(i: Int) = heights[i] >= median * 1.3 && lines[i].count(Char::isLetter) >= 2 && !isGarbage(lines[i])
            // Крупный заголовок в две строки («ПОСТУПЬ / ХАОСА», «Волшебный / лес») склеиваем
            val merged = ArrayList<Pair<String, Int>>()
            var i = 0
            while (i < lines.size) {
                if (!big(i)) { i++; continue }
                var text = lines[i].trim()
                var h = heights[i]
                var j = i + 1
                while (j < lines.size && big(j) && kotlin.math.abs(heights[j] - h) <= h * 0.3 && j - i < 3) {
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
