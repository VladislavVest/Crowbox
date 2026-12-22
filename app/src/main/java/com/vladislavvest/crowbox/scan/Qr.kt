package com.vladislavvest.crowbox.scan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader

/** QR-код на скрине: читаем прямо на телефоне, без интернета. */
object Qr {
    private val hints = mapOf(
        DecodeHintType.TRY_HARDER to true,
        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
    )

    /** Текст из QR-кода (адрес, Wi‑Fi, просто текст) или null, если кода нет. */
    fun read(ctx: Context, uri: String): String? = runCatching {
        val bmp = load(ctx, Uri.parse(uri)) ?: return null
        decode(bmp)
    }.getOrNull()

    fun decode(bmp: Bitmap): String? {
        val w = bmp.width; val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        val src = RGBLuminanceSource(w, h, px)
        for (bin in listOf(HybridBinarizer(src), GlobalHistogramBinarizer(src))) {
            val text = runCatching { QRCodeReader().decode(BinaryBitmap(bin), hints).text }.getOrNull()
            if (!text.isNullOrBlank()) return text.trim()
        }
        return null
    }

    /** Картинка не больше ~1600 px по длинной стороне: так быстро и памяти мало. */
    private fun load(ctx: Context, uri: Uri): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1600) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    }

    /** Это ссылка, которую можно открыть в браузере. */
    fun isLink(text: String) = Regex("^(https?://|www\\.)", RegexOption.IGNORE_CASE).containsMatchIn(text.trim())
}
