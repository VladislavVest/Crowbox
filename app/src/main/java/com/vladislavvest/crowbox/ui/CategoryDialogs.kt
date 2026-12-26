package com.vladislavvest.crowbox.ui

import com.vladislavvest.crowbox.tr

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.width
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import com.vladislavvest.crowbox.CrowApp
import com.vladislavvest.crowbox.data.Cat
import kotlinx.coroutines.launch

@Composable
fun NewCategoryDialog(onDismiss: () -> Unit) {
    val app = CrowApp.instance
    var emoji by remember { mutableStateOf("📁") }
    var title by remember { mutableStateOf("") }
    var action by remember { mutableStateOf("") }
    var words by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Pal.Deep,
        title = { Text(tr("Новая папка", "New folder"), style = MaterialTheme.typography.titleMedium) },
        text = {
            // с крупным шрифтом и открытой клавиатурой всё разом не помещается
            Column(Modifier.verticalScroll(rememberScrollState())) {
                DialogField(tr("Значок (эмодзи)", "Icon (emoji)"), emoji) { emoji = it.take(4) }
                DialogField(tr("Название, например «Игры»", "Name, e.g. «Games»"), title) { title = it.take(40) }
                DialogField(tr("Слова-подсказки через запятую (можно пусто)", "Hint words, comma separated (optional)"), words) { words = it.take(300) }
                Text(
                    tr("Ворон будет класть сюда скрины, где есть название папки или слова-подсказки. ", "The crow will put screenshots here that mention the folder name or hint words. ") +
                        tr("Например, для «Игр»: steam, playstation, прохождение. Подходящие карточки из «Другого» я перенесу сразу.", "For example, for «Games»: steam, playstation, walkthrough. Matching cards from «Other» will move right away."),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank(), onClick = {
                Sfx.pop()
                app.scope.launch {
                    val dao = app.db.cards()
                    val cat = Cat(
                        key = "C" + System.currentTimeMillis(),
                        title = title.trim(),
                        emoji = emoji.trim().ifBlank { "📁" },
                        action = action.trim(),
                        sort = dao.maxSort() + 1,
                        builtin = false,
                        words = words.trim(),
                    )
                    dao.saveCategory(cat)
                    // Подходящие карточки из «Другого» сразу переезжают в новую категорию
                    val cats = dao.categoriesOnce()
                    dao.allOnce().filter { it.category == com.vladislavvest.crowbox.data.Category.OTHER.name && !it.folderByHand }
                        .forEach { c ->
                            if (com.vladislavvest.crowbox.ai.RuleAnalyzer.analyze(c.ocrText, cats).category == cat.key) {
                                dao.update(c.copy(category = cat.key, fresh = 2))
                            }
                        }
                }
                onDismiss()
            }) { Text(tr("Создать", "Create"), color = if (title.isNotBlank()) Pal.Orange else Pal.Muted) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Отмена", "Cancel"), color = Pal.Soft) } },
    )
}

@Composable
private fun DialogField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, style = MaterialTheme.typography.bodySmall) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        textStyle = MaterialTheme.typography.bodyLarge,
        shape = Corner,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Pal.Orange, unfocusedBorderColor = Pal.PanelBorder,
            cursorColor = Pal.Orange, focusedLabelColor = Pal.Orange,
        ),
    )
    Spacer(Modifier.height(8.dp))
}


/** Убрать папку: карточки из неё не пропадают, человек выбирает, куда их переложить. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun DeleteCategoryDialog(cat: Cat, cardsCount: Int, onDismiss: () -> Unit, onDeleted: () -> Unit) {
    val app = CrowApp.instance
    val other = com.vladislavvest.crowbox.data.Category.OTHER.name
    val cats by app.categories.collectAsState()
    var to by remember { mutableStateOf(other) }
    CrowDialog(
        tr("Убрать папку «${cat.title}»?", "Remove folder «${cat.title}»?"), onDismiss, dismissText = tr("Отмена", "Cancel"),
        confirm = {
            TextButton(onClick = {
                Sfx.pop()
                app.scope.launch {
                    val dao = app.db.cards()
                    // выбранную папку могли убрать, пока окно открыто
                    val place = to.takeIf { k -> dao.categoriesOnce().any { it.key == k } } ?: other
                    if (place == other) dao.moveCards(cat.key, other) else dao.moveCardsByHand(cat.key, place)
                    dao.deleteCategory(cat.key)
                    app.setLocked(cat.key, false)
                    com.vladislavvest.crowbox.data.CrowDeeds.say("folder")
                }
                onDismiss()
                onDeleted()
            }) { Text(tr("Убрать папку", "Remove folder"), color = Pal.Red) }
        },
    ) {
        Column {
            if (cardsCount == 0) Text(tr("Карточек в ней нет.", "It has no cards."), style = MaterialTheme.typography.bodyMedium)
            else {
                Text(tr("Карточек в ней: $cardsCount. Они не пропадут. Куда их переложить?", "Cards inside: $cardsCount. They won't be lost. Where to move them?"), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(10.dp))
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                ) {
                    cats.filter { it.key != cat.key }.sortedByDescending { it.key == other }.forEach { c ->
                        Chip("${c.emoji} ${c.title}", if (c.key == to) Pal.Orange else Pal.Muted) { to = c.key }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(tr("Новые скрины в эту папку больше попадать не будут.", "New screenshots won't go to this folder anymore."), style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Быстрая смена категории карточки: одно касание по нужной. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ChangeCategoryDialog(current: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val cats by CrowApp.instance.categories.collectAsState()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Pal.Deep,
        title = { Text(tr("Куда положить?", "Where to put it?"), style = MaterialTheme.typography.titleMedium) },
        text = {
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                cats.forEach { cat ->
                    Chip("${cat.emoji} ${cat.title}", if (cat.key == current) Pal.Orange else Pal.Muted) { onPick(cat.key) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Отмена", "Cancel"), color = Pal.Soft) } },
    )
}

/** Зажал папку и отпустил на месте: переименовать, поменять порядок, убрать. */
@Composable
fun FolderMenuDialog(cat: Cat, onDismiss: () -> Unit, onRename: () -> Unit, onReorder: () -> Unit, onDelete: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Pal.Deep,
        title = { Text("${cat.emoji} ${cat.title}", style = MaterialTheme.typography.titleMedium) },
        text = {
            androidx.compose.foundation.layout.Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                GhostButton(tr("✏️  Переименовать", "✏️  Rename"), Modifier.fillMaxWidth()) { onRename() }
                GhostButton(tr("↕️  Поменять порядок папок", "↕️  Reorder folders"), Modifier.fillMaxWidth()) { onReorder() }
                if (cat.key != com.vladislavvest.crowbox.data.Category.OTHER.name) {
                    GhostButton(tr("🗑  Убрать папку", "🗑  Remove folder"), Modifier.fillMaxWidth(), color = Pal.Red) { onDelete() }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Закрыть", "Close"), color = Pal.Soft) } },
    )
}

/** Новое имя и значок папки. */
@Composable
fun RenameCategoryDialog(cat: Cat, onDismiss: () -> Unit) {
    val app = CrowApp.instance
    var title by remember { mutableStateOf(cat.title) }
    var emoji by remember { mutableStateOf(cat.emoji) }
    val colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Pal.Orange, unfocusedBorderColor = Pal.PanelBorder, cursorColor = Pal.Orange)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Pal.Deep,
        title = { Text(tr("Переименовать папку", "Rename folder"), style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(title, { title = it.take(30) }, label = { Text(tr("Название", "Title")) }, singleLine = true, colors = colors)
                androidx.compose.foundation.layout.Spacer(Modifier.height(8.dp))
                OutlinedTextField(emoji, { emoji = it.take(8) }, label = { Text(tr("Значок (эмодзи)", "Icon (emoji)")) }, singleLine = true, colors = colors)
                androidx.compose.foundation.layout.Spacer(Modifier.height(6.dp))
                Text(tr("Карточки останутся на месте, ворон будет класть сюда то же, что и раньше.", "Cards stay in place, the crow will keep putting the same things here."), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank(), onClick = {
                Sfx.pop()
                val upd = cat.copy(title = title.trim(), emoji = emoji.trim().ifBlank { cat.emoji })
                app.scope.launch { app.db.cards().saveCategory(upd) }
                onDismiss()
            }) { Text(tr("Сохранить", "Save"), color = Pal.Orange) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Отмена", "Cancel"), color = Pal.Soft) } },
    )
}

/** Все папки списком: порядок (тянешь за ☰, сохраняется сразу), имя, убрать, добавить. */
@Composable
fun FoldersDialog(onDismiss: () -> Unit, onNew: () -> Unit, onRename: (Cat) -> Unit, onDelete: (Cat) -> Unit) {
    val app = CrowApp.instance
    val cats by app.categories.collectAsState()
    var list by remember { mutableStateOf(cats) }
    var dragging by remember { mutableStateOf<String?>(null) }
    var offset by remember { mutableStateOf(0f) }
    // папку переименовали или убрали, пока список открыт
    androidx.compose.runtime.LaunchedEffect(cats) { if (dragging == null) list = cats }
    val row = 52.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)
    val rowPx = with(androidx.compose.ui.platform.LocalDensity.current) { row.toPx() }
    fun drop() {
        dragging = null; offset = 0f
        val order = list.map { it.key }
        if (order != cats.map { it.key }) com.vladislavvest.crowbox.data.CrowDeeds.say("order")
        app.scope.launch { app.db.cards().saveOrder(order) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Pal.Deep,
        title = { Text(tr("Мои папки", "My folders"), style = MaterialTheme.typography.titleMedium) },
        text = {
            Column {
                Text(tr("Порядок: тяни за ☰ вверх или вниз", "Order: drag ☰ up or down"), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                androidx.compose.foundation.lazy.LazyColumn(Modifier.weight(1f, fill = false)) {
                    items(list, key = { it.key }) { c ->
                        val isDrag = dragging == c.key
                        androidx.compose.foundation.layout.Row(
                            Modifier.fillMaxWidth().height(row)
                                .then(if (isDrag) Modifier else Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null))
                                .zIndex(if (isDrag) 1f else 0f)
                                .graphicsLayer { translationY = if (isDrag) offset else 0f; scaleX = if (isDrag) 1.03f else 1f; scaleY = scaleX }
                                .background(if (isDrag) Pal.Dusk else androidx.compose.ui.graphics.Color.Transparent, Corner),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        ) {
                            Text(
                                "☰", style = MaterialTheme.typography.titleLarge, color = Pal.Amber,
                                modifier = Modifier.pointerInput(c.key) {
                                    detectDragGestures(
                                        onDragStart = { dragging = c.key; offset = 0f; Sfx.click() },
                                        onDragEnd = { drop() },
                                        onDragCancel = { drop() },
                                    ) { change, amount ->
                                        change.consume()
                                        offset += amount.y
                                        val i = list.indexOfFirst { it.key == c.key }
                                        if (i < 0) return@detectDragGestures
                                        if (offset > rowPx * 0.6f && i < list.size - 1) {
                                            list = list.toMutableList().also { it.add(i + 1, it.removeAt(i)) }
                                            offset -= rowPx; Sfx.click()
                                        } else if (offset < -rowPx * 0.6f && i > 0) {
                                            list = list.toMutableList().also { it.add(i - 1, it.removeAt(i)) }
                                            offset += rowPx; Sfx.click()
                                        }
                                    }
                                }.padding(8.dp),
                            )
                            Text(
                                c.title, style = MaterialTheme.typography.bodyLarge.let { it.copy(lineHeight = it.fontSize * 1.15f) },
                                maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(start = 4.dp),
                            )
                            androidx.compose.material3.IconButton(onClick = { onRename(c) }) { Ico("✏️", 22.dp, color = Pal.Soft) }
                            // «Другое» убрать нельзя: туда складывается всё, чему нет места
                            if (c.key != com.vladislavvest.crowbox.data.Category.OTHER.name) {
                                androidx.compose.material3.IconButton(onClick = { onDelete(c) }) { Ico("🗑", 22.dp, color = Pal.Muted) }
                            } else Spacer(Modifier.width(48.dp))
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                GhostButton(tr("＋  Новая папка", "＋  New folder"), Modifier.fillMaxWidth()) { onNew() }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Готово", "Done"), color = Pal.Orange) } },
    )
}

/** «Мои папки» вместе с окнами, которые из них открываются. Секретную папку без пароля убрать нельзя. */
@Composable
fun FoldersManager(onDismiss: () -> Unit) {
    val app = CrowApp.instance
    val cats by app.categories.collectAsState()
    val counts by remember { app.db.cards().counts() }.collectAsState(initial = emptyList())
    var create by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf<Cat?>(null) }
    var delete by remember { mutableStateOf<Cat?>(null) }
    var pin by remember { mutableStateOf<Cat?>(null) }
    FoldersDialog(onDismiss, onNew = { create = true }, onRename = { rename = it }, onDelete = { if (app.hidden(it.key)) pin = it else delete = it })
    if (create) NewCategoryDialog { create = false }
    rename?.let { c -> RenameCategoryDialog(c) { rename = null } }
    pin?.let { c -> PinDialog("check", onDismiss = { pin = null }) { pin = null; app.secretOpen.value = false; delete = c } }
    delete?.let { c ->
        DeleteCategoryDialog(cats.firstOrNull { it.key == c.key } ?: c, counts.filter { it.category == c.key }.sumOf { it.total }, onDismiss = { delete = null }, onDeleted = {})
    }
}
