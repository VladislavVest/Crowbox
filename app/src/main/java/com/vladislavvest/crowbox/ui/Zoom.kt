package com.vladislavvest.crowbox.ui

import com.vladislavvest.crowbox.tr

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage

/**
 * Скрин на весь экран: двумя пальцами увеличить, пальцем двигать,
 * двойной тап — увеличить/вернуть, одиночный тап по неувеличенному — закрыть.
 */
@Composable
fun ZoomImage(uri: String, onClose: () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var box by remember { mutableStateOf(IntSize.Zero) }

    fun clamp(o: Offset, s: Float): Offset {
        val maxX = box.width * (s - 1f) / 2f
        val maxY = box.height * (s - 1f) / 2f
        return Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Pal.Night)
            .onSizeChanged { box = it }
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { p ->
                        if (scale > 1.05f) { scale = 1f; offset = Offset.Zero }
                        else {
                            val s = 2.5f
                            val center = Offset(box.width / 2f, box.height / 2f)
                            scale = s
                            offset = clamp((center - p) * (s - 1f), s)
                        }
                    },
                    onTap = { if (scale <= 1.05f) onClose() },
                )
            }
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val s = (scale * zoom).coerceIn(1f, 6f)
                    scale = s
                    offset = if (s <= 1f) Offset.Zero else clamp(offset + pan, s)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = uri,
            contentDescription = tr("Скриншот", "Screenshot"),
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                scaleX = scale; scaleY = scale
                translationX = offset.x; translationY = offset.y
            },
        )
        Text(
            if (scale > 1.05f) tr("Двойной тап — вернуть", "Double tap to reset") else tr("Раздвинь двумя пальцами, чтобы увеличить · тап — закрыть", "Pinch with two fingers to zoom · tap to close"),
            style = MaterialTheme.typography.bodySmall,
            color = Pal.Muted,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp)
                .clip(RoundedCornerShape(12.dp)).background(Pal.Night.copy(alpha = 0.7f)).padding(horizontal = 12.dp, vertical = 6.dp),
        )
        Text(
            "✕",
            style = MaterialTheme.typography.titleLarge,
            color = Pal.Amber,
            modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(12.dp)
                .clip(RoundedCornerShape(20.dp)).background(Pal.Night.copy(alpha = 0.7f))
                .pointerInput(Unit) { detectTapGestures { onClose() } }
                .padding(horizontal = 14.dp, vertical = 6.dp),
        )
    }
}

/** Заметный индикатор работы ИИ: крутилка, мерцающий текст и бегущая полоска. */
@Composable
fun ThinkingBar(step: String) {
    val pulse = rememberInfiniteTransition(label = "think")
    val alpha by pulse.animateFloat(0.55f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse), label = "a")
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).border(1.dp, Pal.Orange.copy(alpha = 0.6f), shape)
            .background(Pal.Night.copy(alpha = 0.5f)).padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(20.dp), color = Pal.Amber, strokeWidth = 2.dp)
            Spacer(Modifier.width(10.dp))
            Text(tr("Ворон думает…", "The crow is thinking…"), style = MaterialTheme.typography.labelLarge, color = Pal.Amber.copy(alpha = alpha))
        }
        if (step.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(step, style = MaterialTheme.typography.bodySmall, color = Pal.Muted)
        }
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)), color = Pal.Orange, trackColor = Pal.Dusk)
    }
}
