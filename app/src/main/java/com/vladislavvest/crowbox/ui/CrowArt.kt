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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.layout.onGloballyPositioned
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
    /** Стоящий ворон целиком (tools/art/bake_crows.py). Полёт и позы отдельно, листами кадров. */
    fun res(skin: String): Int = when (skin) {
        "newyear" -> R.drawable.crow_newyear_stand
        "grey" -> R.drawable.crow_grey_stand
        "white" -> R.drawable.crow_white_stand
        else -> R.drawable.crow_black_stand
    }

    /** Лист полёта: 12 кадров взмаха, 4 в ряд. Новогодний — это чёрный в наряде, см. [Wear]. */
    fun flight(skin: String): Int = when (skin) {
        "grey" -> R.drawable.crow_grey_fly
        "white" -> R.drawable.crow_white_fly
        else -> R.drawable.crow_black_fly
    }

    /** Лист поз (см. [Pose]): 9 клеток, 3 в ряд. */
    fun poses(skin: String): Int = when (skin) {
        "grey" -> R.drawable.crow_grey_pose
        "white" -> R.drawable.crow_white_pose
        else -> R.drawable.crow_black_pose
    }

    /** Снег на стоящем вороне: тонкий слой и сугробы. У новогоднего лежит на шапке. */
    fun snow(skin: String): Pair<Int, Int> =
        if (skin == "newyear") R.drawable.snow_newyear_1 to R.drawable.snow_newyear_2 else R.drawable.snow_plain_1 to R.drawable.snow_plain_2
}

/** Картинка выбранного ворона. */
@Composable
fun CrowPicture(modifier: Modifier = Modifier, skin: String? = null) {
    val current by CrowApp.instance.crowSkin.collectAsState()
    Image(painterResource(CrowSkins.res(skin ?: current)), contentDescription = tr("Ворон", "Crow"), modifier = modifier)
}

/** Летящий ворон: взмах из 17 шагов по готовым кадрам. Пока лист не прочитан, [ready] = false и рисовать нечего. */
class FlyingArt {
    internal var sheet by mutableStateOf<ImageBitmap?>(null)
    internal var poses by mutableStateOf<ImageBitmap?>(null)
    internal var wear by mutableStateOf<Wear?>(null)
    val ready get() = sheet != null

    /** Ворон в позе. Лист ещё не прочитан — false. */
    fun DrawScope.draw(pose: Pose, sway: Sway? = null): Boolean {
        val img = poses ?: return false
        val cell = img.width / 3
        val side = size.minDimension.toInt()
        drawImage(img, srcOffset = IntOffset(pose.ordinal % 3 * cell, pose.ordinal / 3 * cell), srcSize = IntSize(cell, cell), dstSize = IntSize(side, side), filterQuality = FilterQuality.Medium)
        wear?.apply { pose(pose, sway) }
        return true
    }

    /** [flap] — фаза взмаха в радианах, полный взмах за 2π. Начало и конец: крылья подняты. Рисует в квадрат размером с холст. */
    fun DrawScope.draw(flap: Float, sway: Sway? = null) {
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
        translate(top = side * 0.012f * cos(flap)) { wear?.apply { fly(sway) } }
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
        suspend fun read(id: Int) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { ImageBitmap.imageResource(res, id).also { it.prepareToDraw() } }
        art.wear = if (skin == "newyear") Wear(read(R.drawable.crow_newyear_wear).asAndroidBitmap()) else null
        art.poses = read(CrowSkins.poses(skin))
        art.sheet = read(CrowSkins.flight(skin))
    }
    return art
}

/**
 * Ворон на главном: тап — тихое «кар» (каждый раз другим тоном) и сразу список заданий.
 * Выбрали дело ([errands] выросло) — ворон улетает его выполнять: плавный круг по экрану.
 */
@Composable
fun FlyingCrow(size: Dp, stage: CrowStage, modifier: Modifier = Modifier, errands: Int = 0, onTap: () -> Unit) {
    val flight = remember { Animatable(0f) }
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
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val still = rememberStill()
    val art = rememberFlyingArt(skin)
    val sway = remember { Sway() }
    val dressed = art.wear != null
    // помпон и шарф колышутся от ветра и отстают, когда ворон двигается
    LaunchedEffect(dressed, still) {
        if (!dressed || still) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            var last = androidx.compose.runtime.withFrameNanos { it }
            var t = 0f
            var x = stage.x; var turn = 0f; var push = 0f
            while (true) androidx.compose.runtime.withFrameNanos { now ->
                val dt = ((now - last) / 1e9f).coerceIn(0.001f, 0.05f); last = now; t += dt
                val turned = tilt.value + stage.lean * stage.face
                val speed = (stage.x - x) / density.density / dt * stage.face / 90f + (turned - turn) / dt / 160f
                x = stage.x; turn = turned
                push += (speed.coerceIn(-1f, 1f) - push) * 0.3f
                sway.step(t, dt, push, flight.value > 0f)
            }
        }
    }
    // моргает сам по себе, что бы ни делал
    LaunchedEffect(still) {
        if (still) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            blink.snapTo(0f)
            while (true) {
                kotlinx.coroutines.delay(1800L + Random.nextLong(2700L))
                repeat(if (Random.nextInt(4) == 0) 2 else 1) {
                    blink.animateTo(1f, tween(90)); kotlinx.coroutines.delay(90); blink.animateTo(0f, tween(150)); kotlinx.coroutines.delay(110)
                }
            }
        }
    }
    suspend fun shake() {
        puff.animateTo(1f, tween(160))
        for (d in listOf(7f, -7f, 6f, -5f, 3f)) tilt.animateTo(d, tween(75))
        tilt.animateTo(0f, tween(80))
        puff.animateTo(0f, tween(220))
    }
    suspend fun dropSnow() { snowFall.snapTo(0f); snowFall.animateTo(1f, tween(900, easing = LinearEasing)); snowAmount = 0f; snowFall.snapTo(0f) }
    // полетел или встал в другую позу: снег на спине лежал бы мимо, поэтому осыпается
    LaunchedEffect(snowOn) {
        androidx.compose.runtime.snapshotFlow { stage.pose != null || flying }.collect { if (it && snowAmount > 0f && !snowFall.isRunning) dropSnow() }
    }
    // дело выбрано: окно закрылось, и ворон полетел
    // шапку прокрутили и вернули — это не новое дело, второй раз не летит
    val flown = remember { intArrayOf(errands) }
    LaunchedEffect(errands) {
        if (errands == flown[0]) return@LaunchedEffect
        flown[0] = errands
        if (still || !art.ready) return@LaunchedEffect
        try {
            stage.act(byHand = true) {
                path = FlightPath.random()
                flight.snapTo(0f)
                flight.animateTo(1f, tween(path.ms, easing = LinearEasing))
                atHome()
            }
        } finally {
            // полёт прервали: ворон не зависает в воздухе
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { flight.snapTo(0f) }
        }
    }
    // говорит — открывает клюв
    LaunchedEffect(stage.saying) {
        if (stage.saying != null && !still && !stage.busy && !flight.isRunning && snowAmount < 0.1f) stage.act { caw(2) }
    }
    // всё ниже работает, только пока экран открыт (при свёрнутом приложении ничего не считается)
    LaunchedEffect(snowOn, still) {
        if (!snowOn) { snowAmount = 0f; return@LaunchedEffect }
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            var had = false
            while (true) {
                // стряхнул — минуту-другую ходит чистый, потом его засыпает снова
                if (had && snowAmount == 0f) kotlinx.coroutines.delay(60_000L + Random.nextLong(60_000L))
                kotlinx.coroutines.delay(7000)
                had = true
                if (snowAmount < 1f) snowAmount = (snowAmount + 0.12f).coerceAtMost(1f)
            }
        }
    }
    LaunchedEffect(still) {
        if (still) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            // приложение свернули посреди дела — ворон снова на своём месте
            if (!stage.busy) stage.atHome()
            var last = -1
            var grumbled = false
            while (true) {
                kotlinx.coroutines.delay(4000L + Random.nextLong(6000L))
                Cheese.refill(System.currentTimeMillis())
                // просит поддержать автора: стоит на месте, чтобы облачко с кнопкой не прыгало за ним
                if (flight.isRunning || stage.busy || (stage.asking && stage.saying != null)) continue
                // много снега — ворон стряхивает его и ворчит на погоду, если не занят другим разговором
                if (snowAmount > 0.7f) {
                    launch { dropSnow() }
                    shake(); last = 2
                    if (stage.saying == null && (!grumbled || Random.nextInt(2) == 0)) { grumbled = true; com.vladislavvest.crowbox.data.CrowDeeds.say("snow") }
                    continue
                }
                // пока снег копится, ворон только стоит и поглядывает: иначе он стряхивал бы его, не накопив
                val all = if (snowAmount > 0.1f) 4 else 4 + CrowStage.KINDS
                var move = Random.nextInt(all)
                if (move == last) move = (move + 1) % all
                last = move
                if (move >= 4) {
                    // человек может прервать ворона, это не должно остановить остальную жизнь
                    if (art.poses != null) launch { stage.idle(move - 4) }.join()
                    continue
                }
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
                    2 -> if (snowAmount < 0.1f) shake() // со снегом встряхнётся, когда накопится
                    else -> { // оглянулся в другую сторону
                        look.animateTo(-1f, tween(180))
                        kotlinx.coroutines.delay(900)
                        look.animateTo(1f, tween(180))
                    }
                }
            }
        }
    }
    val thin = ImageBitmap.imageResource(CrowSkins.snow(skin).first).asAndroidBitmap()
    val thick = ImageBitmap.imageResource(CrowSkins.snow(skin).second).asAndroidBitmap()
    CrowPicture(
        // наряд новогоднего рисуется отдельно, чтобы колыхался
        skin = if (dressed) "black" else null,
        modifier = modifier
            .zIndex(10f)
            .size(size)
            .onGloballyPositioned { c ->
                stage.density = density.density
                stage.side = c.size.width.toFloat()
                stage.header?.takeIf { it.isAttached }?.let { stage.home = it.localPositionOf(c, Offset.Zero) }
            }
            .drawWithContent {
                drawContent()
                val t = snowFall.value
                if (t <= 0f || snowAmount < 0.3f) return@drawWithContent
                // комья летят со спины в стороны и падают
                val s = this.size.width
                for (n in 0 until 16) {
                    val from = n / 15f
                    val x = s * (0.18f + 0.56f * from + (from - 0.5f) * 0.7f * t)
                    val y = s * (0.72f - 0.3f * from - (0.1f + n % 4 * 0.05f) * sin(PI.toFloat() * t) + 0.35f * t * t)
                    drawCircle(Color.White, (1.4f + n % 3 * 0.9f) * density.density, Offset(x, y), alpha = (1f - t * t) * 0.95f)
                }
            }
            .graphicsLayer {
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, CrowStage.PIVOT)
                scaleY = (1f + puff.value * 0.06f) * stage.scale
                val t = flight.value
                if (t > 0f) {
                    // разгоняется и тормозит плавно
                    val a = 2 * PI.toFloat() * GLIDE.transform(t)
                    val face = path.face(a)
                    // взлететь мог и с вывески: по дороге возвращается на своё место
                    val left = 1f - GLIDE.transform(t)
                    translationX = stage.x * left + path.rx * density.density * (1 - cos(a))
                    translationY = stage.y * left + path.ry * density.density * path.dir * sin(path.k * a) / if (path.k == 1) 1f else 1.4f
                    val k = 1f + (stage.scale - 1f) * left
                    scaleX = face * k
                    scaleY = k
                    // клюв смотрит туда, куда летит; у самой ветки ворон выравнивается
                    val level = minOf(1f, a / 0.6f, (2 * PI.toFloat() - a) / 0.6f)
                    rotationZ = (path.dir * path.k * cos(path.k * a) * 10f).coerceIn(-18f, 18f) * face * level
                } else {
                    scaleX = look.value * stage.face * stage.scale
                    translationX = stage.x
                    translationY = stage.y + hop.value * density.density
                    rotationZ = tilt.value + stage.lean * stage.face
                }
            }
            .drawWithContent {
                if (flying && art.ready) {
                    // целое число взмахов за полёт: взлетает и садится с поднятыми крыльями
                    with(art) { draw(flight.value * 2 * PI.toFloat() * path.flaps, sway) }
                    return@drawWithContent
                }
                stage.pose?.let { p -> if (with(art) { draw(p, sway) }) return@drawWithContent }
                drawContent()
                if (blink.value > 0f) eyelid(blink.value, skin)
                val wear = art.wear
                wear?.apply { stand(sway) }
                // снег сначала ложится тонко, потом нарастает; когда ворон встряхнётся, осыпается
                val lying = snowAmount
                if (lying > 0.01f) {
                    val fall = snowFall.value
                    translate(top = fall * this.size.height * 0.3f) {
                        val a = (lying * 2).coerceAtMost(1f) * (1f - fall)
                        val b = (lying * 2 - 1).coerceIn(0f, 1f) * (1f - fall)
                        if (wear != null) with(wear) { snow(thin, a, sway); snow(thick, b, sway) }
                        else for ((img, alpha) in listOf(thin to a, thick to b)) {
                            drawImage(img.asImageBitmap(), dstSize = IntSize(this@drawWithContent.size.width.toInt(), this@drawWithContent.size.height.toInt()), alpha = alpha, filterQuality = FilterQuality.Medium)
                        }
                    }
                }
            }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                CrowApp.instance.prefs.crowTapped = true
                Sfx.cawTap()
                onTap()
            },
    )
}

/** Веки смыкаются на глазу стоящего ворона: верхнее почти до конца, нижнее чуть навстречу. [shut] — 0..1. */
private fun DrawScope.eyelid(shut: Float, skin: String) {
    val k = size.minDimension / 512f
    val c = Offset(407.4f * k, 218.6f * k)
    val r = 9.8f * k
    val (lid, line) = if (skin == "white") Color(0xFFCDBB9E) to Color(0xFF6E6258) else Color(0xFF565A62) to Color(0xFF141518)
    clipPath(Path().apply { addOval(Rect(c, r)) }) {
        val seam = c.y + r * 0.35f
        val top = c.y - r + (seam - c.y + r) * shut
        val low = c.y + r - (c.y + r - seam) * shut
        drawRect(lid, Offset(c.x - r, c.y - r), Size(r * 2, top - c.y + r))
        drawRect(lid, Offset(c.x - r, low), Size(r * 2, c.y + r - low))
        // ресничный край чуть выгнут вниз
        drawArc(line, 20f, 140f, false, Offset(c.x - r, top - r * 1.75f), Size(r * 2, r * 2), style = androidx.compose.ui.graphics.drawscope.Stroke(2.4f * k))
    }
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
        // с фразой ворон задерживается, чтобы её успели прочитать
        val said = com.vladislavvest.crowbox.data.CrowDeeds.last.value?.takeIf { it.deed == "done" && CrowApp.instance.prefs.crowTalk }
        kotlinx.coroutines.delay(if (said == null) 500L else (com.vladislavvest.crowbox.data.CrowSays.seconds(said.text) * 700).toLong())
        alpha.animateTo(0f, tween(300))
    }
    val d = LocalDensity.current.density
    val said by com.vladislavvest.crowbox.data.CrowDeeds.last.collectAsState()
    androidx.compose.foundation.layout.Row(
        modifier.navigationBarsPaddingCompat().graphicsLayer { this.alpha = alpha.value },
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        said?.takeIf { it.deed == "done" }?.let {
            androidx.compose.foundation.layout.Box(
                Modifier.widthIn(max = 220.dp).clip(Corner).background(Pal.Paper).padding(horizontal = 12.dp, vertical = 8.dp),
            ) { Text(it.text, style = androidx.compose.material3.MaterialTheme.typography.bodyMedium, color = Pal.Night) }
        }
        CrowPicture(Modifier.size(64.dp).graphicsLayer { translationY = hop.value * d })
    }
}

private fun Modifier.navigationBarsPaddingCompat() = this.then(Modifier.padding(end = 16.dp, bottom = 84.dp))
