package com.vladislavvest.crowbox.ui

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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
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

private fun photoPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
    Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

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
    val progress by app.scanner.progress.collectAsState()
    val model by app.models.state.collectAsState()
    val ai by app.refiner.state.collectAsState()
    val pendingAi by dao.pendingAiCount().collectAsState(initial = 0)
    var query by rememberSaveable { mutableStateOf("") }
    val allCards by remember { dao.all() }.collectAsState(initial = emptyList<Card>())
    val found = remember(query, allCards, cats) { SmartSearch.filter(allCards, query, cats) }
    var permissionNote by remember { mutableStateOf<String?>(null) }
    var crowMenu by remember { mutableStateOf(false) }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res.values.any { it }) {
            permissionNote = null
            app.scanner.start()
        } else {
            permissionNote = "Без доступа к фото я не вижу скриншоты. Разреши доступ, когда телефон спросит, или добавь картинку вручную."
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) app.scanner.addManual(uri)
    }

    fun scan(rescan: Boolean = false) {
        val granted = photoPermissions().any { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }
        if (granted) app.scanner.start(rescan) else permLauncher.launch(photoPermissions())
    }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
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
                Row(Modifier.fillMaxWidth().statusBarsPadding(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "🐦‍⬛", fontSize = 36.sp,
                        modifier = Modifier.padding(end = 8.dp).clip(RoundedCornerShape(50))
                            .clickable { Sfx.pop(); crowMenu = true }.padding(4.dp),
                    )
                    Column(Modifier.weight(1f).clickable { crowMenu = true }) {
                        Text("Crowbox", style = MaterialTheme.typography.displaySmall)
                        Text("Нажми на ворона, чтобы дать задание", style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = openSettings) {
                        Icon(Icons.Filled.Menu, contentDescription = "Меню", tint = Pal.Amber)
                    }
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
                        GhostButton("Остановить", color = Pal.Muted) { app.scanner.cancel() }
                    } else {
                        GlowButton("🔍  Проверить новые скрины") { scan() }
                        Spacer(Modifier.height(10.dp))
                        Text("Или пересмотреть заново все скрины за (удалённые карточки появятся снова):", style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("неделю" to 7, "месяц" to 30, "3 месяца" to 90, "год" to 365, "всё время" to 0).forEach { (label, days) ->
                                Chip(label) {
                                    app.prefs.lastScanSec = if (days == 0) 1L else System.currentTimeMillis() / 1000 - days * 86_400L
                                    scan(rescan = true)
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        GhostButton("＋  Добавить картинку вручную", Modifier.fillMaxWidth()) {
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
                            GhostButton("Открыть настройки доступа", Modifier.fillMaxWidth()) {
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
                            Text("Карточками уже можно пользоваться, ворон делает их точнее.", style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.height(8.dp))
                            GhostButton("Остановить", color = Pal.Muted) { app.refiner.stop() }
                        } else {
                            ai.lastResult?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = Pal.Gold)
                                Spacer(Modifier.height(8.dp))
                            }
                            if (ai.moved.isNotEmpty()) {
                                Text(
                                    ai.moved.take(4).joinToString("\n") { (_, from, to) -> "${app.catOf(from).emoji} → ${app.catOf(to).emoji} ${app.catOf(to).title}" },
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                Spacer(Modifier.height(6.dp))
                                GhostButton("↩  Вернуть как было", color = Pal.Muted) { app.refiner.undoMoves() }
                                Spacer(Modifier.height(8.dp))
                            }
                            if (pendingAi > 0 && model is ModelManager.State.Ready && app.prefs.useAi) {
                                GhostButton("🧠  Уточнить с ИИ: $pendingAi карт.", Modifier.fillMaxWidth()) { app.refiner.start() }
                                if (app.refiner.weakPhone) {
                                    Spacer(Modifier.height(4.dp))
                                    Text("На этом телефоне ИИ медленный (минута-две на карточку). Можно оставить его работать и пользоваться приложением.", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                    if (model !is ModelManager.State.Ready) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            if (model is ModelManager.State.Downloading) "ИИ скачивается… Пока разбираю по простым правилам."
                            else if (app.refiner.fastMode) "ИИ ещё не скачан, поэтому папки выбираю по простым правилам. Скачай в меню ☰ лёгкий ИИ (350 МБ): он сам будет выбирать папки, быстро и без интернета."
                            else "ИИ ещё не скачан, поэтому разбираю по простым правилам. Скачать можно в меню ☰.",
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
                    placeholder = { Text("Название, автор, любое слово со скрина", style = MaterialTheme.typography.bodyMedium, color = Pal.Muted, maxLines = 1) },
                    leadingIcon = { Icon(Icons.Filled.Search, null, tint = Pal.Muted) },
                    trailingIcon = {
                        if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, "Очистить", tint = Pal.Muted) }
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
                        Text("Например:", style = MaterialTheme.typography.bodySmall)
                        listOf("фильм", "книга", "реквизиты", "в планах").forEach { ex -> Chip(ex, Pal.Muted) { query = ex } }
                    }
                }
            }
            if (query.isNotBlank()) {
                if (found.isEmpty()) {
                    item(span = { GridItemSpan(2) }) {
                        Text("Ничего не нашлось", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(8.dp))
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
                    CategoryTile(
                        cat, todo = mine.sumOf { it.todo }, total = mine.sumOf { it.total }, fresh = mine.sumOf { it.fresh },
                        onLongClick = { if (cat.key != Category.OTHER.name) deleteCat = cat },
                    ) { openCategory(cat.key) }
                }
                item(key = "new") {
                    Panel(Modifier.fillMaxWidth().height(118.dp), onClick = { newCategory = true }) {
                        Spacer(Modifier.weight(1f))
                        Text("＋", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.align(Alignment.CenterHorizontally))
                        Text("Своя категория", style = MaterialTheme.typography.titleSmall, color = Pal.Amber, modifier = Modifier.align(Alignment.CenterHorizontally))
                        Spacer(Modifier.weight(1f))
                    }
                }
                item(span = { GridItemSpan(2) }) {
                    Text(
                        "Чтобы убрать ненужную категорию, зажми её плитку пальцем.",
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
    if (crowMenu) CrowCommands(onDismiss = { crowMenu = false }, openHelp = openHelp)
    if (newCategory) NewCategoryDialog(onDismiss = { newCategory = false })
    deleteCat?.let { c ->
        val n = counts.filter { it.category == c.key }.sumOf { it.total }
        DeleteCategoryDialog(c, n, onDismiss = { deleteCat = null }, onDeleted = {})
    }
}

@Composable
private fun CategoryTile(cat: Cat, todo: Int, total: Int, fresh: Int, onLongClick: () -> Unit, onClick: () -> Unit) {
    Panel(Modifier.fillMaxWidth().height(118.dp), onClick = onClick, onLongClick = onLongClick, padding = androidx.compose.foundation.layout.PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Text(cat.emoji, fontSize = 30.sp)
            Spacer(Modifier.weight(1f))
            if (fresh > 0) {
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
        Row {
            Text(
                if (total == 0) "пусто" else "в планах: $todo",
                style = MaterialTheme.typography.labelSmall,
                color = if (todo > 0) Pal.Orange else Pal.Muted,
            )
            Spacer(Modifier.width(8.dp))
            if (total > 0) Text("всего: $total", style = MaterialTheme.typography.labelSmall, color = Pal.Muted)
        }
    }
}

/** Задания ворону: готовые команды, которые маленький ИИ точно поймёт. */
@Composable
private fun CrowCommands(onDismiss: () -> Unit, openHelp: () -> Unit) {
    val ctx = LocalContext.current
    val app = CrowApp.instance
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    fun run(block: () -> Unit) { Sfx.pop(); onDismiss(); block() }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Pal.Deep,
        title = { Text("🐦‍⬛ Что сделать?", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostButton("🔄  Перепроверь «Другое»", Modifier.fillMaxWidth()) { run { app.refiner.recheck(Category.OTHER.name) } }
                GhostButton("🔄  Перепроверь «Приколы»", Modifier.fillMaxWidth()) { run { app.refiner.recheck(Category.FUN.name) } }
                GhostButton("🔄  Перепроверь все папки", Modifier.fillMaxWidth()) { run { app.refiner.recheck(null) } }
                GhostButton("🧹  Найди повторы", Modifier.fillMaxWidth()) {
                    run {
                        scope.launch {
                            val n = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.vladislavvest.crowbox.scan.Dedup.removeExisting(app) }
                            android.widget.Toast.makeText(ctx, if (n == 0) "Повторов нет 👍" else "Убрал повторов: $n", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                GhostButton("❓  Как это работает", Modifier.fillMaxWidth(), color = Pal.Muted) { run(openHelp) }
                Text(
                    "Перепроверка идёт в фоне. Карточки, которые ты поправил сам, ворон не трогает.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Закрыть", color = Pal.Soft) } },
    )
}
