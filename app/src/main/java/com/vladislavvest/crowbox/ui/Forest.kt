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
import kotlin.random.Random

private val FarFirs = Color(0xFF1F4A45)
private val NearFirs = Color(0xFF153733)
private val Cloud = Color(0xFF25524D)

/** Одна ёлка: зубчатая пирамида, ветки чуть неровные. */
private fun Path.fir(x: Float, base: Float, h: Float, rnd: Random) {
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
}

/** Ряд ёлок во всю ширину с запасом по краям, чтобы при сдвиге слоя не открывался край. Всё в dp. */
private fun firs(width: Float, base: Float, low: Float, high: Float, step: Float, seed: Int): Path = Path().apply {
    val rnd = Random(seed)
    var x = -30f
    while (x < width + 40f) {
        fir(x, base, low + rnd.nextFloat() * (high - low), rnd)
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
            fun cloud(x0: Float, x1: Float, y: Float, t: Float) = drawRect(Cloud, Offset(w * x0, h * y), Size(w * (x1 - x0), t.dp.toPx()))
            cloud(-0.1f, 0.33f, 0.34f, 7f); cloud(0.11f, 0.49f, 0.395f, 5f); cloud(0.7f, 1.1f, 0.45f, 6f); cloud(0.82f, 1.1f, 0.235f, 5f)
        })
        Box(Modifier.fillMaxSize().plane(0.5f).drawWithCache {
            val base = size.height / density - 74f
            val path = firs(size.width / density, base, 50f, 108f, 17f, 7)
            onDrawBehind {
                drawContext.transform.scale(density, density, Offset.Zero)
                drawPath(path, FarFirs); drawRect(FarFirs, Offset(-30f, base - 3f), Size(size.width, 120f))
            }
        })
        Box(Modifier.fillMaxSize().plane(0.8f).drawWithCache {
            val base = size.height / density - 42f
            val path = firs(size.width / density, base, 62f, 132f, 30f, 21)
            onDrawBehind {
                drawContext.transform.scale(density, density, Offset.Zero)
                drawPath(path, NearFirs); drawRect(NearFirs, Offset(-30f, base - 3f), Size(size.width, 120f))
            }
        })
        // земля не двигается: на ней стоит ворон, под ней начинается экран
        Box(Modifier.fillMaxSize().drawWithCache {
            val w = size.width; val y = size.height - 52.dp.toPx(); val d = 14.dp.toPx()
            val ground = Path().apply {
                moveTo(0f, y); cubicTo(w * 0.17f, y - d, w * 0.36f, y + d * 0.7f, w * 0.56f, y); cubicTo(w * 0.72f, y - d * 0.6f, w * 0.88f, y - d * 0.8f, w, y)
                lineTo(w, size.height + 1); lineTo(0f, size.height + 1); close()
            }
            onDrawBehind { drawPath(ground, Pal.Night) }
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
                drawCircle(Color(0xFF477A72), r)
                drawPath(lit, lerp(Pal.Paper, Color.White, flash.value))
            }
        }
    )
}

/** Освещённая часть диска: край-полукруг со стороны солнца и терминатор-эллипс. */
private fun moonLitPath(c: Offset, r: Float, illum: Float, waxing: Boolean): Path {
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
            drawPath(path, Color(0xFF112B28))
        }
    })
}
