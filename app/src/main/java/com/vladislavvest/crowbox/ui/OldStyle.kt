package com.vladislavvest.crowbox.ui

import com.vladislavvest.crowbox.tr
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vladislavvest.crowbox.CrowApp
import com.vladislavvest.crowbox.R
import kotlinx.coroutines.launch

/*
 * Старый стиль (вид до 0.2.4). Здесь только то, что рисуется иначе: фон, кнопки, луна, плитка папки.
 * Цвета и шрифты лежат в Theme.kt (Look.OLD). Всё, что приложение умеет, общее для обоих стилей.
 */

/** Ночной лес во весь экран, темнее книзу. На своих обоях остаётся только затемнение. */
@Composable
internal fun OldForest(dim: Float, picture: Boolean) {
    val k by CrowApp.instance.bgDim.collectAsState()
    val d = (dim * k).coerceIn(0.1f, 0.92f)
    if (picture) Image(
        painterResource(R.drawable.forest), contentDescription = null, contentScale = ContentScale.Crop,
        alignment = BiasAlignment(0.45f, 0f), modifier = Modifier.fillMaxSize(),
    )
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
        0f to Pal.Night.copy(alpha = d * 0.6f),
        0.45f to Pal.Night.copy(alpha = d),
        1f to Pal.Night.copy(alpha = (d + 0.3f).coerceAtMost(0.95f)),
    )))
}

/** Главная кнопка: оранжевый перелив и свечение вокруг. */
@Composable
internal fun OldGlowButton(text: String, modifier: Modifier, enabled: Boolean, height: Dp, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier.fillMaxWidth()
            .shadow(if (enabled) 18.dp else 0.dp, shape, ambientColor = Pal.Orange, spotColor = Pal.Orange)
            .clip(shape)
            .background(Brush.horizontalGradient(if (enabled) listOf(Pal.Ember, Pal.Orange, Pal.Amber) else listOf(Pal.Dusk, Pal.Dusk)))
            .clickable(enabled = enabled) { Sfx.pop(); onClick() }
            .heightIn(min = height)
            .padding(horizontal = 18.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = MaterialTheme.typography.labelLarge, color = if (enabled) Pal.Night else Pal.Muted, textAlign = TextAlign.Center) }
}

/** Вторичная кнопка: прозрачная с обводкой своего цвета. */
@Composable
internal fun OldGhostButton(text: String, modifier: Modifier, color: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier.clip(shape).border(1.dp, color.copy(alpha = 0.6f), shape).background(Pal.Night.copy(alpha = 0.4f))
            .clickable { Sfx.pop(); onClick() }.heightIn(min = 44.dp).padding(horizontal = 14.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = MaterialTheme.typography.labelMedium, color = color, textAlign = TextAlign.Center) }
}

@Composable
internal fun OldChip(text: String, color: Color, onClick: (() -> Unit)?) {
    val shape = RoundedCornerShape(50)
    Box(
        Modifier.clip(shape).background(color.copy(alpha = 0.16f)).border(1.dp, color.copy(alpha = 0.45f), shape)
            .let { if (onClick != null) it.clickable { Sfx.pop(); onClick() } else it }
            .padding(horizontal = 11.dp, vertical = 6.dp),
    ) { Text(text, style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

/** Плитка папки: тёмное стекло с тёплой обводкой, цветной значок, зелёный кружок с числом новых. */
@Composable
internal fun OldTile(icon: String, title: String, line: String, todo: Boolean, badge: String, modifier: Modifier, drag: Modifier, onLongClick: (() -> Unit)?, onClick: () -> Unit) {
    val fs = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier.fillMaxWidth().height(126.dp * fs + if (fs > 1.1f) 16.dp else 0.dp).clip(shape).background(Pal.Panel).border(1.dp, Pal.PanelBorder, shape)
            .clickable { Sfx.pop(); onClick() }
            .semantics { onLongClick?.let { f -> this.onLongClick { f(); true } } }.then(drag).padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            if (hasIcon(icon)) Ico(icon, 40.dp, color = Pal.Amber) else Text(icon, fontSize = 30.sp)
            Spacer(Modifier.weight(1f))
            if (badge == "🔒") Ico(badge, 26.dp)
            else if (badge.isNotEmpty()) Text(
                badge, style = MaterialTheme.typography.labelMedium, color = Pal.Night,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Pal.Green).padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
        Spacer(Modifier.weight(1f))
        Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (line.isNotEmpty()) Text(line, style = MaterialTheme.typography.labelSmall, color = if (todo) Pal.Orange else Pal.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
    }
}

/** Ветка под лапами ворона: в старом стиле у шапки нет своей земли. */
@Composable
internal fun OldBranch(modifier: Modifier) = Canvas(modifier) {
    val y = size.height - 28.dp.toPx()
    fun p(x: Float, dy: Float) = Offset(x.dp.toPx(), y + dy.dp.toPx())
    val wood = Brush.verticalGradient(listOf(Color(0xFF4A3A33), Color(0xFF17110F)), y - 2.dp.toPx(), y + 11.dp.toPx())
    fun limb(at: List<Offset>) = drawPath(androidx.compose.ui.graphics.Path().apply { at.forEachIndexed { i, o -> if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) }; close() }, wood)
    limb(listOf(p(-2f, 1f), p(28f, -1f), p(70f, 0f), p(118f, -1f), p(160f, 0f), p(208f, 3f), p(160f, 5f), p(122f, 6f), p(74f, 8f), p(30f, 9f), p(-2f, 13f)))
    limb(listOf(p(34f, 5f), p(44f, 6f), p(62f, 20f))) // сучки
    limb(listOf(p(134f, 3f), p(142f, 3f), p(166f, 14f)))
}

/** Луна с настоящей фазой по календарю. Стоит в шапке рядом с кнопками, чтобы была видна целиком и ничего не закрывала. */
@Composable
fun MoonBadge(size: androidx.compose.ui.unit.Dp = 34.dp, modifier: Modifier = Modifier, timeMs: Long? = null) {
    val app = CrowApp.instance
    val stamp by app.wallpaper.collectAsState()
    if (stamp > 0L) return // на своих обоях луну не рисуем
    val phase = remember(timeMs) { MoonPhase.of(timeMs ?: System.currentTimeMillis()) }
    val ctx = LocalContext.current
    val moonImg = androidx.compose.ui.graphics.ImageBitmap.imageResource(R.drawable.moon)
    // нажатие: луна вспыхивает, над лесом бьёт молния, через миг гром
    val flash = remember { androidx.compose.animation.core.Animatable(0f) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    Canvas(modifier.size(size).clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) {
        android.widget.Toast.makeText(ctx, MoonPhase.name(phase) + " · " + (phase.illum * 100).toInt() + "%", android.widget.Toast.LENGTH_SHORT).show()
        if (flash.isRunning) return@clickable
        scope.launch {
            flash.snapTo(0f)
            flash.animateTo(1f, androidx.compose.animation.core.tween(90))
            flash.animateTo(0f, androidx.compose.animation.core.tween(650, easing = androidx.compose.animation.core.FastOutSlowInEasing))
        }
        Storm.strike(CrowApp.instance.scope)
    }) {
        val r = this.size.minDimension * 0.33f
        val c = center
        val f = flash.value
        if (f > 0.01f) {
            drawCircle(
                Brush.radialGradient(listOf(Color(0xFFE6ECFF).copy(alpha = 0.45f * f), Color.Transparent), center = c, radius = r * 3.2f),
                radius = r * 3.2f, center = c,
            )
        }
        // Луна — картинка vlad (круг выровнен при нарезке), фаза накладывается тенью по календарю,
        // неосвещённая часть видна еле-еле («пепельный свет»)
        val light = (0.35f + 0.65f * phase.illum.toFloat())
        drawCircle(
            Brush.radialGradient(listOf(Color(0xFFFFD98A).copy(alpha = 0.32f * light), Color.Transparent), center = c, radius = r * 1.7f),
            radius = r * 1.7f, center = c,
        )
        val disc = androidx.compose.ui.graphics.Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, r)) }
        clipPath(disc) {
            drawImage(moonImg, dstOffset = androidx.compose.ui.unit.IntOffset((c.x - r).toInt(), (c.y - r).toInt()),
                dstSize = androidx.compose.ui.unit.IntSize((2 * r).toInt() + 1, (2 * r).toInt() + 1), filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium)
            // неосвещённая часть
            val lit = moonLitPath(c, r, phase.illum.toFloat(), phase.waxing)
            val dark = androidx.compose.ui.graphics.Path().apply { op(disc, lit, androidx.compose.ui.graphics.PathOperation.Difference) }
            drawPath(dark, Color(0xFF141826).copy(alpha = 0.88f))
        }
    }
}
