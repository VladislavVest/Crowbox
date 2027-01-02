package com.vladislavvest.crowbox.ui

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.vladislavvest.crowbox.CrowApp
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

private val Snowy = Color(0xFFE6EFF2)

private fun DrawScope.stars() {
    val rnd = Random(3)
    repeat(34) {
        drawCircle(Pal.Text.copy(alpha = 0.25f + rnd.nextFloat() * 0.5f), (0.6f + rnd.nextFloat() * 0.8f).dp.toPx(), Offset(rnd.nextFloat() * size.width, rnd.nextFloat() * size.height * 0.5f))
    }
}

/** Летучая мышь одним пятном: два крыла с зубцами и уши. [w] — половина размаха в dp, [flap] — концы крыльев вверх (1) или вниз (-1). */
private fun DrawScope.bat(x: Float, y: Float, w: Float, flap: Float, lean: Float, path: Path) {
    val u = w.dp.toPx()
    val v = u * (1f - 0.16f * abs(flap)) // поднятые и опущенные крылья кажутся короче
    path.rewind()
    for (s in listOf(1f, -1f)) {
        fun px(a: Float) = x + s * v * a
        // чем дальше от тела, тем сильнее ходит крыло; в вираже одно выше другого
        fun py(a: Float, b: Float) = y + u * b - u * a * a * 0.55f * flap + s * u * a * lean
        path.moveTo(x, y + u * 0.42f)
        path.quadraticTo(px(0.18f), py(0.18f, 0.12f), px(0.36f), py(0.36f, 0.3f))
        path.quadraticTo(px(0.52f), py(0.52f, 0.02f), px(0.7f), py(0.7f, 0.18f))
        path.quadraticTo(px(0.82f), py(0.82f, -0.06f), px(1f), py(1f, -0.02f))
        path.quadraticTo(px(0.62f), py(0.62f, -0.5f), px(0.3f), py(0.3f, -0.16f))
        path.lineTo(x + s * u * 0.13f, y - u * 0.1f); path.lineTo(x + s * u * 0.11f, y - u * 0.3f); path.lineTo(x, y - u * 0.16f)
        path.close()
    }
    drawPath(path, Pal.Night)
}

/** Летучие мыши вдалеке: каждая кружит над лесом своей петлёй, то машет, то парит. */
@Composable
private fun Bats(modifier: Modifier) {
    val time by rememberClock()
    val path = remember { Path() }
    androidx.compose.foundation.Canvas(modifier) {
        for ((i, b) in FLOCK.withIndex()) {
            val t = time * b.speed + i * 40f
            fun px(t: Float) = 0.5f + 0.4f * sin(t * 0.42f + b.phase) + 0.14f * sin(t * 0.97f + b.phase * 2)
            fun py(t: Float) = b.height + 0.075f * sin(t * 0.71f + b.phase) + 0.03f * sin(t * 1.9f)
            val vx = px(t + 0.05f) - px(t)
            // машет пачками, между ними парит с чуть поднятыми крыльями
            val busy = ((sin(t * 0.9f + b.phase) + 0.35f) * 2.2f).coerceIn(0f, 1f)
            val flap = busy * sin(time * b.beat + i) + (1 - busy) * 0.3f
            val far = 1f + 0.22f * sin(t * 0.33f + b.phase)
            bat(size.width * px(t), size.height * py(t) - flap * 1.5f.dp.toPx(), b.size * far, flap, (vx * 14f).coerceIn(-0.3f, 0.3f), path)
        }
    }
}

private class Bat(val size: Float, val height: Float, val speed: Float, val phase: Float, val beat: Float)
private val FLOCK = listOf(Bat(14f, 0.25f, 0.65f, 0.4f, 15f), Bat(10f, 0.18f, 0.52f, 2.6f, 18f), Bat(11f, 0.33f, 0.58f, 4.4f, 17f), Bat(7f, 0.29f, 0.45f, 5.6f, 20f))

/** Плоская тыква с вырезанной рожицей. [c] — середина, [w] — ширина. [glow] меньше 1 — далеко в темноте. */
internal fun DrawScope.pumpkin(c: Offset, w: Float, glow: Float = 1f, look: Look = Pal.look) {
    val h = w * 0.78f
    val skin = lerp(Color(look.foot), Color(look.orange), glow * 0.95f)
    val rib = lerp(Color(look.foot), Color(look.ember), glow)
    val fire = lerp(Color(look.foot), Color(0xFFFFE08A), (glow * 1.3f).coerceAtMost(1f))
    fun lobe(dx: Float, ww: Float, col: Color) = drawOval(col, Offset(c.x + dx * w - ww * w / 2, c.y - h / 2), Size(ww * w, h))
    drawPath(Path().apply { // хвостик
        moveTo(c.x - w * 0.05f, c.y - h * 0.4f); quadraticTo(c.x - w * 0.03f, c.y - h * 0.62f, c.x + w * 0.1f, c.y - h * 0.72f)
        lineTo(c.x + w * 0.15f, c.y - h * 0.63f); quadraticTo(c.x + w * 0.06f, c.y - h * 0.55f, c.x + w * 0.07f, c.y - h * 0.4f); close()
    }, lerp(Color(look.foot), Color(0xFF6E7F3E), glow))
    lobe(-0.3f, 0.42f, rib); lobe(0.3f, 0.42f, rib); lobe(-0.17f, 0.42f, skin); lobe(0.17f, 0.42f, skin)
    lobe(0f, 0.36f, lerp(skin, Color(0xFFFFD9A0), 0.12f * glow))
    fun face(vararg p: Float) = drawPath(Path().apply {
        moveTo(c.x + p[0] * w, c.y + p[1] * h); for (i in 2 until p.size step 2) lineTo(c.x + p[i] * w, c.y + p[i + 1] * h); close()
    }, fire)
    face(-0.29f, -0.02f, -0.18f, -0.24f, -0.08f, -0.02f); face(0.29f, -0.02f, 0.18f, -0.24f, 0.08f, -0.02f)
    face(-0.04f, 0.09f, 0f, 0f, 0.04f, 0.09f)
    face(-0.32f, 0.12f, -0.2f, 0.18f, -0.14f, 0.15f, -0.1f, 0.2f, 0.06f, 0.2f, 0.1f, 0.15f, 0.16f, 0.19f, 0.32f, 0.12f, 0.2f, 0.33f, 0.08f, 0.36f, 0.05f, 0.29f, -0.04f, 0.29f, -0.07f, 0.37f, -0.2f, 0.33f)
}

/** Маленькая картинка темы для выбора в меню. */
@Composable
fun LookPreview(look: Look, modifier: Modifier) {
    androidx.compose.foundation.Canvas(modifier.clipToBounds()) {
        val w = size.width; val h = size.height
        drawRect(Color(look.sky)); drawCircle(Color(look.moon), h * 0.17f, Offset(w * 0.7f, h * 0.27f))
        for ((k, seed, col) in listOf(Triple(0.72f, 4, look.far), Triple(0.88f, 9, look.near))) {
            val snow = if (look == Look.WINTER) Path() else null
            val path = firs(w / density, h / density * k, h / density * 0.28f, h / density * 0.5f, 13f, seed, snow)
            scale(density, density, Offset.Zero) { drawPath(path, Color(col)); snow?.let { drawPath(it, Snowy) } }
            drawRect(Color(col), Offset(0f, h * k - 1), Size(w, h))
        }
        if (look == Look.WINTER) drawRect(Snowy, Offset(0f, h * 0.84f), Size(w, h * 0.05f))
        drawRect(Color(look.night), Offset(0f, h * 0.88f), Size(w, h))
        if (look == Look.PUMPKIN) pumpkin(Offset(w * 0.2f, h * 0.78f), h * 0.26f, look = look)
        drawRect(Color(look.ember), Offset(w * 0.1f, h * 0.9f), Size(w * 0.5f, h * 0.06f)); drawRect(Color(look.orange), Offset(w * 0.66f, h * 0.9f), Size(w * 0.24f, h * 0.06f))
    }
}

/** Одна ёлка: зубчатая пирамида, ветки чуть неровные. [snow] — сюда складываются снежные шапки на ветках. */
private fun Path.fir(x: Float, base: Float, h: Float, rnd: Random, snow: Path? = null) {
    val n = (h / 13f).toInt().coerceAtLeast(4)
    val w = h * 0.42f
    val left = ArrayList<Offset>(); val right = ArrayList<Offset>()
    for (i in 0 until n) {
        val y = base - h * (1f - (i + 1f) / n)
        val half = w * (0.16f + 0.84f * (i + 1f) / n) / 2
        left += Offset(x - half * (0.9f + rnd.nextFloat() * 0.25f), y); left += Offset(x - half * 0.45f, y - 1f)
        right += Offset(x + half * (0.9f + rnd.nextFloat() * 0.25f), y); right += Offset(x + half * 0.45f, y - 1f)
    }
    moveTo(x, base - h)
    left.forEach { lineTo(it.x, it.y) }
    right.asReversed().forEach { lineTo(it.x, it.y) }
    close()
    if (snow == null) return
    // снег на макушке и верхних ветках; ниже чисто, там поверх леса написано название
    for (i in listOf(0, 2)) {
        val l = left[i * 2]; val r = right[i * 2]
        val up = if (i == 0) base - h else l.y - 6f
        snow.moveTo(l.x, l.y); snow.lineTo(x - (x - l.x) * 0.3f, up + if (i == 0) 0f else 1f); snow.lineTo(x + (r.x - x) * 0.3f, up + if (i == 0) 0f else 1f); snow.lineTo(r.x, r.y)
        snow.lineTo(x + (r.x - x) * 0.45f, l.y - 2f); snow.lineTo(x + (r.x - x) * 0.1f, l.y + 0.5f); snow.lineTo(x - (x - l.x) * 0.4f, l.y - 2.2f); snow.close()
    }
}

/** Ряд ёлок во всю ширину с запасом по краям, чтобы при сдвиге слоя не открывался край. Всё в dp. */
private fun firs(width: Float, base: Float, low: Float, high: Float, step: Float, seed: Int, snow: Path? = null): Path = Path().apply {
    val rnd = Random(seed)
    var x = -30f
    while (x < width + 40f) {
        fir(x, base, low + rnd.nextFloat() * (high - low), rnd, snow)
        x += step * (0.7f + rnd.nextFloat() * 0.6f)
    }
}

/** Наклон телефона от -1 до 1, сглаженный. Датчик работает, только пока экран открыт. */
@Composable
private fun rememberTilt(): State<Offset> {
    val out = remember { mutableStateOf(Offset.Zero) }
    val ctx = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        val still = runCatching { android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }.getOrDefault(1f) == 0f
        val sm = ctx.getSystemService(SensorManager::class.java)
        val sensor = sm?.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (still || sensor == null) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            // «ровно» — это как человек держит телефон сейчас; за новым положением ноль медленно подтягивается
            var zero: Offset? = null
            var cur = Offset.Zero
            val listener = object : SensorEventListener {
                override fun onAccuracyChanged(s: Sensor?, a: Int) {}
                override fun onSensorChanged(e: SensorEvent) {
                    val g = Offset(e.values[0], e.values[1])
                    val z = zero ?: g
                    zero = z + (g - z) * 0.01f
                    val d = (g - z) / 4f
                    cur += (Offset(d.x.coerceIn(-1f, 1f), d.y.coerceIn(-1f, 1f)) - cur) * 0.15f
                    if ((cur - out.value).getDistance() > 0.004f) out.value = cur
                }
            }
            sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
            try { awaitCancellation() } finally { sm.unregisterListener(listener); out.value = Offset.Zero }
        }
    }
    return out
}

/**
 * Лес в шапке: небо, луна, облака, дальние и ближние ёлки, земля. Каждый план — свой слой, при прокрутке и наклоне
 * телефона они сдвигаются по-разному, и получается глубина. Рисуется один раз, дальше видеочип только двигает готовое.
 * [scroll] — на сколько пикселей уехала шапка.
 */
@Composable
fun ForestHeader(modifier: Modifier = Modifier, scroll: () -> Float, content: @Composable BoxScope.() -> Unit) {
    val tilt by rememberTilt()
    fun Modifier.plane(depth: Float) = graphicsLayer {
        compositingStrategy = CompositingStrategy.Offscreen
        translationX = -tilt.x * depth * 16.dp.toPx()
        translationY = scroll() * (1f - depth) * 0.45f + tilt.y * depth * 5.dp.toPx()
    }
    Box(modifier.clipToBounds().drawBehind { drawRect(Pal.Sky) }) {
        Box(Modifier.fillMaxSize().plane(0.12f)) { Moon(Modifier.align(Alignment.TopCenter).offset(x = 62.dp, y = 32.dp)) }
        StormLayer() // молния бьёт за лесом
        Box(Modifier.fillMaxSize().plane(0.3f).drawBehind {
            val w = size.width; val h = size.height
            fun cloud(x0: Float, x1: Float, y: Float, t: Float) = drawRect(Color(Pal.look.cloud), Offset(w * x0, h * y), Size(w * (x1 - x0), t.dp.toPx()))
            if (Pal.look == Look.NIGHT || Pal.look == Look.PUMPKIN) stars()
            cloud(-0.1f, 0.33f, 0.34f, 7f); cloud(0.11f, 0.49f, 0.395f, 5f); cloud(0.7f, 1.1f, 0.45f, 6f); cloud(0.82f, 1.1f, 0.235f, 5f)
        })
        if (Pal.look == Look.PUMPKIN) Bats(Modifier.fillMaxSize().graphicsLayer { translationX = -tilt.x * 5.dp.toPx(); translationY = scroll() * 0.3f })
        Box(Modifier.fillMaxSize().plane(0.5f).drawWithCache {
            val base = size.height / density - 74f
            val snow = if (Pal.look == Look.WINTER) Path() else null
            val path = firs(size.width / density, base, 50f, 108f, 17f, 7, snow)
            onDrawBehind {
                drawContext.transform.scale(density, density, Offset.Zero)
                drawPath(path, Color(Pal.look.far)); snow?.let { drawPath(it, Snowy, alpha = 0.55f) }; drawRect(Color(Pal.look.far), Offset(-30f, base - 3f), Size(size.width, 120f))
            }
        })
        Box(Modifier.fillMaxSize().plane(0.8f).drawWithCache {
            val base = size.height / density - 42f
            val snow = if (Pal.look == Look.WINTER) Path() else null
            val path = firs(size.width / density, base, 62f, 132f, 30f, 21, snow)
            onDrawBehind {
                drawContext.transform.scale(density, density, Offset.Zero)
                drawPath(path, Color(Pal.look.near)); snow?.let { drawPath(it, Snowy) }; drawRect(Color(Pal.look.near), Offset(-30f, base - 3f), Size(size.width, 120f))
            }
        })
        // земля не двигается: на ней стоит ворон, под ней начинается экран
        Box(Modifier.fillMaxSize().drawWithCache {
            val w = size.width; val y = size.height - 52.dp.toPx(); val d = 14.dp.toPx()
            val ground = Path().apply {
                moveTo(0f, y); cubicTo(w * 0.17f, y - d, w * 0.36f, y + d * 0.7f, w * 0.56f, y); cubicTo(w * 0.72f, y - d * 0.6f, w * 0.88f, y - d * 0.8f, w, y)
                lineTo(w, size.height + 1); lineTo(0f, size.height + 1); close()
            }
            val winter = Pal.look == Look.WINTER; val pumpkin = Pal.look == Look.PUMPKIN && fontScale < 1.15f
            onDrawBehind {
                if (winter) { translate(top = 6.dp.toPx()) { drawPath(ground, Snowy) }; translate(top = 14.dp.toPx()) { drawPath(ground, Pal.Night) } }
                else drawPath(ground, Pal.Night)
                if (pumpkin) { pumpkin(Offset(38.dp.toPx(), size.height - 26.dp.toPx()), 42.dp.toPx()); pumpkin(Offset(188.dp.toPx(), size.height - 18.dp.toPx()), 25.dp.toPx()) }
            }
        })
        Snow()
        content()
    }
}

/** Луна ровным кругом, фаза настоящая, по календарю. Нажатие: вспышка, молния, гром. */
@Composable
internal fun Moon(modifier: Modifier) {
    val phase = remember { MoonPhase.of() }
    val ctx = LocalContext.current
    val flash = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    Box(
        modifier.size(88.dp).clickable(remember { MutableInteractionSource() }, indication = null) {
            Toast.makeText(ctx, MoonPhase.name(phase) + " · " + (phase.illum * 100).toInt() + "%", Toast.LENGTH_SHORT).show()
            if (flash.isRunning) return@clickable
            scope.launch { flash.animateTo(1f, tween(90)); flash.animateTo(0f, tween(650, easing = FastOutSlowInEasing)) }
            Storm.strike(CrowApp.instance.scope)
        }.drawWithCache {
            val r = size.minDimension / 2
            val lit = moonLitPath(Offset(r, r), r, phase.illum.toFloat(), phase.waxing)
            onDrawBehind {
                drawCircle(Color(Pal.look.moonDark), r)
                drawPath(lit, lerp(Color(Pal.look.moon), Color.White, flash.value))
            }
        }
    )
}

/** Освещённая часть диска: край-полукруг со стороны солнца и терминатор-эллипс. */
internal fun moonLitPath(c: Offset, r: Float, illum: Float, waxing: Boolean): Path {
    val disc = Path().apply { addOval(Rect(c, r)) }
    if (illum > 0.985f) return disc
    // половина диска со стороны света: растущая — справа, убывающая — слева
    val half = Path().apply { addRect(if (waxing) Rect(c.x, c.y - r, c.x + r, c.y + r) else Rect(c.x - r, c.y - r, c.x, c.y + r)) }
    val halfDisc = Path().apply { op(disc, half, PathOperation.Intersect) }
    val rx = r * abs(1 - 2 * illum)
    val ellipse = Path().apply { addOval(Rect(c.x - rx, c.y - r, c.x + rx, c.y + r)) }
    return Path().apply { op(halfDisc, ellipse, if (illum < 0.5f) PathOperation.Difference else PathOperation.Union) }
}

/** Тихий лес внизу остальных экранов: одна полоса ёлок, чуть светлее фона. */
@Composable
fun ForestFoot() {
    Box(Modifier.fillMaxSize().drawWithCache {
        val base = size.height / density
        val path = firs(size.width / density, base, 60f, 150f, 30f, 5)
        onDrawBehind {
            drawContext.transform.scale(density, density, Offset.Zero)
            drawPath(path, Color(Pal.look.foot))
            drawContext.transform.scale(1 / density, 1 / density, Offset.Zero)
            // тыквы прячутся под ёлками, огонёк внутри еле тлеет
            if (Pal.look == Look.PUMPKIN) {
                val dp = density
                pumpkin(Offset(size.width - 52 * dp, size.height - 24 * dp), 52 * dp, 0.45f); pumpkin(Offset(46 * dp, size.height - 14 * dp), 34 * dp, 0.45f)
            }
        }
    })
}
