package com.vladislavvest.crowbox.ui

import com.vladislavvest.crowbox.tr

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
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
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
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
    /** Рисунки ворона (tools/art/bake_flat_crows.py): стоит, моргает, а в полёте тело и два крыла отдельно. */
    enum class Frame { STAND, BLINK, BODY, NEAR, FAR }

    fun res(skin: String, frame: Frame = Frame.STAND): Int = when (skin) {
        "newyear" -> when (frame) { Frame.STAND -> R.drawable.crow_newyear_stand; Frame.BLINK -> R.drawable.crow_newyear_blink; Frame.BODY -> R.drawable.crow_newyear_body; Frame.NEAR -> R.drawable.crow_newyear_near; Frame.FAR -> R.drawable.crow_newyear_far }
        "grey" -> when (frame) { Frame.STAND -> R.drawable.crow_grey_stand; Frame.BLINK -> R.drawable.crow_grey_blink; Frame.BODY -> R.drawable.crow_grey_body; Frame.NEAR -> R.drawable.crow_grey_near; Frame.FAR -> R.drawable.crow_grey_far }
        "white" -> when (frame) { Frame.STAND -> R.drawable.crow_white_stand; Frame.BLINK -> R.drawable.crow_white_blink; Frame.BODY -> R.drawable.crow_white_body; Frame.NEAR -> R.drawable.crow_white_near; Frame.FAR -> R.drawable.crow_white_far }
        else -> when (frame) { Frame.STAND -> R.drawable.crow_black_stand; Frame.BLINK -> R.drawable.crow_black_blink; Frame.BODY -> R.drawable.crow_black_body; Frame.NEAR -> R.drawable.crow_black_near; Frame.FAR -> R.drawable.crow_black_far }
    }

    /** Где на стоящем вороне копится снег (в долях 200×200): голова и спина. У новогоднего — шапка. */
    fun snowSpots(skin: String): List<Pair<Float, Float>> = when (skin) {
        "newyear" -> listOf(92f to 15f, 100f to 14f, 108f to 14f, 116f to 15f, 124f to 18f, 140f to 22f, 148f to 25f, 156f to 35f, 164f to 43f)
        else -> listOf(116f to 26f, 124f to 23f, 132f to 21f, 140f to 20f, 148f to 22f, 68f to 89f, 76f to 79f, 84f to 74f, 92f to 69f)
    }
}

/** Картинка выбранного ворона. */
@Composable
fun CrowPicture(modifier: Modifier = Modifier, skin: String? = null, frame: CrowSkins.Frame = CrowSkins.Frame.STAND) {
    val current by CrowApp.instance.crowSkin.collectAsState()
    Image(painterResource(CrowSkins.res(skin ?: current, frame)), contentDescription = tr("Ворон", "Crow"), modifier = modifier)
}

/** Летящий ворон из трёх рисунков. Крыло поворачивается вокруг плеча и «складывается» по высоте, поэтому взмах плавный. */
class FlyingArt(val body: ImageBitmap, val near: ImageBitmap, val far: ImageBitmap) {
    /** [flap] — фаза взмаха в радианах, полный взмах за 2π. Рисует в квадрат размером с холст. */
    fun DrawScope.draw(flap: Float) {
        val up = (cos(flap) + 1f) / 2f
        val u = size.minDimension / 300f
        val side = IntSize(size.minDimension.toInt(), size.minDimension.toInt())
        fun wing(img: ImageBitmap, x: Float, y: Float, k: Float) {
            var open = (1.8f * up - 0.8f) * k
            if (kotlin.math.abs(open) < 0.06f) open = if (open < 0f) -0.06f else 0.06f
            val shoulder = Offset(x * u, y * u)
            withTransform({
                rotate(if (open > 0f) -14f * (1f - up) else 0f, shoulder)
                scale(1f, open, shoulder)
            }) { drawImage(img, dstSize = side, filterQuality = FilterQuality.Medium) }
        }
        // тело чуть приподнимается, когда крылья идут вниз
        translate(top = 8f * u * cos(flap)) {
            wing(far, 172f, 146f, 0.9f)
            drawImage(body, dstSize = side, filterQuality = FilterQuality.Medium)
            wing(near, 140f, 196f, 1f)
        }
    }
}

@Composable
fun rememberFlyingArt(skin: String): FlyingArt {
    val body = ImageBitmap.imageResource(CrowSkins.res(skin, CrowSkins.Frame.BODY))
    val near = ImageBitmap.imageResource(CrowSkins.res(skin, CrowSkins.Frame.NEAR))
    val far = ImageBitmap.imageResource(CrowSkins.res(skin, CrowSkins.Frame.FAR))
    return remember(body, near, far) { FlyingArt(body, near, far) }
}

/**
 * Ворон на главном: тап — тихое «кар» (каждый раз другим тоном)
 * и плавный кружок по экрану, потом открывается меню заданий.
 */
@Composable
fun FlyingCrow(size: Dp, modifier: Modifier = Modifier, onLanded: () -> Unit) {
    val angle = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    // траектория каждый раз новая: размах, направление и фигура (овал, восьмёрка, волна)
    var path by remember { mutableStateOf(FlightPath()) }
    val a = angle.value
    val rx = with(density) { path.rx.dp.toPx() }
    val ry = with(density) { path.ry.dp.toPx() }
    val dx = rx * (1 - cos(a))
    val dy = ry * path.dir * sin(path.k * a) / if (path.k == 1) 1f else 1.4f
    // куда летит сейчас: вправо или влево, вверх или вниз
    val vx = sin(a)
    val vy = path.dir * path.k * cos(path.k * a)
    val flying = a > 0f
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
                if (angle.isRunning) continue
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
    // на месте иногда моргает (второй рисунок), в полёте крылья машут кодом
    val frame = if (blink.value > 0.4f) CrowSkins.Frame.BLINK else CrowSkins.Frame.STAND
    val art = rememberFlyingArt(skin)
    val spots = remember(skin) { CrowSkins.snowSpots(skin) }
    CrowPicture(
        frame = frame,
        modifier = modifier
            .zIndex(10f)
            .size(size)
            .graphicsLayer {
                translationX = dx
                translationY = dy
                scaleX = if (flying && vx < 0f) -1f else if (flying) 1f else look.value
                scaleY = 1f + puff.value * 0.06f
                if (!flying) { translationY = dy + hop.value * density.density }
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0.85f)
                rotationZ = if (flying) (vy * 10f * if (vx < 0f) -1f else 1f).coerceIn(-18f, 18f) else tilt.value
            }
            .drawWithContent {
                if (flying) {
                    // целое число взмахов за полёт: взлетает и садится с поднятыми крыльями
                    with(art) { draw(a * path.flaps) }
                    return@drawWithContent
                }
                drawContent()
                val u = this.size.width / 200f
                // снежная шапка на голове и спине
                val a = snowAmount
                if (a > 0.01f) {
                    val fall = snowFall.value
                    val alpha = (1f - fall) * 0.95f
                    val dy = fall * 60f * u
                    spots.forEachIndexed { i, (x, y) ->
                        val k = ((a * 9f) - i * 0.35f).coerceIn(0f, 1f)
                        if (k > 0f) drawCircle(Color.White.copy(alpha = alpha * (0.75f + 0.25f * k)), radius = (2.2f + 2.6f * k) * u, center = Offset(x * u + (i % 2) * fall * 6f * u, (y - 1.5f * k) * u + dy * (0.7f + (i % 3) * 0.2f)))
                    }
                }
            }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                Sfx.cawTap()
                // задания открываются сразу, а ворон в это время летает
                onLanded()
                if (!angle.isRunning) scope.launch {
                    path = FlightPath.random()
                    angle.snapTo(0f)
                    angle.animateTo(2 * PI.toFloat(), tween(path.ms, easing = LinearOutSlowInEasing))
                    angle.snapTo(0f)
                }
            },
    )
}

private class FlightPath(val rx: Float = 70f, val ry: Float = 40f, val dir: Float = 1f, val k: Int = 1, val ms: Int = 1500, val flaps: Int = 5) {
    companion object {
        fun random(): FlightPath {
            val r = Random.Default
            return FlightPath(
                rx = 45f + r.nextFloat() * 70f,
                ry = 20f + r.nextFloat() * 45f,
                dir = if (r.nextBoolean()) 1f else -1f,
                k = listOf(1, 1, 2, 3).random(r),
                ms = 1700 + r.nextInt(900),
                flaps = 5 + r.nextInt(3),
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
