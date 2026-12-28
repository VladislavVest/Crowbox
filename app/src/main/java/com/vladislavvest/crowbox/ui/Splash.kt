package com.vladislavvest.crowbox.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.vladislavvest.crowbox.R
import com.vladislavvest.crowbox.tr
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/**
 * Движение подогнано под intro.ogg (4,5 с): на самом громком порыве, 1,4 с, ворон проходит мимо луны,
 * на второй волне, 2,5 с, раскаляются буквы, и заставка гаснет вместе со звуком.
 */
private const val LENGTH = 3.6f
private const val FADE = 0.5f
private const val FRAME = 200

/** Глаза в темноте: место на картинке леса, ширина, когда открылись, когда моргнут. */
private class Eyes(val x: Float, val y: Float, val w: Float, val from: Float, val blink: Float)

private val EYES = listOf(
    Eyes(700f, 505f, 44f, 0.59f, 2.21f), Eyes(235f, 590f, 52f, 0.85f, 2.80f), Eyes(770f, 1010f, 58f, 1.10f, 1.87f),
    Eyes(190f, 1000f, 48f, 1.36f, 3.48f), Eyes(600f, 1085f, 40f, 1.53f, 3.15f), Eyes(330f, 1120f, 60f, 1.70f, 2.55f),
    Eyes(395f, 515f, 32f, 1.78f, 3.74f), Eyes(470f, 1190f, 34f, 1.95f, 2.98f), Eyes(690f, 1165f, 66f, 2.04f, 4.00f),
)

/** Заставка Vestimo Studio (та же, что в Pumpky для Android): ночной лес, ворон на фоне луны, глаза в темноте, раскаляется логотип. */
@Composable
fun SplashScreen(onFinish: () -> Unit) {
    val finish by rememberUpdatedState(onFinish)
    val res = LocalContext.current.resources
    val forest = remember { ImageBitmap.imageResource(res, R.drawable.splash_forest) }
    val title = remember {
        Title(ImageBitmap.imageResource(res, R.drawable.splash_cold), ImageBitmap.imageResource(res, R.drawable.splash_logo),
            ImageBitmap.imageResource(res, R.drawable.splash_iris), ImageBitmap.imageResource(res, R.drawable.splash_glow))
    }
    val eyes = remember { ImageBitmap.imageResource(res, R.drawable.splash_eyes) }
    val raven = remember { ImageBitmap.imageResource(res, R.drawable.raven_fly) }
    var t by rememberSaveable { mutableFloatStateOf(0f) }

    DisposableEffect(Unit) {
        Sfx.intro()
        onDispose { Sfx.stopIntro() }
    }
    LaunchedEffect(Unit) {
        val from = t
        val start = withFrameNanos { it }
        while (t < LENGTH) {
            withFrameNanos { t = from + (it - start) / 1e9f }
            if (t > LENGTH - FADE) Sfx.fadeIntro((LENGTH - t).coerceAtLeast(0f) / FADE)
        }
        finish()
    }

    Box(Modifier.fillMaxSize().background(Color.Black).clickable(remember { MutableInteractionSource() }, indication = null) { finish() }) {
        Canvas(Modifier.fillMaxSize()) {
            val shown = smooth(t / 0.9f) * (1f - smooth((t - LENGTH + FADE) / FADE))
            // камера медленно подходит ближе
            scale(1.02f + 0.06f * t / LENGTH, Offset(size.width / 2, size.height * 0.45f)) { night(forest, eyes, raven, t) }
            with(title) { draw(t) }
            if (shown < 1f) drawRect(Color.Black, alpha = 1f - shown)
        }
        val shape = RoundedCornerShape(10.dp)
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(24.dp)
                .clip(shape)
                .background(Color(0xB80B0E17))
                .border(1.dp, Color(0x33FFFFFF), shape)
                .clickable { finish() }
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Text(tr("Пропустить →", "Skip →"), style = MaterialTheme.typography.labelMedium, color = Pal.Soft)
        }
    }
}

private fun DrawScope.night(forest: ImageBitmap, eyes: ImageBitmap, raven: ImageBitmap, t: Float) {
    val f = Fit(size, forest.width.toFloat(), forest.height.toFloat())
    drawImage(forest, dstOffset = IntOffset(f.left.toInt(), f.top.toInt()), dstSize = IntSize(f.width.toInt() + 1, f.height.toInt() + 1), filterQuality = FilterQuality.Medium)
    val moon = f.toScreen(547f, 109f)
    val halo = 330f * f.k * (1f + 0.04f * sin(t * 1.7f))
    drawCircle(Brush.radialGradient(listOf(Color(0x30C99BFF), Color.Transparent), moon, halo), halo, moon, blendMode = BlendMode.Plus)

    val fly = (t - 0.5f) / 1.6f
    if (fly in 0f..1f) {
        val c = f.toScreen(-100f + 1150f * fly, 330f - 225f * sin(fly * PI.toFloat() * 0.85f))
        val n = (t * 13f).toInt() % 8
        val d = (200f * f.k).toInt()
        drawImage(raven, IntOffset(n % 4 * FRAME, n / 4 * FRAME), IntSize(FRAME, FRAME), IntOffset((c.x - d / 2f).toInt(), (c.y - d / 2f).toInt()), IntSize(d, d), filterQuality = FilterQuality.Medium)
    }
    for (e in EYES) pair(eyes, f.toScreen(e.x, e.y), e.w * f.k, open(t, e.from, e.blink), 0.9f)
}

/** Насколько глаза открыты: раскрываются в момент [from], моргают в [blink]. */
private fun open(t: Float, from: Float, blink: Float): Float {
    val shut = 1f - kotlin.math.abs(t - blink) / 0.11f
    return smooth((t - from) / 0.3f) * (1f - shut.coerceIn(0f, 1f))
}

private fun DrawScope.pair(img: ImageBitmap, c: Offset, w: Float, open: Float, alpha: Float) {
    if (open < 0.03f) return
    val h = w * img.height / img.width
    scale(1f, open, c) {
        drawImage(img, dstOffset = IntOffset((c.x - w / 2).toInt(), (c.y - h / 2).toInt()), dstSize = IntSize(w.toInt(), h.toInt()), alpha = alpha, filterQuality = FilterQuality.Medium)
    }
}

/** Логотип: из темноты выступают холодные буквы, загораются глаза, потом слева направо буквы раскаляются. */
private class Title(private val cold: ImageBitmap, private val hot: ImageBitmap, private val iris: ImageBitmap, private val glow: ImageBitmap) {
    fun DrawScope.draw(t: Float) {
        val w = min(size.width * 0.97f, size.height * 0.62f)
        val h = w * hot.height / hot.width
        val x = (size.width - w) / 2
        val y = size.height * 0.46f - h / 2
        fun layer(img: ImageBitmap, alpha: Float = 1f) =
            drawImage(img, dstOffset = IntOffset(x.toInt(), y.toInt()), dstSize = IntSize(w.toInt(), h.toInt()), alpha = alpha, filterQuality = FilterQuality.Medium)

        val seen = smooth((t - 1.55f) / 0.6f)
        if (seen <= 0f) return
        val heat = (t - 2.2f) / 0.8f
        val breath = 0.88f + 0.12f * sin(t * 5f) * sin(t * 2.3f)
        // свет за буквами шире самого логотипа на поля картинки
        val mx = w * GLOW_MARGIN / LOGO_W
        drawImage(glow, dstOffset = IntOffset((x - mx).toInt(), (y - mx).toInt()), dstSize = IntSize((w + 2 * mx).toInt(), (h + 2 * mx).toInt()),
            alpha = (0.28f * seen + 0.72f * smooth(heat)) * breath, blendMode = BlendMode.Plus, filterQuality = FilterQuality.Medium)
        layer(cold, seen)

        // край жара мягкий: несколько узких полос с растущей прозрачностью
        val edge = x + w * 1.25f * heat
        val soft = w * 0.25f
        if (edge > x) {
            clipRect(right = edge - soft) { layer(hot) }
            if (edge - soft < x + w) for (i in 0 until STRIPS) clipRect(left = edge - soft + soft * i / STRIPS, right = edge - soft + soft * (i + 1) / STRIPS) {
                layer(hot, 1f - (i + 0.5f) / STRIPS)
            }
        }
        val open = open(t, 2.0f, 3.75f)
        if (open > 0.03f) scale(1f, open, Offset(x + w / 2, y + h * IRIS_Y)) { layer(iris) }
    }

    private companion object {
        const val STRIPS = 16
        /** Размеры из splash_bake.py: ширина логотипа, поля свечения, высота глаз. */
        const val LOGO_W = 1774f
        const val GLOW_MARGIN = 220f
        const val IRIS_Y = 0.196f
    }
}


private class Fit(size: androidx.compose.ui.geometry.Size, w: Float, h: Float) {
    val k = kotlin.math.max(size.width / w, size.height / h)
    val width = w * k
    val height = h * k
    val left = (size.width - w * k) / 2
    val top = (size.height - h * k) / 2
    fun toScreen(x: Float, y: Float) = Offset(left + x * k, top + y * k)
}

private fun smooth(x: Float): Float { val u = x.coerceIn(0f, 1f); return u * u * (3 - 2 * u) }
