package com.vladislavvest.crowbox.ui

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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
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
    val all = listOf("black" to "Чёрный", "grey" to "Серый", "white" to "Белый", "newyear" to "Новогодний")
    fun res(skin: String) = when (skin) {
        "newyear" -> R.drawable.crow_newyear
        "grey" -> R.drawable.crow_grey
        "white" -> R.drawable.crow_white
        else -> R.drawable.crow_black
    }
}

/** Картинка выбранного ворона. */
@Composable
fun CrowPicture(modifier: Modifier = Modifier, skin: String? = null) {
    val current by CrowApp.instance.crowSkin.collectAsState()
    Image(painterResource(CrowSkins.res(skin ?: current)), contentDescription = "Ворон", modifier = modifier)
}

/**
 * Ворон на главном: тап — тихое «кар» (каждый раз другим тоном)
 * и плавный кружок по экрану, потом открывается меню заданий.
 */
@Composable
fun FlyingCrow(size: Dp, onLanded: () -> Unit) {
    val angle = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val r = with(LocalDensity.current) { 70.dp.toPx() }
    val a = angle.value
    // круг: вправо-вниз, потом поверху обратно на место
    val dx = r * (1 - cos(a))
    val dy = r * sin(a) * 0.6f
    val facingLeft = a > 0f && sin(a) < 0f
    CrowPicture(
        Modifier
            .zIndex(10f)
            .size(size)
            .graphicsLayer {
                translationX = dx
                translationY = dy
                scaleX = if (facingLeft) -1f else 1f
                rotationZ = if (a > 0f && a < 2 * PI.toFloat()) 8f * sin(a) else 0f
            }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                if (angle.isRunning) return@clickable
                Sfx.cawTap()
                scope.launch {
                    angle.snapTo(0f)
                    angle.animateTo(2 * PI.toFloat(), tween(1300, easing = FastOutSlowInEasing))
                    angle.snapTo(0f)
                    onLanded()
                }
            },
    )
}

/** Снег поверх фона. На слабом телефоне снежинок меньше. */
@Composable
fun Snow() {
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
            drawCircle(Color.White.copy(alpha = 0.55f), radius = sz * 2.2f, center = Offset(x, y))
        }
    }
}

private operator fun FloatArray.component5() = this[4]
