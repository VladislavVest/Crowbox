package com.vladislavvest.crowbox.ui

import com.vladislavvest.crowbox.tr

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.navigationBarsPadding
import com.vladislavvest.crowbox.data.Cat
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.vladislavvest.crowbox.CrowApp
import com.vladislavvest.crowbox.data.Card
import com.vladislavvest.crowbox.data.Category
import kotlinx.coroutines.launch

@Composable
fun CategoryScreen(key: String, onBack: () -> Unit, openCard: (Long) -> Unit) {
    val app = CrowApp.instance
    val cats by app.categories.collectAsState()
    val cat = cats.firstOrNull { it.key == key } ?: Cat.OTHER
    val dao = app.db.cards()
    val all by dao.all().collectAsState(initial = emptyList())
    val keys = cats.map { it.key }.toSet()
    val cards = all.filter { it.category == cat.key || (cat.key == Category.OTHER.name && it.category !in keys) }
    var showDone by rememberSaveable { mutableStateOf(false) }
    var askDeleteCategory by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val list = cards.filter { it.done == showDone }
    var selected by remember { mutableStateOf(setOf<Long>()) }
    var moveSelected by remember { mutableStateOf(false) }
    var deleteSelected by remember { mutableStateOf(false) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    fun toggle(id: Long) { selected = if (id in selected) selected - id else selected + id }
    // категорию открыли: зелёный «+N» на плитке пропадает
    androidx.compose.runtime.LaunchedEffect(cat.key) {
        dao.categoryOpened(cat.key)
        if (cat.key == Category.OTHER.name) dao.orphanOpened()
    }

    fun deleteCard(card: Card) {
        Sfx.paper()
        scope.launch {
            dao.delete(card)
            snackbar.currentSnackbarData?.dismiss()
            val res = snackbar.showSnackbar(tr("Карточка удалена", "Card deleted"), actionLabel = tr("Вернуть", "Undo"), duration = SnackbarDuration.Short)
            if (res == SnackbarResult.ActionPerformed) dao.restore(card)
        }
    }

    var lockAsk by remember { mutableStateOf<String?>(null) }
    val lockedSet by app.lockedCats.collectAsState()
    val isLocked = cat.key in lockedSet
    lockAsk?.let { mode ->
        PinDialog(mode, onDismiss = { lockAsk = null }) {
            lockAsk = null
            app.setLocked(cat.key, !isLocked)
            android.widget.Toast.makeText(ctx, if (isLocked) tr("🔓 Папка больше не секретная", "🔓 The folder is no longer secret") else tr("🔒 Готово! Теперь с главного экрана папка откроется только по паролю", "🔒 Done! From the home screen this folder now opens only with the PIN"), android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    SecretGate(cat.key, onBack) {
    ForestBackground(dim = 0.7f) {
        Column(Modifier.fillMaxSize()) {
            if (selected.isNotEmpty()) {
                TopBar(tr("Выбрано: ${selected.size}", "Selected: ${selected.size}"), onBack = { selected = emptySet() })
                Row(Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip(tr("🗂 Перенести", "🗂 Move"), Pal.Amber) { moveSelected = true }
                    Chip(tr("📤 Поделиться", "📤 Share"), Pal.Amber) {
                        val chosen = cards.filter { it.id in selected }
                        val text = chosen.joinToString("\n") { c -> "• " + c.title + (if (c.link.isNotBlank()) " " + c.link else "") }
                        ctx.startActivity(android.content.Intent.createChooser(
                            android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                                .putExtra(android.content.Intent.EXTRA_TEXT, "${cat.emoji} ${cat.title}:\n$text\n" + Share.signature()),
                            tr("Поделиться списком", "Share list"),
                        ))
                    }
                    Chip(tr("🗑 Удалить", "🗑 Delete"), Pal.Red) { deleteSelected = true }
                }
            } else {
                TopBar(cat.title, onBack) {
                    IconAct(if (isLocked) "🔒" else "🔓") {
                        lockAsk = if (app.prefs.pinHash.isBlank()) "set" else "check"
                    }
                    IconAct("🔄") {
                        CrowApp.instance.refiner.recheck(cat.key)
                        android.widget.Toast.makeText(ctx, tr("Ворон перепроверяет папку…", "The crow is rechecking the folder…"), android.widget.Toast.LENGTH_SHORT).show()
                    }
                    if (cat.key != Category.OTHER.name) {
                        IconAct("🗑") { askDeleteCategory = true }
                        }
                }
            }
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tab(tr("В планах (${cards.count { !it.done }})", "To do (${cards.count { !it.done }})"), !showDone) { showDone = false }
                Tab(tr("Готово (${cards.count { it.done }})", "Done (${cards.count { it.done }})"), showDone) { showDone = true }
            }
            Spacer(Modifier.height(8.dp))
            // перепроверку запускают и отсюда, поэтому ход работы виден и здесь
            val work by CrowApp.instance.refiner.state.collectAsState()
            if (work.forCard == null && work.running) Box(Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp)) { CrowWork(work) }
            else if (work.forCard == null && work.checked > 0) Box(Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp)) { CrowReport(work, openCard) }
            if (list.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(
                        if (showDone) tr("Здесь появятся карточки, которые ты отметишь кружочком ✓ как сделанные", "Cards you mark as done with the ✓ circle will appear here")
                        else tr("Здесь пока пусто. Нажми «Проверить новые скрины» на главном экране.", "Nothing here yet. Tap «Check new screenshots» on the home screen."),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(list, key = { it.id }) { card ->
                        CardRow(
                            card,
                            onClick = { if (selected.isNotEmpty()) toggle(card.id) else openCard(card.id) },
                            onLongClick = { toggle(card.id) },
                            selected = card.id in selected,
                            onToggle = { if (!card.done) CrowApp.instance.cheer(); CrowApp.instance.addShinies(if (card.done) -com.vladislavvest.crowbox.data.Nest.PER_DONE else com.vladislavvest.crowbox.data.Nest.PER_DONE); scope.launch { dao.update(card.copy(done = !card.done)) } },
                            onDelete = { deleteCard(card) },
                        )
                    }
                }
            }
        }
        SnackbarHost(
            snackbar,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp),
        ) { data ->
            Snackbar(
                data,
                containerColor = Pal.Teal,
                contentColor = Pal.Text,
                actionColor = Pal.Orange,
                shape = Corner,
            )
        }
    }
    }

    if (selected.isNotEmpty()) androidx.activity.compose.BackHandler { selected = emptySet() }
    if (moveSelected) {
        ChangeCategoryDialog(cat.key, onDismiss = { moveSelected = false }) { key ->
            moveSelected = false
            val ids = selected
            selected = emptySet()
            scope.launch {
                cards.filter { it.id in ids }.forEach { c ->
                    CrowApp.instance.prefs.rememberCorrection(c.title + ". " + c.summary, key)
                    CrowApp.instance.addShinies(com.vladislavvest.crowbox.data.Nest.PER_LESSON)
                    dao.update(c.copy(category = key, source = c.movedByHand()))
                }
            }
            android.widget.Toast.makeText(ctx, tr("Перенёс: ${ids.size}. Спасибо, ворон запомнил!", "Moved: ${ids.size}. Thanks, the crow will remember!"), android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    if (deleteSelected) {
        AlertDialog(
            onDismissRequest = { deleteSelected = false },
            containerColor = Pal.Deep,
            title = { Text(tr("Удалить карточки: ${selected.size}?", "Delete cards: ${selected.size}?"), style = MaterialTheme.typography.titleMedium) },
            text = { Text(tr("Сами скриншоты в галерее останутся.", "The screenshots themselves stay in the gallery."), style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                TextButton(onClick = {
                    deleteSelected = false
                    val ids = selected
                    selected = emptySet()
                    CrowApp.instance.deleteCards(cards.filter { it.id in ids })
                }) { Text(tr("Удалить", "Delete"), color = Pal.Red) }
            },
            dismissButton = { TextButton(onClick = { deleteSelected = false }) { Text(tr("Отмена", "Cancel"), color = Pal.Soft) } },
        )
    }

    if (askDeleteCategory) {
        DeleteCategoryDialog(cat, cards.size, onDismiss = { askDeleteCategory = false }, onDeleted = onBack)
    }
}

@Composable
private fun IconAct(icon: String, onClick: () -> Unit) = IconButton(onClick = { Sfx.pop(); onClick() }) { Ico(icon, 24.dp) }

@Composable
private fun Tab(text: String, selected: Boolean, onClick: () -> Unit) {
    Chip(text, color = if (selected) Pal.Orange else Pal.Muted, onClick = onClick)
}

@Composable
fun CardRow(
    card: Card,
    onClick: () -> Unit,
    onToggle: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    selected: Boolean = false,
) {
    Panel(
        Modifier.fillMaxWidth().then(if (selected) Modifier.background(Pal.Orange, Corner).padding(3.dp) else Modifier),
        onClick = onClick, onLongClick = onLongClick, padding = PaddingValues(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Thumb(card, Modifier.size(width = 60.dp, height = 78.dp).clip(Corner).background(Pal.Dusk))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                if (card.fresh > 0) {
                    Text(
                        tr("новое", "new"),
                        style = MaterialTheme.typography.labelSmall,
                        color = Pal.Night,
                        modifier = Modifier.clip(Corner).background(Pal.Orange).padding(horizontal = 7.dp, vertical = 1.dp),
                    )
                    Spacer(Modifier.height(4.dp))
                }
                Text(card.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                Text(card.summary, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (selected) {
                Icon(Icons.Filled.CheckCircle, contentDescription = tr("Выбрано", "Selected"), tint = Pal.Orange, modifier = Modifier.padding(8.dp))
            } else if (onToggle != null || onDelete != null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (onToggle != null) {
                        IconButton(onClick = { Sfx.pop(); onToggle() }) {
                            Icon(
                                if (card.done) Icons.Filled.CheckCircle else Icons.Outlined.Circle,
                                contentDescription = if (card.done) tr("Вернуть в планы", "Back to to-do") else tr("Отметить: готово", "Mark as done"),
                                tint = if (card.done) Pal.Green else Pal.Muted,
                            )
                        }
                    }
                    if (onDelete != null) {
                        IconButton(onClick = onDelete) {
                            Icon(Icons.Outlined.Delete, contentDescription = tr("Удалить", "Delete"), tint = Pal.Muted)
                        }
                    }
                }
            }
        }
    }
}


/** Картинка карточки, а если её нет (карточка из текста) — значок категории. */
@Composable
fun Thumb(card: Card, modifier: Modifier) {
    // скрин могли удалить из галереи: вместо пустоты тоже значок папки
    var broken by remember(card.imageUri) { mutableStateOf(false) }
    if (card.imageUri.isBlank() || broken) {
        Box(modifier, contentAlignment = Alignment.Center) {
            val icon = CrowApp.instance.catOf(card.category).emoji
            if (hasIcon(icon)) Ico(icon, 32.dp, color = Pal.Orange) else Text(icon, style = MaterialTheme.typography.titleLarge)
        }
    } else {
        AsyncImage(
            model = card.imageUri, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier, onError = { broken = true },
            alignment = if (card.file.isNotBlank()) Alignment.TopCenter else Alignment.Center,
        )
    }
}
