package com.vladislavvest.crowbox.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.vladislavvest.crowbox.CrowApp
import com.vladislavvest.crowbox.data.Card
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CardScreen(id: Long, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val dao = CrowApp.instance.db.cards()
    val card by remember(id) { dao.byId(id) }.collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf(false) }
    var askDelete by remember { mutableStateOf(false) }
    var fullImage by remember { mutableStateOf(false) }

    var changeCat by remember { mutableStateOf(false) }
    // карточку открыли: метка «новое» пропадает
    androidx.compose.runtime.LaunchedEffect(id) { dao.cardOpened(id) }

    val c = card
    ForestBackground(dim = 0.78f) {
        Column(Modifier.fillMaxSize()) {
            val cc = CrowApp.instance.catOf(c?.category)
            TopBar(if (c != null) cc.emoji + " " + cc.title else "", onBack) {
                if (c != null && !editing) {
                    IconButton(onClick = { Sfx.pop(); editing = true }) { Icon(Icons.Filled.Edit, "Править", tint = Pal.Amber) }
                    IconButton(onClick = { Sfx.pop(); askDelete = true }) { Icon(Icons.Filled.Delete, "Удалить", tint = Pal.Red) }
                }
            }
            if (c == null) return@Column
            if (editing) {
                EditCard(c, onCancel = { editing = false }, onSave = { updated ->
                    if (updated.category != c.category) CrowApp.instance.prefs.rememberCorrection(updated.title + ". " + updated.summary, updated.category)
                    scope.launch { dao.update(updated.copy(source = "manual")) }
                    editing = false
                })
            } else {
                ViewCard(
                    c,
                    onImage = { fullImage = true },
                    onChangeCategory = { changeCat = true },
                    onFind = { url -> runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } },
                    onToggleDone = { scope.launch { dao.update(c.copy(done = !c.done)) } },
                    onShare = { withImage -> Share.send(ctx, c, withImage) },
                    onOpenLink = {
                        val url = if (c.link.startsWith("http")) c.link else "https://${c.link}"
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    },
                )
            }
        }
    }

    if (askDelete && c != null) {
        AlertDialog(
            onDismissRequest = { askDelete = false },
            title = { Text("Удалить карточку?", style = MaterialTheme.typography.titleMedium) },
            text = { Text("Сам скриншот в галерее останется.", style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                TextButton(onClick = {
                    askDelete = false
                    scope.launch { dao.delete(c); onBack() }
                }) { Text("Удалить", color = Pal.Red) }
            },
            dismissButton = { TextButton(onClick = { askDelete = false }) { Text("Отмена", color = Pal.Soft) } },
            containerColor = Pal.Deep,
        )
    }
    if (changeCat && c != null) {
        ChangeCategoryDialog(c.category, onDismiss = { changeCat = false }) { key ->
            changeCat = false
            if (key != c.category) {
                CrowApp.instance.prefs.rememberCorrection(c.title + ". " + c.summary, key)
                scope.launch { dao.update(c.copy(category = key, source = "manual")) }
            }
        }
    }
    if (fullImage && c != null && c.imageUri.isNotBlank()) {
        Dialog(onDismissRequest = { fullImage = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().background(Pal.Night).clickable { fullImage = false }, contentAlignment = Alignment.Center) {
                AsyncImage(model = c.imageUri, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ViewCard(
    c: Card,
    onImage: () -> Unit,
    onChangeCategory: () -> Unit,
    onFind: (String) -> Unit,
    onToggleDone: () -> Unit,
    onShare: (Boolean) -> Unit,
    onOpenLink: () -> Unit,
) {
    val ctx = LocalContext.current
    val date = remember(c.takenAt) { SimpleDateFormat("d MMMM yyyy, HH:mm", Locale("ru")).format(Date(c.takenAt)) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).navigationBarsPadding()
    ) {
        if (c.imageUri.isNotBlank()) {
            AsyncImage(
                model = c.imageUri,
                contentDescription = "Скриншот",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(18.dp)).background(Pal.Dusk).clickable(onClick = onImage),
            )
            Spacer(Modifier.height(14.dp))
        }
        Text(c.title, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val cat = CrowApp.instance.catOf(c.category)
            Chip("${cat.emoji} ${cat.title}  ▾", Pal.Orange, onClick = onChangeCategory)
            Chip(if (c.done) "✓ Готово" else "📌 В планах", if (c.done) Pal.Green else Pal.Amber)
            Chip(
                when (c.source) { "ai" -> "🧠 разобрал ИИ"; "manual" -> "✏️ поправлено тобой"; else -> "⚙️ разобрано без ИИ" },
                Pal.Muted,
            )
        }
        Spacer(Modifier.height(12.dp))
        Panel(Modifier.fillMaxWidth()) {
            if (c.summary.isNotBlank()) {
                Text("Суть", style = MaterialTheme.typography.labelMedium, color = Pal.Amber)
                Spacer(Modifier.height(4.dp))
            }
            if (c.summary.isNotBlank()) SelectionContainer { Text(c.summary, style = MaterialTheme.typography.bodyLarge) }
            if (c.details.isNotBlank() && !c.details.equals("null", true)) {
                Spacer(Modifier.height(12.dp))
                Text("Важное", style = MaterialTheme.typography.labelMedium, color = Pal.Amber)
                Spacer(Modifier.height(4.dp))
                c.details.lines().map { it.trim() }.filter { it.isNotBlank() }.forEach { line ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        SelectionContainer(Modifier.weight(1f)) { Text(line, style = MaterialTheme.typography.bodyLarge) }
                        IconButton(onClick = {
                            Sfx.pop()
                            // копируем только само значение: «Карта: 2202 …» -> «2202 …»
                            val value = line.substringAfter(": ", line).trim()
                            val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
                            cm.setPrimaryClip(android.content.ClipData.newPlainText("Crowbox", value))
                            android.widget.Toast.makeText(ctx, "Скопировано: $value", android.widget.Toast.LENGTH_SHORT).show()
                        }) {
                            Icon(Icons.Outlined.ContentCopy, contentDescription = "Скопировать", tint = Pal.Amber)
                        }
                    }
                }
            }
            if (c.link.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Text("Ссылка", style = MaterialTheme.typography.labelMedium, color = Pal.Amber)
                Text(c.link, style = MaterialTheme.typography.bodyLarge, color = Pal.Gold, modifier = Modifier.clickable(onClick = onOpenLink))
            }
            Spacer(Modifier.height(12.dp))
            Text(if (c.imageUri.isBlank()) "Добавлено $date" else "Скрин от $date", style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(14.dp))
        GlowButton(if (c.done) "Вернуть в планы" else "✓  Отметить: готово", onClick = onToggleDone)
        var findQuery by remember(c.id) { mutableStateOf<String?>(null) }
        if (c.category != "FINANCE") {
            Spacer(Modifier.height(10.dp))
            GhostButton(com.vladislavvest.crowbox.ai.Finder.label(c.category), Modifier.fillMaxWidth()) {
                findQuery = com.vladislavvest.crowbox.ai.Finder.clean(c.title)
            }
        }
        findQuery?.let { q ->
            FindDialog(q, onDismiss = { findQuery = null }) { text ->
                findQuery = null
                onFind(com.vladislavvest.crowbox.ai.Finder.url(c.category, text))
            }
        }
        Spacer(Modifier.height(10.dp))
        GhostButton("🗂  Не та категория? Сменить", Modifier.fillMaxWidth(), color = Pal.Muted, onClick = onChangeCategory)
        val app = CrowApp.instance
        val ai by app.refiner.state.collectAsState()
        if (c.source == "rules" && c.ocrText.isNotBlank() && app.models.isReady) {
            Spacer(Modifier.height(10.dp))
            if (ai.running) {
                Text("🧠 " + ai.step, style = MaterialTheme.typography.bodySmall)
            } else {
                GhostButton("🧠  Уточнить эту карточку ИИ", Modifier.fillMaxWidth()) { app.refiner.start(onlyId = c.id) }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (c.imageUri.isNotBlank()) GhostButton("📤 Поделиться со скрином", Modifier.weight(1f)) { onShare(true) }
            GhostButton("💬 Только текст", Modifier.weight(1f)) { onShare(false) }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditCard(c: Card, onCancel: () -> Unit, onSave: (Card) -> Unit) {
    var title by remember { mutableStateOf(c.title) }
    var summary by remember { mutableStateOf(c.summary) }
    var action by remember { mutableStateOf(c.action) }
    var details by remember { mutableStateOf(c.details) }
    var link by remember { mutableStateOf(c.link) }
    var category by remember { mutableStateOf(c.category) }
    val cats by CrowApp.instance.categories.collectAsState()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).imePadding().navigationBarsPadding()
    ) {
        Text("Категория", style = MaterialTheme.typography.labelMedium, color = Pal.Amber)
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            cats.forEach { cat ->
                Chip("${cat.emoji} ${cat.title}", if (cat.key == category) Pal.Orange else Pal.Muted) { category = cat.key }
            }
        }
        Spacer(Modifier.height(12.dp))
        Field("Название", title) { title = it }
        Field("Суть", summary, lines = 3) { summary = it }
        Field("Важное: реквизиты, телефоны, суммы (каждое с новой строки)", details, lines = 3) { details = it }
        Field("Ссылка", link) { link = it }
        Spacer(Modifier.height(12.dp))
        GlowButton("Сохранить") {
            onSave(c.copy(title = title.trim(), summary = summary.trim(), action = action.trim(),
                details = details.trim(), link = link.trim(), category = category))
        }
        Spacer(Modifier.height(10.dp))
        GhostButton("Отмена", Modifier.fillMaxWidth(), color = Pal.Muted, onClick = onCancel)
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Field(label: String, value: String, lines: Int = 1, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, style = MaterialTheme.typography.bodySmall) },
        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp).heightIn(min = (56 * lines.coerceAtMost(2)).dp),
        minLines = lines,
        textStyle = MaterialTheme.typography.bodyLarge,
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Pal.Orange, unfocusedBorderColor = Pal.PanelBorder,
            focusedContainerColor = Pal.Panel, unfocusedContainerColor = Pal.Panel,
            cursorColor = Pal.Orange, focusedLabelColor = Pal.Orange,
        ),
    )
}

/** Перед поиском можно поправить, что искать: скрин не всегда распознаётся идеально. */
@Composable
private fun FindDialog(initial: String, onDismiss: () -> Unit, onSearch: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Pal.Deep,
        title = { Text("Что искать?", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column {
                Text("Поправь, если ворон прочитал название неточно.", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                Field("Название", text) { text = it }
            }
        },
        confirmButton = {
            TextButton(enabled = text.isNotBlank(), onClick = { Sfx.pop(); onSearch(text) }) { Text("🔍 Искать", color = Pal.Orange) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена", color = Pal.Soft) } },
    )
}
