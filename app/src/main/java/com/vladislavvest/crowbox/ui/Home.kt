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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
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
fun HomeScreen(openCategory: (String) -> Unit, openCard: (Long) -> Unit, openSettings: () -> Unit, openHelp: () -> Unit = {}) {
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

    ForestBackground {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(span = { GridItemSpan(2) }) {
                Box(Modifier.fillMaxWidth().zIndex(5f)) {
                Row(Modifier.fillMaxWidth().statusBarsPadding(), verticalAlignment = Alignment.CenterVertically) {
                    FlyingCrow(64.dp) { crowMenu = true }
                    Spacer(Modifier.width(6.dp))
                    Column(Modifier.weight(1f).clickable { crowMenu = true }) {
                        // с луной в шапке места меньше: название уменьшается, а не переносится
                        androidx.compose.foundation.text.BasicText(
                            "Crowbox", style = MaterialTheme.typography.displaySmall, maxLines = 1,
                            autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 18.sp, maxFontSize = MaterialTheme.typography.displaySmall.fontSize),
                        )
                        if (ai.running && ai.forCard == null) {
                            // видно сразу под вороном, что ИИ работает
                            val n = if (ai.total > 0) tr(" ${(ai.done + 1).coerceAtMost(ai.total)} из ${ai.total}", " ${(ai.done + 1).coerceAtMost(ai.total)} of ${ai.total}") else ""
                            Text(tr("🧠 Ворон думает…", "🧠 The crow is thinking…") + n, style = MaterialTheme.typography.bodySmall, color = Pal.Amber)
                        } else {
                            Text(tr("Нажми на ворона, чтобы дать задание", "Tap the crow to give it a task"), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    MoonBadge(48.dp)
                    IconButton(onClick = openSettings) {
                        Icon(Icons.Filled.Menu, contentDescription = tr("Меню", "Menu"), tint = Pal.Amber)
                    }
                }
                CrowSaysBubble(Modifier.align(Alignment.BottomStart), busy = progress.running || ai.running)
                }
            }
            item(span = { GridItemSpan(2) }) {
                Panel {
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
                        GlowButton(if (docsOn) tr("🔍  Проверить скрины и файлы", "🔍  Check screenshots and files") else tr("🔍  Проверить новые скрины", "🔍  Check new screenshots")) { scan() }
                        Spacer(Modifier.height(10.dp))
                        Text(tr("Или пересмотреть заново все скрины за (удалённые карточки появятся снова):", "Or re-sort all screenshots from the last (deleted cards will come back):"), style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(tr("неделю", "week") to 7, tr("месяц", "month") to 30, tr("3 месяца", "3 months") to 90, tr("год", "year") to 365, tr("всё время", "all time") to 0).forEach { (label, days) ->
                                Chip(label) {
                                    app.prefs.lastScanSec = if (days == 0) 1L else System.currentTimeMillis() / 1000 - days * 86_400L
                                    scan(rescan = true)
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        if (!docsOn && com.vladislavvest.crowbox.scan.DocFolders.supported) {
                            GhostButton(tr("📄  Разбирать и документы", "📄  Sort documents too"), Modifier.fillMaxWidth()) { askDocs = true }
                            Spacer(Modifier.height(10.dp))
                        }
                        GhostButton(tr("＋  Добавить картинку вручную", "＋  Add a picture manually"), Modifier.fillMaxWidth()) {
                            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }
                        val note = permissionNote ?: progress.lastResult
                        if (note != null) {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                note, style = MaterialTheme.typography.bodyMedium,
                                color = if (permissionNote == null && progress.added) Pal.Green else Pal.Gold,
                            )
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
                                GhostButton(tr("🧠  Уточнить с ИИ: $pendingAi карт.", "🧠  Refine with AI: $pendingAi cards"), Modifier.fillMaxWidth()) { app.refiner.start() }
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
                            CrowPicture(Modifier.size(48.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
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
            item(span = { GridItemSpan(2) }) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.1f) tr("Поиск", "Search") else tr("Найти: название или слово", "Search: title or word"), style = MaterialTheme.typography.bodyMedium, color = Pal.Muted, maxLines = 1) },
                    leadingIcon = { Icon(Icons.Filled.Search, null, tint = Pal.Muted) },
                    trailingIcon = {
                        if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, tr("Очистить", "Clear"), tint = Pal.Muted) }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    textStyle = MaterialTheme.typography.bodyLarge,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Pal.Orange, unfocusedBorderColor = Pal.PanelBorder,
                        focusedContainerColor = Pal.Panel, unfocusedContainerColor = Pal.Panel,
                        cursorColor = Pal.Orange,
                    ),
                )
            }
            if (query.isBlank() && allCards.isNotEmpty()) {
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
                items(cats, key = { it.key }) { cat ->
                    // карточки из удалённых/неизвестных категорий показываем в «Другом»
                    val keys = cats.map { it.key }.toSet()
                    val mine = counts.filter { it.category == cat.key || (cat.key == Category.OTHER.name && it.category !in keys) }
                    val isLocked = cat.key in locked
                    CategoryTile(
                        cat, todo = mine.sumOf { it.todo }, total = mine.sumOf { it.total }, fresh = mine.sumOf { it.fresh },
                        locked = isLocked && !secretOpen,
                        onLongClick = { Sfx.click(); folderMenu = cat },
                    ) { if (isLocked && !secretOpen) pinFor = cat.key else openCategory(cat.key) }
                }
                item(key = "new") {
                    Panel(Modifier.fillMaxWidth().height(tileHeight()), onClick = { newCategory = true }) {
                        Spacer(Modifier.weight(1f))
                        Text("＋", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.align(Alignment.CenterHorizontally))
                        Text(tr("Своя категория", "New folder"), style = MaterialTheme.typography.titleSmall, color = Pal.Amber, modifier = Modifier.align(Alignment.CenterHorizontally))
                        Spacer(Modifier.weight(1f))
                    }
                }
                item(span = { GridItemSpan(2) }) {
                    Text(
                        tr("Зажми папку пальцем, чтобы переименовать её, поменять порядок или убрать.", "Long-press a folder to rename it, reorder or remove it."),
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item(span = { GridItemSpan(2) }) {
                    Text(
                        "Vestimo Studio",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(top = 8.dp),
                    )
                }
            }
        }
    }
    if (crowMenu) CrowCommands(onDismiss = { crowMenu = false }, openHelp = openHelp, openCard = openCard)
    pinFor?.let { key -> PinDialog("check", onDismiss = { pinFor = null }) { pinFor = null; openCategory(key) } }
    if (newCategory) NewCategoryDialog(onDismiss = { newCategory = false })
    folderMenu?.let { c ->
        FolderMenuDialog(
            c, onDismiss = { folderMenu = null },
            onRename = { folderMenu = null; renameCat = c },
            onReorder = { folderMenu = null; reorder = true },
            onDelete = { folderMenu = null; deleteCat = c },
        )
    }
    renameCat?.let { c -> RenameCategoryDialog(c, onDismiss = { renameCat = null }) }
    if (reorder) ReorderFoldersDialog(onDismiss = { reorder = false })
    deleteCat?.let { c ->
        val n = counts.filter { it.category == c.key }.sumOf { it.total }
        DeleteCategoryDialog(c, n, onDismiss = { deleteCat = null }, onDeleted = {})
    }
}

/** Высота плитки папки: с крупным шрифтом выше, чтобы подписи не обрезались. */
@Composable
private fun tileHeight(): androidx.compose.ui.unit.Dp {
    val fs = androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)
    return 118.dp * fs + (if (fs > 1.1f) 16.dp else 0.dp)
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun CategoryTile(cat: Cat, todo: Int, total: Int, fresh: Int, locked: Boolean = false, onLongClick: () -> Unit, onClick: () -> Unit) {
    Panel(Modifier.fillMaxWidth().height(tileHeight()), onClick = onClick, onLongClick = onLongClick, padding = androidx.compose.foundation.layout.PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Text(cat.emoji, fontSize = 30.sp)
            Spacer(Modifier.weight(1f))
            if (locked) Text("🔒", fontSize = 20.sp)
            else if (fresh > 0) {
                Text(
                    "+$fresh",
                    style = MaterialTheme.typography.labelMedium,
                    color = Pal.Night,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Pal.Green)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(cat.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, minLines = 2)
        Spacer(Modifier.weight(1f))
        if (locked) Text(tr("секретная папка", "secret folder"), style = MaterialTheme.typography.labelSmall, color = Pal.Muted)
        else androidx.compose.foundation.layout.FlowRow {
            Text(
                if (total == 0) tr("пусто", "empty") else tr("в планах: $todo", "to do: $todo"),
                style = MaterialTheme.typography.labelSmall,
                color = if (todo > 0) Pal.Orange else Pal.Muted,
            )
            Spacer(Modifier.width(8.dp))
            if (total > 0) Text(tr("всего: $total", "total: $total"), style = MaterialTheme.typography.labelSmall, color = Pal.Muted)
        }
    }
}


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
            .background(Pal.Dusk, RoundedCornerShape(16.dp))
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
            val shape = androidx.compose.foundation.shape.RoundedCornerShape(topStart = 4.dp, topEnd = 16.dp, bottomEnd = 16.dp, bottomStart = 16.dp)
            Box(
                Modifier
                    .padding(start = 24.dp, top = 2.dp, end = 24.dp)
                    .widthIn(max = 300.dp)
                    .clip(shape)
                    .background(Pal.Night.copy(alpha = 0.92f))
                    .border(1.dp, Pal.Amber.copy(alpha = 0.55f), shape)
                    .clickable { text = null }
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Text(last, style = MaterialTheme.typography.bodyMedium, color = Pal.Soft)
            }
        }
    }
}
