package com.vladislavvest.crowbox.ui

import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/** В настройках телефона выключены анимации: ничего не двигаем. */
@Composable
fun rememberStill(): Boolean {
    val ctx = LocalContext.current
    return remember { runCatching { android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }.getOrDefault(1f) == 0f }
}

/** Секунды с открытия экрана. Идут, только пока приложение на экране. */
@Composable
fun rememberClock(): State<Float> {
    val time = remember { mutableFloatStateOf(0f) }
    val still = rememberStill()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(still) {
        if (still) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = withFrameNanos { it }
            while (true) withFrameNanos { time.floatValue += ((it - last) / 1e9f).coerceIn(0f, 0.1f); last = it }
        }
    }
    return time
}

/** Как сейчас отклонились помпон и концы шарфа, примерно -1..1. Их качает ветер и сам ворон, когда идёт или встряхивается. */
class Sway {
    var hat by mutableFloatStateOf(0f)
    var scarf by mutableFloatStateOf(0f)
    /** Бахрома отстаёт от верха шарфа, поэтому он изгибается волной. */
    var fringe by mutableFloatStateOf(0f)
    private var hatV = 0f
    private var scarfV = 0f
    private var fringeV = 0f

    /** [push] — куда ворона несёт относительно клюва (-1..1), [flying] — летит. */
    fun step(t: Float, dt: Float, push: Float, flying: Boolean) {
        // ветер то стихает, то налетает
        val gust = 0.45f + 0.55f * (0.5f + 0.5f * sin(t * 0.55f)) * (0.6f + 0.4f * sin(t * 0.23f + 1f))
        val wind = gust * (0.6f * sin(t * 1.7f) + 0.3f * sin(t * 2.9f + 1f) + 0.2f * sin(t * 4.3f + 2f))
        val toHat = if (flying) 0.5f + 0.6f * sin(t * 17f) else wind - push
        val toScarf = 0.6f * wind + 0.4f * sin(t * 2.2f + 0.7f) * gust - push
        // мелкими шагами: на медленном телефоне кадр длинный, и пружина иначе разболталась бы
        val n = (dt / 0.008f).toInt() + 1
        val h = dt / n
        repeat(n) {
            hatV += ((toHat - hat) * (if (flying) 400f else 60f) - hatV * 6f) * h; hat += hatV * h
            scarfV += ((toScarf - scarf) * 45f - scarfV * 5f) * h; scarf += scarfV * h
            fringeV += ((scarf - fringe) * 70f - fringeV * 6f) * h; fringe += fringeV * h
        }
        hat = hat.coerceIn(-1.3f, 1.3f); scarf = scarf.coerceIn(-1.3f, 1.3f); fringe = fringe.coerceIn(-1.5f, 1.5f)
    }
}

/**
 * Шапка и шарф новогоднего ворона: лежат отдельным слоем поверх чёрного и гнутся сеткой.
 * Рисунок — crow_newyear_wear.webp (tools/art/bake_crows.py): 11 клеток 256×256, 4 в ряд: стоит, летит, девять поз.
 */
internal class Wear(sheet: Bitmap) {
    private val cells = PLACES.indices.map { Bitmap.createBitmap(sheet, it % 4 * CELL, it / 4 * CELL, CELL, CELL) }
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val mesh = FloatArray((SNOW_MESH + 1) * (SNOW_MESH + 1) * 2)

    fun DrawScope.stand(sway: Sway?) = piece(0, sway)
    fun DrawScope.fly(sway: Sway?) = piece(1, sway)
    fun DrawScope.pose(pose: Pose, sway: Sway?) = piece(2 + pose.ordinal, sway)

    private fun DrawScope.piece(i: Int, sway: Sway?) = PLACES[i].let { p -> bend(cells[i], p.x, p.y, CELL, CELL_MESH, 1f, p, sway, snow = false) }

    /** Снег на шапке и помпоне качается вместе с ними, а на спине лежит неподвижно. */
    fun DrawScope.snow(img: Bitmap, alpha: Float, sway: Sway?) = bend(img, 0f, 0f, 512, SNOW_MESH, alpha, PLACES[0], sway, snow = true)

    private fun DrawScope.bend(img: Bitmap, x0: Float, y0: Float, side: Int, n: Int, alpha: Float, p: Place, sway: Sway?, snow: Boolean) {
        if (alpha <= 0f) return
        val k = size.minDimension / 512f
        val hat = (sway?.hat ?: 0f) * 0.2f
        val scarf = sway?.scarf ?: 0f
        val fringe = sway?.fringe ?: 0f
        var j = 0
        for (r in 0..n) for (c in 0..n) {
            val x = x0 + c * side / n.toFloat()
            val y = y0 + r * side / n.toFloat()
            var dx = 0f; var dy = 0f
            p.hat?.let { o ->
                val hx = o.homeX(x, y); val hy = o.homeY(x, y)
                // хвост шапки с помпоном качается от места, где он перегибается через опушку
                var w = smooth((342f - hx) / 55f)
                if (snow) w *= smooth((264f - hy) / 14f)
                val a = hat * w
                val rx = hx - 332f; val ry = hy - 186f
                val mx = rx * (cos(a) - 1) - ry * sin(a); val my = rx * sin(a) + ry * (cos(a) - 1)
                dx += o.outX(mx, my); dy += o.outY(mx, my)
            }
            if (!snow) p.scarf?.let { o ->
                val sx = o.homeX(x, y); val sy = o.homeY(x, y)
                val w = if (sx > 340f) ((sy - 284f) / 90f).coerceIn(0f, 1.1f).pow(1.35f) else 0f
                val go = (scarf * (1 - w) + fringe * w) * w * 13f
                val up = -go * go * 0.03f
                dx += o.outX(go, up); dy += o.outY(go, up)
            }
            mesh[j++] = (x + dx) * k; mesh[j++] = (y + dy) * k
        }
        paint.alpha = (alpha * 255).toInt().coerceIn(0, 255)
        drawIntoCanvas { it.nativeCanvas.drawBitmapMesh(img, n, n, mesh, 0, null, 0, paint) }
    }

    /** Где вещь лежит в этой клетке и как повёрнута. Изгиб описан один раз, для стоящего ворона, и переносится сюда. */
    class Spot(private val x: Float, private val y: Float, private val homeX: Float, private val homeY: Float, turn: Float, private val k: Float) {
        private val c = cos(turn * PI / 180).toFloat()
        private val s = sin(turn * PI / 180).toFloat()
        fun homeX(px: Float, py: Float) = homeX + (c * (px - x) + s * (py - y)) / k
        fun homeY(px: Float, py: Float) = homeY + (-s * (px - x) + c * (py - y)) / k
        fun outX(dx: Float, dy: Float) = (c * dx - s * dy) * k
        fun outY(dx: Float, dy: Float) = (s * dx + c * dy) * k
    }

    class Place(val x: Float, val y: Float, val hat: Spot?, val scarf: Spot?)

    private companion object {
        const val CELL = 256
        const val CELL_MESH = 16
        const val SNOW_MESH = 32
        fun smooth(v: Float): Float = v.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
        fun hat(x: Float, y: Float, turn: Float = 0f, k: Float = 0.967f) = Spot(x, y, 405f, 222f, turn, k)
        fun scarf(x: Float, y: Float, turn: Float = 0f, k: Float = 0.967f) = Spot(x, y, 383f, 256f, turn, k)

        /** Угол клетки на холсте 512×512 (печатает bake_crows.py) и точки, куда он посадил шапку и шарф. */
        val PLACES = listOf(
            Place(229f, 140f, hat(405f, 222f, k = 1f), scarf(383f, 256f, k = 1f)),
            Place(225f, 107f, hat(398f, 243f, 16f, 0.9f), null),
            Place(231f, 125f, hat(405f, 208f), scarf(383f, 242f)),
            Place(231f, 107f, hat(405f, 190f), scarf(383f, 224f)),
            Place(231f, 105f, hat(405f, 188f), scarf(383f, 222f)),
            Place(225f, 40f, null, null), // чистит перья: шапка смотрит назад
            Place(256f, 128f, hat(426.8f, 258.6f, 30f), null), // чешется: шарф прижат к шее
            Place(244f, 205f, hat(418f, 288f), scarf(396f, 322f)),
            Place(228f, 173f, hat(402f, 256f), scarf(380f, 290f)),
            Place(256f, 227f, hat(426.5f, 402f, 72f), null),
            Place(250f, 112f, hat(409.1f, 185.5f, -20f), scarf(397.9f, 224.7f, -6f)),
        )
    }
}
