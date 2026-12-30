package com.vladislavvest.netcrow

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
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
    // кадры сценок: у всех один масштаб и лапы в одной точке (tools/bake_frames.py)
    CALM(R.drawable.crow_calm, R.drawable.blink_calm, 135, 227),
    SMILE(R.drawable.crow_smile),
    REACH(R.drawable.crow_reach),
    LIFT(R.drawable.crow_lift),
    HAT(R.drawable.crow_hat),
    DIG(R.drawable.crow_dig),
    TORCH(R.drawable.crow_torch, R.drawable.blink_torch, 113, 212),
    SHINE(R.drawable.crow_shine, R.drawable.blink_shine, 105, 206, Wing(300f, 245f, 478f, 205f, 100f, 5f)),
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
    LAMP(R.drawable.crow_red, R.drawable.blink_red, 176, 254, 155f, 170f, 110f, 150f, 120f),
    CABLE(R.drawable.crow_cable, R.drawable.blink_cable, 197, 266, 175f, 190f, 105f, 130f, 100f),
    BILL(R.drawable.crow_bill, R.drawable.blink_bill, 85, 190, 170f, 130f, 115f, 160f, 110f),
    PLUG(R.drawable.crow_plug, R.drawable.blink_plug, 142, 233, 150f, 170f, 105f, 130f, 100f),
    UNPLUG(R.drawable.crow_unplug, R.drawable.blink_unplug, 171, 251, 150f, 180f, 105f, 130f, 100f);

    constructor(art: Int, lid: Int = 0, top: Int = 0, bottom: Int = 0, vararg wings: Wing) :
        this(art, lid, top, bottom, 204f, 147f, 128f, 205f, 190f, *wings)

    /** Каска снята: чтобы она не возникла рывком, сначала её надо надеть. */
    val bare get() = this == HAT || this == DIG || this == TORCH || this == SHINE
}

class Step(val pose: Pose, val ms: Long)

private infix fun Pose.of(ms: Int) = Step(this, ms.toLong())

/** Снял каску, поздоровался, надел, помахал. */
private val HELLO_HAT = listOf(
    Pose.REACH of 240, Pose.LIFT of 420, Pose.HAT of 1300, Pose.LIFT of 260, Pose.REACH of 240, Pose.SMILE of 500, Pose.WAVE of 2100,
)
private val TAKE_TORCH = listOf(Pose.REACH of 200, Pose.LIFT of 280, Pose.HAT of 420, Pose.DIG of 650, Pose.TORCH of 600)

/** Что ворон делает на экране: сначала один раз intro, потом loop по кругу. still для телефонов без анимаций. */
enum class Scene(val still: Pose, val intro: List<Step>, val loop: List<Step>) {
    HELLO(Pose.CALM, listOf(Pose.CALM of 600) + HELLO_HAT, listOf(Pose.CALM of 14_000) + HELLO_HAT),
    SEARCH(Pose.SHINE, TAKE_TORCH, listOf(Pose.SHINE of 6_000)),
    FIX(Pose.WIRE, listOf(Pose.WRENCH of 700), listOf(Pose.WIRE of 1200, Pose.SPARK of 1000, Pose.WHOLE of 1300, Pose.WRENCH of 800)),
    SAD(Pose.SHRUG, listOf(Pose.DOWN of 1500), listOf(Pose.SHRUG of 3000, Pose.DOWN of 3500)),
    CALL(Pose.PHONE, listOf(Pose.PHONE of 1800), listOf(Pose.RING of 4500, Pose.PHONE of 2200)),
    PLUG(Pose.PLUG, emptyList(), listOf(Pose.PLUG of 1900, Pose.UNPLUG of 900)),
    UNPLUG(Pose.UNPLUG, emptyList(), listOf(Pose.UNPLUG of 1900, Pose.PLUG of 900)),
    WAIT(Pose.WAIT), JOY(Pose.JOY), ASK(Pose.ASK), LIGHT(Pose.LIGHT), BOX(Pose.BOX), LAMP(Pose.LAMP), CABLE(Pose.CABLE), BILL(Pose.BILL);

    constructor(one: Pose) : this(one, emptyList(), listOf(Step(one, Long.MAX_VALUE)))
}

/** По нажатию, по очереди. */
private val TRICKS = listOf(
    TAKE_TORCH + listOf(Pose.SHINE of 2600, Pose.TORCH of 250, Pose.DIG of 450, Pose.HAT of 300, Pose.LIFT of 240, Pose.REACH of 200, Pose.SMILE of 600),
    HELLO_HAT,
    listOf(Pose.JOY of 1500, Pose.SMILE of 700),
    listOf(Pose.WRENCH of 900, Pose.WIRE of 1000, Pose.SPARK of 900, Pose.WHOLE of 1300),
)

/**
 * Живой ворон из готовых рисунков: дышит, моргает, кивает, машет крылом, мягко меняет позу.
 * Рисунок натянут на сетку, и сетка чуть гнётся. Если в телефоне выключены анимации, стоит спокойно.
 */
class CrowView(context: Context) : View(context) {
    private class Art(val pose: Pose, val pic: Bitmap, val lid: Bitmap?)

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val mesh = FloatArray((N + 1) * (N + 1) * 2)
    private val arts = HashMap<Pose, Art>()
    private var now: Art? = null
    private var old: Art? = null
    private var since = 0L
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
        val hatBack = if (pose?.bare == true) listOf(Pose.HAT of 160, Pose.LIFT of 180) else emptyList()
        if (animated()) play(hatBack + s.intro + s.loop, hatBack.size + s.intro.size)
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
        if ((s == Scene.HELLO || s == Scene.JOY) && at >= loopFrom && pose == s.still && animated()) {
            val t = TRICKS[trick++ % TRICKS.size]
            play(listOf(Step(s.still, 450)) + t + s.loop, t.size + 1)
        }
        invalidate()
    }

    /** Для тестов: одна поза без сценки. */
    internal fun force(p: Pose) { now = null; play(listOf(Step(p, Long.MAX_VALUE)), 0) }

    private fun turnTo(p: Pose) {
        val clock = SystemClock.uptimeMillis()
        if (now?.pose != p) {
            old = now; oldSince = since
            now = get(p)
            blinkAt = max(blinkAt, clock + 500)
        }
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
        val turn = if (alive && old != null) (ms / FADE).coerceIn(0f, 1f) else 1f
        // новая поза проступает поверх старой, потом старая тает: фон между ними не просвечивает
        old?.let { if (turn < 1f) art(c, it, clock - oldSince, clock, alive, 1f - smooth((turn - .5f) * 2), 0f) else old = null }
        val lid = if (!alive) 0f else if (frozenLid >= 0) frozenLid else blink(clock)
        art(c, a, ms, clock, alive, smooth(turn * 2), lid)
        if (!alive || frozen >= 0 || !isShown) return
        // дыханию хватает 30 кадров в секунду, полная плавность нужна только быстрым движениям
        val quick = old != null || lid > 0 || clock - pokeAt < 900 || (a.pose == Pose.JOY && ms % JOY_LOOP < 1400)
        removeCallbacks(next)
        if (quick) postInvalidateOnAnimation() else postDelayed(next, 33)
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

    private fun art(c: Canvas, a: Art, ms: Long, clock: Long, alive: Boolean, alpha: Float, lid: Float) {
        if (alpha <= 0f) return
        bend(a.pose, if (alive) ms else -1, clock)
        val save = c.save()
        c.scale(width / SIZE, height / SIZE)
        paint.alpha = (alpha * 255).toInt()
        c.drawBitmapMesh(a.pic, N, N, mesh, 0, null, 0, paint)
        if (lid > 0 && a.lid != null) {
            val p = a.pose
            val dy = shiftY(p)
            c.clipRect(0f, 0f, SIZE, dy + p.eyeTop + (p.eyeBottom - p.eyeTop) * lid)
            c.drawBitmapMesh(a.lid, N, N, mesh, 0, null, 0, paint)
        }
        c.restoreToCount(save)
    }

    /** На сколько сетка увела глаза вниз или вверх, чтобы край века шёл вместе с ними. */
    private fun shiftY(p: Pose): Float {
        val row = ((p.eyeTop + p.eyeBottom) / 2f / SIZE * N).toInt()
        val col = (p.headX / SIZE * N).toInt()
        return mesh[(row * (N + 1) + col) * 2 + 1] - row * SIZE / N
    }

    /** Движения складываются: дыхание, голова, крылья, прыжок. ms < 0 = рисунок как есть. */
    private fun bend(p: Pose, ms: Long, clock: Long) {
        val t = max(ms, 0) / 1000f
        val live = if (ms < 0) 0f else 1f
        // дышит по общим часам, чтобы смена кадра не сбивала дыхание
        val g = (clock % 600_000) / 1000f
        val breath = sin(g * 2 * PI.toFloat() / 3.4f) * live
        // голова: медленно и неровно, чтобы не было видно повтора
        var head = (sin(g * .83f) * 1.5f + sin(g * 1.37f + 1f) * 1.1f) * live
        var wing = (sin(g * 1.1f) * .12f) * live
        var hop = 0f
        var lean = 0f
        var droop = 0f
        if (ms >= 0) when (p) {
            Pose.WAVE -> wing += burst(t, .15f, 1.8f) * sin(t * 2 * PI.toFloat() * 1.7f)
            Pose.HAT -> head += 3f * burst(t, .1f, .9f)
            Pose.DIG -> head += sin(t * 14f) * 1.6f
            // водит фонариком и сам смотрит туда же
            Pose.SHINE -> { wing += sin(t * 1.7f) * 1.3f; head += sin(t * 1.7f - .4f) * 2f; lean = sin(t * .85f) * 1.2f }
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
            Pose.ASK, Pose.BOX -> { val k = burst(t % 3.2f, .5f, 1.3f); wing += k * abs(sin((t % 3.2f - .5f) / 1.3f * 2 * PI.toFloat())); head += 1.6f * k }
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
        val headTurn = rad(head)
        val leanTan = rad(lean)
        var i = 0
        for (r in 0..N) for (k in 0..N) {
            val x0 = k * SIZE / N
            val y0 = r * SIZE / N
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
            val up = ((FEET - y0) / FEET).coerceIn(0f, 1f)
            // голова поворачивается вокруг шеи
            val d = hypot(x0 - p.headX, y0 - p.headY) / p.headR
            val hw = exp(-max(d - .75f, 0f).let { it * it } * 5f) * own
            val nx = p.headX
            val ny = p.headY + p.headR * .8f
            val a = headTurn * hw
            x += -(y0 - ny) * a
            y += (x0 - nx) * a + droop * 9f * hw
            // грудь шире, спина выше
            val belly = exp(-((y0 - 300f) / 110f).let { it * it }) * own
            x += (x0 - p.bodyX) * .011f * breath * belly
            y -= 3.2f * breath * smooth(up * 1.6f) * own
            x += (FEET - y0) * leanTan
            y -= hop * 26f
            mesh[i++] = x
            mesh[i++] = y
        }
    }

    /** Плавный всплеск: 0 до from, 1 внутри, 0 после from + len. */
    private fun burst(t: Float, from: Float, len: Float) = smooth((t - from) / .3f) * (1 - smooth((t - from - len + .3f) / .3f))
    private fun smooth(v: Float) = v.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
    private fun rad(deg: Float) = deg * PI.toFloat() / 180f

    private companion object {
        const val N = 16
        const val SIZE = 480f
        const val FEET = 460f
        const val FADE = 220f
        const val JOY_LOOP = 5000L
        const val NEVER = -100_000L
    }
}
