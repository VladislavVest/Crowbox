package com.vladislavvest.netcrow

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Paint
import android.os.SystemClock
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.min
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/** Крыло на кадре 480 на 480: плечо, кончик, полуширина и насколько машет, в градусах. */
class Wing(val x: Float, val y: Float, val tipX: Float, val tipY: Float, val half: Float, val swing: Float)

/** Как устроен рисунок: где голова и туловище (они двигаются), где глаза. Остальное, например роутер, стоит на месте. */
enum class Pose(
    val art: Int, val lid: Int, val eyeTop: Int, val eyeBottom: Int,
    val headX: Float, val headY: Float, val headR: Float, val bodyX: Float, val bodyR: Float, vararg val wings: Wing,
) {
    /** Ворон из частей: тело, каска, крылья (tools/bake_puppet.py). Каска и вещи двигаются сами, а не сменой кадров. */
    DOLL(R.drawable.part_body, R.drawable.blink_body, 113, 212),
    // кадры сценок: у всех один масштаб и лапы в одной точке (tools/bake_frames.py)
    WRENCH(R.drawable.crow_wrench, R.drawable.blink_wrench, 125, 218),
    WIRE(R.drawable.crow_wire, R.drawable.blink_wire, 140, 230),
    SPARK(R.drawable.crow_spark),
    WHOLE(R.drawable.crow_whole, R.drawable.blink_whole, 120, 216),
    DOWN(R.drawable.crow_down, R.drawable.blink_down, 183, 251),
    SHRUG(R.drawable.crow_shrug, R.drawable.blink_shrug, 136, 228, Wing(112f, 286f, 28f, 286f, 60f, 7f), Wing(320f, 286f, 432f, 295f, 60f, -7f)),
    PHONE(R.drawable.crow_phone, R.drawable.blink_phone, 139, 233),
    RING(R.drawable.crow_ring, R.drawable.blink_ring, 122, 214),
    WAVE(R.drawable.crow_hello, R.drawable.blink_hello, 128, 216, 219f, 154f, 122f, 215f, 171f, Wing(345f, 262f, 422f, 132f, 68f, 11f)),
    // отдельные рисунки
    WAIT(R.drawable.crow_wait, R.drawable.blink_wait, 207, 296, 180f, 220f, 105f, 165f, 130f),
    JOY(R.drawable.crow_joy, 0, 0, 0, 205f, 135f, 100f, 210f, 170f, Wing(105f, 250f, 22f, 130f, 32f, -8f), Wing(358f, 245f, 452f, 125f, 52f, 8f)),
    ASK(R.drawable.crow_ask, R.drawable.blink_ask, 124, 210, 180f, 130f, 130f, 170f, 150f, Wing(315f, 235f, 380f, 325f, 45f, 7f)),
    LIGHT(R.drawable.crow_light, R.drawable.blink_light, 182, 270, 160f, 220f, 95f, 175f, 130f),
    BOX(R.drawable.crow_box, R.drawable.blink_box, 134, 229, 140f, 160f, 110f, 140f, 120f, Wing(250f, 270f, 365f, 255f, 45f, -5f)),
    LAMPS(R.drawable.crow_lamps, R.drawable.blink_lamps, 127, 222, 134f, 160f, 110f, 138f, 120f, Wing(240f, 270f, 355f, 285f, 45f, -5f)),
    LAMP(R.drawable.crow_red, R.drawable.blink_red, 176, 254, 155f, 170f, 110f, 150f, 120f),
    CABLE(R.drawable.crow_cable, R.drawable.blink_cable, 197, 266, 175f, 190f, 105f, 130f, 100f),
    BILL(R.drawable.crow_bill, R.drawable.blink_bill, 85, 190, 170f, 130f, 115f, 160f, 110f),
    PLUG(R.drawable.crow_plug, R.drawable.blink_plug, 142, 233, 150f, 170f, 105f, 130f, 100f),
    UNPLUG(R.drawable.crow_unplug, R.drawable.blink_unplug, 171, 251, 150f, 180f, 105f, 130f, 100f);

    constructor(art: Int, lid: Int = 0, top: Int = 0, bottom: Int = 0, vararg wings: Wing) :
        this(art, lid, top, bottom, 204f, 147f, 128f, 205f, 190f, *wings)
}

/** Что делает ворон из частей. Каждое действие начинается и кончается спокойной стойкой, кроме фонарика для поиска. */
enum class Play { IDLE, HAT, TAKE_TORCH, SWEEP, SHOW_TORCH, SHOW_WRENCH }

class Step(val pose: Pose, val ms: Long, val act: Play = Play.IDLE)

private infix fun Pose.of(ms: Int) = Step(this, ms.toLong())
private infix fun Play.of(ms: Int) = Step(Pose.DOLL, ms.toLong(), this)

private const val SWEEP = 3.9f

/** Что ворон делает на экране: сначала один раз intro, потом loop по кругу. still для телефонов без анимаций. */
enum class Scene(val still: Pose, val intro: List<Step>, val loop: List<Step>) {
    HELLO(Pose.DOLL, listOf(Play.IDLE of 500, Play.HAT of 3700), listOf(Play.IDLE of 15_000, Play.HAT of 3700)),
    SEARCH(Pose.DOLL, listOf(Play.TAKE_TORCH of 900), listOf(Play.SWEEP of (SWEEP * 1000).toInt())),
    FIX(Pose.WIRE, listOf(Pose.WRENCH of 700), listOf(Pose.WIRE of 1200, Pose.SPARK of 1000, Pose.WHOLE of 1300, Pose.WRENCH of 800)),
    SAD(Pose.SHRUG, listOf(Pose.DOWN of 1500), listOf(Pose.SHRUG of 3000, Pose.DOWN of 3500)),
    CALL(Pose.PHONE, listOf(Pose.PHONE of 1800), listOf(Pose.RING of 4500, Pose.PHONE of 2200)),
    PLUG(Pose.PLUG, emptyList(), listOf(Pose.PLUG of 1900, Pose.UNPLUG of 900)),
    UNPLUG(Pose.UNPLUG, emptyList(), listOf(Pose.UNPLUG of 1900, Pose.PLUG of 900)),
    WAIT(Pose.WAIT), JOY(Pose.JOY), ASK(Pose.ASK), LIGHT(Pose.LIGHT), BOX(Pose.BOX), LAMPS(Pose.LAMPS), LAMP(Pose.LAMP), CABLE(Pose.CABLE), BILL(Pose.BILL);

    constructor(one: Pose) : this(one, emptyList(), listOf(Step(one, Long.MAX_VALUE)))
}

/** По нажатию, по очереди. */
private val TRICKS = listOf(
    listOf(Play.SHOW_TORCH of 4700),
    listOf(Play.HAT of 3700),
    listOf(Play.SHOW_WRENCH of 2800),
    listOf(Pose.WAVE of 2100),
    listOf(Pose.JOY of 1500),
)

/**
 * Живой ворон из готовых рисунков: дышит, моргает, кивает, машет крылом, мягко меняет позу.
 * Рисунок натянут на сетку, и сетка чуть гнётся. Если в телефоне выключены анимации, стоит спокойно.
 */
class CrowView(context: Context) : View(context) {
    /** Часть ворона: рисунок и где он лежит на поле 480 на 480. */
    private inner class Part(id: Int, val x: Float, val y: Float) { val pic = load(id) }

    private val hat by lazy { Part(R.drawable.part_hat, 47f, 27f) }
    private val rest by lazy { Part(R.drawable.part_rest, 309f, 259f) }
    private val up by lazy { Part(R.drawable.part_up, 262f, 62f) }
    private val torch by lazy { Part(R.drawable.part_torch, 288f, 162f) }
    private val wrench by lazy { Part(R.drawable.part_wrench, 292f, 165f) }

    private class Art(val pose: Pose, val pic: Bitmap, val lid: Bitmap?)

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val mesh = FloatArray((N + 1) * (N + 1) * 2)
    private val arts = HashMap<Pose, Art>()
    private var now: Art? = null
    private var old: Art? = null
    private var since = 0L
    private var swapped = false
    private var oldSince = 0L
    private var blinkAt = 0L
    private var pokeAt = NEVER
    private var pokeSide = 1f

    private var steps = emptyList<Step>()
    private var at = 0
    private var loopFrom = 0
    private var trick = Random.nextInt(TRICKS.size)

    /** В телефоне могут быть выключены анимации. Меняется только в тестах. */
    internal var animated = { ValueAnimator.areAnimatorsEnabled() }
    /** Для тестов: застывшее время, мс от появления позы, и прикрытость век. */
    internal var frozen = -1L
    internal var frozenLid = -1f

    var scene: Scene? = null
        private set
    val pose get() = now?.pose

    private val next = Runnable { invalidate() }

    fun show(s: Scene) {
        if (scene == s) return
        scene = s
        if (animated()) play(s.intro + s.loop, s.intro.size)
        else play(listOf(Step(s.still, Long.MAX_VALUE)), 0)
    }

    private fun play(list: List<Step>, from: Int) {
        steps = list; loopFrom = from; at = 0
        arts.keys.retainAll(list.map { it.pose }.toSet())
        turnTo(list[0].pose)
    }

    /** Погладили: подпрыгнул, а если был без дела, ещё и показал сценку. */
    fun poke() {
        pokeAt = SystemClock.uptimeMillis()
        pokeSide = if (Random.nextBoolean()) 1f else -1f
        val s = scene
        if ((s == Scene.HELLO || s == Scene.JOY) && at >= loopFrom && steps[at].act == Play.IDLE && animated()) {
            val t = TRICKS[trick++ % TRICKS.size]
            play(listOf(Step(s.still, 500)) + t + s.loop, t.size + 1)
        }
        invalidate()
    }

    /** Для тестов: одна поза без сценки. */
    internal fun force(p: Pose, act: Play = Play.IDLE) { now = null; play(listOf(Step(p, Long.MAX_VALUE, act)), 0) }

    private fun turnTo(p: Pose) {
        val clock = SystemClock.uptimeMillis()
        if (now?.pose != p) {
            old = now; oldSince = since; swapped = now != null
            now = get(p)
            blinkAt = max(blinkAt, clock + 500)
        } else swapped = false
        since = clock
        invalidate()
    }

    private fun get(p: Pose) = arts.getOrPut(p) { Art(p, load(p.art), if (p.lid == 0) null else load(p.lid)) }

    private fun load(id: Int) = BitmapFactory.decodeResource(resources, id, BitmapFactory.Options().apply { inScaled = false })

    override fun onDraw(c: Canvas) {
        if (now == null) return
        val clock = if (frozen >= 0) since + frozen else SystemClock.uptimeMillis()
        val alive = frozen >= 0 || animated()
        if (alive && frozen < 0 && clock - since >= steps[at].ms) {
            at = if (at + 1 < steps.size) at + 1 else loopFrom
            turnTo(steps[at].pose)
        }
        val a = now!!
        val ms = clock - since
        val lid = if (!alive) 0f else if (frozenLid >= 0) frozenLid else blink(clock)
        // Старая поза приседает, на самом низу сменяется новой, и та распрямляется. Две позы сразу не видны никогда.
        val o = old
        if (alive && o != null && ms < DOWN) {
            art(c, o, clock - oldSince, clock, true, 1f - .1f * smooth(ms / DOWN), 0f)
        } else {
            old = null
            val u = (ms - DOWN) / RISE
            art(c, a, ms, clock, alive, if (!alive || !swapped || u >= 1f) 1f else 1f - .1f * (1 - u) * cos(u * 5f), lid)
        }
        if (!alive || frozen >= 0 || !isShown) return
        // дыханию хватает 30 кадров в секунду, полная плавность нужна только быстрым движениям
        val quick = old != null || lid > 0 || clock - pokeAt < 900 || ms < DOWN + RISE || steps[at].act != Play.IDLE || (a.pose == Pose.JOY && ms % JOY_LOOP < 1400)
        removeCallbacks(next)
        if (quick) postInvalidateOnAnimation() else postOnAnimationDelayed(next, 20)
        // следующий кадр готовим заранее, пока ворон стоит
        if (old == null) (steps.getOrNull(at + 1) ?: steps[loopFrom]).pose.let { if (it !in arts) post { get(it) } }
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

    /** 0 = глаза открыты, 1 = закрыты. Иногда моргает дважды подряд. */
    private fun blink(clock: Long): Float {
        val t = clock - blinkAt
        if (t < 0) return 0f
        if (t >= 210) {
            blinkAt = clock + if (Random.nextInt(5) == 0) 130 else Random.nextLong(2400, 5600)
            return 0f
        }
        return if (t < 70) t / 70f else if (t < 120) 1f else 1f - (t - 120) / 90f
    }

    private fun art(c: Canvas, a: Art, ms: Long, clock: Long, alive: Boolean, tall: Float, lid: Float) {
        val p = a.pose
        val t = if (alive) ms / 1000f else 0f
        val act = if (a !== now) Play.IDLE else if (alive) steps[at].act else Play.IDLE
        val save = c.save()
        c.scale(width / SIZE, height / SIZE)
        // приседает и чуть раздаётся вширь
        if (tall != 1f) c.scale(1f + (1f - tall) * .5f, tall, p.bodyX, FEET)
        bend(p, act, if (alive) ms else -1, clock)
        for (r in 0..N) for (k in 0..N) {
            warp(k * SIZE / N, r * SIZE / N)
            val i = (r * (N + 1) + k) * 2
            mesh[i] = wx; mesh[i + 1] = wy
        }
        if (p == Pose.DOLL) doll(c, a, act, t, lid) else body(c, a, lid)
        c.restoreToCount(save)
    }

    private fun body(c: Canvas, a: Art, lid: Float) {
        c.drawBitmapMesh(a.pic, N, N, mesh, 0, null, 0, paint)
        if (lid <= 0 || a.lid == null) return
        val p = a.pose
        val save = c.save()
        c.clipRect(0f, -SIZE, SIZE, shiftY(p) + p.eyeTop + (p.eyeBottom - p.eyeTop) * lid)
        c.drawBitmapMesh(a.lid, N, N, mesh, 0, null, 0, paint)
        c.restoreToCount(save)
    }

    /**
     * Части по порядку: крыло за телом, тело, каска, кисть поверх каски.
     * Одно крыло сменяется другим, только пока спрятано за телом, поэтому подмены не видно.
     */
    private fun doll(c: Canvas, a: Art, act: Play, t: Float, lid: Float) {
        // край каски, за который берётся кисть, и его место на голове
        warp(62f, 205f); val ax = wx; val ay = wy
        warp(BRIM_X, BRIM_Y); val bx = wx; val by = wy
        val tilt = deg(atan2(by - ay, bx - ax) - atan2(BRIM_Y - 205f, BRIM_X - 62f))
        warp(315f, 264f); val sx = wx; val sy = wy
        var hatX = 0f; var hatY = 0f; var hatTurn = 0f
        var shut = lid
        var hand = false
        when (act) {
            Play.IDLE -> arm(c, rest, 318f, 262f, sx - 17f, sy - 5f, sin(t * 1.1f) * 1.2f * min(t, 1f))
            Play.HAT -> {
                val lift = track(t, .75f, 0f, 1.25f, 1f, 2.35f, 1f, 2.8f, 0f)
                val sway = track(t, 1.15f, 0f, 1.45f, 1f, 1.75f, -1f, 2.05f, 1f, 2.35f, 0f)
                hatX = lift * 12f + sway * 13f
                hatY = -lift * 48f + abs(sway) * 5f
                hatTurn = lift * 5f + sway * 9f
                shut = max(lid, track(t, 1.2f, 0f, 1.35f, 1f, 2.15f, 1f, 2.3f, 0f))
                if (t < .2f) arm(c, rest, 318f, 262f, sx - 17f, sy - 5f, ease(t / .2f) * 34f)
                else if (t > 3.45f) arm(c, rest, 318f, 262f, sx - 17f, sy - 5f, (1 - ease((t - 3.45f) / .25f)) * 34f)
                else {
                    // кисть тянется к краю каски, держит её и опускается
                    val reach = track(t, .2f, 0f, .75f, 1f, 2.85f, 1f, 3.45f, 0f)
                    val vx = bx + hatX - 4f - sx; val vy = by + hatY - 4f - sy
                    val hold = deg(atan2(vy, vx) - atan2(HAND_Y, HAND_X))
                    armTurn = 178f + (hold - 178f) * reach
                    armSize = .55f + (hypot(vx, vy) / hypot(HAND_X, HAND_Y) - .55f) * reach
                    hand = reach > .93f
                    arm(c, up, 335f, 270f, sx, sy, armTurn, armSize)
                }
            }
            Play.TAKE_TORCH, Play.SWEEP, Play.SHOW_TORCH -> {
                val wave = { v: Float -> 30f + 24f * (1 - cos(v / SWEEP * 2 * PI.toFloat())) }
                val turn = when (act) {
                    Play.SWEEP -> wave(t)
                    Play.TAKE_TORCH -> track(t, .2f, 165f, .65f, 20f, .9f, 30f)
                    else -> if (t < .9f) track(t, .2f, 165f, .65f, 20f, .9f, 30f) else if (t < .9f + SWEEP * .75f) wave(t - .9f) else track(t, .9f + SWEEP * .75f, 54f, 4.4f, 165f)
                }
                val light = when (act) { Play.SWEEP -> 1f; Play.TAKE_TORCH -> ease((t - .7f) / .2f); else -> track(t, .7f, 0f, .9f, 1f, 3.7f, 1f, 3.85f, 0f) }
                if (act != Play.SWEEP && t < .2f) arm(c, rest, 318f, 262f, sx - 17f, sy - 5f, ease(t / .2f) * 34f)
                else if (act == Play.SHOW_TORCH && t > 4.4f) arm(c, rest, 318f, 262f, sx - 17f, sy - 5f, (1 - ease((t - 4.4f) / .3f)) * 34f)
                else {
                    if (light > 0) beam(c, sx, sy, turn, light)
                    arm(c, torch, 300f, 268f, sx - 15f, sy + 4f, turn)
                }
            }
            Play.SHOW_WRENCH -> {
                if (t < .2f) arm(c, rest, 318f, 262f, sx - 17f, sy - 5f, ease(t / .2f) * 34f)
                else if (t > 2.5f) arm(c, rest, 318f, 262f, sx - 17f, sy - 5f, (1 - ease((t - 2.5f) / .3f)) * 34f)
                else arm(c, wrench, 300f, 268f, sx - 15f, sy + 4f, track(t, .2f, 165f, .7f, 8f, .95f, 30f, 1.2f, 6f, 1.45f, 30f, 1.7f, 10f, 2f, 14f, 2.5f, 165f))
            }
        }
        body(c, a, shut)
        val save = c.save()
        c.translate(bx + hatX, by + hatY)
        c.rotate(tilt + hatTurn)
        c.drawBitmap(hat.pic, hat.x - BRIM_X, hat.y - BRIM_Y, paint)
        c.restoreToCount(save)
        if (hand) {
            val k = c.save()
            clip.reset(); clip.addCircle(bx + hatX + 10f, by + hatY + 8f, 30f, Path.Direction.CW)
            c.clipPath(clip)
            arm(c, up, 335f, 270f, sx, sy, armTurn, armSize)
            c.restoreToCount(k)
        }
    }

    private var armTurn = 0f
    private var armSize = 1f
    private val clip = Path()

    /** Крыло поворачивается вокруг плеча: px, py = плечо на рисунке, x, y = где оно сейчас. */
    private fun arm(c: Canvas, p: Part, px: Float, py: Float, x: Float, y: Float, turn: Float, size: Float = 1f) {
        val save = c.save()
        c.translate(x, y); c.rotate(turn); c.scale(size, size)
        c.drawBitmap(p.pic, p.x - px, p.y - py, paint)
        c.restoreToCount(save)
    }

    private val light = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(0f, 0f, 0f, -190f, intArrayOf(0xE6FFE27A.toInt(), 0x80FFE27A.toInt(), 0x00FFE27A), floatArrayOf(0f, .4f, 1f), Shader.TileMode.CLAMP)
    }
    private val cone = Path().apply { moveTo(-28f, 0f); lineTo(-78f, -190f); lineTo(78f, -190f); lineTo(28f, 0f); close() }

    private fun beam(c: Canvas, sx: Float, sy: Float, turn: Float, power: Float) {
        val save = c.save()
        c.translate(sx - 15f, sy + 4f); c.rotate(turn); c.translate(368f - 300f, 183f - 268f); c.rotate(15f)
        light.alpha = (255 * power).toInt()
        c.drawPath(cone, light)
        c.restoreToCount(save)
    }

    /** На сколько сетка увела глаза вниз или вверх, чтобы край века шёл вместе с ними. */
    private fun shiftY(p: Pose): Float {
        val row = ((p.eyeTop + p.eyeBottom) / 2f / SIZE * N).toInt()
        val col = (p.headX / SIZE * N).toInt()
        return mesh[(row * (N + 1) + col) * 2 + 1] - row * SIZE / N
    }

    /** Движения складываются: дыхание, голова, крылья, прыжок. ms < 0 = рисунок как есть. */
    private fun bend(p: Pose, act: Play, ms: Long, clock: Long) {
        bent = p
        val t = max(ms, 0) / 1000f
        val live = if (ms < 0) 0f else 1f
        // дышит по общим часам, чтобы смена кадра не сбивала дыхание
        val g = (clock % 600_000) / 1000f
        breath = sin(g * 2 * PI.toFloat() / 3.4f) * live
        // голова: медленно и неровно, чтобы не было видно повтора
        head = (sin(g * .83f) * 1.5f + sin(g * 1.37f + 1f) * 1.1f) * live
        wing = (sin(g * 1.1f) * .12f) * live
        hop = 0f; lean = 0f; droop = 0f
        if (ms >= 0) when (p) {
            Pose.DOLL -> when (act) {
                // поклонился с каской в руке, а надев её, чуть присел
                Play.HAT -> { head += 5f * burst(t, 1.2f, 1.2f); hop = -.12f * burst(t, 2.7f, .5f) }
                Play.SWEEP, Play.SHOW_TORCH -> head += 2.5f * sin(t / SWEEP * 2 * PI.toFloat())
                Play.SHOW_WRENCH -> head += 2.5f * burst(t, .6f, 1.4f)
                else -> {}
            }
            Pose.WAVE -> wing += burst(t, .15f, 1.8f) * sin(t * 2 * PI.toFloat() * 1.7f)
            Pose.WIRE -> head += sin(t * 5f) * 1.2f
            Pose.SPARK -> { lean = sin(t * 34f) * .5f; head += sin(t * 27f) * .8f }
            // то на роутер, то вверх: сколько ещё
            Pose.WAIT -> head += 3.2f * burst(t % 6f, 1f, 3.5f)
            Pose.JOY -> {
                val k = t % (JOY_LOOP / 1000f)
                hop = if (k < 1.4f) abs(sin(k / 1.4f * 2 * PI.toFloat())) * (if (k < .7f) 1f else .6f) else 0f
                wing += if (k < 1.4f) sin(k * 2 * PI.toFloat() * 2.14f) else sin(t * 5f) * .25f
            }
            // виновато опускает голову, потом разводит крылья
            Pose.DOWN -> droop = smooth(t / .9f) * (1f + .25f * breath)
            Pose.SHRUG -> { wing += burst(t, .2f, 1.6f); hop = .12f * burst(t, .2f, 1.4f) }
            // тянется к кнопке и показывает на неё
            Pose.ASK, Pose.BOX, Pose.LAMPS -> { val k = burst(t % 3.2f, .5f, 1.3f); wing += k * abs(sin((t % 3.2f - .5f) / 1.3f * 2 * PI.toFloat())); head += 1.6f * k }
            Pose.RING -> head += burst(t % 4f, .4f, 1.8f) * sin(t * 2 * PI.toFloat() * 1.3f) * 2.2f
            else -> {}
        }
        val poke = (clock - pokeAt) / 1000f
        if (frozen < 0 && ms >= 0 && poke in 0f.. .8f) {
            // подпрыгнул, качнулся и успокоился
            val calm = 1f - poke / .8f
            hop += sin(poke / .8f * PI.toFloat() * 2).coerceAtLeast(0f) * .7f
            lean += sin(poke * 2 * PI.toFloat() * 2.5f) * 6f * calm * pokeSide
            wing += sin(poke * 2 * PI.toFloat() * 4f) * calm * .7f
        }
    }

    // что насчитал bend для этого кадра, и куда warp увёл точку
    private var bent = Pose.DOLL
    private var breath = 0f
    private var head = 0f
    private var wing = 0f
    private var hop = 0f
    private var lean = 0f
    private var droop = 0f
    private var wx = 0f
    private var wy = 0f

    /** Куда сместилась точка рисунка. Каска и крылья берут отсюда же, поэтому не отстают от тела. */
    private fun warp(x0: Float, y0: Float) {
        val p = bent
        var x = x0
        var y = y0
        for (w in p.wings) {
            val lx = w.tipX - w.x
            val ly = w.tipY - w.y
            val len = hypot(lx, ly)
            val along = ((x0 - w.x) * lx + (y0 - w.y) * ly) / len
            val side = abs((x0 - w.x) * ly - (y0 - w.y) * lx) / len
            val m = smooth(along / (len * .6f)) * (1 - smooth((side - w.half) / 28f)) * (1 - smooth((along - len * 1.15f) / 45f))
            if (m > 0f) {
                val a = rad(w.swing * wing) * m
                x += (x0 - w.x) * (cos(a) - 1) - (y0 - w.y) * sin(a)
                y += (x0 - w.x) * sin(a) + (y0 - w.y) * (cos(a) - 1)
            }
        }
        // насколько точка принадлежит ворону, а не вещам рядом
        val own = 1 - smooth((abs(x0 - p.bodyX) - p.bodyR) / 45f)
        val high = ((FEET - y0) / FEET).coerceIn(0f, 1f)
        // голова поворачивается вокруг шеи
        val d = hypot(x0 - p.headX, y0 - p.headY) / p.headR
        val hw = exp(-max(d - .75f, 0f).let { it * it } * 5f) * own
        val a = rad(head) * hw
        x += -(y0 - p.headY - p.headR * .8f) * a
        y += (x0 - p.headX) * a + droop * 9f * hw
        // грудь шире, спина выше
        val belly = exp(-((y0 - 300f) / 110f).let { it * it }) * own
        x += (x0 - p.bodyX) * .011f * breath * belly
        y -= 3.2f * breath * smooth(high * 1.6f) * own
        wx = x + (FEET - y0) * rad(lean)
        wy = y - hop * 26f
    }

    /** Путь по точкам «когда, где», между ними плавно. */
    private fun track(t: Float, vararg p: Float): Float {
        if (t <= p[0]) return p[1]
        for (i in 2 until p.size step 2) if (t < p[i]) return p[i - 1] + (p[i + 1] - p[i - 1]) * ease((t - p[i - 2]) / (p[i] - p[i - 2]))
        return p[p.size - 1]
    }
    private fun ease(v: Float) = smooth(v)
    private fun deg(rad: Float) = (rad * 180f / PI.toFloat()).let { if (it > 180f) it - 360f else if (it < -180f) it + 360f else it }

    /** Плавный всплеск: 0 до from, 1 внутри, 0 после from + len. */
    private fun burst(t: Float, from: Float, len: Float) = smooth((t - from) / .3f) * (1 - smooth((t - from - len + .3f) / .3f))
    private fun smooth(v: Float) = v.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
    private fun rad(deg: Float) = deg * PI.toFloat() / 180f

    private companion object {
        const val N = 16
        const val SIZE = 480f
        const val FEET = 460f
        const val DOWN = 80f
        const val RISE = 260f
        const val BRIM_X = 290f
        const val BRIM_Y = 98f
        /** Кисть относительно плеча на рисунке поднятого крыла. */
        const val HAND_X = -55f
        const val HAND_Y = -192f
        const val JOY_LOOP = 5000L
        const val NEVER = -100_000L
    }
}
