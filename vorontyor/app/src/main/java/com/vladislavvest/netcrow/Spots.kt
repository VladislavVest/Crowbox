package com.vladislavvest.netcrow

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin

/**
 * Гриб, ёлка, цветок или скворечник на рисованном фоне. По нажатию этот кусочек самого фона мягко гнётся сеткой, края стоят на месте,
 * поэтому ничего не двоится и не просвечивает. Все числа в точках картинки фона.
 */
class Spot(private val kind: Kind, private val left: Float, private val top: Float, private val right: Float, private val base: Float, val guest: Guest? = null, val doorX: Float = 0f, val doorY: Float = 0f) {
    /** Гриб пружинит, ёлка и цветы гнутся от земли, скворечник и ягоды качаются на весу. */
    enum class Kind { MUSHROOM, GROWS, HANGS }
    enum class Guest { BIRD, BEE }

    private val high = base - top
    private val wide = right - left
    val midX = (left + right) / 2
    /** Кусок фона с запасом вокруг, в этом запасе изгиб сходит на нет. */
    private val area = RectF(
        (left - wide * .45f).coerceAtLeast(0f), top - high * if (kind == Kind.HANGS) .02f else .3f, (right + wide * .45f).coerceAtMost(941f), (base + high * if (kind == Kind.HANGS) .3f else .08f).coerceAtMost(1672f),
    ).let { RectF(floor(it.left), floor(it.top), floor(it.right), floor(it.bottom)) }
    private var piece: Bitmap? = null
    private val mesh = FloatArray((N + 1) * (N + 1) * 2)
    var start = -100f

    fun hit(x: Float, y: Float, slack: Float) = x > left - slack && x < right + slack && y > top - slack && y < base + slack
    fun busy(t: Float) = t - start in 0f..if (guest != null) VISIT else LONG
    /** Точка на шляпке или на ветках, откуда сыплется. */
    fun from(a: Float, b: Float): Pair<Float, Float> =
        if (kind == Kind.GROWS) (.12f + .8f * b).let { h -> midX + (a - .5f) * wide * h to top + high * h } else midX + (a - .5f) * wide * .9f to top + high * (.12f + .3f * abs(a - .5f))
    val ground get() = base
    val size get() = wide

    /** На сколько сдвинута точка фона через age секунд после нажатия. */
    fun shift(x: Float, y: Float, age: Float, out: FloatArray) {
        val h = if (kind == Kind.HANGS) (y - top) / high else (base - y) / high
        val side = if (x < midX) (x - area.left) / (left - area.left).coerceAtLeast(1f) else (area.right - x) / (area.right - right).coerceAtLeast(1f)
        val up = if (kind == Kind.HANGS) { if (y > base) (area.bottom - y) / (area.bottom - base).coerceAtLeast(1f) else 1f } else if (y < top) (y - area.top) / (top - area.top) else 1f
        val w = ease(side) * ease(up)
        out[0] = 0f; out[1] = 0f
        if (h <= 0 || age < 0 || age > LONG) return
        // последняя треть секунды доводит ровно до нуля
        val fade = exp(-2.6f * age) * ease((LONG - age) / .35f)
        if (kind == Kind.GROWS) out[0] = w * .085f * high * h.coerceAtMost(1f).pow(1.4f) * sin(age * 13f) * fade
        else if (kind == Kind.HANGS) out[0] = w * .1f * high * h.coerceAtMost(1f) * sin(age * 11f) * fade
        else {
            val s = sin(age * 15f) * fade * .24f
            out[1] = w * s * high * h.coerceAtMost(1f)
            out[0] = w * s * .7f * (x - midX) * h.coerceAtMost(1f)
        }
    }

    fun draw(c: Canvas, back: Bitmap, t: Float, p: Paint) {
        if (t - start !in 0f..LONG) return
        val b = piece ?: Bitmap.createBitmap(back, area.left.toInt(), area.top.toInt(), area.width().toInt(), area.height().toInt()).also { piece = it }
        val o = FloatArray(2)
        var i = 0
        for (r in 0..N) for (k in 0..N) {
            val x = area.left + area.width() * k / N; val y = area.top + area.height() * r / N
            shift(x, y, t - start, o)
            mesh[i++] = x + o[0]; mesh[i++] = y + o[1]
        }
        c.drawBitmapMesh(b, N, N, mesh, 0, null, 0, p)
    }

    companion object {
        const val N = 14
        const val LONG = 1.8f
        const val VISIT = 3.6f
        private fun ease(v: Float) = v.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
        val FOREST get() = listOf(
            Spot(Kind.MUSHROOM, 86f, 1488f, 206f, 1594f), Spot(Kind.MUSHROOM, 180f, 1546f, 235f, 1600f),
            Spot(Kind.MUSHROOM, 801f, 1506f, 889f, 1594f), Spot(Kind.MUSHROOM, 775f, 1556f, 822f, 1603f),
        )
        val SPRING get() = listOf(
            Spot(Kind.HANGS, 22f, 180f, 202f, 368f, Guest.BIRD, 136f, 267f),
            Spot(Kind.GROWS, 20f, 1340f, 228f, 1560f), Spot(Kind.GROWS, 760f, 1235f, 905f, 1460f),
        )
        val SUMMER get() = listOf(
            Spot(Kind.GROWS, 24f, 1325f, 199f, 1650f, Guest.BEE, 125f, 1495f), Spot(Kind.HANGS, 246f, 1405f, 324f, 1565f),
            Spot(Kind.GROWS, 727f, 1215f, 905f, 1560f, Guest.BEE, 774f, 1332f), Spot(Kind.HANGS, 709f, 1450f, 799f, 1530f),
        )
        val WINTER get() = listOf(Spot(Kind.GROWS, 12f, 1282f, 228f, 1522f), Spot(Kind.GROWS, 785f, 1409f, 908f, 1532f))
    }
}
