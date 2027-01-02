package com.vladislavvest.crowbox.scan

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat

data class Shot(
    val id: Long,
    val uri: Uri,
    val dateAddedSec: Long,
    val name: String,
    val bucket: String,
    val path: String,
)

data class Bucket(val name: String, val count: Int, val looksLikeScreens: Boolean)

enum class Access { FULL, PARTIAL, NONE }

object ScreenshotSource {

    private val SCREEN_WORDS = listOf("screenshot", "screen shot", "скриншот", "снимки экрана", "снимок экрана", "screencapture", "screen_capture")

    fun access(ctx: Context): Access {
        fun has(p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED
        return when {
            Build.VERSION.SDK_INT >= 33 && has(Manifest.permission.READ_MEDIA_IMAGES) -> Access.FULL
            Build.VERSION.SDK_INT >= 34 && has(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> Access.PARTIAL
            Build.VERSION.SDK_INT < 33 && has(Manifest.permission.READ_EXTERNAL_STORAGE) -> Access.FULL
            else -> Access.NONE
        }
    }

    fun looksLikeScreenshot(name: String, bucket: String, path: String): Boolean {
        val s = "$path/$bucket/$name".lowercase()
        return SCREEN_WORDS.any { it in s }
    }

    /** Все картинки новее [sinceSec], от старых к новым. */
    fun images(ctx: Context, sinceSec: Long): List<Shot> {
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val pathColumn =
            if (Build.VERSION.SDK_INT >= 29) MediaStore.Images.Media.RELATIVE_PATH
            else @Suppress("DEPRECATION") MediaStore.Images.Media.DATA
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.DATE_MODIFIED,
            MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
            pathColumn,
        )
        val out = ArrayList<Shot>()
        // Без фильтра по дате в запросе: на некоторых телефонах (например, Xiaomi)
        // даты у скриншотов записаны странно, поэтому разбираемся с ними сами.
        ctx.contentResolver.query(collection, projection, null, null, null)?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val dateCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
            val modCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_MODIFIED)
            val takenCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
            val bucketCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            val pathCol = c.getColumnIndexOrThrow(pathColumn)
            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val time = listOf(c.getLong(dateCol), c.getLong(modCol), c.getLong(takenCol))
                    .map { if (it > 100_000_000_000L) it / 1000 else it } // миллисекунды -> секунды
                    .maxOrNull() ?: 0L
                if (time <= sinceSec) continue
                out += Shot(
                    id = id,
                    uri = ContentUris.withAppendedId(collection, id),
                    dateAddedSec = time,
                    name = c.getString(nameCol) ?: "",
                    bucket = c.getString(bucketCol) ?: "",
                    path = c.getString(pathCol) ?: "",
                )
            }
        }
        out.sortBy { it.dateAddedSec }
        return out
    }

    /** Скриншоты новее [sinceSec]: из выбранных папок или найденные по названию. */
    fun newShots(ctx: Context, sinceSec: Long, chosenBuckets: Set<String>): Pair<List<Shot>, List<Shot>> {
        val all = images(ctx, sinceSec)
        val shots = if (chosenBuckets.isNotEmpty()) all.filter { it.bucket in chosenBuckets }
        else all.filter { looksLikeScreenshot(it.name, it.bucket, it.path) }
        return shots to all
    }

    /** Все папки с картинками на телефоне. */
    fun buckets(ctx: Context): List<Bucket> =
        images(ctx, 0).groupBy { it.bucket.ifBlank { "Без папки" } }
            .map { (name, list) ->
                Bucket(name, list.size, list.any { looksLikeScreenshot(it.name, it.bucket, it.path) })
            }
            .sortedWith(compareByDescending<Bucket> { it.looksLikeScreens }.thenByDescending { it.count })

    /** Картинка, уменьшенная так, чтобы ширина была не больше [maxWidth]. */
    fun loadBitmap(ctx: Context, uri: Uri, maxWidth: Int = 1080): Bitmap {
        if (android.os.Build.VERSION.SDK_INT < 28) return loadBitmapOld(ctx, uri, maxWidth)
        val src = ImageDecoder.createSource(ctx.contentResolver, uri)
        return ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val w = info.size.width
            if (w > maxWidth) {
                val scale = maxWidth.toFloat() / w
                decoder.setTargetSize(maxWidth, (info.size.height * scale).toInt())
            }
        }.let { if (it.config != Bitmap.Config.ARGB_8888) it.copy(Bitmap.Config.ARGB_8888, false) else it }
    }

    /** Android 8: ImageDecoder появился только в Android 9. */
    private fun loadBitmapOld(ctx: Context, uri: Uri, maxWidth: Int): Bitmap {
        fun <T> open(read: (java.io.InputStream) -> T): T =
            (ctx.contentResolver.openInputStream(uri) ?: throw java.io.IOException("no picture: $uri")).use(read)
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open { BitmapFactory.decodeStream(it, null, size) }
        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inSampleSize = 1
            // грубо уменьшаем при чтении, чтобы большая фотография не заняла всю память
            while (size.outWidth / (inSampleSize * 2) >= maxWidth) inSampleSize *= 2
        }
        val raw = open { BitmapFactory.decodeStream(it, null, opts) } ?: throw java.io.IOException("can't read picture: $uri")
        // фотографию с камеры телефон хранит повёрнутой, ImageDecoder поворачивает её сам
        val turn = runCatching {
            when (open { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }.getOrDefault(0f)
        val scale = (maxWidth.toFloat() / if (turn % 180f == 0f) raw.width else raw.height).coerceAtMost(1f)
        if (scale == 1f && turn == 0f) return raw
        return Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postScale(scale, scale); postRotate(turn) }, true)
    }
}
