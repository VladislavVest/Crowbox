package com.vladislavvest.crowbox.ui

import com.vladislavvest.crowbox.scan.photoPermissions

import com.vladislavvest.crowbox.tr

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.em
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.vladislavvest.crowbox.CrowApp
import com.vladislavvest.crowbox.ai.ModelManager
import com.vladislavvest.crowbox.data.Card
import com.vladislavvest.crowbox.data.Cat
import com.vladislavvest.crowbox.data.Category
import com.vladislavvest.crowbox.data.SmartSearch
import kotlinx.coroutines.launch
import androidx.compose.runtime.LaunchedEffect


@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(openCategory: (String) -> Unit, openCard: (Long) -> Unit, openSettings: () -> Unit, openHelp: () -> Unit = {}, openShots: () -> Unit = openSettings, openReview: () -> Unit = {}) {
    val ctx = LocalContext.current
    val app = CrowApp.instance
    val dao = app.db.cards()
    val counts by dao.counts().collectAsState(initial = emptyList())
    val cats by app.categories.collectAsState()
    var newCategory by remember { mutableStateOf(false) }
    var deleteCat by remember { mutableStateOf<Cat?>(null) }
    var folderMenu by remember { mutableStateOf<Cat?>(null) }
    var renameCat by remember { mutableStateOf<Cat?>(null) }
    var reorder by remember { mutableStateOf(false) }
    val progress by app.scanner.progress.collectAsState()
    val model by app.models.state.collectAsState()
    val ai by app.refiner.state.collectAsState()
    val pendingAi by dao.pendingAiCount().collectAsState(initial = 0)
    var query by rememberSaveable { mutableStateOf("") }
    val allCards by remember { dao.all() }.collectAsState(initial = emptyList<Card>())
    
    var permissionNote by remember { mutableStateOf<String?>(null) }
    var pinFor by remember { mutableStateOf<String?>(null) }
    val locked by app.lockedCats.collectAsState()
    val secretOpen by app.secretOpen.collectAsState()
    // быстрый поиск по индексу базы; если индекс ничего не нашёл — обычный перебор, как раньше
    var ftsIds by remember { mutableStateOf<Set<Long>?>(null) }
    androidx.compose.runtime.LaunchedEffect(query, allCards.size) {
        ftsIds = SmartSearch.ftsQuery(query)?.let { m -> runCatching { dao.ftsIds(m).toSet() }.getOrNull() }
    }
    val found = remember(query, allCards, cats, locked, secretOpen, ftsIds) {
        SmartSearch.filter(allCards.filter { secretOpen || it.category !in locked }, query, cats, ftsIds)
    }
    var pinDelete by remember { mutableStateOf<Cat?>(null) }
    var periodAsk by remember { mutableStateOf(false) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var crowMenu by remember { mutableStateOf(false) }
    // сколько дел выбрано: растёт — ворон улетает выполнять
    var errands by remember { mutableStateOf(0) }
    var offerHideUntil by remember { mutableStateOf(app.prefs.aiOfferHideUntil) }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res.values.any { it }) {
            permissionNote = null
            app.scanner.start()
        } else {
            permissionNote = tr("Без доступа к фото я не вижу скриншоты. Разреши доступ, когда телефон спросит, или добавь картинку вручную.", "Without photo access I can't see screenshots. Allow access when the phone asks, or add a picture manually.")
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) app.scanner.addManual(uri)
    }

    var askDocs by remember { mutableStateOf(false) }
    val docsOn by app.scanner.docsOn.collectAsState()
    DocsSetup(askDocs) { askDocs = false }

    fun scan(rescan: Boolean = false) {
        val granted = photoPermissions().any { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }
        if (granted) app.scanner.start(rescan) else permLauncher.launch(photoPermissions())
    }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    // вернулись на главный — секретные папки снова под замком
    LaunchedEffect(Unit) { app.secretOpen.value = false; app.scanner.retryLinks() }
    LaunchedEffect(Unit) {
        // сами проверяем новые скрины при открытии (один раз за запуск), если доступ уже есть
        val granted = photoPermissions().any { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }
        if (app.prefs.autoScan && granted && !app.autoScanDone) {
            app.autoScanDone = true
            app.scanner.start()
        }
        // разрешение на напоминания спрашиваем один раз
        if (Build.VERSION.SDK_INT >= 33 && app.prefs.weeklyReminder && !app.prefs.askedNotifications &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            app.prefs.askedNotifications = true
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val grid = rememberLazyGridState()
    androidx.compose.runtime.SideEffect { com.vladislavvest.crowbox.data.CrowDeeds.cards = allCards.size }
    val headerPx = with(LocalDensity.current) { HEADER.toPx() }
    val focus = remember { FocusRequester() }
    val mover = rememberFolderMover(grid, cats)
    ForestBackground {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            state = grid,
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = SIDE, end = SIDE, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(span = { GridItemSpan(2) }) {
                HomeHeader(
                    scroll = { if (grid.firstVisibleItemIndex == 0) grid.firstVisibleItemScrollOffset.toFloat() else headerPx },
                    // видно сразу под названием, что ИИ работает
                    hint = if (ai.running && ai.forCard == null) tr("Ворон думает", "Thinking") + (if (ai.total > 0) " ${(ai.done + 1).coerceAtMost(ai.total)}/${ai.total}" else "…")
                        else null,
                    errands = errands, onCrow = { crowMenu = true }, openSettings = openSettings,
                    toTop = { app.scope.launch(androidx.compose.ui.platform.AndroidUiDispatcher.Main) { grid.animateScrollToItem(0) } },
                )
            }
            item(span = { GridItemSpan(2) }) {
                HomePanel {
                    if (progress.running) {
                        Text(progress.step, style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(10.dp))
                        if (progress.total > 0) {
                            LinearProgressIndicator(
                                progress = { progress.done.toFloat() / progress.total },
                                modifier = Modifier.fillMaxWidth(),
                                color = Pal.Orange, trackColor = Pal.Dusk,
                            )
                        } else {
                            LinearProgressIndicator(Modifier.fillMaxWidth(), color = Pal.Orange, trackColor = Pal.Dusk)
                        }
                        Spacer(Modifier.height(10.dp))
                        GhostButton(tr("Остановить", "Stop"), color = Pal.Muted) { app.scanner.cancel() }
                    } else {
                        GlowButton(if (docsOn) tr("Проверить скрины и файлы", "Check screenshots and files") else tr("Проверить новые скрины", "Check new screenshots")) { scan() }
                        Spacer(Modifier.height(2.dp))
                        androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            QuickAction("📅", tr("За период", "By period")) { periodAsk = true }
                            QuickAction("＋", tr("Картинка", "Picture")) { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                            if (!Pal.old) QuickAction("🔍", tr("Поиск", "Search")) { if (searchOpen) query = ""; searchOpen = !searchOpen }
                        }
                        if (!docsOn && com.vladislavvest.crowbox.scan.DocFolders.supported) {
                            GhostButton(tr("📄  Найти PDF, Word и Excel", "📄  Find PDF, Word and Excel"), Modifier.fillMaxWidth()) { askDocs = true }
                            Spacer(Modifier.height(6.dp))
                        }
                        val note = permissionNote ?: progress.lastResult
                        if (note != null) {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                note, style = MaterialTheme.typography.bodyMedium,
                                color = if (permissionNote == null && progress.added) Pal.Green else Pal.Gold,
                            )
                        }
                        GoneCards()
                        if (progress.askFolder && permissionNote == null) {
                            Spacer(Modifier.height(8.dp))
                            GhostButton(tr("📁  Выбрать папку со скринами", "📁  Choose the screenshot folder"), Modifier.fillMaxWidth()) { openShots() }
                        }
                        if (progress.needFullAccess || permissionNote != null) {
                            Spacer(Modifier.height(8.dp))
                            GhostButton(tr("Открыть настройки доступа", "Open access settings"), Modifier.fillMaxWidth()) {
                                ctx.startActivity(
                                    android.content.Intent(
                                        android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        android.net.Uri.parse("package:${ctx.packageName}"),
                                    )
                                )
                            }
                        }
                    }
                    if (!progress.running && (ai.running || ai.lastResult != null || (model is ModelManager.State.Ready && app.prefs.useAi))) {
                        Spacer(Modifier.height(12.dp))
                        if (ai.running) {
                            CrowWork(ai)
                            Spacer(Modifier.height(6.dp))
                            Text(tr("Карточками уже можно пользоваться, ворон делает их точнее.", "Cards are already usable, the crow is making them more precise."), style = MaterialTheme.typography.bodySmall)
                        } else {
                            if (ai.checked > 0 && ai.forCard == null) {
                                CrowReport(ai, openCard)
                                Spacer(Modifier.height(8.dp))
                            } else {
                                ai.lastResult?.let {
                                    Text(it, style = MaterialTheme.typography.bodySmall, color = Pal.Gold)
                                    Spacer(Modifier.height(8.dp))
                                }
                                if (ai.moved.isNotEmpty()) {
                                    GhostButton(tr("↩  Вернуть как было", "↩  Undo"), color = Pal.Muted) { app.refiner.undoMoves() }
                                    Spacer(Modifier.height(8.dp))
                                }
                            }
                            if (pendingAi > 0 && model is ModelManager.State.Ready && app.prefs.useAi) {
                                GhostButton(tr("🧠  Уточнить с ИИ: $pendingAi ${com.vladislavvest.crowbox.scan.ruForm(pendingAi.toLong(), "карточку", "карточки", "карточек")}", "🧠  Refine with AI: $pendingAi cards"), Modifier.fillMaxWidth()) { app.refiner.start() }
                                Spacer(Modifier.height(4.dp))
                                // карточки уже разложены: кнопка не обязательна, и это должно быть видно
                                Text(
                                    when {
                                        app.refiner.weakPhone -> tr("Не обязательно: всё уже разложено. ИИ тут медленный, минута-две на карточку.", "Optional: everything is sorted already. The AI is slow here, a minute or two per card.")
                                        app.refiner.auto -> tr("Не обязательно: после новых скринов ИИ включается сам.", "Optional: the AI starts by itself after new screenshots.")
                                        else -> tr("Не обязательно: нажми, если много легло не туда.", "Optional: tap if many cards are in the wrong place.")
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                    // ИИ скачан, но не работает: говорим прямо и даём включить
                    if (model is ModelManager.State.Ready && !app.prefs.useAi && !progress.running && !ai.running) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            tr("Сейчас разбираю только по правилам: ", "Sorting by rules only: ") + (app.refiner.whyNoAi() ?: ""),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Spacer(Modifier.height(6.dp))
                        GhostButton(tr("🧠  Включить ИИ и проверить карточки", "🧠  Turn the AI on and check the cards"), Modifier.fillMaxWidth()) {
                            app.prefs.useAi = true
                            app.prefs.aiCrashed = false
                            app.refiner.recheck(null)
                        }
                    }
                }
            }
            // в старом стиле поиск всегда на виду
            if (searchOpen || query.isNotEmpty() || Pal.old) item(key = "search", span = { GridItemSpan(2) }) {
                LaunchedEffect(Unit) { if (query.isEmpty() && !Pal.old) runCatching { focus.requestFocus() } }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    placeholder = { Text(if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.1f) tr("Поиск", "Search") else tr("Найти: название или слово", "Search: title or word"), style = MaterialTheme.typography.bodyMedium, color = Pal.Muted, maxLines = 1) },
                    leadingIcon = { Icon(Icons.Filled.Search, null, tint = Pal.Muted) },
                    trailingIcon = {
                        if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, tr("Очистить", "Clear"), tint = Pal.Muted) }
                    },
                    singleLine = true,
                    shape = Corner,
                    textStyle = MaterialTheme.typography.bodyLarge,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Pal.Orange, unfocusedBorderColor = if (Pal.old) Pal.PanelBorder else Pal.Panel,
                        focusedContainerColor = Pal.Panel, unfocusedContainerColor = Pal.Panel,
                        cursorColor = Pal.Orange,
                    ),
                )
            }
            if ((searchOpen || Pal.old) && query.isBlank() && allCards.isNotEmpty()) {
                item(span = { GridItemSpan(2) }) {
                    // всегда одна ровная строка; с крупным шрифтом она прокручивается вбок
                    Row(Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        listOf(tr("фильм", "movie"), tr("книга", "book"), tr("реквизиты", "bank details"), tr("в планах", "to do")).forEach { ex -> Chip(ex, Pal.Muted) { query = ex } }
                    }
                }
            }
            if (query.isNotBlank()) {
                if (found.isEmpty()) {
                    item(span = { GridItemSpan(2) }) {
                        Text(tr("Ничего не нашлось", "Nothing found"), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(8.dp))
                    }
                }
                items(found, key = { it.id }, span = { GridItemSpan(2) }) { card ->
                    CardRow(card, onClick = { openCard(card.id) })
                }
            } else {
                item(key = "folders", span = { GridItemSpan(2) }) {
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("Папки", "Folders"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        QuickAction("✏️", tr("Изменить", "Edit")) { reorder = true }
                    }
                }
                itemsIndexed(mover.shown, key = { _, it -> it.key }) { i, cat ->
                    // карточки из удалённых/неизвестных категорий показываем в «Другом»
                    val keys = cats.map { it.key }.toSet()
                    val mine = counts.filter { it.category == cat.key || (cat.key == Category.OTHER.name && it.category !in keys) }
                    val isLocked = cat.key in locked
                    val held = mover.held == cat.key
                    CategoryTile(
                        cat, tileInk(mover.inkOf(cat.key) ?: i), todo = mine.sumOf { it.todo }, total = mine.sumOf { it.total }, fresh = mine.sumOf { it.fresh },
                        locked = isLocked && !secretOpen,
                        // зажатая плитка идёт за пальцем, остальные уступают место
                        modifier = (if (held) Modifier.zIndex(3f) else Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)).graphicsLayer {
                            if (held) { val o = mover.shift(); translationX = o.x; translationY = o.y; scaleX = FolderMover.GRIP; scaleY = FolderMover.GRIP }
                        },
                        drag = Modifier.pointerInput(cat.key) { mover.detect(this, cat.key) { folderMenu = cat } },
                        onLongClick = { folderMenu = cat },
                    ) { if (isLocked && !secretOpen) pinFor = cat.key else openCategory(cat.key) }
                }
                item(key = "new") {
                    Tile(Pal.Panel to Pal.Text, "＋", tr("Своя папка", "New folder"), "", onClick = { newCategory = true })
                }
                // ИИ не обязателен, поэтому он под папками, а не вместо них
                if (allCards.isNotEmpty()) item(key = "ai", span = { GridItemSpan(2) }) {
                    AiLine(model, hidden = System.currentTimeMillis() < offerHideUntil) {
                        offerHideUntil = System.currentTimeMillis() + 7 * 86_400_000L
                        app.prefs.aiOfferHideUntil = offerHideUntil
                    }
                }
                item(span = { GridItemSpan(2) }) {
                    Text(
                        tr("Зажми папку и тащи, чтобы переставить. Зажми и отпусти, чтобы переименовать или убрать.", "Hold a folder and drag to move it. Hold and release to rename or remove it."),
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item(span = { GridItemSpan(2) }) {
                    Text(
                        "Vestimo Studio",
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(top = 8.dp),
                    )
                }
            }
        }
        // прокрученный список не просвечивает под часами и значками телефона
        Box(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().windowInsetsTopHeight(androidx.compose.foundation.layout.WindowInsets.statusBars)
                .graphicsLayer { alpha = if (grid.firstVisibleItemIndex > 0) 1f else (grid.firstVisibleItemScrollOffset / headerPx * 1.6f - 0.6f).coerceIn(0f, 1f) }
                .background(Pal.Night.copy(alpha = 0.94f)),
        )
    }
    if (periodAsk) CrowDialog(tr("Пересмотреть заново", "Re-sort again"), onDismiss = { periodAsk = false }) {
        Text(tr("Ворон заново разберёт все скрины за это время. Удалённые карточки появятся снова.", "The crow re-sorts all screenshots from this time. Deleted cards will come back."), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(14.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(tr("За неделю", "Last week") to 7, tr("За месяц", "Last month") to 30, tr("За 3 месяца", "Last 3 months") to 90, tr("За год", "Last year") to 365, tr("За всё время", "All time") to 0).forEach { (label, days) ->
                GhostButton(label, Modifier.fillMaxWidth()) {
                    periodAsk = false
                    app.prefs.lastScanSec = if (days == 0) 1L else System.currentTimeMillis() / 1000 - days * 86_400L
                    scan(rescan = true)
                }
            }
        }
    }
    if (crowMenu) CrowCommands(onDismiss = { crowMenu = false }, openHelp = openHelp, openCard = openCard, onTask = { errands++ }, openReview = openReview)
    pinFor?.let { key -> PinDialog("check", onDismiss = { pinFor = null }) { pinFor = null; openCategory(key) } }
    // секретную папку без пароля не убрать: иначе её карточки окажутся на виду
    pinDelete?.let { c -> PinDialog("check", onDismiss = { pinDelete = null }) { pinDelete = null; app.secretOpen.value = false; deleteCat = c } }
    if (newCategory) NewCategoryDialog(onDismiss = { newCategory = false })
    folderMenu?.let { c ->
        FolderMenuDialog(
            c, onDismiss = { folderMenu = null },
            onRename = { folderMenu = null; renameCat = c },
            onReorder = { folderMenu = null; reorder = true },
            onDelete = { folderMenu = null; if (app.hidden(c.key)) pinDelete = c else deleteCat = c },
        )
    }
    renameCat?.let { c -> RenameCategoryDialog(c, onDismiss = { renameCat = null }) }
    if (reorder) FoldersManager(onDismiss = { reorder = false })
    deleteCat?.let { c ->
        val n = counts.filter { it.category == c.key }.sumOf { it.total }
        DeleteCategoryDialog(c, n, onDismiss = { deleteCat = null }, onDeleted = {})
    }
}

/** Кнопки главного: в новом стиле прямо на фоне, в старом в панели. */
@Composable
private fun HomePanel(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) =
    if (Pal.old) Panel(Modifier.fillMaxWidth(), content = content) else Column(Modifier.fillMaxWidth(), content = content)

/** Высота шапки. В старом стиле ниже: там над вороном только небо. */
private val HEADER get() = if (Pal.old) 258.dp else 290.dp
private val SIDE = 20.dp

/** Цвета плиток по кругу: заливка и надпись. Соседние всегда разные. */
private fun tileInk(i: Int): Pair<Color, Color> = when (i % 8) {
    0, 5 -> Pal.Ember to Pal.Text
    1, 4 -> Pal.Orange to Pal.Night
    2, 7 -> Pal.Paper to Pal.Ember
    else -> Pal.Teal to Pal.Text
}

/** Шапка: лес слоями, ворон и название. На своих обоях леса нет, остаются ворон и название. */
@Composable
private fun HomeHeader(scroll: () -> Float, hint: String?, errands: Int, onCrow: () -> Unit, openSettings: () -> Unit, toTop: () -> Unit) {
    val ownPicture = CrowApp.instance.wallpaper.collectAsState().value > 0L
    val stage = remember { CrowStage() }
    // шапка во всю ширину экрана, хотя у списка есть поля; ворон летает поверх всего
    Box(Modifier.zIndex(5f).layout { m, c ->
        val side = SIDE.roundToPx()
        val p = m.measure(c.copy(minWidth = c.maxWidth + side * 2, maxWidth = c.maxWidth + side * 2))
        layout(c.maxWidth, p.height) { p.place(-side, 0) }
    }.fillMaxWidth().height(HEADER).onGloballyPositioned { stage.header = it }) {
        // в старом стиле лес уже нарисован во весь экран
        if (Pal.old) OldBranch(Modifier.fillMaxSize())
        if (Pal.old) MoonBadge(84.dp, Modifier.align(Alignment.TopCenter).offset(x = 62.dp, y = 44.dp))
        else if (!ownPicture) ForestHeader(Modifier.fillMaxSize(), scroll) {}
        else Moon(Modifier.align(Alignment.TopCenter).offset(x = 62.dp, y = 32.dp))
        Column(
            Modifier.align(Alignment.BottomEnd).padding(end = SIDE, bottom = 8.dp).clickable(remember { MutableInteractionSource() }, indication = null) { onCrow() },
            horizontalAlignment = Alignment.End,
        ) {
            // размер вывески не растёт вместе с шрифтом телефона, иначе она наезжает на ворона
            Signboard(stage = stage)
            // видно, что ворону можно дать дело: это кнопка, а не подпись
            if (hint == null) {
                Spacer(Modifier.height(4.dp))
                // с крупным шрифтом кнопка доставала бы до лап ворона
                val d = LocalDensity.current
                val cap = if (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 350) 1f else 1.15f
                androidx.compose.runtime.CompositionLocalProvider(LocalDensity provides androidx.compose.ui.unit.Density(d.density, d.fontScale.coerceAtMost(cap))) {
                    Chip(tr("Задания ворону", "Crow tasks"), Pal.Orange, onClick = onCrow)
                }
            } else Text(hint, style = MaterialTheme.typography.bodySmall, maxLines = 1)
        }
        FlyingCrow(if (Pal.old) 196.dp else 212.dp, stage, Modifier.align(Alignment.BottomStart).offset(x = 6.dp, y = if (Pal.old) (-15).dp else (-14).dp), errands) { onCrow() }
        IconButton(onClick = openSettings, modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 4.dp, end = 8.dp)) {
            Icon(Icons.Filled.Menu, contentDescription = tr("Меню", "Menu"), tint = if (Pal.old) Pal.Amber else Pal.Text, modifier = Modifier.size(28.dp))
        }
        // тронули сыр на прокрученном экране: возвращаемся наверх, иначе ругани не видно
        CheeseTaps(stage) { if (scroll() > 0f) toTop() }
        Crumbs(stage, Modifier.zIndex(11f).fillMaxSize())
        // с вывески голова ворона выше и правее
        val neck = if (Pal.old) (if (stage.onSign) 84.dp else 106.dp) else if (stage.onSign) 106.dp else 128.dp
        CrowSaysBubble(stage, neck, scroll, Modifier.align(Alignment.BottomStart).zIndex(20f).padding(start = SIDE, bottom = HEADER - neck))
    }
}

/** Вывеска: в слове Crowbox вместо букв «о» круглые кусочки сыра. */
@Composable
internal fun Signboard(modifier: Modifier = Modifier, stage: CrowStage? = null) {
    val fs = LocalDensity.current.fontScale
    val st = MaterialTheme.typography.displaySmall.let { val k = (if (Pal.old && androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 350) 1.05f else 0.93f) / fs; it.copy(fontSize = it.fontSize * k, lineHeight = it.lineHeight * k) }
    // без ворона рядом (в настройках, на снимках) сыр целый
    fun piece(i: Int) = androidx.compose.foundation.text.InlineTextContent(
        androidx.compose.ui.text.Placeholder(if (Pal.old) 0.62.em else 0.5.em, 0.6.em, androidx.compose.ui.text.PlaceholderVerticalAlign.AboveBaseline),
    ) {
        Canvas(Modifier.fillMaxSize().onGloballyPositioned { c ->
            val head = stage?.header?.takeIf { it.isAttached } ?: return@onGloballyPositioned
            val at = androidx.compose.ui.geometry.Rect(head.localPositionOf(c, androidx.compose.ui.geometry.Offset.Zero), androidx.compose.ui.geometry.Size(c.size.width.toFloat(), c.size.height.toFloat()))
            if (stage.cheeses[i] != at) stage.cheeses = stage.cheeses.toMutableList().also { it[i] = at }
        }) { cheese(if (stage == null) Cheese.WHOLE else Cheese.bites[i], flip = i == 0) }
    }
    val word = androidx.compose.ui.text.buildAnnotatedString {
        append("Cr"); appendInlineContent("o1", "o"); append("wb"); appendInlineContent("o2", "o"); append("x")
    }
    androidx.compose.foundation.text.BasicText(word, modifier.semantics(mergeDescendants = true) { contentDescription = "Crowbox" }, style = st, maxLines = 1, softWrap = false, inlineContent = mapOf("o1" to piece(0), "o2" to piece(1)))
}

/** Крошки от сыра: падают на край панели под шапкой и какое-то время там лежат. */
@Composable
private fun Crumbs(stage: CrowStage, modifier: Modifier) {
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(1500); stage.tidyCrumbs(System.currentTimeMillis()) } }
    Canvas(modifier) {
        val floor = size.height + 8.dp.toPx() // сразу под шапкой начинается панель
        val corner = 14.dp.toPx() // на скруглении панели крошкам не на чем лежать
        val tints = listOf(Color(0xFFFFD25E), Color(0xFFF2B93F), Color(0xFFE0912B))
        fun bit(c: Crumb, t: Float) {
            val from = stage.cheeses[c.from].takeIf { !it.isEmpty } ?: return
            val end = floor - c.r * 0.8f
            val y = from.center.y + (end - from.center.y) * t * t - 14.dp.toPx() * 4 * t * (1 - t)
            // чуть приплюснутые, чтобы были крошками, а не шариками
            drawOval(tints[c.tint], androidx.compose.ui.geometry.Offset((from.center.x + c.dx * t - c.r).coerceIn(SIDE.toPx() + corner, size.width - SIDE.toPx() - corner - 2 * c.r), y - c.r * 0.8f), androidx.compose.ui.geometry.Size(c.r * 2, c.r * 1.6f))
        }
        stage.lying.forEach { bit(it, 1f) }
        if (stage.crumbs > 0f) stage.falling.forEach { bit(it, stage.crumbs) }
    }
}

/** Нажатие на сыр: ворон считает его своим. Лежит поверх ворона, иначе он закрывал бы сыр собой. */
@Composable
private fun CheeseTaps(stage: CrowStage, onTap: () -> Unit) {
    val scope = rememberCoroutineScope()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val still = remember { runCatching { android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }.getOrDefault(1f) == 0f }
    stage.cheeses.forEachIndexed { i, r ->
        if (r.isEmpty) return@forEachIndexed
        Box(
            Modifier.zIndex(12f).offset { androidx.compose.ui.unit.IntOffset((r.center.x - 22.dp.toPx()).toInt(), (r.center.y - 22.dp.toPx()).toInt()) }.size(44.dp)
                .semantics { contentDescription = tr("Сыр ворона", "The crow's cheese") }
                .clickable(remember { MutableInteractionSource() }, indication = null) { onTap(); scope.launch { stage.scold(i, still) } },
        )
    }
}

/** Круглая головка сыра: тёмная корка, мякоть, дырки. Высотой со строчную букву, чтобы слово читалось. [bites] раз надкушена сверху. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.cheese(bites: Int, flip: Boolean) {
    val r = minOf(size.width * 0.49f, size.height * 0.48f)
    val c = androidx.compose.ui.geometry.Offset(size.width / 2, size.height - r - size.height * 0.01f)
    val eaten = androidx.compose.ui.graphics.Path()
    for ((x, y, k) in BITES.take(bites)) eaten.addOval(androidx.compose.ui.geometry.Rect(androidx.compose.ui.geometry.Offset(c.x + (if (flip) -x else x) * r, c.y + y * r), k * r))
    clipPath(eaten, androidx.compose.ui.graphics.ClipOp.Difference) {
        drawCircle(Color(0xFFE0912B), r, c)
        drawCircle(Color(0xFFFFD25E), r * 0.84f, c)
        val hole = Color(0xFFD9932F)
        for ((x, y, k) in listOf(Triple(-0.3f, -0.28f, 0.22f), Triple(0.32f, -0.12f, 0.15f), Triple(-0.12f, 0.36f, 0.17f), Triple(0.3f, 0.42f, 0.11f), Triple(0.08f, -0.55f, 0.1f), Triple(-0.52f, 0.12f, 0.09f)))
            drawCircle(hole, r * k, c + androidx.compose.ui.geometry.Offset(x * r, y * r))
    }
}

/** Укусы по порядку: место и размер в долях радиуса. После последнего остаётся огрызок. */
private val BITES = listOf(Triple(0.35f, -1.0f, 0.42f), Triple(-0.4f, -0.95f, 0.45f), Triple(1.0f, -0.35f, 0.5f), Triple(-0.05f, -0.6f, 0.5f), Triple(-1.0f, -0.2f, 0.62f))

@Composable
private fun QuickAction(icon: String, label: String, onClick: () -> Unit) {
    Row(Modifier.clip(Corner).clickable { Sfx.pop(); onClick() }.heightIn(min = 48.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Ico(icon, 20.dp)
        Spacer(Modifier.width(7.dp))
        // три кнопки должны встать в ряд и при крупном шрифте телефона
        val k = LocalDensity.current.fontScale.let { if (it > 1.12f) 1.12f / it else 1f }
        Text(label, style = MaterialTheme.typography.bodyMedium.let { it.copy(fontSize = it.fontSize * k, lineHeight = it.lineHeight * k) }, color = Pal.Text)
    }
}

/** Плитка ровного цвета: значок, крупное название, строчка под ним. С крупным шрифтом она выше, чтобы ничего не обрезалось. */
@Composable
private fun Tile(ink: Pair<Color, Color>, icon: String, title: String, line: String, badge: String = "", modifier: Modifier = Modifier, drag: Modifier = Modifier, onLongClick: (() -> Unit)? = null, todo: Boolean = false, onClick: () -> Unit) {
    if (Pal.old) return OldTile(icon, title, line, todo, badge, modifier, drag, onLongClick, onClick)
    val fs = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val back by androidx.compose.animation.animateColorAsState(ink.first, label = "back")
    val front by androidx.compose.animation.animateColorAsState(ink.second, label = "front")
    Column(
        modifier.fillMaxWidth().height(80.dp + 62.dp * fs + if (fs > 1.15f) 22.dp * fs else 0.dp).clip(Corner).background(back)
            .clickable { Sfx.pop(); onClick() }
            // долгое нажатие ловит drag; для экранного диктора оно объявлено отдельно
            .semantics { onLongClick?.let { f -> this.onLongClick { f(); true } } }.then(drag).padding(start = 14.dp, end = 12.dp, top = 12.dp, bottom = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            // у своей папки может быть любой смайлик, для него значка нет
            if (hasIcon(icon)) Ico(icon, 42.dp, color = front) else Text(icon, fontSize = 32.sp)
            Spacer(Modifier.weight(1f))
            if (badge == "🔒") Ico(badge, 24.dp, color = front) else if (badge.isNotEmpty()) Text(badge, style = MaterialTheme.typography.headlineSmall, color = front)
        }
        Spacer(Modifier.weight(1f))
        Text(title, style = MaterialTheme.typography.titleSmall, color = front, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (line.isNotEmpty()) Text(line, style = MaterialTheme.typography.bodySmall, color = front, maxLines = if (fs > 1.15f) 2 else 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun CategoryTile(cat: Cat, ink: Pair<Color, Color>, todo: Int, total: Int, fresh: Int, locked: Boolean = false, modifier: Modifier, drag: Modifier, onLongClick: () -> Unit, onClick: () -> Unit) = Tile(
    ink, cat.emoji, cat.title,
    line = when {
        locked -> tr("секретная папка", "secret folder")
        total == 0 -> tr("пусто", "empty")
        else -> tr("в планах $todo из $total", "to do: $todo of $total")
    },
    badge = if (locked) "🔒" else if (fresh > 0) "+$fresh" else "",
    modifier = modifier, drag = drag, onLongClick = onLongClick, todo = todo > 0 && !locked, onClick = onClick,
)

/** Итог проверки одной строкой: «Проверил 12, поправил 5». Нажал — видно, что изменилось, и можно вернуть. */
@Composable
internal fun CrowReport(ai: com.vladislavvest.crowbox.ai.AiRefiner.State, openCard: (Long) -> Unit = {}) {
    val app = CrowApp.instance
    val firstMoved = remember(ai.checked, ai.at) { ai.moved.size }
    val firstRenamed = remember(ai.checked, ai.at) { ai.renamed.size }
    val firstDescribed = remember(ai.checked, ai.at) { ai.described.size }
    val changed = firstMoved + firstRenamed + firstDescribed + ai.skippedOwn
    val more = changed > 0 || ai.gone > 0 || ai.unread > 0 || aiTrouble(ai).isNotBlank()
    var open by remember(ai.checked, ai.at) { mutableStateOf(false) }
    val titles by remember(ai.moved) {
        kotlinx.coroutines.flow.flow { emit(ai.moved.associate { (id, _, _) -> id to (app.db.cards().byIdOnce(id)?.title ?: "") }) }
    }.collectAsState(initial = emptyMap())
    val head = buildList {
        add(tr("Готово. Проверил ${ai.checked}", "Done. Checked ${ai.checked}"))
        if (firstMoved > 0) add(tr("переложил $firstMoved", "moved $firstMoved"))
        if (firstRenamed > 0) add(tr("переименовал $firstRenamed", "renamed $firstRenamed"))
        if (firstDescribed > 0) add(tr("уточнил описание у $firstDescribed", "refined the summary of $firstDescribed"))
    }.joinToString(", ") + (if (ai.skippedOwn > 0) tr(". ${ai.skippedOwn} пропустил: названия твои", ". Skipped ${ai.skippedOwn}: you wrote those titles") else "") +
        (if (ai.gone > 0) tr(". Скрин удалён с телефона у ${ai.gone}: оставил прежний текст", ". Screenshot deleted for ${ai.gone}: kept the old text") else "") +
        (if (ai.unread - ai.gone > 0) tr(". Не смог перечитать скрин у ${ai.unread - ai.gone}: оставил прежний текст", ". Couldn't re-read ${ai.unread - ai.gone}: kept the old text") else "")
    val skippedCards by remember(ai.skippedCat, ai.lastResult) {
        kotlinx.coroutines.flow.flow {
            val own = app.prefs.titleExamples.map { it.second }
            emit(if (ai.skippedCat == null) emptyList() else app.db.cards().allOnce().filter { it.category == ai.skippedCat && it.titleByHand(own) })
        }
    }.collectAsState(initial = emptyList())
    val trouble = aiTrouble(ai)
    // на экране одна строка, чтобы папки не уезжали вниз, остальное по нажатию
    Row(
        Modifier.fillMaxWidth().background(Pal.Panel, Corner).clickable(enabled = more) { open = true }.padding(start = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            when {
                ai.failed > 0 && changed == 0 -> trouble
                changed == 0 -> tr("Проверил ${ai.checked}, менять нечего ✓", "Checked ${ai.checked}, nothing to change ✓")
                else -> tr("Проверил ${ai.checked}, поправил ${firstMoved + firstRenamed + firstDescribed}", "Checked ${ai.checked}, fixed ${firstMoved + firstRenamed + firstDescribed}")
            },
            style = MaterialTheme.typography.bodyMedium, color = Pal.Gold, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        if (more) {
            Chip(tr("Что?", "What?"), Pal.Amber) { open = true }
        }
        // итог сам не прячется: человек мог отойти, пока ворон работал
        IconButton(onClick = { Sfx.pop(); app.refiner.clearResult() }) { Icon(Icons.Filled.Close, tr("Понятно", "Got it"), tint = Pal.Muted) }
    }
    if (open) CrowDialog(tr("Что изменилось", "What changed"), onDismiss = { open = false }, crow = true) {
        Column {
            Text(head, style = MaterialTheme.typography.bodyMedium, color = Pal.Gold)
            if (trouble.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(trouble, style = MaterialTheme.typography.bodySmall, color = Pal.Amber)
            }
            Spacer(Modifier.height(6.dp))
            if (ai.moved.isEmpty() && ai.renamed.isEmpty() && ai.described.isEmpty() && ai.skippedOwn == 0) {
                Text(tr("Всё вернул как было. Запомнил, в следующий раз так не сделаю", "Undid everything. Noted, I won't do that again"), style = MaterialTheme.typography.bodySmall)
            }
            ai.moved.forEach { (id, from, to) ->
                val f = app.catOf(from); val t = app.catOf(to)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                    Text(
                        (titles[id]?.takeIf { it.isNotBlank() }?.let { "${it.take(32)}: " } ?: "") + "${f.emoji} ${f.title} → ${t.emoji} ${t.title}",
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(6.dp))
                    Chip(tr("↩ вернуть", "↩ undo"), Pal.Muted) { app.refiner.undoOne(id) }
                }
            }
            if (ai.renamed.isNotEmpty()) {
                if (ai.moved.isNotEmpty()) Spacer(Modifier.height(6.dp))
                Text(tr("✏️ Новые названия", "✏️ New titles"), style = MaterialTheme.typography.labelLarge, color = Pal.Amber)
            }
            ai.renamed.forEach { (id, old, new) ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                    Text(
                        if (old == new) tr("«${new.take(40)}»: переписал суть", "«${new.take(40)}»: rewrote the summary") else "«${old.take(30)}» → «${new.take(40)}»",
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f).clickable { open = false; openCard(id) },
                    )
                    Spacer(Modifier.width(6.dp))
                    Chip(tr("↩ вернуть", "↩ undo"), Pal.Muted) { app.refiner.undoRename(id) }
                }
            }
            if (ai.described.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(tr("📝 Уточнил описание", "📝 Refined summaries"), style = MaterialTheme.typography.labelLarge, color = Pal.Amber)
            }
            ai.described.forEach { (id, _, title) ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                    Text("«${title.take(40)}»", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f).clickable { open = false; openCard(id) })
                    Spacer(Modifier.width(6.dp))
                    Chip(tr("↩ вернуть", "↩ undo"), Pal.Muted) { app.refiner.undoRename(id) }
                }
            }
            if (skippedCards.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(tr("✋ Не трогал: названия твои", "✋ Left alone: you wrote these titles"), style = MaterialTheme.typography.labelLarge, color = Pal.Amber)
                skippedCards.forEach { c ->
                    Text("«${c.title.take(40)}»", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 3.dp).clickable { open = false; openCard(c.id) })
                }
                Chip(tr("✨ Поправить и их", "✨ Fix these too"), Pal.Amber) {
                    val cat = ai.skippedCat ?: return@Chip
                    open = false; app.refiner.clearResult(); app.refiner.rewrite(category = cat, includeOwn = true)
                }
            }
            if (ai.moved.size + ai.renamed.size + ai.described.size > 1) {
                Spacer(Modifier.height(6.dp))
                GhostButton(tr("↩  Вернуть всё", "↩  Undo all"), color = Pal.Muted) { app.refiner.undoMoves() }
            }
            Spacer(Modifier.height(4.dp))
            Text(tr("Что вернёшь, ворон запомнит и похожие скрины будет раскладывать и называть так же, как ты.", "Whatever you undo, the crow remembers and will sort and name similar screenshots your way."), style = MaterialTheme.typography.bodySmall, color = Pal.Muted)
        }
    }
}


/** Про ИИ одной строкой: скачать, ход скачивания или ничего. [hidden] — недавно нажали «✕». */
@Composable
internal fun AiLine(model: ModelManager.State, hidden: Boolean, onHide: () -> Unit) {
    val rec = CrowApp.instance.models.recommended
    val getAi = rememberAiDownload()
    if (model is ModelManager.State.Downloading) {
        Text(aiLoading(model), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
        return
    }
    if (hidden || model is ModelManager.State.Ready) return
    Row(
        Modifier.fillMaxWidth().background(Pal.Panel, Corner).clickable { Sfx.pop(); getAi(rec) {} }.padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(tr("🧠  Скачать бесплатный ИИ", "🧠  Get the free AI"), style = MaterialTheme.typography.labelMedium, color = Pal.Amber)
            Text(
                (model as? ModelManager.State.Failed)?.message ?: tr("Перепроверит за мной папки. ${rec.approxMb} МБ, не обязательно", "Double-checks my folders. ${rec.approxMb} MB, optional"),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        IconButton(onClick = onHide) { Icon(Icons.Filled.Close, tr("Не сейчас", "Not now"), tint = Pal.Muted) }
    }
}

/** Карточки, у которых скрин удалён с телефона: сколько убрал и «Вернуть», а если их подозрительно много — сначала вопрос. */
@Composable
private fun GoneCards() {
    val app = CrowApp.instance
    val gone = com.vladislavvest.crowbox.scan.Gone
    val f = gone.state.collectAsState().value ?: return
    val n = f.cards.size
    val word = com.vladislavvest.crowbox.scan.ruForm(n.toLong(), "карточку", "карточки", "карточек")
    Spacer(Modifier.height(10.dp))
    Panel(Modifier.fillMaxWidth()) {
        Text(
            if (f.asked) tr("Нашёл $n $word без скринов: их на телефоне уже нет. Убрать?", "Found $n cards without screenshots: those are no longer on the phone. Remove them?")
            else tr("Убрал $n $word: их скринов на телефоне уже нет", "Removed $n cards: their screenshots are no longer on the phone"),
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (f.asked) {
                Chip(tr("Да, убрать карточки", "Yes, remove cards"), Pal.Orange) { app.scope.launch { gone.remove(app) } }
                Chip(tr("Оставить", "Keep")) { app.scope.launch { gone.keep(app) } }
            } else {
                Chip(tr("↩ Вернуть", "↩ Undo"), Pal.Orange) { app.scope.launch { gone.keep(app) } }
                Chip(tr("Хорошо", "OK")) { gone.state.value = null }
            }
        }
    }
}

/**
 * Облачко над головой ворона. За работой шутит про работу, после дела про дело, без дела просто болтает.
 * Ход работы остаётся виден ниже: облачко висит в небе и ничего не закрывает.
 */
@Composable
private fun CrowSaysBubble(stage: CrowStage, neck: androidx.compose.ui.unit.Dp, scroll: () -> Float, modifier: Modifier) {
    val app = CrowApp.instance
    var text by stage::saying
    // экран прокручен, и облачко ушло бы под часы: ворон молчит, пока над головой снова не будет места
    val dens = LocalDensity.current
    val bar = androidx.compose.foundation.layout.WindowInsets.statusBars.getTop(dens).toFloat()
    var tall by remember { mutableStateOf(with(dens) { 66.dp.toPx() }) }
    val above by androidx.compose.runtime.rememberUpdatedState(with(dens) { neck.toPx() } - bar)
    val now by androidx.compose.runtime.rememberUpdatedState(scroll)
    val room by remember { androidx.compose.runtime.derivedStateOf { now().let { it <= 1f || it <= above - tall } } }
    suspend fun awaitRoom() { androidx.compose.runtime.snapshotFlow { room }.first { it } }
    val progress by app.scanner.progress.collectAsState()
    val ai by app.refiner.state.collectAsState()
    val work = when {
        progress.running -> progress.deed ?: "scan"
        ai.running && ai.forCard == null -> "think"
        else -> null
    }
    suspend fun tell(say: String?) {
        if (say == null) return
        stage.asking = false
        text = say
        kotlinx.coroutines.delay((com.vladislavvest.crowbox.data.CrowSays.seconds(say) * 1000).toLong())
        text = null
    }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val installed = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).firstInstallTime }.getOrDefault(Long.MAX_VALUE) }
    /** Редкая просьба поддержать автора. Висит дольше обычного, чтобы успели прочитать и нажать. */
    suspend fun askSupport(): Boolean {
        val p = app.prefs
        val now = System.currentTimeMillis()
        if (!p.crowTalk || !p.crowTapped || CrowApp.SUPPORT_URL.isBlank() || !com.vladislavvest.crowbox.data.CrowDeeds.mayAskSupport(now, installed, p.supportAskedAt, p.supportOpenedAt)) return false
        val say = com.vladislavvest.crowbox.data.CrowDeeds.next("support") ?: return false
        p.supportAskedAt = now
        stage.asking = true
        text = say
        kotlinx.coroutines.delay(25_000)
        text = null
        return true
    }
    val deeds = com.vladislavvest.crowbox.data.CrowDeeds
    // закончил дело — фраза о нём; про одно и то же дважды не говорит, даже если экран открыли заново
    LaunchedEffect(progress) {
        val deed = progress.deed
        if (progress.running || deed == null || deeds.toldScan === progress) return@LaunchedEffect
        deeds.toldScan = progress
        val tidied = com.vladislavvest.crowbox.scan.Gone.state.value?.asked == false
        deeds.say(if (deed == "none" && tidied) "gone" else deed)
    }
    LaunchedEffect(ai.running, ai.checked) {
        if (ai.running || ai.checked == 0 || ai.forCard != null || deeds.toldAi == ai.lastResult + ai.at) return@LaunchedEffect
        deeds.toldAi = ai.lastResult + ai.at
        deeds.say("ai")
    }
    val said by deeds.last.collectAsState()
    LaunchedEffect(work, said) {
        text = null
        var spoken = 0
        val s = said
        if (s != null && !s.shown && s.deed != "done") {
            awaitRoom()
            s.shown = true
            tell(s.text)
            kotlinx.coroutines.delay((25_000L..45_000L).random())
        } else kotlinx.coroutines.delay(if (work == null) (10_000L..20_000L).random() else 1200) // короткую проверку не комментируем, сразу будет итог
        var poke = true
        while (true) {
            awaitRoom()
            // пока на ворона не нажали, через раз подсказывает, что на него можно нажать; молчаливый ворон скажет это один раз
            val hint = work == null && !app.prefs.crowTapped && if (app.prefs.crowTalk) poke else !app.prefs.pokeTold
            // с порога не просит: сначала просто поболтает
            if (work == null && spoken >= 1 && askSupport()) Unit
            else if (hint) deeds.next("poke")?.let { app.prefs.pokeTold = true; tell(it) }
            else if (app.prefs.crowTalk) tell(if (work != null) deeds.next(work) else deeds.chat())
            poke = !poke
            spoken++
            kotlinx.coroutines.delay((if (work != null) 5_000L..9_000L else 30_000L..60_000L).random())
        }
    }
    val fs = LocalDensity.current.fontScale
    Box(modifier) {
        androidx.compose.animation.AnimatedVisibility(
            visible = text != null && room,
            enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.scaleIn(initialScale = 0.85f, transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.7f, 1f)),
            exit = androidx.compose.animation.fadeOut(),
        ) {
            var last by remember { mutableStateOf("") }
            text?.let { last = it }
            // короткая фраза прижата к клюву, хвостик всегда под облачком; кант отделяет его от луны
            // в старом стиле неба меньше: облачко шире и ниже, а высокое сползает из-под часов
            val wide = if (Pal.old) (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp - SIDE * 2).coerceAtMost(330.dp) else 262.dp
            val tail = if (!stage.onSign) (if (Pal.old) 138.dp else 150.dp) else if (stage.face > 0) 234.dp else 196.dp
            Column(Modifier.width(wide).offset { androidx.compose.ui.unit.IntOffset(0, if (Pal.old) (tall - above + 4.dp.toPx()).coerceAtLeast(0f).toInt() else 0) }.onSizeChanged { tall = it.height.toFloat() }.clickable(remember { MutableInteractionSource() }, indication = null) { text = null }, horizontalAlignment = if (Pal.old) Alignment.Start else Alignment.End) {
                Box(Modifier.widthIn(min = if (Pal.old) tail + 26.dp else 150.dp).clip(Corner).background(Pal.Say).border(1.5.dp, Pal.SayEdge, Corner).padding(horizontal = 12.dp, vertical = 8.dp)) { Column {
                    // облачку некуда расти над вороном, поэтому крупный шрифт телефона здесь растёт только чуть-чуть
                    val st = MaterialTheme.typography.bodyMedium
                    val k = fs.coerceAtMost(1.1f) / fs
                    Text(last, style = st.copy(fontSize = st.fontSize * k * 0.95f, lineHeight = st.lineHeight * k * 0.9f), color = Pal.SayText)
                    if (stage.asking) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            tr("🧡 Поддержать", "🧡 Support"), style = st.copy(fontSize = st.fontSize * k), color = Pal.Text,
                            modifier = Modifier.clip(Corner).background(Pal.Ember).clickable {
                                Sfx.pop()
                                app.prefs.supportOpenedAt = System.currentTimeMillis()
                                runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(CrowApp.SUPPORT_URL))) }
                                text = null
                            }.padding(horizontal = 16.dp, vertical = if (Pal.old) 6.dp else 9.dp),
                        )
                    } }
                }
                // хвостик показывает на клюв
                val paper = Pal.Say
                val ink = Pal.SayEdge
                Canvas(Modifier.align(Alignment.Start).padding(start = tail).offset(y = (-1.5).dp).size(14.dp, 10.dp)) {
                    val a = androidx.compose.ui.geometry.Offset(0f, 1.dp.toPx())
                    val b = androidx.compose.ui.geometry.Offset(size.width, 1.dp.toPx())
                    val tip = androidx.compose.ui.geometry.Offset(size.width * 0.75f, size.height)
                    drawPath(androidx.compose.ui.graphics.Path().apply { moveTo(0f, 0f); lineTo(size.width, 0f); lineTo(b.x, b.y); lineTo(tip.x, tip.y); lineTo(a.x, a.y); close() }, paper)
                    drawLine(ink, a, tip, 1.5.dp.toPx())
                    drawLine(ink, b, tip, 1.5.dp.toPx())
                }
            }
        }
    }
}
