package com.vladislavvest.crowbox.ui

import com.vladislavvest.crowbox.tr

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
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
import androidx.compose.foundation.layout.heightIn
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
        title = { Text(tr("Новая категория", "New folder"), style = MaterialTheme.typography.titleMedium) },
        text = {
            Column {
                DialogField(tr("Значок (эмодзи)", "Icon (emoji)"), emoji) { emoji = it.take(4) }
                DialogField(tr("Название, например «Игры»", "Name, e.g. «Games»"), title) { title = it.take(40) }
                DialogField(tr("Слова-подсказки через запятую (можно пусто)", "Hint words, comma separated (optional)"), words) { words = it.take(300) }
                Text(
                    tr("Ворон будет класть сюда скрины, где есть название категории или слова-подсказки. ", "The crow will put screenshots here that mention the folder name or hint words. ") +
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
                    dao.allOnce().filter { it.category == com.vladislavvest.crowbox.data.Category.OTHER.name && it.source != "manual" }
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
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Pal.Orange, unfocusedBorderColor = Pal.PanelBorder,
            cursorColor = Pal.Orange, focusedLabelColor = Pal.Orange,
        ),
    )
    Spacer(Modifier.height(8.dp))
}


/** Удалить категорию: карточки из неё не пропадают, а переезжают в «Другое». */
@Composable
fun DeleteCategoryDialog(cat: Cat, cardsCount: Int, onDismiss: () -> Unit, onDeleted: () -> Unit) {
    val app = CrowApp.instance
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Pal.Deep,
        title = { Text(tr("Убрать категорию «${cat.emoji} ${cat.title}»?", "Remove folder «${cat.emoji} ${cat.title}»?"), style = MaterialTheme.typography.titleMedium) },
        text = {
            Text(
                (if (cardsCount == 0) tr("Карточек в ней нет.", "It has no cards.") else tr("Карточки из неё ($cardsCount) не пропадут, а переедут в «Другое».", "Its cards ($cardsCount) won't be lost, they'll move to «Other».")) +
                    tr(" Новые скрины сюда больше попадать не будут.", " New screenshots won't go here anymore."),
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            TextButton(onClick = {
                Sfx.pop()
                app.scope.launch {
                    val dao = app.db.cards()
                    dao.moveCards(cat.key, com.vladislavvest.crowbox.data.Category.OTHER.name)
                    dao.deleteCategory(cat.key)
                }
                onDismiss()
                onDeleted()
            }) { Text(tr("Убрать", "Remove"), color = Pal.Red) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Отмена", "Cancel"), color = Pal.Soft) } },
    )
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

/** Долгое нажатие на папку: переименовать, поменять порядок, убрать. */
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
            androidx.compose.foundation.layout.Column {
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

/** Порядок папок: тянешь за ☰ пальцем, соседние папки плавно уступают место, на каждом шаге тихий «клик». */
@Composable
fun ReorderFoldersDialog(onDismiss: () -> Unit) {
    val app = CrowApp.instance
    val initial = remember { app.categories.value }
    var list by remember { mutableStateOf(initial) }
    var dragging by remember { mutableStateOf<String?>(null) }
    var offset by remember { mutableStateOf(0f) }
    val rowPx = with(androidx.compose.ui.platform.LocalDensity.current) { 52.dp.toPx() }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Pal.Deep,
        title = { Text(tr("Порядок папок", "Folder order"), style = MaterialTheme.typography.titleMedium) },
        text = {
            androidx.compose.foundation.layout.Column {
                Text(tr("Тяни за ☰ вверх или вниз", "Drag ☰ up or down"), style = MaterialTheme.typography.bodySmall)
                androidx.compose.foundation.layout.Spacer(Modifier.height(8.dp))
                androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 460.dp)) {
                    items(list, key = { it.key }) { c ->
                        val isDrag = dragging == c.key
                        androidx.compose.foundation.layout.Row(
                            Modifier.fillMaxWidth().height(52.dp)
                                .then(if (isDrag) Modifier else Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null))
                                .zIndex(if (isDrag) 1f else 0f)
                                .graphicsLayer { translationY = if (isDrag) offset else 0f; scaleX = if (isDrag) 1.03f else 1f; scaleY = scaleX }
                                .background(if (isDrag) Pal.Dusk else androidx.compose.ui.graphics.Color.Transparent, androidx.compose.foundation.shape.RoundedCornerShape(12.dp)),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        ) {
                            Text(
                                "${c.emoji}  ${c.title}", style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(start = 8.dp),
                            )
                            Text(
                                "☰", style = MaterialTheme.typography.titleLarge, color = Pal.Amber,
                                modifier = Modifier.padding(horizontal = 8.dp).pointerInput(c.key) {
                                    detectDragGestures(
                                        onDragStart = { dragging = c.key; offset = 0f; Sfx.click() },
                                        onDragEnd = { dragging = null; offset = 0f },
                                        onDragCancel = { dragging = null; offset = 0f },
                                    ) { change, amount ->
                                        change.consume()
                                        offset += amount.y
                                        val i = list.indexOfFirst { it.key == c.key }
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
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                Sfx.pop()
                val order = list
                app.scope.launch { order.forEachIndexed { i, c -> app.db.cards().saveCategory(c.copy(sort = i)) } }
                onDismiss()
            }) { Text(tr("Готово", "Done"), color = Pal.Orange) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Отмена", "Cancel"), color = Pal.Soft) } },
    )
}
