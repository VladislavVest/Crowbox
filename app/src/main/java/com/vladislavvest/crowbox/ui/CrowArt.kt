package com.vladislavvest.crowbox.ui

import com.vladislavvest.crowbox.tr

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.vladislavvest.crowbox.CrowApp
import com.vladislavvest.crowbox.R
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

object CrowSkins {
    val all get() = listOf("black" to tr("Чёрный", "Black"), "grey" to tr("Серый", "Grey"), "white" to tr("Белый", "White"), "newyear" to tr("Новогодний", "New Year"))
    /** Рисунки ворона (tools/art/bake_crows.py): стоит и моргает. Полёт отдельно, листом кадров. */
    enum class Frame { STAND, BLINK }

    fun res(skin: String, frame: Frame = Frame.STAND): Int = when (skin) {
        "newyear" -> if (frame == Frame.STAND) R.drawable.crow_newyear_stand else R.drawable.crow_newyear_blink
        "grey" -> if (frame == Frame.STAND) R.drawable.crow_grey_stand else R.drawable.crow_grey_blink
        "white" -> if (frame == Frame.STAND) R.drawable.crow_white_stand else R.drawable.crow_white_blink
        else -> if (frame == Frame.STAND) R.drawable.crow_black_stand else R.drawable.crow_black_blink
    }

    /** Лист полёта: 12 кадров взмаха, 4 в ряд. */
    fun flight(skin: String): Int = when (skin) {
        "newyear" -> R.drawable.crow_newyear_fly
        "grey" -> R.drawable.crow_grey_fly
        "white" -> R.drawable.crow_white_fly
        else -> R.drawable.crow_black_fly
    }

    /** Снег на стоящем вороне: тонкий слой и сугробы. У новогоднего лежит на шапке. */
    fun snow(skin: String): Pair<Int, Int> =
        if (skin == "newyear") R.drawable.snow_newyear_1 to R.drawable.snow_newyear_2 else R.drawable.snow_plain_1 to R.drawable.snow_plain_2
}

/** Картинка выбранного ворона. */
@Composable
fun CrowPicture(modifier: Modifier = Modifier, skin: String? = null, frame: CrowSkins.Frame = CrowSkins.Frame.STAND) {
    val current by CrowApp.instance.crowSkin.collectAsState()
    Image(painterResource(CrowSkins.res(skin ?: current, frame)), contentDescription = tr("Ворон", "Crow"), modifier = modifier)
}

/** Летящий ворон: взмах из 17 шагов по готовым кадрам. Пока лист не прочитан, [ready] = false и рисовать нечего. */
class FlyingArt {
    internal var sheet by mutableStateOf<ImageBitmap?>(null)
    val ready get() = sheet != null

    /** [flap] — фаза взмаха в радианах, полный взмах за 2π. Начало и конец: крылья подняты. Рисует в квадрат размером с холст. */
    fun DrawScope.draw(flap: Float) {
        val img = sheet ?: return
        val pos = (flap / (2 * PI)).mod(1.0) * STEPS.size
        val i = pos.toInt().coerceIn(0, STEPS.lastIndex)
        val t = (pos - i).toFloat()
        val cell = img.width / 4
        val side = size.minDimension
        // клетка листа: часть того же холста 512×512, на котором стоит сидящий ворон
        val box = side * 456f / 512f
        // тело чуть приподнимается, когда крылья идут вниз
        translate(left = side * 30f / 512f, top = side * (15f / 512f + 0.012f * cos(flap))) {
            // соседние кадры перетекают друг в друга, иначе крылья двигаются рывками
            fun step(n: Int, alpha: Float) {
                if (alpha > 0.01f) drawImage(img, srcOffset = IntOffset(n % 4 * cell, n / 4 * cell), srcSize = IntSize(cell, cell), dstSize = IntSize(box.toInt(), box.toInt()), alpha = alpha, filterQuality = FilterQuality.Medium)
            }
            step(STEPS[i], (2 - 2 * t).coerceAtMost(1f))
            step(STEPS[(i + 1) % STEPS.size], (2 * t).coerceAtMost(1f))
        }
    }

    private companion object {
        /** Крылья идут вниз (0–10), складываются (11) и поднимаются по тем же кадрам. */
        val STEPS = intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 6, 5, 3, 2, 1)
    }
}

@Composable
fun rememberFlyingArt(skin: String): FlyingArt {
    val res = androidx.compose.ui.platform.LocalContext.current.resources
    val art = remember { FlyingArt() }
    // лист большой, читаем его не в потоке экрана
    LaunchedEffect(skin) {
        art.sheet = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { ImageBitmap.imageResource(res, CrowSkins.flight(skin)).also { it.prepareToDraw() } }
    }
    return art
}

/**
 * Ворон на главном: тап — тихое «кар» (каждый раз другим тоном) и плавный кружок по экрану,
 * а когда ворон сел, открывается меню заданий. Второй тап в полёте открывает меню сразу.
 */
@Composable
fun FlyingCrow(size: Dp, modifier: Modifier = Modifier, onLanded: () -> Unit) {
    val flight = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    // траектория каждый раз новая: размах, направление и фигура (овал, восьмёрка, волна)
    var path by remember { mutableStateOf(FlightPath()) }
    // доля полёта 0..1; сам полёт читают только слой и рисование, экран во время полёта не пересобирается
    val flying by remember { derivedStateOf { flight.value > 0f } }
    // Ворон иногда оживает: наклонит голову, переступит, встряхнётся, оглянется.
    // Рисуется только слой (без перерисовки экрана), а между движениями ничего не работает.
    val tilt = remember { Animatable(0f) }
    val hop = remember { Animatable(0f) }
    val puff = remember { Animatable(0f) }
    val look = remember { Animatable(1f) }
    val blink = remember { Animatable(0f) }
    // снег на вороне: копится, пока идёт снег, осыпается, когда ворон встряхнётся
    var snowAmount by remember { mutableStateOf(0f) }
    val snowFall = remember { Animatable(0f) }
    val snowOn by CrowApp.instance.snow.collectAsState()
    val skin by CrowApp.instance.crowSkin.collectAsState()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val still = remember {
        runCatching { android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }.getOrDefault(1f) == 0f
    }
    suspend fun shake() {
        puff.animateTo(1f, tween(140))
        tilt.animateTo(4f, tween(60)); tilt.animateTo(-4f, tween(90)); tilt.animateTo(2f, tween(80)); tilt.animateTo(0f, tween(80))
        puff.animateTo(0f, tween(220))
    }
    // всё ниже работает, только пока экран открыт (при свёрнутом приложении ничего не считается)
    LaunchedEffect(snowOn, still) {
        if (!snowOn) { snowAmount = 0f; return@LaunchedEffect }
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            while (true) {
                kotlinx.coroutines.delay(7000)
                if (snowAmount < 1f) snowAmount = (snowAmount + 0.12f).coerceAtMost(1f)
            }
        }
    }
    LaunchedEffect(still) {
        if (still) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            var last = -1
            while (true) {
                kotlinx.coroutines.delay(5000L + Random.nextLong(8000L))
                if (flight.isRunning) continue
                // много снега — ворон стряхивает его
                if (snowAmount > 0.6f && Random.nextInt(3) > 0) {
                    launch { snowFall.snapTo(0f); snowFall.animateTo(1f, tween(900, easing = LinearEasing)); snowAmount = 0f; snowFall.snapTo(0f) }
                    shake(); last = 2; continue
                }
                var move = Random.nextInt(5)
                if (move == last) move = (move + 1) % 5
                last = move
                when (move) {
                    0 -> { // наклонил голову, подумал, вернул
                        val d = if (Random.nextBoolean()) 9f else -9f
                        tilt.animateTo(d, tween(260, easing = FastOutSlowInEasing))
                        kotlinx.coroutines.delay(700)
                        tilt.animateTo(0f, tween(320, easing = FastOutSlowInEasing))
                    }
                    1 -> repeat(2) { // переступил с лапы на лапу
                        hop.animateTo(-3f, tween(110)); hop.animateTo(0f, tween(130))
                    }
                    2 -> {
                        if (snowAmount > 0.15f) launch { snowFall.snapTo(0f); snowFall.animateTo(1f, tween(900, easing = LinearEasing)); snowAmount = 0f; snowFall.snapTo(0f) }
                        shake()
                    }
                    3 -> { // оглянулся в другую сторону
                        look.animateTo(-1f, tween(180))
                        kotlinx.coroutines.delay(900)
                        look.animateTo(1f, tween(180))
                    }
                    else -> repeat(if (Random.nextInt(3) == 0) 2 else 1) { // моргнул
                        blink.animateTo(1f, tween(70)); blink.animateTo(0f, tween(110)); kotlinx.coroutines.delay(120)
                    }
                }
            }
        }
    }
    // на месте иногда моргает (второй рисунок), в полёте листаются кадры взмаха
    val frame = if (blink.value > 0.4f) CrowSkins.Frame.BLINK else CrowSkins.Frame.STAND
    val art = rememberFlyingArt(skin)
    val thin = painterResource(CrowSkins.snow(skin).first)
    val thick = painterResource(CrowSkins.snow(skin).second)
    CrowPicture(
        frame = frame,
        modifier = modifier
            .zIndex(10f)
            .size(size)
            .graphicsLayer {
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0.85f)
                scaleY = 1f + puff.value * 0.06f
                val t = flight.value
                if (t > 0f) {
                    // разгоняется и тормозит плавно
                    val a = 2 * PI.toFloat() * GLIDE.transform(t)
                    val face = path.face(a)
                    translationX = path.rx * density.density * (1 - cos(a))
                    translationY = path.ry * density.density * path.dir * sin(path.k * a) / if (path.k == 1) 1f else 1.4f
                    scaleX = face
                    // клюв смотрит туда, куда летит; у самой ветки ворон выравнивается
                    val level = minOf(1f, a / 0.6f, (2 * PI.toFloat() - a) / 0.6f)
                    rotationZ = (path.dir * path.k * cos(path.k * a) * 10f).coerceIn(-18f, 18f) * face * level
                } else {
                    scaleX = look.value
                    translationY = hop.value * density.density
                    rotationZ = tilt.value
                }
            }
            .drawWithContent {
                if (flying && art.ready) {
                    // целое число взмахов за полёт: взлетает и садится с поднятыми крыльями
                    with(art) { draw(flight.value * 2 * PI.toFloat() * path.flaps) }
                    return@drawWithContent
                }
                drawContent()
                // снег сначала ложится тонко, потом нарастает; когда ворон встряхнётся, осыпается
                val lying = snowAmount
                if (lying > 0.01f) {
                    val fall = snowFall.value
                    translate(top = fall * this.size.height * 0.3f) {
                        with(thin) { draw(this@drawWithContent.size, alpha = (lying * 2).coerceAtMost(1f) * (1f - fall)) }
                        with(thick) { draw(this@drawWithContent.size, alpha = (lying * 2 - 1).coerceIn(0f, 1f) * (1f - fall)) }
                    }
                }
            }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                Sfx.cawTap()
                // меню закрыло бы полёт, поэтому сначала ворон летит, потом задания
                if (still || flight.isRunning || !art.ready) onLanded()
                else scope.launch {
                    path = FlightPath.random()
                    flight.animateTo(1f, tween(path.ms, easing = LinearEasing))
                    flight.snapTo(0f)
                    onLanded()
                }
            },
    )
}

/** Плавный разгон и плавная посадка. */
private val GLIDE = androidx.compose.animation.core.CubicBezierEasing(0.35f, 0f, 0.5f, 1f)

private class FlightPath(val rx: Float = 70f, val ry: Float = 40f, val dir: Float = 1f, val k: Int = 1, val ms: Int = 1900, val flaps: Int = 5) {
    /** Куда повёрнут ворон: 1 вправо, -1 влево. Туда летит вправо, обратно влево, развороты плавные. */
    fun face(a: Float): Float {
        val p = PI.toFloat()
        fun turn(from: Float) = cos(((a - from) / 0.5f).coerceIn(0f, 1f) * p)
        return when {
            a < p + 0.25f -> turn(p - 0.25f)
            else -> -turn(2 * p - 0.5f)
        }
    }

    companion object {
        fun random(): FlightPath {
            val r = Random.Default
            return FlightPath(
                rx = 45f + r.nextFloat() * 30f, // не залетает за правый край
                ry = 20f + r.nextFloat() * 45f,
                dir = if (r.nextBoolean()) 1f else -1f,
                k = listOf(1, 1, 2, 3).random(r),
                ms = 1900 + r.nextInt(500),
                flaps = 5 + r.nextInt(2),
            )
        }
    }
}

/** Снег поверх фона. На слабом телефоне снежинок меньше. */
@Composable
fun Snow(alpha: Float = 0.6f) {
    val app = CrowApp.instance
    val on by app.snow.collectAsState()
    if (!on) return
    val count = if (app.models.ramGb < 6.0) 26 else 55
    val flakes = remember(count) {
        val rnd = Random(7)
        List(count) { floatArrayOf(rnd.nextFloat(), rnd.nextFloat(), 0.6f + rnd.nextFloat() * 1.8f, rnd.nextFloat(), 0.5f + rnd.nextFloat()) }
    }
    val t by rememberInfiniteTransition(label = "snow").animateFloat(
        0f, 1f, infiniteRepeatable(tween(30000, easing = LinearEasing), RepeatMode.Restart), label = "t",
    )
    Canvas(Modifier.fillMaxSize()) {
        flakes.forEach { f ->
            val (x0, y0, sz, ph, speed) = f
            val y = ((y0 + t * 6f * speed) % 1f) * size.height
            val x = (x0 + 0.02f * sin((t * 40f * speed + ph * 6.28f).toDouble()).toFloat()) * size.width
            drawCircle(Pal.Text.copy(alpha = alpha), radius = sz * 2.2f, center = Offset(x, y))
        }
    }
}

private operator fun FloatArray.component5() = this[4]


/** Ворон радуется «Готово»: выглядывает в углу, подпрыгивает два раза и прячется. */
@Composable
fun CrowCheer(modifier: Modifier = Modifier) {
    val n by CrowApp.instance.cheers.collectAsState()
    if (n == 0) return
    val hop = remember { Animatable(0f) }
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(n) {
        alpha.snapTo(0f); hop.snapTo(0f)
        alpha.animateTo(1f, tween(150))
        repeat(2) { hop.animateTo(-14f, tween(140, easing = FastOutSlowInEasing)); hop.animateTo(0f, tween(160)) }
        kotlinx.coroutines.delay(500)
        alpha.animateTo(0f, tween(300))
    }
    val d = LocalDensity.current.density
    CrowPicture(
        modifier
            .navigationBarsPaddingCompat()
            .size(64.dp)
            .graphicsLayer { translationY = hop.value * d; this.alpha = alpha.value },
    )
}

private fun Modifier.navigationBarsPaddingCompat() = this.then(Modifier.padding(end = 16.dp, bottom = 84.dp))
