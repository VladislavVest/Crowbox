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

    fun read(bitmap: Bitmap): String {
        val t = ensure()
        // Верхняя полоска — часы, значки сети и батареи. Её не читаем: там только мусор.
        val top = (bitmap.height * 0.045f).toInt()
        t.setImage(bitmap)
        t.setRectangle(0, top, bitmap.width, bitmap.height - top)
        t.getUTF8Text() // само распознавание
        val lines = ArrayList<String>()
        val it = t.resultIterator
        if (it != null) {
            // Идём по словам: неуверенно прочитанные слова (кракозябры) выкидываем,
            // а строку собираем из оставшихся
            val words = ArrayList<String>()
            fun flush() {
                val line = words.joinToString(" ").trim()
                if (line.isNotEmpty()) lines += line
                words.clear()
            }
            it.begin()
            do {
                if (it.isAtBeginningOf(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE)) flush()
                val w = it.getUTF8Text(TessBaseAPI.PageIteratorLevel.RIL_WORD)?.trim().orEmpty()
                val conf = it.confidence(TessBaseAPI.PageIteratorLevel.RIL_WORD)
                val need = if (w.any(Char::isDigit)) 45f else 60f
                if (w.isNotEmpty() && conf >= need) words += w
            } while (it.next(TessBaseAPI.PageIteratorLevel.RIL_WORD))
            flush()
            it.delete()
        }
        t.clear()
        return clean(lines.joinToString("\n"))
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
