package com.vladislavvest.netcrow

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View

/**
 * Показ по кругу: палец тянет шторку сверху вниз и нажимает нужный значок.
 * Рисуется кодом, чтобы одинаково смотрелось во всех темах.
 */
class ShadeDemo(context: Context, private val target: Pic, private val look: Look) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val start = System.nanoTime()
    /** Для снимков в тестах: застыть в нужный миг, 0..1. */
    var frozen = -1f

    init { contentDescription = "Проведи пальцем сверху вниз и нажми на значок" }

    private fun ease(t: Float) = t.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

    override fun onDraw(c: Canvas) {
        val t = if (frozen >= 0) frozen else ((System.nanoTime() - start) / 1_000_000L % LOOP) / LOOP.toFloat()
        val h = height.toFloat()
        val w = h * 0.62f
        val left = (width - w) / 2
        val body = RectF(left, h * 0.02f, left + w, h * 0.98f)
        val r = h * 0.07f
        p.style = Paint.Style.FILL
        p.color = if (look.dark) 0xFF6B5846.toInt() else 0xFF4A3B2D.toInt()
        c.drawRoundRect(body, r, r, p)
        val scr = RectF(body.left + h * .022f, body.top + h * .022f, body.right - h * .022f, body.bottom - h * .022f)
        c.save()
        c.clipPath(Path().apply { addRoundRect(scr, r * .75f, r * .75f, Path.Direction.CW) })
        p.color = 0xFFBFD6D2.toInt()
        c.drawRect(scr, p)

        // шторка: 0,10–0,42 едет вниз, 0,92–1 уезжает
        val open = ease((t - .10f) / .32f) * (1 - ease((t - .92f) / .08f))
        val shadeH = scr.height() * .56f
        val bottom = scr.top + shadeH * open
        p.color = 0xFFFFF7EA.toInt()
        c.drawRoundRect(RectF(scr.left, bottom - shadeH - r, scr.right, bottom), r * .7f, r * .7f, p)

        val pressed = t in .64f.. .92f
        val icons = listOf(Pic.SHADE_WIFI, Pic.SHADE_MOBILE, Pic.SHADE_PLANE)
        val size = scr.width() * .125f
        var tx = 0f
        var ty = 0f
        icons.forEachIndexed { i, pic ->
            val x = scr.left + scr.width() * (.19f + .31f * i)
            val y = bottom - shadeH * .5f
            // самолётик надо выключить, остальное включить
            val mine = pic == target
            val on = if (mine) pressed != (pic == Pic.SHADE_PLANE) else false
            p.style = Paint.Style.FILL
            p.color = if (on) 0xFFE8741A.toInt() else 0xFFD9CBB4.toInt()
            c.drawCircle(x, y, size, p)
            if (mine) {
                tx = x; ty = y
                p.style = Paint.Style.STROKE
                p.strokeWidth = h * .012f
                p.color = 0xFFB84E08.toInt()
                if (open > .95f) c.drawCircle(x, y, size * (1.22f + .1f * kotlin.math.sin(t * 40)), p)
            }
            sign(c, p, pic, x, y, size * .56f, if (on) 0xFFFFFFFF.toInt() else 0xFF5B4A3A.toInt())
        }

        // палец: тянет, потом идёт к значку и нажимает
        val cx = scr.centerX()
        val dragY = scr.top + h * .03f + (shadeH * 1.05f) * ease((t - .10f) / .32f)
        val go = ease((t - .46f) / .14f)
        val fx = cx + (tx - cx) * go
        val fy = dragY + (ty + size * .3f - dragY) * go
        val tap = if (t in .60f.. .68f) .82f else 1f
        val alpha = (255 * ease(t / .08f) * (1 - ease((t - .80f) / .08f))).toInt()
        if (alpha > 0) finger(c, fx, fy, h * .075f * tap, alpha)
        c.restore()
        if (frozen < 0) postInvalidateOnAnimation()
    }

    private fun finger(c: Canvas, x: Float, y: Float, s: Float, alpha: Int) {
        p.style = Paint.Style.FILL
        p.color = 0xFFB84E08.toInt(); p.alpha = alpha / 3
        c.drawCircle(x, y, s * .95f, p)
        val hand = Path().apply {
            addRoundRect(RectF(x - s * .34f, y - s * .3f, x + s * .34f, y + s * 2.1f), s * .34f, s * .34f, Path.Direction.CW)
            op(Path().apply { addRoundRect(RectF(x - s * .75f, y + s * 1.15f, x + s * 1.1f, y + s * 2.9f), s * .5f, s * .5f, Path.Direction.CW) }, Path.Op.UNION)
        }
        p.color = 0xFFFFD9B0.toInt(); p.alpha = alpha
        c.drawPath(hand, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = s * .14f
        p.color = 0xFF33261B.toInt(); p.alpha = alpha
        c.drawPath(hand, p)
        p.alpha = 255
    }

    private companion object { const val LOOP = 5200L }
}

/** Знаки шторки: вайфай, мобильный, самолётик, а для остального ключик VPN. */
internal fun sign(c: Canvas, p: Paint, pic: Pic, x: Float, y: Float, s: Float, color: Int) {
    p.color = color
    p.strokeCap = Paint.Cap.ROUND
    p.strokeJoin = Paint.Join.ROUND
    p.strokeWidth = s * .24f
    when (pic) {
        Pic.SHADE_WIFI -> {
            p.style = Paint.Style.STROKE
            val by = y + s * .62f
            for (k in 1..2) { val q = s * .62f * k; c.drawArc(RectF(x - q, by - q, x + q, by + q), 225f, 90f, false, p) }
            p.style = Paint.Style.FILL
            c.drawCircle(x, by, s * .19f, p)
        }
        Pic.SHADE_MOBILE -> {
            p.style = Paint.Style.STROKE
            for (d in listOf(-1, 1)) {
                val ax = x + d * s * .4f
                val tip = y + d * s * .7f
                c.drawLine(ax, y - s * .7f, ax, y + s * .7f, p)
                c.drawLine(ax, tip, ax - s * .3f, tip - d * s * .32f, p)
                c.drawLine(ax, tip, ax + s * .3f, tip - d * s * .32f, p)
            }
        }
        Pic.SHADE_PLANE -> {
            p.style = Paint.Style.FILL
            c.save(); c.rotate(45f, x, y)
            c.drawRoundRect(RectF(x - s * .15f, y - s, x + s * .15f, y + s * .85f), s * .15f, s * .15f, p)
            c.drawPath(Path().apply {
                moveTo(x, y - s * .35f); lineTo(x + s, y + s * .3f); lineTo(x + s, y + s * .5f); lineTo(x, y + s * .2f)
                lineTo(x - s, y + s * .5f); lineTo(x - s, y + s * .3f); close()
                moveTo(x, y + s * .5f); lineTo(x + s * .42f, y + s * .85f); lineTo(x + s * .42f, y + s); lineTo(x, y + s * .85f)
                lineTo(x - s * .42f, y + s); lineTo(x - s * .42f, y + s * .85f); close()
            }, p)
            c.restore()
        }
        else -> {
            p.style = Paint.Style.STROKE
            c.drawCircle(x - s * .55f, y, s * .4f, p)
            c.drawLine(x - s * .15f, y, x + s, y, p)
            c.drawLine(x + s * .9f, y, x + s * .9f, y + s * .4f, p)
            c.drawLine(x + s * .5f, y, x + s * .5f, y + s * .32f, p)
        }
    }
}
