package com.vladislavvest.crowbox.scan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File

/** Присланный документ: текст, число страниц (у PDF) и картинка первой страницы. */
class DocReader(private val ctx: Context) {
    class Result(val kind: DocText.Kind, val text: String, val pages: Int, val preview: File?)

    /** [previewTo] — куда положить картинку первой страницы PDF. */
    fun read(f: File, previewTo: File): Result {
        val kind = DocText.kind(f)
        if (kind != DocText.Kind.PDF) return Result(kind, DocText.read(f, kind), 0, null)
        val (typed, pages) = pdfText(f)
        val preview = runCatching { savePreview(f, previewTo) }.getOrNull()
        // скан или шрифт без букв внутри: читаем страницы глазами, как скриншот
        val text = if (readable(typed)) typed else runCatching { ocr(f, 1600) }.getOrDefault("")
            // слабому телефону могло не хватить памяти: ещё раз, помельче
            .ifBlank { runCatching { ocr(f, 1100) }.getOrDefault("") }.ifBlank { typed }
        return Result(kind, DocText.tidy(text), pages, preview)
    }

    private fun pdfText(f: File): Pair<String, Int> {
        PDFBoxResourceLoader.init(ctx)
        try {
            PDDocument.load(f, MemoryUsageSetting.setupTempFileOnly().setTempDir(ctx.cacheDir)).use { d ->
                val s = PDFTextStripper().apply { sortByPosition = true; startPage = 1; endPage = MAX_PAGES }
                return runCatching { s.getText(d) }.getOrDefault("") to d.numberOfPages
            }
        } catch (e: InvalidPasswordException) {
            throw DocText.Unsupported(DocText.Reason.PASSWORD)
        }
    }

    private fun savePreview(f: File, to: File): File? = pages(f, 1, 1080) { bmp ->
        to.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        to
    }.firstOrNull()

    private fun ocr(f: File, width: Int): String {
        val o = Ocr(ctx)
        return try { pages(f, OCR_PAGES, width) { o.read(it) }.joinToString("\n") } finally { runCatching { o.close() } }
    }

    /** Рисуем первые [count] страниц шириной [width] и отдаём по одной. */
    private fun <T> pages(f: File, count: Int, width: Int, use: (Bitmap) -> T): List<T> =
        ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { r ->
                (0 until minOf(count, r.pageCount)).map { i ->
                    val bmp = r.openPage(i).use { p ->
                        val h = (width.toLong() * p.height / p.width.coerceAtLeast(1)).toInt().coerceIn(1, width * 2)
                        Bitmap.createBitmap(width, h, Bitmap.Config.ARGB_8888).also {
                            it.eraseColor(Color.WHITE)
                            p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        }
                    }
                    try { use(bmp) } finally { bmp.recycle() }
                }
            }
        }

    companion object {
        private const val MAX_PAGES = 30
        private const val OCR_PAGES = 3

        /** Текст внутри PDF настоящий: букв хватает и это не квадратики вместо букв. */
        fun readable(t: String): Boolean {
            val visible = t.filterNot(Char::isWhitespace)
            if (visible.count(Char::isLetter) < 20) return false
            val good = visible.count { it in 'а'..'я' || it in 'А'..'Я' || it == 'ё' || it == 'Ё' || it.code in 0x21..0x7E || it in "«»—–№₽€•…“”„’°·§×" }
            return good * 10 >= visible.length * 8
        }
    }
}
