package com.vladislavvest.crowbox.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import kotlinx.coroutines.launch

/**
 * Молния из Pumpky для Android. Одна молния: каждый раз другая форма, место и яркость. [power] 0..1.
 * Ствол ломается мелко и крупно сразу, как настоящий, ветки отходят вниз и тают к концам,
 * разряд бьёт несколько раз подряд. Цвет ровный, без ореола, под плоский лес.
 */
class Bolt(val start: Float, rnd: Random = Random.Default) {
    val power = rnd.nextFloat()
    /** Гром догоняет свет: яркая молния ближе, гремит раньше. */
    val thunderAfterMs = (120 + (1f - power) * 650 + rnd.nextInt(120)).toLong()
    private val tint = if (Pal.old) Color(0xFFDCE8FF) else Color(0xFFF6EBC8)
    /** Повторные разряды: когда и какой силы. Не чаще трёх вспышек в секунду. */
    private val strokes = buildList {
        add(0f to 1f)
        if (rnd.nextInt(4) > 0) add(0.36f + rnd.nextFloat() * 0.08f to 0.35f + rnd.nextFloat() * 0.4f)
    }

    private class Branch(val pts: List<Offset>, val width: Float, val light: Float)
    /** В долях ширины экрана от точки [from], y растёт вниз. */
    private val from = Offset(0.12f + rnd.nextFloat() * 0.76f, -0.02f)
    private val branches = buildList {
        val len = 0.75f + rnd.nextFloat() * 0.55f
        val lean = (rnd.nextFloat() - 0.5f) * 0.55f
        val trunk = crack(Offset.Zero, Offset(lean, len), 7, 0.17f, rnd)
        add(Branch(trunk, 1f, 1f))
        repeat(5 + rnd.nextInt(5)) {
            val at = 8 + rnd.nextInt(trunk.size - 24)
            val a = trunk[at]; val left = 1f - at / trunk.size.toFloat()
            val side = if (rnd.nextBoolean()) 1 else -1
            val l = (0.14f + rnd.nextFloat() * 0.34f) * (0.4f + left)
            val angle = 0.45f + rnd.nextFloat() * 0.55f
            val sub = crack(a, Offset(a.x + side * l * sin(angle), a.y + l * kotlin.math.cos(angle)), 5, 0.20f, rnd)
            add(Branch(sub, 0.42f, 0.55f))
            if (rnd.nextInt(3) > 0) {
                val b = sub[8 + rnd.nextInt(sub.size - 14)]
                val m = l * 0.45f
                add(Branch(crack(b, Offset(b.x + side * m * 0.8f * (rnd.nextFloat() - 0.2f), b.y + m), 4, 0.22f, rnd), 0.24f, 0.32f))
            }
        }
    }

    /** Делим отрезок пополам и сдвигаем середину: чем мельче кусок, тем меньше излом. */
    private fun crack(a: Offset, b: Offset, depth: Int, rough: Float, rnd: Random): List<Offset> {
        var pts = listOf(a, b)
        repeat(depth) {
            pts = buildList {
                add(pts[0])
                for (i in 1 until pts.size) {
                    val p = pts[i - 1]; val q = pts[i]; val d = q - p
                    val k = (rnd.nextFloat() - 0.5f) * 2 * rough
                    add(Offset((p.x + q.x) / 2 - d.y * k, (p.y + q.y) / 2 + d.x * k)); add(q)
                }
            }
        }
        return pts
    }

    /** Свет: удар, дрожь, повторный удар послабее, угасание. */
    fun light(t: Float): Float {
        val dt = t - start
        if (dt < 0f || dt > LIFE) return 0f
        var l = 0f
        for ((at, k) in strokes) if (dt >= at) l += k * minOf(1f, (dt - at) / 0.03f) * exp(-(dt - at) * 7f)
        return minOf(1f, l)
    }

    fun DrawScope.drawBolt(t: Float) {
        val l = light(t)
        if (l >= 0.02f) channel(l)
    }

    private fun DrawScope.channel(l: Float) {
        val o = Offset(from.x * size.width, from.y * size.height)
        val old = Pal.old
        // старый стиль: тучи светятся изнутри там, откуда бьёт
        fun cloud(x: Float, y: Float, r: Float, a: Float) {
            val c = Offset(o.x + x * size.width, o.y + y * size.width); val rad = r * size.width
            drawCircle(Brush.radialGradient(listOf(Color(0xFFDCE6FF).copy(alpha = a * l), Color(0xFF9DB6F2).copy(alpha = a * 0.35f * l), Color.Transparent), c, rad), rad, c, blendMode = BlendMode.Plus)
        }
        if (old) { cloud(0f, 0.05f, 0.55f + 0.25f * power, 0.42f); cloud(-0.22f, 0.16f, 0.34f, 0.18f); cloud(0.26f, 0.12f, 0.38f, 0.18f) }
        val w = (1.0f + 1.1f * power) * density
        // сам канал гаснет быстрее, чем зарево
        val core = l * l * (3 - 2 * l)
        for (b in branches) {
            val n = b.pts.size - 1
            val parts = if (b.width == 1f) 6 else 3
            for (s in 0 until parts) { // к концу канал тоньше и бледнее
                val path = Path()
                for (i in n * s / parts..n * (s + 1) / parts) { val p = b.pts[i]; val x = o.x + p.x * size.width; val y = o.y + p.y * size.width; if (i == n * s / parts) path.moveTo(x, y) else path.lineTo(x, y) }
                val end = 1f - s / parts.toFloat() * (if (b.width == 1f) 0.45f else 0.8f)
                val ww = w * b.width * (0.4f + 0.6f * end); val a = b.light * end
                fun line(m: Float, c: Color) = drawPath(path, c, style = Stroke(maxOf(0.8f, ww * m), cap = StrokeCap.Round, join = StrokeJoin.Round), blendMode = if (old) BlendMode.Plus else BlendMode.SrcOver)
                if (old) {
                    if (b.width > 0.3f) { line(17f, Color(0xFF5F7FE0).copy(alpha = 0.045f * l * a)); line(8f, Color(0xFF86A3FF).copy(alpha = 0.10f * l * a)) }
                    line(3.4f, Color(0xFFB7C9FF).copy(alpha = 0.30f * core * a)); line(1f, Color.White.copy(alpha = core * (0.25f + 0.75f * a)))
                } else
                    line(1.6f, Color(0xFFF6EBC8).copy(alpha = core * (0.4f + 0.6f * a))) // ровная линия, без ореола
            }
        }
    }

    /** Отсвет на весь экран поверх всего: сверху ярче, внизу слабее. */
    fun DrawScope.drawFlash(t: Float) {
        val a = light(t) * (0.20f + 0.55f * power)
        if (a > 0.01f) drawRect(Brush.verticalGradient(listOf(tint.copy(alpha = a), tint.copy(alpha = a * 0.55f))))
    }

    companion object { const val LIFE = 1.3f }
}

/** Гроза над лесом: луна в шапке зовёт [strike], слой в [ForestBackground] рисует молнию под карточками. */
object Storm {
    val bolt = kotlinx.coroutines.flow.MutableStateFlow<Pair<Long, Bolt>?>(null)

    /** Ударить молнией; гром сам догонит свет. */
    fun strike(scope: kotlinx.coroutines.CoroutineScope) {
        val now = System.nanoTime()
        bolt.value?.let { if ((now - it.first) / 1e9f < 0.6f) return } // не чаще, чем глаз успевает
        val b = Bolt(0f)
        bolt.value = now to b
        scope.launch { kotlinx.coroutines.delay(b.thunderAfterMs); Sfx.thunder() }
    }
}

@androidx.compose.runtime.Composable
fun StormLayer() {
    val cur by Storm.bolt.collectAsState()
    val (born, b) = cur ?: return
    var t by remember(born) { mutableStateOf((System.nanoTime() - born) / 1e9f) }
    LaunchedEffect(born) {
        while (t < Bolt.LIFE) withFrameNanos { t = (it - born) / 1e9f }
    }
    if (t >= Bolt.LIFE) return
    Canvas(Modifier.fillMaxSize()) {
        with(b) { drawFlash(t); drawBolt(t) }
    }
}
