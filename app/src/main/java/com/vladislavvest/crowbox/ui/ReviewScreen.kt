package com.vladislavvest.crowbox.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.vladislavvest.crowbox.CrowApp
import com.vladislavvest.crowbox.L
import com.vladislavvest.crowbox.data.Card
import com.vladislavvest.crowbox.data.Review
import com.vladislavvest.crowbox.data.Review.Act
import com.vladislavvest.crowbox.notify.CardReminder
import com.vladislavvest.crowbox.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.math.abs

/** Ход разбора. Живёт, пока экран в истории: можно открыть карточку целиком и вернуться на то же место. */
class ReviewModel : ViewModel() {
    class Step(var card: Card, val act: Act, val at: Long = 0)

    private val app = CrowApp.instance
    private val dao = app.db.cards()
    /** Решения пишутся в базу по очереди и доводятся до конца, даже если экран уже закрыли. */
    private val work = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val line = Mutex()
    private fun write(what: suspend () -> Unit) { work.launch { line.withLock { runCatching { what() } } } }

    /** Что осталось в этой пачке, первая на экране. null — ещё читаем. */
    var cards by mutableStateOf<List<Card>?>(null)
        private set
    /** Сколько ждёт после этой пачки. */
    var rest by mutableStateOf(0)
        private set
    /** Есть оставленные раньше: можно пройтись по ним ещё раз. */
    var hasSorted by mutableStateOf(false)
        private set
    val steps = mutableStateListOf<Step>()
    var say by mutableStateOf<String?>(null)
        private set
    private var saidFor = 0L

    init { load() }

    private fun waiting(all: List<Card>) = Review.waiting(all, app::isLocked) { CardReminder.at(it) > System.currentTimeMillis() }

    fun load() = write {
        val all = dao.allOnce()
        val list = waiting(all)
        steps.clear()
        rest = (list.size - Review.PACK).coerceAtLeast(0)
        hasSorted = all.any { !it.done && it.sorted > 0 && !app.isLocked(it.category) }
        show(list.take(Review.PACK))
    }

    /** Вернулись с карточки: её могли поправить, удалить или отметить сделанной. */
    fun refresh() {
        if (cards == null) return
        write {
            val ids = cards.orEmpty().map { it.id }.toSet()
            val fresh = waiting(dao.byIds(ids.toList())).associateBy { it.id }
            // пока читали базу, верхнюю могли уже смахнуть
            show(cards.orEmpty().mapNotNull { if (it.id in ids) fresh[it.id] else it })
        }
    }

    fun again() { write { dao.forgetSorted() }; load() }

    private fun show(list: List<Card>) {
        cards = list
        val c = list.firstOrNull()
        val id = c?.id ?: -1L
        if (id == saidFor) return
        saidFor = id
        say = if (c != null) Review.comment(c) else Review.say(if (steps.isEmpty()) "sort_empty" else "sort_end")
    }

    /** [id] — какую карточку смахнули: пока она улетала, могли нажать «Вернуть», и сверху уже другая. */
    fun decide(id: Long, act: Act) {
        val list = cards.orEmpty()
        val c = list.firstOrNull()?.takeIf { it.id == id } ?: return
        val now = System.currentTimeMillis()
        val at = if (act == Act.LATER) Review.laterAt(now, CardReminder.times()) else 0L
        val step = Step(c, act, at)
        when (act) {
            Act.KEEP -> { Sfx.click(); write { dao.setSorted(c.id, now, 0) } }
            Act.LATER -> { Sfx.pop(); CardReminder.schedule(app, c, at) }
            Act.DROP -> { Sfx.paper(); write { dao.byIdOnce(c.id)?.let { step.card = it; dao.delete(it) } } }
        }
        steps += step
        show(list.drop(1))
    }

    fun undo() {
        val s = steps.removeLastOrNull() ?: return
        takeBack(s)
        show(listOf(s.card) + cards.orEmpty())
    }

    private fun takeBack(s: Step) = when (s.act) {
        Act.KEEP -> write { dao.setSorted(s.card.id, 0, s.card.fresh) }
        Act.LATER -> CardReminder.cancel(app, s.card.id)
        Act.DROP -> write { dao.restore(s.card) }
    }

    fun setWhy(text: String) {
        val list = cards.orEmpty()
        val c = list.firstOrNull() ?: return
        write { dao.setWhy(c.id, text) }
        cards = listOf(c.copy(why = text)) + list.drop(1)
    }

    fun count(act: Act) = steps.count { it.act == act }

    /** Вернуть всё, что выкинули в этой пачке. */
    fun returnDropped() {
        steps.filter { it.act == Act.DROP }.forEach { s -> takeBack(s); steps -= s }
    }

    // ушли с экрана: выкинутое ещё пару секунд можно вернуть с главного
    override fun onCleared() {
        steps.filter { it.act == Act.DROP }.map { it.card }.takeIf { it.isNotEmpty() }?.let { app.justDeleted.value = it }
    }
}

/** Разбор смахиванием: вправо оставить, влево выкинуть, вверх напомнить потом. То же самое кнопками внизу. */
@Composable
fun ReviewScreen(onBack: () -> Unit, openCard: (Long) -> Unit, model: ReviewModel = viewModel()) {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { model.refresh() }
    var askWhy by remember { mutableStateOf(false) }
    val list = model.cards
    val card = list?.firstOrNull()

    fun mayNotify() = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) android.widget.Toast.makeText(
            ctx, tr("Уведомления для Crowbox выключены. Включи их в настройках телефона, иначе напоминание не придёт", "Notifications for Crowbox are off. Turn them on in phone settings, or the reminder won't arrive"), android.widget.Toast.LENGTH_LONG,
        ).show()
    }
    var asked by remember { mutableStateOf(false) }

    ForestBackground(dim = 0.78f) {
        Column(Modifier.fillMaxSize().navigationBarsPadding()) {
            TopBar(tr("Разбор карточек", "Card review"), onBack) {
                if (card != null) Text(
                    tr("осталось ${list.size}", "${list.size} left"), style = MaterialTheme.typography.bodyMedium, color = Pal.Muted, maxLines = 1,
                    modifier = Modifier.padding(end = 12.dp),
                )
            }
            when {
                list == null -> Unit
                card == null -> Finish(model, onBack)
                else -> {
                    model.say?.let { CrowComment(it) }
                    Deck(
                        list, model, Modifier.weight(1f).padding(horizontal = 20.dp),
                        onOpen = { openCard(card.id) }, onWhy = { askWhy = true },
                    ) { id, act ->
                        model.decide(id, act)
                        if (act == Act.LATER && !asked && !mayNotify()) { asked = true; permission.launch(Manifest.permission.POST_NOTIFICATIONS) }
                    }
                }
            }
        }
    }
    if (askWhy && card != null) WhyDialog(card.why, onDismiss = { askWhy = false }) { askWhy = false; model.setWhy(it) }
}

/** Ворон и его реплика про карточку. На новой карточке он подпрыгивает. */
@Composable
private fun CrowComment(text: String) {
    val hop = remember { Animatable(0f) }
    LaunchedEffect(text) { hop.snapTo(0f); hop.animateTo(-9f, tween(120, easing = FastOutSlowInEasing)); hop.animateTo(0f, tween(150)) }
    Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 20.dp, bottom = 10.dp).heightIn(min = 78.dp), verticalAlignment = Alignment.CenterVertically) {
        CrowPicture(Modifier.size(78.dp).graphicsLayer { translationY = hop.value * density })
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f, fill = false).clip(Corner).background(Pal.Say).border(1.5.dp, Pal.SayEdge, Corner).padding(horizontal = 12.dp, vertical = 8.dp)) {
            // строка не растёт вместе с шрифтом телефона без меры: под облачком сразу карточка
            val fs = androidx.compose.ui.platform.LocalDensity.current.fontScale
            val k = fs.coerceAtMost(1.1f) / fs
            val st = MaterialTheme.typography.bodyMedium
            Text(text, style = st.copy(fontSize = st.fontSize * k * 0.95f, lineHeight = st.lineHeight * k * 0.9f), color = Pal.SayText, maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Куда тянут карточку: за порогом решение принято. */
internal fun pull(o: Offset, size: IntSize): Act? = when {
    size.width == 0 || size.height == 0 -> null
    -o.y > size.height * 0.2f && -o.y > abs(o.x) -> Act.LATER
    abs(o.x) > size.width * 0.3f -> if (o.x > 0) Act.KEEP else Act.DROP
    else -> null
}

private fun away(act: Act, from: Offset, size: IntSize) = when (act) {
    Act.KEEP -> Offset(size.width * 1.5f, from.y)
    Act.DROP -> Offset(-size.width * 1.5f, from.y)
    Act.LATER -> Offset(from.x, -size.height * 1.7f)
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.Deck(
    list: List<Card>, model: ReviewModel, modifier: Modifier, onOpen: () -> Unit, onWhy: () -> Unit, onDecide: (Long, Act) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val off = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var leaving by remember { mutableStateOf(false) }

    fun go(act: Act) {
        if (leaving) return
        leaving = true
        val id = model.cards?.firstOrNull()?.id ?: 0L
        scope.launch {
            try {
                off.animateTo(away(act, off.value, size), tween(210, easing = FastOutLinearInEasing))
                onDecide(id, act)
                off.snapTo(Offset.Zero)
            } finally { leaving = false }
        }
    }
    val top = list.first().id
    Box(modifier.fillMaxWidth().onSizeChanged { size = it }) {
        // нижняя уже нарисована и ждёт: когда верхняя улетит, картинка не мигнёт
        list.take(2).asReversed().forEach { c ->
            key(c.id) {
                val first = c.id == top
                val move = if (first) Modifier.pointerInput(Unit) {
                    val speed = VelocityTracker()
                    detectDragGestures(
                        onDragStart = { speed.resetTracking() },
                        onDragCancel = { if (!leaving) scope.launch { off.animateTo(Offset.Zero, spring()) } },
                        onDragEnd = {
                            if (leaving) return@detectDragGestures
                            val v = speed.calculateVelocity()
                            val o = off.value
                            // короткий резкий взмах тоже считается, но только туда, куда карточку уже ведут
                            val act = pull(o, this.size) ?: pull(o + Offset(v.x, v.y) * 0.15f, this.size)?.takeIf {
                                when (it) { Act.KEEP -> o.x > 0; Act.DROP -> o.x < 0; Act.LATER -> o.y < 0 }
                            }
                            if (act != null) go(act) else scope.launch { off.animateTo(Offset.Zero, spring()) }
                        },
                    ) { change, d ->
                        change.consume()
                        speed.addPosition(change.uptimeMillis, change.position)
                        if (!leaving) scope.launch { off.snapTo(off.value + d) }
                    }
                }.graphicsLayer {
                    translationX = off.value.x; translationY = off.value.y
                    rotationZ = off.value.x / this.size.width.coerceAtLeast(1f) * 9f
                } else Modifier.graphicsLayer {
                    val far = (off.value.getDistance() / (this.size.width.coerceAtLeast(1f) * 0.6f)).coerceIn(0f, 1f)
                    scaleX = 0.94f + 0.06f * far; scaleY = scaleX; alpha = 0.45f + 0.55f * far
                }
                Box(move) {
                    BigCard(c, onOpen = { if (first && !leaving) onOpen() }, onWhy = { if (first && !leaving) onWhy() })
                    if (first) {
                        Mark(tr("Оставить", "Keep"), Pal.Teal, Pal.Text, Modifier.align(Alignment.TopStart)) { off.value.x / size.width }
                        Mark(tr("Выкинуть", "Toss"), Pal.Ember, Color(0xFFFBF2DA), Modifier.align(Alignment.TopEnd)) { -off.value.x / size.width }
                        Mark(tr("Напомню потом", "Remind later"), Pal.Orange, Pal.Night, Modifier.align(Alignment.TopCenter)) { if (-off.value.y > abs(off.value.x)) -off.value.y / size.height * 1.5f else 0f }
                    }
                }
            }
        }
    }
    UndoLine(model.steps.lastOrNull()) {
        val s = model.steps.lastOrNull()
        if (s != null && !leaving) scope.launch {
            // карточка въезжает обратно с той стороны, куда улетела
            off.snapTo(away(s.act, Offset.Zero, size))
            model.undo()
            off.animateTo(Offset.Zero, tween(260, easing = FastOutSlowInEasing))
        }
    }
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ActButton("←", tr("Выкинуть", "Toss"), Pal.Ember) { go(Act.DROP) }
        ActButton("↑", tr("Потом", "Later"), Pal.Dusk) { go(Act.LATER) }
        ActButton("→", tr("Оставить", "Keep"), Pal.Teal) { go(Act.KEEP) }
    }
}

/** Штамп на карточке, пока её тянут. */
@Composable
private fun Mark(text: String, back: Color, front: Color, modifier: Modifier, power: () -> Float) {
    Text(
        text, style = MaterialTheme.typography.titleMedium, color = front,
        modifier = modifier.padding(16.dp).clearAndSetSemantics { }.graphicsLayer { alpha = ((power() - 0.05f) * 5f).coerceIn(0f, 1f) }
            .clip(Corner).background(back).padding(horizontal = 14.dp, vertical = 7.dp),
    )
}

@Composable
private fun BigCard(c: Card, onOpen: () -> Unit, onWhy: () -> Unit) {
    val app = CrowApp.instance
    val cat = app.catOf(c.category)
    val date = remember(c.takenAt) { SimpleDateFormat(tr("d MMMM yyyy", "MMM d, yyyy"), L.locale).format(Date(c.takenAt)) }
    // карточки лежат стопкой: сквозь верхнюю не должна просвечивать нижняя, а в старом стиле панель прозрачная
    val edge = if (Pal.old) Modifier.border(1.dp, Pal.PanelBorder, Corner) else Modifier
    Column(Modifier.fillMaxSize().clip(Corner).background(Pal.Panel.copy(alpha = 1f)).then(edge).clickable(onClickLabel = tr("Открыть карточку", "Open card"), onClick = onOpen)) {
        var broken by remember(c.imageUri) { mutableStateOf(false) }
        Box(Modifier.fillMaxWidth().weight(1f).background(Pal.Dusk), contentAlignment = Alignment.Center) {
            if (c.imageUri.isBlank() || broken) {
                if (hasIcon(cat.emoji)) Ico(cat.emoji, 84.dp, color = Pal.Orange) else Text(cat.emoji, style = MaterialTheme.typography.displaySmall)
            } else AsyncImage(
                model = c.imageUri, contentDescription = null, contentScale = ContentScale.Crop, onError = { broken = true },
                alignment = if (c.file.isNotBlank()) Alignment.TopCenter else Alignment.Center, modifier = Modifier.fillMaxSize(),
            )
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(c.title, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (c.summary.isNotBlank()) Text(c.summary, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            Text("${cat.title}, $date", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
        }
        Rule()
        Text(
            "📝  " + c.why.ifBlank { tr("Зачем сохранено?", "Why did I save it?") }, style = MaterialTheme.typography.labelMedium,
            color = if (c.why.isBlank()) Pal.Muted else Pal.Text, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().clickable { Sfx.pop(); onWhy() }.padding(horizontal = 16.dp, vertical = 12.dp),
        )
    }
}

/** Что было с прошлой карточкой и «Вернуть». Место занято всегда, чтобы карточка не прыгала. */
@Composable
private fun UndoLine(s: ReviewModel.Step?, onUndo: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (s == null) return@Row
        Text(
            when (s.act) {
                Act.KEEP -> tr("Оставлено", "Kept")
                Act.DROP -> tr("Выкинуто", "Tossed")
                Act.LATER -> tr("Напомню ", "Reminder ") + SimpleDateFormat(tr("d MMMM", "MMM d"), L.locale).format(Date(s.at))
            } + ": " + s.card.title,
            style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 10.dp),
        )
        Chip(tr("↩ Вернуть", "↩ Undo"), onClick = onUndo)
    }
}

@Composable
private fun RowScope.ActButton(arrow: String, label: String, back: Color, onClick: () -> Unit) {
    val front = if (back == Pal.Ember) Color(0xFFFBF2DA) else Pal.Text
    Column(
        Modifier.weight(1f).clip(Corner).background(back).clickable(onClick = onClick).padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(arrow, style = MaterialTheme.typography.titleMedium, color = front)
        // три кнопки должны встать в ряд и при крупном шрифте телефона
        val k = androidx.compose.ui.platform.LocalDensity.current.fontScale.let { if (it > 1.05f) 1.05f / it else 1f }
        Text(label, style = MaterialTheme.typography.labelMedium.let { it.copy(fontSize = it.fontSize * k) }, color = front, maxLines = 1, softWrap = false, textAlign = TextAlign.Center)
    }
}

/** Пачка кончилась или разбирать нечего. */
@Composable
private fun Finish(model: ReviewModel, onBack: () -> Unit) {
    val dropped = model.count(Act.DROP)
    ScrollColumn(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        CrowPicture(Modifier.size(170.dp))
        Spacer(Modifier.height(14.dp))
        Text(model.say ?: tr("Всё разобрано", "All sorted"), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        if (model.steps.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Total(tr("оставлено", "kept"), model.count(Act.KEEP))
                Total(tr("выкинуто", "tossed"), dropped)
                Total(tr("на потом", "for later"), model.count(Act.LATER))
            }
        }
        if (dropped > 0) {
            Spacer(Modifier.height(10.dp))
            Text(tr("Убраны только карточки, скрины в галерее на месте.", "Only the cards are gone, the screenshots are still in the gallery."), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(20.dp))
        if (model.rest > 0) {
            val next = minOf(model.rest, Review.PACK)
            GlowButton(tr("Ещё $next из ${model.rest}", "$next more of ${model.rest}")) { model.load() }
            Spacer(Modifier.height(8.dp))
        }
        if (model.steps.isNotEmpty()) {
            GhostButton(tr("↩  Вернуть последнюю", "↩  Undo the last one"), Modifier.fillMaxWidth()) { model.undo() }
            Spacer(Modifier.height(8.dp))
        }
        if (dropped > 1) {
            GhostButton(tr("↩  Вернуть все выкинутые: $dropped", "↩  Bring back all tossed: $dropped"), Modifier.fillMaxWidth()) { model.returnDropped() }
            Spacer(Modifier.height(8.dp))
        }
        if (model.steps.isEmpty() && model.hasSorted) {
            GhostButton(tr("Пройтись по оставленным ещё раз", "Go through the kept ones again"), Modifier.fillMaxWidth()) { model.again() }
            Spacer(Modifier.height(8.dp))
        }
        if (model.rest > 0) GhostButton(tr("Хватит на сегодня", "Enough for today"), Modifier.fillMaxWidth(), onClick = onBack)
        else GlowButton(tr("Готово", "Done"), onClick = onBack)
    }
}

@Composable
private fun RowScope.Total(label: String, n: Int) {
    Column(Modifier.weight(1f).clip(Corner).background(Pal.Panel).padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$n", style = MaterialTheme.typography.titleLarge, color = Pal.Orange)
        Text(label, style = MaterialTheme.typography.bodySmall)
    }
}
