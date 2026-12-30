package com.vladislavvest.netcrow

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** Позади всего: в зимней теме идёт снег, в лесной летают светлячки. Негусто и медленно, чтобы не мешать читать. */
@SuppressLint("ViewConstructor")
class Drift(context: Context, private val snow: Boolean) : View(context) {
    private class Bit(r: Random) {
        val x = r.nextFloat(); val y = r.nextFloat(); val size = r.nextFloat(); val phase = r.nextFloat() * 6.28f; val pace = .7f + r.nextFloat() * .6f
    }

    private val bits = Random(7).let { r -> List(if (snow) 46 else 15) { Bit(r) } }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(0f, 0f, 1f, intArrayOf(0xFFFFF2A8.toInt(), 0x88FFD45A.toInt(), 0x00FFC02E), floatArrayOf(0f, .25f, 1f), Shader.TileMode.CLAMP)
    }
    private val next = Runnable { invalidate() }
    /** Для снимков в тестах. */
    internal var frozen = -1f

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onDraw(c: Canvas) {
        val t = if (frozen >= 0) frozen else (SystemClock.uptimeMillis() % 3_600_000) / 1000f
        val d = resources.displayMetrics.density
        for (b in bits) if (snow) flake(c, b, t, d) else firefly(c, b, t, d)
        if (frozen >= 0 || !isShown || !ValueAnimator.areAnimatorsEnabled()) return
        removeCallbacks(next)
        postDelayed(next, 33)
    }

    private fun flake(c: Canvas, b: Bit, t: Float, d: Float) {
        // крупные ближе и падают быстрее
        val fall = (b.y + t * (.028f + .03f * b.size)) % 1f
        val r = (1.3f + 2.1f * b.size) * d
        p.color = 0xFFFFFFFF.toInt()
        p.alpha = (120 + 110 * b.size).toInt()
        c.drawCircle(b.x * width + sin(t * .5f * b.pace + b.phase) * 14 * d, fall * (height + 4 * r) - 2 * r, r, p)
    }

    private fun firefly(c: Canvas, b: Bit, t: Float, d: Float) {
        val x = b.x * width + sin(t * .23f * b.pace + b.phase) * 46 * d + sin(t * .61f + b.phase * 2) * 12 * d
        // летают в нижних двух третях, там деревья и трава
        val y = (.32f + .66f * b.y) * height + sin(t * .31f * b.pace + b.phase * 3) * 34 * d
        val light = (.5f + .5f * sin(t * 2 * PI.toFloat() / (3.2f + 2f * b.size) + b.phase)).let { it * it }
        glow.alpha = (40 + 200 * light).toInt()
        val r = (7 + 6 * b.size) * d
        val s = c.save()
        c.translate(x, y); c.scale(r, r)
        c.drawCircle(0f, 0f, 1f, glow)
        c.restoreToCount(s)
    }

    override fun onWindowVisibilityChanged(v: Int) {
        super.onWindowVisibilityChanged(v)
        removeCallbacks(next)
        if (v == VISIBLE) invalidate()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(next)
        super.onDetachedFromWindow()
    }
}
