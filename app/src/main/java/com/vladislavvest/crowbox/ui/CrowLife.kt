package com.vladislavvest.crowbox.ui

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.MutatorMutex
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import com.vladislavvest.crowbox.data.CrowDeeds
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/** Позы на листе crow_*_pose.webp, 3 в ряд. Порядок такой же, как в tools/art/bake_crows.py. */
enum class Pose { STEP1, STEP2, STEP3, PREEN, SCRATCH, CROUCH, JUMP, PECK, CAW }

/** Сыр на вывеске: сколько раз его трогали и сколько уже отъедено. Живёт, пока открыто приложение. */
object Cheese {
    const val WHOLE = 0
    const val CRUMBS = 5

    /** Сколько раз куснули каждый из двух кусочков. */
    val bites = mutableStateListOf(WHOLE, WHOLE)
    private var taps = 0
    private var lastTap = 0L

    /** Чем чаще трогают сыр, тем злее ворон: 1 ворчит, 2 ругается, 3 в ярости. Минуту не трогали — остыл. */
    fun anger(now: Long): Int {
        if (now - lastTap > CALM) taps = 0
        lastTap = now
        taps++
        return when { taps <= 2 -> 1; taps <= 6 -> 2; else -> 3 }
    }

    fun bite(i: Int) { bites[i] = (bites[i] + 1).coerceAtMost(CRUMBS) }

    /** Съеденный сыр ворон меняет на новый, когда его давно не трогают. */
    fun refill(now: Long) {
        if (now - lastTap > CALM) bites.indices.forEach { if (bites[it] >= CRUMBS - 1) bites[it] = WHOLE }
    }

    private const val CALM = 60_000L
}

/** Крошка сыра: насколько отлетела вбок от кусочка [from], размер, оттенок. */
class Crumb(val dx: Float, val r: Float, val tint: Int, val from: Int)

/**
 * Жизнь ворона на главном: где он стоит, в какой позе и что делает сейчас.
 * Смещения считаются от его обычного места и читаются только при рисовании, экран не пересобирается.
 */
class CrowStage {
    var x by mutableFloatStateOf(0f)
    var y by mutableFloatStateOf(0f)
    var scale by mutableFloatStateOf(1f)
    /** 1 — клювом вправо, -1 — влево. */
    var face by mutableFloatStateOf(1f)
    var lean by mutableFloatStateOf(0f)
    /** null — обычный стоящий ворон. */
    var pose by mutableStateOf<Pose?>(null)
    var onSign by mutableStateOf(false)
    /** Крошки летят от кусочка [crumbsAt], 0..1. */
    var crumbs by mutableFloatStateOf(0f)
    var crumbsAt by mutableIntStateOf(0)
    /** Крошки, которые сейчас летят, и те, что уже лежат под вывеской. */
    var falling by mutableStateOf(emptyList<Crumb>())
    val lying = mutableStateListOf<Crumb>()
    private var lastCrumb = 0L

    private fun drop(i: Int): List<Crumb> = List(5) { Crumb((Random.nextFloat() - 0.5f) * 46 * density, (1.3f + Random.nextFloat() * 1.5f) * density, Random.nextInt(3), i) }
    private fun settle(new: List<Crumb>) {
        lying += new
        while (lying.size > 40) lying.removeAt(0)
        lastCrumb = System.currentTimeMillis()
    }
    /** Полежали и пропали: ворон подъедает по одной, когда сыр давно не трогали. */
    fun tidyCrumbs(now: Long) { if (lying.isNotEmpty() && now - lastCrumb > CRUMBS_LIE) lying.removeAt(0) }

    /** Что сейчас написано в облачке: ворон открывает клюв, когда говорит. */
    var saying by mutableStateOf<String?>(null)
    /** В облачке просьба поддержать автора: под фразой кнопка. */
    var asking by mutableStateOf(false)
    /** Где на шапке лежат кусочки сыра. */
    var cheeses by mutableStateOf(listOf(Rect.Zero, Rect.Zero))

    var header: LayoutCoordinates? = null
    var home = Offset.Zero
    var side = 0f
    var density = 1f
    var busy = false
        private set
    private val turn = MutatorMutex()

    /** Дело от человека прерывает то, что ворон затеял сам. Прерванный ворон не застывает в чужой позе. */
    suspend fun act(byHand: Boolean = false, what: suspend CrowStage.() -> Unit) = turn.mutate(if (byHand) MutatePriority.UserInput else MutatePriority.Default) {
        busy = true
        try { pose = null; lean = 0f; what() } finally { pose = null; lean = 0f; crumbs = 0f; busy = false }
    }

    fun atHome() { x = 0f; y = 0f; scale = 1f; face = 1f; pose = null; onSign = false }

    suspend fun hold(p: Pose?, ms: Long) { pose = p; delay(ms) }

    /** Идёт на [dx] точек экрана от места, где стоит; смотрит туда, куда идёт. */
    suspend fun walk(dx: Float) {
        val from = x
        face = if (dx < 0) -1f else 1f
        val ms = (abs(dx) / density * 17).toInt().coerceAtLeast(260)
        animate(0f, 1f, animationSpec = tween(ms, easing = LinearEasing)) { t, _ ->
            x = from + dx * t
            val beat = (t * ms / STEP_MS).toInt()
            pose = WALK[beat % WALK.size]
            lean = if (beat % 2 == 0) 0.8f else -0.8f
        }
        pose = null; lean = 0f
    }

    private suspend fun leap(tx: Float, ty: Float, k: Float, look: Float) {
        val (x0, y0, k0) = Triple(x, y, scale)
        face = if (tx < x0) -1f else 1f
        hold(Pose.CROUCH, 170)
        pose = Pose.JUMP
        val up = 46 * density
        animate(0f, 1f, animationSpec = tween(430, easing = AIR)) { t, _ ->
            x = x0 + (tx - x0) * t
            y = y0 + (ty - y0) * t - up * sin(PI * t).toFloat()
            scale = k0 + (k - k0) * t
        }
        face = look
        hold(Pose.CROUCH, 130)
        pose = null
    }

    /** Запрыгнуть на вывеску так, чтобы клюв был над кусочком сыра [i]. */
    suspend fun toSign(i: Int) {
        val c = cheeses[i]
        if (c.isEmpty || side == 0f) return
        val look = if (i == 0) -1f else 1f
        val tx = c.center.x - home.x - side * (0.5f + look * SMALL * (BEAK - 0.5f))
        val ty = c.top + 4 * density - home.y - side * (PIVOT + SMALL * (FEET - PIVOT))
        if (onSign && abs(tx - x) < 2 * density) { face = look; return }
        leap(tx, ty, SMALL, look)
        onSign = true
    }

    suspend fun toHome() {
        if (x == 0f && y == 0f) { face = 1f; return }
        if (onSign) { leap(0f, 0f, 1f, 1f); onSign = false } else walk(-x)
        face = 1f
    }

    /** Каркает: клюв открывается несколько раз. */
    suspend fun caw(times: Int, angry: Boolean = false) = repeat(times) {
        pose = Pose.CAW
        animate(0f, 1f, animationSpec = tween(if (angry) 230 else 300, easing = LinearEasing)) { t, _ -> lean = sin(t * PI * 2).toFloat() * if (angry) 3.5f else 1.2f }
        hold(null, if (angry) 90 else 150)
    }

    /** Клюёт сыр под собой; [bite] — откусывает. */
    suspend fun peck(i: Int, times: Int, bite: Boolean) {
        repeat(times) { n ->
            pose = Pose.PECK
            crumbsAt = i
            falling = drop(i)
            if (bite && n == 0) Cheese.bite(i)
            animate(0f, 1f, animationSpec = tween(420, easing = LinearEasing)) { t, _ -> crumbs = t }
            crumbs = 0f
            settle(falling)
            hold(Pose.CROUCH, 130)
        }
        pose = null
    }

    /** Человек тронул сыр. Сначала ворон ворчит с места, потом прибегает и защищает, а сыр тем временем убывает. */
    suspend fun scold(i: Int, still: Boolean) {
        val anger = Cheese.anger(System.currentTimeMillis())
        CrowDeeds.say("cheese$anger")
        Sfx.cawTap()
        if (still) { Cheese.bite(i); settle(drop(i)); return }
        act(byHand = true) {
            // прыжок могли прервать на полпути
            if (!onSign && y != 0f) atHome()
            if (anger == 1 && !onSign) caw(2)
            toSign(i)
            if (anger > 1) caw(if (anger == 3) 4 else 2, angry = true)
            if (anger == 3) repeat(4) { face = -face; delay(110) }
            peck(i, if (anger == 3) 3 else 2, bite = true)
            delay(5000)
            toHome()
        }
    }

    /** Что-нибудь своё, пока никто не трогает. */
    suspend fun idle(kind: Int) = act {
        when (kind) {
            0 -> { // почесался
                pose = Pose.SCRATCH
                animate(0f, 1f, animationSpec = tween(1300, easing = LinearEasing)) { t, _ -> lean = sin(t * PI * 14).toFloat() * 1.3f }
            }
            1 -> { // чистит перья
                pose = Pose.PREEN
                animate(0f, 1f, animationSpec = tween(2000, easing = LinearEasing)) { t, _ -> lean = sin(t * PI * 10).toFloat() * 0.9f }
            }
            2 -> { // прошёлся и вернулся
                walk(-(16 + Random.nextInt(14)) * density) // дальше клюв ушёл бы за край
                delay(500 + Random.nextLong(900))
                toHome()
            }
            3 -> { hold(Pose.CROUCH, 500); hold(null, 100); hold(Pose.CROUCH, 260) } // присел, что-то высматривает
            4 -> caw(2)
            else -> { // запрыгнул на вывеску проверить сыр
                val i = Random.nextInt(2)
                toSign(i)
                if (!onSign) return@act
                delay(700)
                peck(i, 2 + Random.nextInt(2), bite = Random.nextInt(3) == 0)
                delay(1500 + Random.nextLong(2500))
                if (Random.nextBoolean()) { pose = Pose.PREEN; delay(1500); pose = null; delay(500) }
                toHome()
            }
        }
    }

    companion object {
        const val KINDS = 6
        private const val CRUMBS_LIE = 60_000L
        /** На вывеске ворон чуть меньше, чтобы на ней поместиться. */
        const val SMALL = 0.72f
        /** Вокруг какой высоты он наклоняется, где лапы и где кончик клюва, когда клюёт (доли холста). */
        const val PIVOT = 0.85f
        private const val FEET = 0.959f
        private const val BEAK = 0.866f
        private const val STEP_MS = 125
        private val WALK = arrayOf(Pose.STEP1, Pose.STEP2, Pose.STEP3, Pose.STEP2)
        private val AIR: Easing = FastOutSlowInEasing
    }
}
