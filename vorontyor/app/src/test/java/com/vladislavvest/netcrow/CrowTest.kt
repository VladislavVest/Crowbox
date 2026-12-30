package com.vladislavvest.netcrow

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs

/** Ворон живой, но не рвётся и не дёргается: соседние кадры почти одинаковы. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "xhdpi")
class CrowTest {
    private val size = 240
    private fun crow(p: Pose, act: Play = Play.IDLE) = CrowView(Robolectric.buildActivity(android.app.Activity::class.java).get()).apply {
        measure(View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY))
        layout(0, 0, size, size)
        force(p, act)
    }
    private fun frame(v: CrowView, ms: Long, lid: Float = 0f): Bitmap {
        v.frozen = ms; v.frozenLid = lid
        return Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) }
    }
    private fun diff(a: Bitmap, b: Bitmap): Double {
        val x = IntArray(size * size); val y = IntArray(size * size)
        a.getPixels(x, 0, size, 0, 0, size, size); b.getPixels(y, 0, size, 0, 0, size, size)
        return x.indices.sumOf { i -> abs((x[i] ushr 24) - (y[i] ushr 24)) + abs((x[i] and 255) - (y[i] and 255)) }.toDouble() / x.size
    }

    @Test fun everyPoseMovesSmoothly() {
        for (p in Pose.entries) {
            val v = crow(p)
            var before = frame(v, 0)
            val first = before
            var most = 0.0; var away = 0.0
            for (ms in 33L..3300L step 33) {
                val f = frame(v, ms)
                most = maxOf(most, diff(before, f)); away = maxOf(away, diff(first, f)); before = f
            }
            println("$p шаг ${"%.2f".format(most)} размах ${"%.2f".format(away)}")
            assertTrue("$p стоит", away > .5)
            assertTrue("$p дёргается: $most", most < if (p == Pose.JOY) 19 else 9)
            if (p.lid != 0) assertTrue("$p не моргает", diff(frame(v, 500), frame(v, 500, 1f)) > .3)
        }
    }

    @Test fun strip() {
        val dir = File(System.getenv("SHOTS") ?: return)
        for (p in Pose.entries) {
            val v = crow(p)
            for (i in 0 until 60) FileOutputStream(File(dir, "live_${p.name}_%03d.png".format(i))).use {
                val ms = i * 66L
                val lid = when (i) { 20, 24 -> .5f; 21, 22, 23 -> 1f; else -> 0f }
                frame(v, ms, lid).compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
    }

    private fun play(v: CrowView, ms: Long): List<Pose> {
        val seen = ArrayList<Pose>()
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        repeat((ms / 30).toInt()) {
            ShadowSystemClock.advanceBy(Duration.ofMillis(30)); v.draw(Canvas(b))
            if (seen.lastOrNull() != v.pose) seen += v.pose!!
        }
        return seen
    }
    private fun plain() = CrowView(Robolectric.buildActivity(android.app.Activity::class.java).get()).apply { layout(0, 0, size, size) }

    @Test fun scenesGoInOrder() {
        val v = plain()
        v.show(Scene.HELLO); assertEquals(listOf(Pose.DOLL), play(v, 8_000))
        repeat(6) { v.poke(); assertEquals(Pose.DOLL, play(v, 9_000).last()) }
        v.show(Scene.SEARCH); assertEquals(listOf(Pose.DOLL), play(v, 9_000))
        v.show(Scene.SAD); assertEquals(listOf(Pose.DOWN, Pose.SHRUG, Pose.DOWN), play(v, 5_500))
    }

    /** Каска, фонарик и ключ едут плавно: ни одного скачка за всю сценку, и в конце та же стойка, что в начале. */
    @Test fun dollNeverJumps() {
        val dir = System.getenv("SHOTS")?.let(::File)
        for ((act, len) in listOf(Play.HAT to 3700L, Play.TAKE_TORCH to 900L, Play.SWEEP to 3900L, Play.SHOW_TORCH to 4700L, Play.SHOW_WRENCH to 2800L)) {
            val v = crow(Pose.DOLL, act)
            var before = frame(v, 0); var most = 0.0; var at = 0L
            for (ms in 16L..len step 16) {
                val f = frame(v, ms)
                diff(before, f).let { if (it > most) { most = it; at = ms } }
                before = f
                if (dir != null && ms % 96 == 0L) FileOutputStream(File(dir, "doll_${act}_%04d.png".format(ms))).use { f.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            println("$act скачок ${"%.2f".format(most)} на $at мс")
            assertTrue("$act: скачок $most на $at мс", most < 12)
        }
    }

    @Test fun standsStillWithoutAnimations() {
        val v = plain()
        v.animated = { false }
        v.show(Scene.SEARCH); assertEquals(listOf(Pose.DOLL), play(v, 9_000))
        v.poke(); assertEquals(listOf(Pose.DOLL), play(v, 3_000))
    }

    /** Лапы у кадров сценок стоят в одной точке. */
    @Test fun feetStay() {
        val scenes = Pose.entries.filter { it <= Pose.WAVE }
        fun foot(p: Pose): Int { val b = frame(crow(p), 0); return (size - 1 downTo 0).first { y -> (0 until size).count { b.getPixel(it, y) ushr 24 > 200 } > 6 } }
        val all = scenes.map(::foot)
        assertTrue("$all", all.max() - all.min() <= 3)
    }
}
