package com.vladislavvest.crowbox.ui

import com.vladislavvest.crowbox.tr

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.vladislavvest.crowbox.CrowApp
import com.vladislavvest.crowbox.R
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** Фон: ночной лес из Pumpky, затемнение и светлячки. */
@Composable
fun ForestBackground(dim: Float = 0.55f, content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.fillMaxSize().background(Pal.Night)) {
        val app = CrowApp.instance
        val stamp by app.wallpaper.collectAsState()
        // ползунок «Затемнение фона» в меню: 1.0 — как задумано
        val k by app.bgDim.collectAsState()
        val d = (dim * k).coerceIn(0.1f, 0.92f)
        if (stamp > 0L) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(app.wallpaperFile)
                    .memoryCacheKey("wallpaper_$stamp")
                    .diskCacheKey("wallpaper_$stamp")
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Image(
                painter = painterResource(R.drawable.forest),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = BiasAlignment(0.45f, 0f),
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Pal.Night.copy(alpha = d * 0.6f),
                    0.45f to Pal.Night.copy(alpha = d),
                    1f to Pal.Night.copy(alpha = (d + 0.3f).coerceAtMost(0.95f)),
                )
            )
        )
        Fireflies()
        Snow()
        content()
    }
}

@Composable
private fun Fireflies(count: Int = 14) {
    val flies = remember {
        val r = Random(13)
        List(count) { floatArrayOf(r.nextFloat(), 0.35f + r.nextFloat() * 0.6f, r.nextFloat(), 0.6f + r.nextFloat() * 1.6f) }
    }
    val t by rememberInfiniteTransition(label = "flies").animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(16000, easing = LinearEasing), RepeatMode.Restart),
        label = "t",
    )
    Canvas(Modifier.fillMaxSize()) {
        flies.forEach { (x, y, phase, size) ->
            val a = (2 * PI * (t * 3 + phase)).toFloat()
            val alpha = (0.5f + 0.5f * sin(a)).coerceIn(0f, 1f)
            val cx = (x + 0.03f * sin(a * 0.7f)) * this.size.width
            val cy = (y + 0.02f * sin(a * 0.5f + 1f)) * this.size.height
            drawCircle(Pal.Orange.copy(alpha = alpha * 0.25f), radius = size * 9f, center = Offset(cx, cy))
            drawCircle(Pal.Gold.copy(alpha = alpha), radius = size * 2.2f, center = Offset(cx, cy))
        }
    }
}

private operator fun FloatArray.component4() = this[3]

/** Полупрозрачная панель с тёплой обводкой. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun Panel(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier
            .clip(shape)
            .background(Pal.Panel)
            .border(BorderStroke(1.dp, Pal.PanelBorder), shape)
            .let {
                when {
                    onLongClick != null -> it.combinedClickable(
                        onClick = { Sfx.pop(); onClick?.invoke() },
                        onLongClick = { Sfx.pop(); onLongClick() },
                    )
                    onClick != null -> it.clickable { Sfx.pop(); onClick() }
                    else -> it
                }
            }
            .padding(padding),
        content = content,
    )
}

/** Главная оранжевая кнопка со свечением. */
@Composable
fun GlowButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 56.dp,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier
            .fillMaxWidth()
            .shadow(if (enabled) 18.dp else 0.dp, shape, ambientColor = Pal.Orange, spotColor = Pal.Orange)
            .clip(shape)
            .background(
                if (enabled) Brush.horizontalGradient(listOf(Pal.Ember, Pal.Orange, Pal.Amber))
                else Brush.horizontalGradient(listOf(Pal.Dusk, Pal.Dusk))
            )
            .clickable(enabled = enabled) { Sfx.pop(); onClick() }
            .height(height)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = if (enabled) Pal.Night else Pal.Muted)
    }
}

/** Вторичная кнопка: прозрачная с обводкой. */
@Composable
fun GhostButton(text: String, modifier: Modifier = Modifier, color: Color = Pal.Amber, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier
            .clip(shape)
            .border(1.dp, color.copy(alpha = 0.6f), shape)
            .background(Pal.Night.copy(alpha = 0.4f))
            .clickable { Sfx.pop(); onClick() }
            .padding(horizontal = 14.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = color)
    }
}

@Composable
fun Chip(text: String, color: Color = Pal.Amber, onClick: (() -> Unit)? = null) {
    val shape = RoundedCornerShape(50)
    Box(
        Modifier
            .clip(shape)
            .background(color.copy(alpha = 0.16f))
            .border(1.dp, color.copy(alpha = 0.45f), shape)
            .let { if (onClick != null) it.clickable { Sfx.pop(); onClick() } else it }
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun TopBar(title: String, onBack: (() -> Unit)?, actions: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = { Sfx.pop(); onBack() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr("Назад", "Back"), tint = Pal.Amber)
            }
        } else {
            Box(Modifier.padding(start = 12.dp))
        }
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        actions()
    }
}
