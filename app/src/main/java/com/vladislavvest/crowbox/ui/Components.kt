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
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.CircleShape
import kotlinx.coroutines.launch
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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


/** Фаза луны по дате, как в Pumpky: возраст в днях, доля освещённости, растёт ли. */
object MoonPhase {
    private const val SYNODIC = 29.530588853
    private const val REF = 947182440000L // 6 января 2000, 18:14 UTC — новолуние

    data class Phase(val age: Double, val illum: Double, val waxing: Boolean)

    fun of(timeMs: Long = System.currentTimeMillis()): Phase {
        val days = (timeMs - REF) / 86_400_000.0
        val age = ((days % SYNODIC) + SYNODIC) % SYNODIC
        val illum = (1 - kotlin.math.cos(2 * PI * age / SYNODIC)) / 2
        return Phase(age, illum, age < SYNODIC / 2)
    }

    fun name(p: Phase): String = when {
        p.illum < 0.03 -> tr("Новолуние", "New moon")
        p.illum > 0.97 -> tr("Полнолуние", "Full moon")
        p.illum in 0.45..0.55 -> if (p.waxing) tr("Первая четверть", "First quarter") else tr("Последняя четверть", "Last quarter")
        p.waxing -> tr("Растущая луна", "Waxing moon")
        else -> tr("Убывающая луна", "Waning moon")
    }
}

/** Луна с настоящей фазой по календарю. Стоит в шапке рядом с кнопками, чтобы была видна целиком и ничего не закрывала. */
@Composable
fun MoonBadge(size: androidx.compose.ui.unit.Dp = 34.dp, modifier: Modifier = Modifier, timeMs: Long? = null) {
    val app = CrowApp.instance
    val stamp by app.wallpaper.collectAsState()
    if (stamp > 0L) return // на своих обоях луну не рисуем
    val phase = remember(timeMs) { MoonPhase.of(timeMs ?: System.currentTimeMillis()) }
    val ctx = LocalContext.current
    // нажатие: мягкая вспышка и маленькая молния у луны, через миг тихий гром
    val flash = remember { androidx.compose.animation.core.Animatable(0f) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var bolt by remember { mutableStateOf(0) }
    Canvas(modifier.size(size).clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) {
        android.widget.Toast.makeText(ctx, MoonPhase.name(phase) + " · " + (phase.illum * 100).toInt() + "%", android.widget.Toast.LENGTH_SHORT).show()
        if (flash.isRunning) return@clickable
        bolt = (bolt + 1 + (Math.random() * 3).toInt()) % 4
        scope.launch {
            flash.snapTo(0f)
            flash.animateTo(1f, androidx.compose.animation.core.tween(90))
            flash.animateTo(0f, androidx.compose.animation.core.tween(650, easing = androidx.compose.animation.core.FastOutSlowInEasing))
        }
        scope.launch { kotlinx.coroutines.delay(450); Sfx.thunder() }
    }) {
        val r = this.size.minDimension * 0.33f
        val c = center
        val f = flash.value
        if (f > 0.01f) {
            drawCircle(
                Brush.radialGradient(listOf(Color(0xFFE6ECFF).copy(alpha = 0.45f * f), Color.Transparent), center = c, radius = r * 3.2f),
                radius = r * 3.2f, center = c,
            )
            // маленькая ломаная молния ниже луны, каждый раз чуть другая
            val side = if (bolt % 2 == 0) -1f else 1f
            val k = 1f + (bolt / 2) * 0.25f
            val pts = listOf(0f to 0f, 0.35f to 0.9f, -0.15f to 1.25f, 0.3f to 2.2f, 0.05f to 2.45f, 0.45f to 3.3f)
            val path = androidx.compose.ui.graphics.Path().apply {
                pts.forEachIndexed { i, (x, y) ->
                    val px = c.x + side * (r * 0.9f + x * r * k)
                    val py = c.y + r * 0.6f + y * r * 0.8f
                    if (i == 0) moveTo(px, py) else lineTo(px, py)
                }
            }
            drawPath(path, Color(0xFFBFD3FF).copy(alpha = 0.35f * f), style = androidx.compose.ui.graphics.drawscope.Stroke(width = r * 0.35f, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
            drawPath(path, Color(0xFFF4F7FF).copy(alpha = 0.9f * f), style = androidx.compose.ui.graphics.drawscope.Stroke(width = r * 0.1f, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        }
        // Луна как настоящая: моря (тёмные пятна) на своих местах, кратер Тихо с лучами, край чуть темнее,
        // неосвещённая часть видна еле-еле («пепельный свет»)
        val light = (0.35f + 0.65f * phase.illum.toFloat())
        drawCircle(
            Brush.radialGradient(listOf(Color(0xFFFFE9B0).copy(alpha = 0.32f * light), Color.Transparent), center = c, radius = r * 1.7f),
            radius = r * 1.7f, center = c,
        )
        val disc = androidx.compose.ui.graphics.Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, r)) }
        clipPath(disc) {
            drawCircle(Brush.radialGradient(listOf(Color(0xFFF7F1E1), Color(0xFFE6DCC4), Color(0xFFC9BDA2)), center = Offset(c.x - r * 0.15f, c.y - r * 0.2f), radius = r * 1.25f), radius = r, center = c)
            // моря: (x, y, радиус, насыщенность) в долях радиуса, как на видимой стороне Луны
            val maria = listOf(
                floatArrayOf(-0.42f, -0.30f, 0.36f, 0.55f), // Море Дождей
                floatArrayOf(-0.62f, 0.05f, 0.40f, 0.45f),  // Океан Бурь
                floatArrayOf(-0.50f, 0.42f, 0.22f, 0.35f),  // Море Влажности
                floatArrayOf(0.05f, -0.35f, 0.22f, 0.55f),  // Море Ясности
                floatArrayOf(0.28f, -0.05f, 0.27f, 0.55f),  // Море Спокойствия
                floatArrayOf(0.55f, -0.30f, 0.14f, 0.6f),   // Море Кризисов
                floatArrayOf(0.45f, 0.30f, 0.20f, 0.45f),   // Море Изобилия
                floatArrayOf(0.30f, 0.32f, 0.16f, 0.4f),    // Море Нектара
                floatArrayOf(-0.15f, 0.38f, 0.22f, 0.4f),   // Море Облаков
                floatArrayOf(-0.10f, 0.02f, 0.16f, 0.35f),
            )
            maria.forEach { m ->
                val mc = Offset(c.x + m[0] * r, c.y + m[1] * r)
                drawCircle(Brush.radialGradient(listOf(Color(0xFF8C8471).copy(alpha = m[3]), Color(0xFF8C8471).copy(alpha = m[3] * 0.6f), Color.Transparent), center = mc, radius = m[2] * r * 1.25f), radius = m[2] * r * 1.25f, center = mc)
            }
            // Тихо: светлая точка внизу и тонкие лучи
            val tycho = Offset(c.x - r * 0.12f, c.y + r * 0.72f)
            for (k in 0 until 7) {
                val ang = k * 0.9f + 0.4f
                drawLine(Color.White.copy(alpha = 0.18f), tycho, Offset(tycho.x + kotlin.math.cos(ang) * r * 0.7f, tycho.y + kotlin.math.sin(ang) * r * 0.7f), strokeWidth = r * 0.03f)
            }
            drawCircle(Color.White.copy(alpha = 0.85f), radius = r * 0.05f, center = tycho)
            drawCircle(Color.White.copy(alpha = 0.6f), radius = r * 0.035f, center = Offset(c.x - r * 0.38f, c.y - r * 0.02f)) // Коперник
            // край диска чуть темнее
            drawCircle(Brush.radialGradient(listOf(Color.Transparent, Color.Transparent, Color(0xFF5E5646).copy(alpha = 0.35f)), center = c, radius = r), radius = r, center = c)
            // неосвещённая часть
            val lit = moonLitPath(c, r, phase.illum.toFloat(), phase.waxing)
            val dark = androidx.compose.ui.graphics.Path().apply { op(disc, lit, androidx.compose.ui.graphics.PathOperation.Difference) }
            drawPath(dark, Color(0xFF141826).copy(alpha = 0.88f))
        }
    }
}

/** Освещённая часть диска: край-полукруг со стороны солнца и терминатор-эллипс. */
private fun moonLitPath(c: Offset, r: Float, illum: Float, waxing: Boolean): androidx.compose.ui.graphics.Path {
    val disc = androidx.compose.ui.graphics.Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, r)) }
    if (illum > 0.985f) return disc
    // половина диска со стороны света: растущая — справа, убывающая — слева
    val half = androidx.compose.ui.graphics.Path().apply {
        val rect = if (waxing) androidx.compose.ui.geometry.Rect(c.x, c.y - r, c.x + r, c.y + r)
            else androidx.compose.ui.geometry.Rect(c.x - r, c.y - r, c.x, c.y + r)
        addRect(rect)
    }
    val halfDisc = androidx.compose.ui.graphics.Path().apply { op(disc, half, androidx.compose.ui.graphics.PathOperation.Intersect) }
    val rx = r * kotlin.math.abs(1 - 2 * illum)
    val ellipse = androidx.compose.ui.graphics.Path().apply {
        addOval(androidx.compose.ui.geometry.Rect(c.x - rx, c.y - r, c.x + rx, c.y + r))
    }
    return androidx.compose.ui.graphics.Path().apply {
        op(halfDisc, ellipse, if (illum < 0.5f) androidx.compose.ui.graphics.PathOperation.Difference else androidx.compose.ui.graphics.PathOperation.Union)
    }
}

/**
 * Колонка с прокруткой и подсказкой «дальше есть ещё»: внизу затемнение и золотая стрелка ↓.
 * Нажатие на стрелку листает дальше, в самом конце она исчезает.
 */
@Composable
fun ScrollColumn(
    modifier: Modifier = Modifier,
    outer: Modifier = Modifier.fillMaxSize(),
    fill: Boolean = true,
    verticalArrangement: androidx.compose.foundation.layout.Arrangement.Vertical = androidx.compose.foundation.layout.Arrangement.Top,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    state: androidx.compose.foundation.ScrollState = androidx.compose.foundation.rememberScrollState(),
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Box(outer) {
        androidx.compose.foundation.layout.Column(
            (if (fill) Modifier.fillMaxSize() else Modifier).verticalScroll(state).then(modifier),
            verticalArrangement = verticalArrangement,
            horizontalAlignment = horizontalAlignment,
            content = content,
        )
        ScrollHint(state, Modifier.align(Alignment.BottomCenter).then(if (fill) Modifier.navigationBarsPadding() else Modifier))
    }
}

@Composable
fun ScrollHint(state: androidx.compose.foundation.ScrollState, modifier: Modifier = Modifier) {
    val more = state.maxValue > 0 && state.value < state.maxValue - 8
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    androidx.compose.animation.AnimatedVisibility(more, modifier, enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut()) {
        Box(
            Modifier.fillMaxWidth().height(64.dp).background(
                Brush.verticalGradient(listOf(Color.Transparent, Pal.Night.copy(alpha = 0.85f)))
            ),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(
                Modifier.padding(bottom = 6.dp).size(38.dp).clip(CircleShape)
                    .background(Pal.Deep.copy(alpha = 0.9f))
                    .border(1.dp, Pal.Gold.copy(alpha = 0.8f), CircleShape)
                    .clickable {
                        scope.launch {
                            val step = (state.viewportSize * 0.8f).coerceAtLeast(200f)
                            state.animateScrollTo((state.value + step.toInt()).coerceAtMost(state.maxValue))
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text("↓", color = Pal.Gold, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}


/** «Карточка удалена · Вернуть»: пару секунд внизу экрана после удаления. */
@Composable
fun UndoDeleteBar(modifier: Modifier = Modifier) {
    val app = CrowApp.instance
    val cards by app.justDeleted.collectAsState()
    if (cards.isEmpty()) return
    androidx.compose.runtime.LaunchedEffect(cards) { kotlinx.coroutines.delay(4000); if (app.justDeleted.value === cards) app.justDeleted.value = emptyList() }
    androidx.compose.foundation.layout.Row(
        modifier.navigationBarsPadding().padding(16.dp).fillMaxWidth()
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
            .background(Pal.Dusk.copy(alpha = 0.97f))
            .border(1.dp, Pal.PanelBorder, androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (cards.size == 1) tr("🗑 Карточка удалена", "🗑 Card deleted") else tr("🗑 Удалено карточек: ${cards.size}", "🗑 Cards deleted: ${cards.size}"),
            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f),
        )
        Chip(tr("↩ Вернуть", "↩ Undo"), Pal.Amber) { app.undoDelete() }
    }
}
