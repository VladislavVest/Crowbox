package com.vladislavvest.crowbox.ui

import com.vladislavvest.crowbox.tr

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import kotlinx.coroutines.launch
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.vladislavvest.crowbox.CrowApp
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** Фон экранов: ровный тёмный цвет и лес понизу. Свои обои, если человек их выбрал, остаются и затемняются. */
@Composable
fun ForestBackground(dim: Float = 0.55f, content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.fillMaxSize().background(Pal.Night)) {
        val app = CrowApp.instance
        val stamp by app.wallpaper.collectAsState()
        if (stamp > 0L) {
            // ползунок «Затемнение фона» в меню: 1.0 — как задумано
            val k by app.bgDim.collectAsState()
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
            if (Pal.old) OldForest(dim, picture = false)
            else Box(Modifier.fillMaxSize().background(Pal.Night.copy(alpha = (dim * k).coerceIn(0.1f, 0.92f))))
        } else if (Pal.old) OldForest(dim, picture = true) else ForestFoot()
        StormLayer()
        Fireflies()
        Snow(if (Pal.old) 0.6f else 0.22f)  // под текстом снег едва виден, чтобы не мешал читать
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
            if (Pal.old) {
                drawCircle(Pal.Orange.copy(alpha = alpha * 0.25f), radius = size * 9f, center = Offset(cx, cy))
                drawCircle(Pal.Gold.copy(alpha = alpha), radius = size * 2.2f, center = Offset(cx, cy))
            } else drawCircle(Pal.Orange.copy(alpha = alpha * 0.45f), radius = size * 2.4f, center = Offset(cx, cy))
        }
    }
}

private operator fun FloatArray.component4() = this[3]

/** Ровная панель без обводки. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun Panel(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = if (Pal.old) RoundedCornerShape(18.dp) else Corner
    Column(
        modifier
            .clip(shape)
            .background(Pal.Panel)
            .then(if (Pal.old) Modifier.border(1.dp, Pal.PanelBorder, shape) else Modifier)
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

/** Главная кнопка экрана: ровный кирпичный цвет. */
@Composable
fun GlowButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 54.dp,
    onClick: () -> Unit,
) {
    if (Pal.old) return OldGlowButton(text, modifier, enabled, height, onClick)
    Box(
        modifier
            .fillMaxWidth()
            .clip(Corner)
            .background(if (enabled) Pal.Ember else Pal.Dusk)
            .clickable(enabled = enabled) { Sfx.pop(); onClick() }
            .heightIn(min = height)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = if (enabled) Color(0xFFFBF2DA) else Pal.Muted, textAlign = TextAlign.Center)
    }
}

/** Вторичная кнопка: спокойная заливка без обводки. Цветом выделяется только опасное (красное). */
@Composable
fun GhostButton(text: String, modifier: Modifier = Modifier, color: Color = Pal.Amber, onClick: () -> Unit) {
    if (Pal.old) return OldGhostButton(text, modifier, color, onClick)
    Box(
        modifier
            .clip(Corner)
            .background(Pal.Dusk)
            .clickable { Sfx.pop(); onClick() }
            .heightIn(min = 46.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = if (color == Pal.Red) Pal.Red else Pal.Text, textAlign = TextAlign.Center)
    }
}

/** Небольшая метка или выбор. Выбранное и важное (охра) залито целиком, остальное ровное тёмное. */
@Composable
fun Chip(text: String, color: Color = Pal.Amber, onClick: (() -> Unit)? = null) {
    if (Pal.old) return OldChip(text, color, onClick)
    val on = color == Pal.Orange
    Box(
        Modifier
            .clip(Corner)
            .background(if (on) Pal.Orange else Pal.Dusk)
            .let { if (onClick != null) it.clickable { Sfx.pop(); onClick() } else it }
            .padding(horizontal = 11.dp, vertical = 7.dp)
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = if (on) Pal.Night else if (color == Pal.Red) Pal.Red else Pal.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Строка «что — значение» с линейкой сверху: папка, напоминание. */
@Composable
fun FactRow(icon: String, label: String, value: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable { Sfx.pop(); onClick() }) {
        Rule()
        Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Ico(icon, 22.dp)
            Text(label, style = MaterialTheme.typography.bodyMedium, color = Pal.Muted, modifier = Modifier.padding(horizontal = 14.dp))
            Text(value, style = MaterialTheme.typography.labelMedium, color = Pal.Text, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
fun Rule(modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().height(1.dp).background(Pal.PanelBorder))

/** Действие значком с подписью под ним, несколько в ряд. */
@Composable
fun RowScope.ToolButton(icon: String, label: String, onClick: () -> Unit) {
    Column(
        Modifier.weight(1f).clip(Corner).clickable { Sfx.pop(); onClick() }.padding(horizontal = 4.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Ico(icon, 24.dp)
        Text(label, style = MaterialTheme.typography.bodySmall, color = Pal.Text, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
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
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr("Назад", "Back"), tint = if (Pal.old) Pal.Amber else Pal.Text)
            }
        } else {
            Box(Modifier.padding(start = 12.dp))
        }
        Text(
            title,
            // длинное название («Финансы и реквизиты») рядом с кнопками — помельче и, если надо, в две строки
            style = MaterialTheme.typography.headlineSmall.let { if (title.length > 14) (if (Pal.old) (1f / androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)).let { k -> it.copy(fontSize = 15.sp * k, lineHeight = 20.sp * k) } else it.copy(fontSize = 20.sp, lineHeight = 23.sp)) else it },
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = 4.dp),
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

/**
 * Колонка с прокруткой и подсказкой «дальше есть ещё»: внизу стрелка вниз.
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
    // пока высоту не посчитали, maxValue огромный: стрелка мелькала бы в каждом окне
    val more = state.maxValue in 1 until Int.MAX_VALUE && state.value < state.maxValue - 48
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    androidx.compose.animation.AnimatedVisibility(more, modifier, enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut()) {
        Box(
            Modifier.fillMaxWidth().height(56.dp),
            contentAlignment = Alignment.BottomEnd,
        ) {
            Box(
                Modifier.padding(end = 6.dp, bottom = 6.dp).size(40.dp).clip(CircleShape)
                    .then(if (Pal.old) Modifier.background(Pal.Deep.copy(alpha = 0.9f)).border(1.dp, Pal.Gold.copy(alpha = 0.8f), CircleShape) else Modifier.background(Pal.Orange))
                    .clickable {
                        scope.launch {
                            val step = (state.viewportSize * 0.8f).coerceAtLeast(200f)
                            state.animateScrollTo((state.value + step.toInt()).coerceAtMost(state.maxValue))
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Ico("▼", 26.dp, color = if (Pal.old) Pal.Gold else Pal.Night)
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
    androidx.compose.runtime.LaunchedEffect(cards) { kotlinx.coroutines.delay(7000); if (app.justDeleted.value === cards) app.justDeleted.value = emptyList() }
    androidx.compose.foundation.layout.Row(
        modifier.navigationBarsPadding().padding(16.dp).fillMaxWidth()
            .clip(Corner)
            .background(if (Pal.old) Pal.Dusk else Pal.Teal)
            .then(if (Pal.old) Modifier.border(1.dp, Pal.PanelBorder, Corner) else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (cards.size == 1) tr("🗑 Карточка удалена", "🗑 Card deleted") else tr("🗑 Удалено карточек: ${cards.size}", "🗑 Cards deleted: ${cards.size}"),
            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f),
        )
        Chip(tr("↩ Вернуть", "↩ Undo"), Pal.Orange) { app.undoDelete() }
    }
}
