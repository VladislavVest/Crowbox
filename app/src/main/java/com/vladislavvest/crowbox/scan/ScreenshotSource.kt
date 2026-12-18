package com.vladislavvest.crowbox.scan

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore

data class Shot(val id: Long, val uri: Uri, val dateAddedSec: Long, val name: String)

object ScreenshotSource {

    /** Скриншоты новее [sinceSec], от старых к новым. */
    fun newShots(ctx: Context, sinceSec: Long): List<Shot> {
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.DISPLAY_NAME,
        )
        val pathColumn =
            if (Build.VERSION.SDK_INT >= 29) MediaStore.Images.Media.RELATIVE_PATH
            else @Suppress("DEPRECATION") MediaStore.Images.Media.DATA
        val selection = "${MediaStore.Images.Media.DATE_ADDED} > ? AND " +
            "($pathColumn LIKE ? OR $pathColumn LIKE ? OR ${MediaStore.Images.Media.DISPLAY_NAME} LIKE ?)"
        val args = arrayOf(sinceSec.toString(), "%Screenshot%", "%Скриншот%", "Screenshot%")
        val out = ArrayList<Shot>()
        ctx.contentResolver.query(
            collection, projection, selection, args,
            "${MediaStore.Images.Media.DATE_ADDED} ASC"
        )?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val dateCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                out += Shot(
                    id = id,
                    uri = ContentUris.withAppendedId(collection, id),
                    dateAddedSec = c.getLong(dateCol),
                    name = c.getString(nameCol) ?: "",
                )
            }
        }
        return out
    }

    /** Картинка, уменьшенная так, чтобы ширина была не больше [maxWidth]. */
    fun loadBitmap(ctx: Context, uri: Uri, maxWidth: Int = 1080): Bitmap {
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
}
