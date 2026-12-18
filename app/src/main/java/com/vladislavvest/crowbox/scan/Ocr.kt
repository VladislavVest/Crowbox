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
        t.setImage(bitmap)
        val text = t.getUTF8Text() ?: ""
        t.clear()
        return clean(text)
    }

    override fun close() {
        api?.recycle()
        api = null
    }

    companion object {
        fun clean(raw: String): String = raw.lines()
            .map { it.trim() }
            .filter { line -> line.count { it.isLetterOrDigit() } >= 2 }
            .joinToString("\n")
    }
}
