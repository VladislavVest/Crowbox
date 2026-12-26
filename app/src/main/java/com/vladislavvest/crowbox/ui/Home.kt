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
import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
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
fun HomeScreen(openCategory: (String) -> Unit, openCard: (Long) -> Unit, openSettings: () -> Unit, openHelp: () -> Unit = {}, openShots: () -> Unit = openSettings) {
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
                    busy = progress.running || ai.running,
                    onCrow = { crowMenu = true }, openSettings = openSettings,
                )
            }
            item(span = { GridItemSpan(2) }) {
                Column(Modifier.fillMaxWidth()) {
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
                            QuickAction("🔍", tr("Поиск", "Search")) { if (searchOpen) query = ""; searchOpen = !searchOpen }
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
                            Text("🧠 " + ai.step, style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(8.dp))
                            if (ai.total > 0) {
                                LinearProgressIndicator(
                                    progress = { ai.done.toFloat() / ai.total },
                                    modifier = Modifier.fillMaxWidth(),
                                    color = Pal.Gold, trackColor = Pal.Dusk,
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(tr("Карточками уже можно пользоваться, ворон делает их точнее.", "Cards are already usable, the crow is making them more precise."), style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.height(8.dp))
                            GhostButton(tr("Остановить", "Stop"), color = Pal.Muted) { app.refiner.stop() }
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
                                if (app.refiner.weakPhone) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(tr("На этом телефоне ИИ медленный (минута-две на карточку). Можно оставить его работать и пользоваться приложением.", "AI is slow on this phone (a minute or two per card). You can leave it running and keep using the app."), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                    val offerAi = (model is ModelManager.State.Missing || model is ModelManager.State.Failed) &&
                        allCards.isNotEmpty() && !progress.running && System.currentTimeMillis() >= offerHideUntil
                    if (offerAi) {
                        // новичку: одна кнопка, модель ворон выбирает сам по памяти телефона
                        val rec = app.models.recommended
                        Spacer(Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CrowPicture(Modifier.size(60.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(tr("Разложил по-простому. Хочешь точнее?", "Sorted the simple way. Want it more precise?"), style = MaterialTheme.typography.titleSmall, color = Pal.Gold)
                                Text(
                                    tr("Скачай бесплатный ИИ: он работает без интернета и сам перепроверит скрины. Около ${rec.approxMb} МБ, лучше по Wi‑Fi.",
                                        "Download the free AI: it works offline and will re-check your screenshots by itself. About ${rec.approxMb} MB, better over Wi‑Fi."),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                        (model as? ModelManager.State.Failed)?.let {
                            Spacer(Modifier.height(4.dp))
                            Text(it.message, style = MaterialTheme.typography.bodySmall, color = Pal.Muted)
                        }
                        Spacer(Modifier.height(10.dp))
                        GlowButton(tr("⬇  Скачать ИИ", "⬇  Download AI"), Modifier.fillMaxWidth(), height = 48.dp) {
                            if (!app.models.isDownloaded(app.models.kind)) app.models.kind = rec
                            app.models.download()
                        }
                        Spacer(Modifier.height(6.dp))
                        GhostButton(tr("Не сейчас", "Not now"), Modifier.fillMaxWidth(), color = Pal.Muted) {
                            offerHideUntil = System.currentTimeMillis() + 7 * 86_400_000L
                            app.prefs.aiOfferHideUntil = offerHideUntil
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(tr("Выбрать модель самому: Меню ☰ → ИИ.", "Pick a model yourself: Menu ☰ → AI."), style = MaterialTheme.typography.bodySmall, color = Pal.Muted)
                    } else if (model !is ModelManager.State.Ready) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            if (model is ModelManager.State.Downloading) tr("ИИ скачивается… Пока разбираю по простым правилам.", "AI is downloading… Sorting by simple rules for now.")
                            else if (app.refiner.fastMode) tr("ИИ ещё не скачан, поэтому папки выбираю по простым правилам. Скачай лёгкий ИИ (350 МБ) в Меню ☰ → ИИ: он сам будет выбирать папки, быстро и без интернета.", "AI isn't downloaded yet, so I pick folders by simple rules. Download the light AI in menu ☰ (350 MB): it will pick folders by itself, fast and offline.")
                            else tr("ИИ ещё не скачан, поэтому разбираю по простым правилам. Скачать можно в Меню ☰ → ИИ.", "AI isn't downloaded yet, so I sort by simple rules. You can download it in menu ☰."),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            if (searchOpen || query.isNotEmpty()) item(key = "search", span = { GridItemSpan(2) }) {
                LaunchedEffect(Unit) { if (query.isEmpty()) runCatching { focus.requestFocus() } }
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
                        focusedBorderColor = Pal.Orange, unfocusedBorderColor = Pal.Panel,
                        focusedContainerColor = Pal.Panel, unfocusedContainerColor = Pal.Panel,
                        cursorColor = Pal.Orange,
                    ),
                )
            }
            if (searchOpen && query.isBlank() && allCards.isNotEmpty()) {
                item(span = { GridItemSpan(2) }) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(tr("Например:", "For example:"), style = MaterialTheme.typography.bodySmall)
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
    if (crowMenu) CrowCommands(onDismiss = { crowMenu = false }, openHelp = openHelp, openCard = openCard)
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

private val HEADER = 290.dp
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
private fun HomeHeader(scroll: () -> Float, hint: String?, busy: Boolean, onCrow: () -> Unit, openSettings: () -> Unit) {
    val ownPicture = CrowApp.instance.wallpaper.collectAsState().value > 0L
    // шапка во всю ширину экрана, хотя у списка есть поля; ворон летает поверх всего
    Box(Modifier.zIndex(5f).layout { m, c ->
        val side = SIDE.roundToPx()
        val p = m.measure(c.copy(minWidth = c.maxWidth + side * 2, maxWidth = c.maxWidth + side * 2))
        layout(c.maxWidth, p.height) { p.place(-side, 0) }
    }.fillMaxWidth().height(HEADER)) {
        if (!ownPicture) ForestHeader(Modifier.fillMaxSize(), scroll) {}
        else Moon(Modifier.align(Alignment.TopCenter).offset(x = 62.dp, y = 32.dp))
        Column(
            Modifier.align(Alignment.BottomEnd).padding(end = SIDE, bottom = 8.dp).clickable(remember { MutableInteractionSource() }, indication = null) { onCrow() },
            horizontalAlignment = Alignment.End,
        ) {
            // размер вывески не растёт вместе с шрифтом телефона, иначе она наезжает на ворона
            val fs = LocalDensity.current.fontScale
            Text("Crowbox", style = MaterialTheme.typography.displaySmall.let { it.copy(fontSize = it.fontSize / fs, lineHeight = it.lineHeight / fs) }, maxLines = 1, softWrap = false)
            // видно, что ворону можно дать дело: это кнопка, а не подпись
            if (hint == null) {
                Spacer(Modifier.height(4.dp))
                Chip(tr("Задания ворону", "Crow tasks"), Pal.Orange, onClick = onCrow)
            } else Text(hint, style = MaterialTheme.typography.bodySmall, maxLines = 1)
        }
        FlyingCrow(212.dp, Modifier.align(Alignment.BottomStart).offset(x = 6.dp, y = (-14).dp)) { onCrow() }
        IconButton(onClick = openSettings, modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 4.dp, end = 8.dp)) {
            Icon(Icons.Filled.Menu, contentDescription = tr("Меню", "Menu"), tint = Pal.Text, modifier = Modifier.size(28.dp))
        }
        CrowSaysBubble(Modifier.align(Alignment.BottomStart), busy = busy)
    }
}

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
private fun Tile(ink: Pair<Color, Color>, icon: String, title: String, line: String, badge: String = "", modifier: Modifier = Modifier, drag: Modifier = Modifier, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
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
    modifier = modifier, drag = drag, onLongClick = onLongClick, onClick = onClick,
)

/** Облачко ворона после проверки ИИ: «Проверил 12, переложил 3, переименовал 2». Нажал — видно, что изменилось, и можно вернуть. */
@Composable
private fun CrowReport(ai: com.vladislavvest.crowbox.ai.AiRefiner.State, openCard: (Long) -> Unit = {}) {
    val app = CrowApp.instance
    val firstMoved = remember(ai.checked, ai.lastResult) { ai.moved.size }
    val firstRenamed = remember(ai.checked, ai.lastResult) { ai.renamed.size }
    val firstDescribed = remember(ai.checked, ai.lastResult) { ai.described.size }
    val changed = firstMoved + firstRenamed + firstDescribed + ai.skippedOwn
    var open by remember(ai.checked, ai.lastResult) { mutableStateOf(false) }
    val titles by remember(ai.moved) {
        kotlinx.coroutines.flow.flow { emit(ai.moved.associate { (id, _, _) -> id to (app.db.cards().byIdOnce(id)?.title ?: "") }) }
    }.collectAsState(initial = emptyMap())
    if (changed == 0) {
        // всё на месте — коротко сказать и спрятаться
        LaunchedEffect(ai.checked, ai.lastResult) { kotlinx.coroutines.delay(5000); app.refiner.clearResult() }
    }
    val head = buildList {
        add(tr("Проверил ${ai.checked}", "Checked ${ai.checked}"))
        if (firstMoved > 0) add(tr("переложил $firstMoved", "moved $firstMoved"))
        if (firstRenamed > 0) add(tr("переименовал $firstRenamed", "renamed $firstRenamed"))
        if (firstDescribed > 0) add(tr("уточнил описание у $firstDescribed", "refined the summary of $firstDescribed"))
    }.joinToString(", ") + (if (ai.skippedOwn > 0) tr(". ${ai.skippedOwn} пропустил: названия писал ты", ". Skipped ${ai.skippedOwn}: you wrote those titles") else "") +
        (if (ai.gone > 0) tr(". Скрин удалён с телефона у ${ai.gone}: оставил прежний текст", ". Screenshot deleted for ${ai.gone}: kept the old text") else "") +
        (if (ai.unread - ai.gone > 0) tr(". Не смог перечитать скрин у ${ai.unread - ai.gone}: оставил прежний текст", ". Couldn't re-read ${ai.unread - ai.gone}: kept the old text") else "")
    val skippedCards by remember(ai.skippedCat, ai.lastResult) {
        kotlinx.coroutines.flow.flow {
            val own = app.prefs.titleExamples.map { it.second }
            emit(if (ai.skippedCat == null) emptyList() else app.db.cards().allOnce().filter { it.category == ai.skippedCat && it.titleByHand(own) })
        }
    }.collectAsState(initial = emptyList())
    Column(
        Modifier.fillMaxWidth()
            .background(Pal.Panel, Corner)
            .clickable(enabled = changed > 0) { open = !open }
            .padding(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CrowPicture(Modifier.size(36.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                if (changed == 0) tr("Проверил ${ai.checked}, всё на месте ✓", "Checked ${ai.checked}, everything is in place ✓") else head,
                style = MaterialTheme.typography.bodyMedium, color = Pal.Gold, modifier = Modifier.weight(1f),
            )
            if (changed > 0) Text(if (open) "▲" else tr("что? ▼", "what? ▼"), style = MaterialTheme.typography.bodySmall, color = Pal.Muted)
        }
        if (open) {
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
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f).clickable { openCard(id) },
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
                    Text("«${title.take(40)}»", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f).clickable { openCard(id) })
                    Spacer(Modifier.width(6.dp))
                    Chip(tr("↩ вернуть", "↩ undo"), Pal.Muted) { app.refiner.undoRename(id) }
                }
            }
            if (skippedCards.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(tr("✋ Не трогал: названия писал ты", "✋ Left alone: you wrote these titles"), style = MaterialTheme.typography.labelLarge, color = Pal.Amber)
                skippedCards.forEach { c ->
                    Text("«${c.title.take(40)}»", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 3.dp).clickable { openCard(c.id) })
                }
                Chip(tr("✨ Поправить и их", "✨ Fix these too"), Pal.Amber) {
                    val cat = ai.skippedCat ?: return@Chip
                    app.refiner.clearResult(); app.refiner.rewrite(category = cat, includeOwn = true)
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


/** Облачко с фразой ворона под ним. Места в разметке не занимает: висит поверх первой панели и само исчезает. */
@Composable
private fun CrowSaysBubble(modifier: Modifier, busy: Boolean) {
    val app = CrowApp.instance
    var text by remember { mutableStateOf<String?>(null) }
    val busyNow by androidx.compose.runtime.rememberUpdatedState(busy)
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay((10_000L..20_000L).random())
        while (true) {
            if (app.prefs.crowTalk && !busyNow) {
                val say = runCatching { com.vladislavvest.crowbox.data.CrowSays.next() }.getOrNull()
                if (say != null) {
                    text = say
                    kotlinx.coroutines.delay((com.vladislavvest.crowbox.data.CrowSays.seconds(say) * 1000).toLong())
                    text = null
                }
            }
            kotlinx.coroutines.delay((30_000L..60_000L).random())
        }
    }
    Box(modifier.layout { m, c ->
        val p = m.measure(c.copy(minWidth = 0, minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity))
        layout(0, 0) { p.place(0, 0) }
    }) {
        androidx.compose.animation.AnimatedVisibility(
            visible = text != null,
            enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.scaleIn(initialScale = 0.85f, transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.1f, 0f)),
            exit = androidx.compose.animation.fadeOut(),
        ) {
            var last by remember { mutableStateOf("") }
            text?.let { last = it }
            val shape = Corner
            Box(
                Modifier
                    .padding(start = 24.dp, top = 2.dp, end = 24.dp)
                    .widthIn(max = 300.dp)
                    .clip(shape)
                    .background(Pal.Paper)
                    .clickable { text = null }
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Text(last, style = MaterialTheme.typography.bodyMedium, color = Pal.Night)
            }
        }
    }
}
