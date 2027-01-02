package com.vladislavvest.crowbox.ui

import com.vladislavvest.crowbox.tr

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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.vladislavvest.crowbox.CrowApp
import com.vladislavvest.crowbox.data.Card
import com.vladislavvest.crowbox.scan.Dedup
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
    var editing by rememberSaveable { mutableStateOf(false) }
    // что сейчас набрано в правке; null — ничего не поменяли
    var draft by remember { mutableStateOf<Card?>(null) }
    var askSave by remember { mutableStateOf(false) }
    var askDelete by remember { mutableStateOf(false) }
    var remindAsk by remember { mutableStateOf(false) }
    var fullImage by remember { mutableStateOf(false) }

    var changeCat by remember { mutableStateOf(false) }
    var askWhy by remember { mutableStateOf(false) }
    // карточку открыли: метка «новое» пропадает
    androidx.compose.runtime.LaunchedEffect(id) { dao.cardOpened(id) }

    val c = card
    fun save(c: Card, updated: Card) {
        // своё название — образец для ИИ, как называть похожие скрины
        if (updated.title.trim() != c.title.trim() && c.ocrText.isNotBlank()) CrowApp.instance.prefs.rememberTitle(c.ocrText, updated.title)
        val textChanged = updated.title.trim() != c.title.trim() || updated.summary.trim() != c.summary.trim()
        val src = when {
            textChanged -> "manual"
            updated.category != c.category -> c.movedByHand()
            else -> c.source
        }
        CrowApp.instance.scope.launch {
            dao.update(updated.copy(source = src))
            if (updated.category != c.category) CrowApp.instance.teacher.learn(listOf(c), updated.category)
        }
        editing = false; draft = null
    }
    // «назад» во время правки: сначала спросить, иначе набранное пропадёт
    fun leaveEdit() { if (draft != null) askSave = true else editing = false }
    androidx.activity.compose.BackHandler(enabled = editing) { leaveEdit() }
    SecretGate(c?.category, onBack) {
    ForestBackground(dim = 0.78f) {
        Column(Modifier.fillMaxSize()) {
            val cc = CrowApp.instance.catOf(c?.category)
            TopBar(if (c != null) cc.title else "", { if (editing) leaveEdit() else onBack() }) {
                if (c != null && !editing) {
                    IconButton(onClick = { Sfx.pop(); editing = true }) { Icon(Icons.Filled.Edit, tr("Править", "Edit"), tint = Pal.Text) }
                    IconButton(onClick = { Sfx.pop(); askDelete = true }) { Icon(Icons.Filled.Delete, tr("Удалить", "Delete"), tint = Pal.Text) }
                }
            }
            if (c == null) return@Column
            if (editing) {
                EditCard(c, onDraft = { draft = it }, onCancel = { editing = false; draft = null }, onSave = { save(c, it) })
            } else {
                ViewCard(
                    c,
                    onImage = { fullImage = true },
                    onChangeCategory = { changeCat = true },
                    onRemind = { remindAsk = true },
                    onWhy = { askWhy = true },
                    onFind = { url -> runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } },
                    onToggleDone = { if (!c.done) CrowApp.instance.cheer(); CrowApp.instance.addShinies(if (c.done) -com.vladislavvest.crowbox.data.Nest.PER_DONE else com.vladislavvest.crowbox.data.Nest.PER_DONE); scope.launch { dao.update(c.copy(done = !c.done)) } },
                    onShare = { withImage -> Share.send(ctx, c, withImage) },
                    onOpenLink = {
                        val url = if (c.link.startsWith("http")) c.link else "https://${c.link}"
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    },
                )
            }
        }
    }

    }

    // Удаление самого скрина с телефона: в корзину галереи (Android 11+) через системное подтверждение
    val trashLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult()
    ) { res ->
        val cc = card
        if (res.resultCode == android.app.Activity.RESULT_OK && cc != null) {
            android.widget.Toast.makeText(ctx, tr("🗑 Скрин в корзине телефона, его можно вернуть 30 дней", "🗑 The screenshot is in the phone's trash, you can restore it for 30 days"), android.widget.Toast.LENGTH_LONG).show()
            Sfx.paper()
            scope.launch { dao.delete(cc); onBack() }
        }
    }
    fun trashScreenshot(cc: com.vladislavvest.crowbox.data.Card) {
        val uri = android.content.ContentUris.withAppendedId(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cc.mediaId)
        try {
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                val pi = android.provider.MediaStore.createTrashRequest(ctx.contentResolver, listOf(uri), true)
                trashLauncher.launch(androidx.activity.result.IntentSenderRequest.Builder(pi.intentSender).build())
            } else {
                ctx.contentResolver.delete(uri, null, null)
                scope.launch { dao.delete(cc); onBack() }
            }
        } catch (e: SecurityException) {
            val rse = if (android.os.Build.VERSION.SDK_INT >= 29) e as? android.app.RecoverableSecurityException else null
            if (android.os.Build.VERSION.SDK_INT >= 29 && rse != null) trashLauncher.launch(androidx.activity.result.IntentSenderRequest.Builder(rse.userAction.actionIntent.intentSender).build())
            else android.widget.Toast.makeText(ctx, tr("Телефон не дал удалить скрин", "The phone didn't allow deleting the screenshot"), android.widget.Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            android.widget.Toast.makeText(ctx, tr("Не получилось удалить скрин: ${e.message}", "Couldn't delete the screenshot: ${e.message}"), android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    if (askDelete && c != null) {
        val canTrash = c.mediaId > 0
        AlertDialog(
            onDismissRequest = { askDelete = false },
            title = { Text(tr("Что удалить?", "What to delete?"), style = MaterialTheme.typography.titleMedium) },
            text = {
                Column {
                    Text(tr("«Только карточку»: скриншот в галерее останется.", "«Card only»: the screenshot stays in the gallery."), style = MaterialTheme.typography.bodyMedium)
                    if (canTrash) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            tr("⚠️ «И скрин с телефона»: удалится и карточка, и сам скриншот из галереи. ", "⚠️ «And the screenshot»: deletes both the card and the screenshot from the gallery. ") +
                                if (android.os.Build.VERSION.SDK_INT >= 30) tr("Он попадёт в корзину галереи, оттуда его можно вернуть 30 дней.", "It goes to the gallery trash, you can restore it for 30 days.")
                                else tr("На этой версии Android корзины нет, скрин удалится насовсем.", "This Android version has no trash, the screenshot will be deleted for good."),
                            style = MaterialTheme.typography.bodyMedium, color = Pal.Gold,
                        )
                    }
                }
            },
            confirmButton = {
                // кнопки столбиком на всю ширину, чтобы длинные надписи не наезжали друг на друга
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostButton(tr("Только карточку", "Card only"), Modifier.fillMaxWidth(), color = Pal.Red) {
                        askDelete = false
                        CrowApp.instance.deleteCards(listOf(c)); onBack()
                    }
                    if (canTrash) {
                        GhostButton(tr("И скрин с телефона", "And the screenshot"), Modifier.fillMaxWidth(), color = Pal.Red) { askDelete = false; trashScreenshot(c) }
                    }
                    GhostButton(tr("Отмена", "Cancel"), Modifier.fillMaxWidth(), color = Pal.Soft) { askDelete = false }
                }
            },
            containerColor = Pal.Deep,
        )
    }
    if (askSave && c != null) SaveDialog(
        onSave = { askSave = false; save(c, draft ?: c) },
        onDrop = { askSave = false; editing = false; draft = null },
        onStay = { askSave = false },
    )
    if (remindAsk && c != null) {
        ReminderDialog(c, onDismiss = { remindAsk = false })
    }
    if (askWhy && c != null) {
        WhyDialog(c.why, onDismiss = { askWhy = false }) { text ->
            askWhy = false
            scope.launch { dao.setWhy(c.id, text) }
        }
    }
    if (changeCat && c != null) {
        ChangeCategoryDialog(c.category, onDismiss = { changeCat = false }) { key ->
            changeCat = false
            if (key != c.category) {
                CrowApp.instance.teacher.move(listOf(c), key)
            }
        }
    }
    if (fullImage && c != null && c.imageUri.isNotBlank()) {
        Dialog(onDismissRequest = { fullImage = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            ZoomImage(c.imageUri, onClose = { fullImage = false })
        }
    }
}

private enum class Picture { OK, GONE, NO_ACCESS }

/** На месте ли картинка карточки: скрин могли удалить из галереи мимо приложения. */
@Composable
private fun pictureState(uri: String): Picture {
    val ctx = LocalContext.current
    val state by androidx.compose.runtime.produceState(Picture.OK, uri) {
        if (uri.isNotBlank()) value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val opened = runCatching { ctx.contentResolver.openInputStream(android.net.Uri.parse(uri))!!.close() }.isSuccess
            when {
                opened -> Picture.OK
                uri.startsWith("file:") || com.vladislavvest.crowbox.scan.ScreenshotSource.access(ctx) == com.vladislavvest.crowbox.scan.Access.FULL -> Picture.GONE
                else -> Picture.NO_ACCESS
            }
        }
    }
    return state
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ViewCard(
    c: Card,
    onImage: () -> Unit,
    onChangeCategory: () -> Unit,
    onRemind: () -> Unit,
    onWhy: () -> Unit,
    onFind: (String) -> Unit,
    onToggleDone: () -> Unit,
    onShare: (Boolean) -> Unit,
    onOpenLink: () -> Unit,
) {
    val ctx = LocalContext.current
    val date = remember(c.takenAt) { SimpleDateFormat(tr("d MMMM yyyy, HH:mm", "MMM d, yyyy, HH:mm"), com.vladislavvest.crowbox.L.locale).format(Date(c.takenAt)) }
    Column(Modifier.fillMaxSize()) {
    ScrollColumn(
        Modifier.padding(horizontal = 20.dp),
        outer = Modifier.fillMaxWidth().weight(1f),
    ) {
        val picture = pictureState(c.imageUri)
        if (picture != Picture.OK && c.imageUri.isNotBlank()) {
            // карточка нужна и без картинки: вместо пустого прямоугольника короткая строчка
            if (c.file.isBlank()) {
                Text(
                    if (picture == Picture.GONE) tr("🖼 Скрин удалён с телефона, текст карточки остался", "🖼 The screenshot was deleted from the phone, the card text is still here")
                    else tr("🖼 Нет доступа к этому скрину", "🖼 No access to this screenshot"),
                    style = MaterialTheme.typography.bodySmall, color = Pal.Muted,
                )
                Spacer(Modifier.height(10.dp))
            }
        } else if (c.imageUri.isNotBlank()) {
            AsyncImage(
                model = c.imageUri,
                contentDescription = tr("Скриншот", "Screenshot"),
                contentScale = ContentScale.Crop,
                // у документа главное сверху: шапка и заголовок
                alignment = if (c.file.isNotBlank()) Alignment.TopCenter else Alignment.Center,
                modifier = Modifier.fillMaxWidth().height(220.dp).clip(Corner).background(Pal.Dusk).clickable(onClick = onImage),
            )
            Spacer(Modifier.height(14.dp))
        }
        val cat = CrowApp.instance.catOf(c.category)
        val sub = remember(c.id, c.ocrText) { com.vladislavvest.crowbox.ai.Subscription.ofCard(c) }.takeIf { !c.done }
        val deadline = remember(c.id, c.ocrText) { com.vladislavvest.crowbox.ai.Deadline.ofCard(c) }.takeIf { !c.done && sub == null }
        Text(c.title, style = MaterialTheme.typography.titleLarge)
        if (sub != null) {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stamp(tr("спишут", "charged on"), com.vladislavvest.crowbox.ai.Subscription.day(sub), Pal.Orange, Pal.Night, Modifier.weight(1f))
                if (sub.amount.isNotBlank()) Stamp(tr("сумма", "amount"), sub.amount, Pal.Paper, Pal.Ember, Modifier.weight(0.7f))
            }
        } else if (deadline != null) {
            Spacer(Modifier.height(12.dp))
            Stamp(tr("срок", "due"), com.vladislavvest.crowbox.ai.Deadline.label(deadline).removePrefix("⏳").trim(), Pal.Orange, Pal.Night, Modifier.fillMaxWidth())
        }
        TwinOffer(c)
        Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
            if (c.summary.isNotBlank()) SelectionContainer { Text(c.summary, style = MaterialTheme.typography.bodyLarge) }
            if (c.details.isNotBlank() && !c.details.equals("null", true)) {
                Spacer(Modifier.height(12.dp))
                Rule()
                c.details.lines().map { it.trim() }.filter { it.isNotBlank() }.forEach { line ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        SelectionContainer(Modifier.weight(1f)) { Text(line, style = MaterialTheme.typography.bodyLarge) }
                        IconButton(onClick = {
                            Sfx.pop()
                            // копируем только само значение: «Карта: 2202 …» -> «2202 …»
                            val value = line.substringAfter(": ", line).trim()
                            val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
                            cm.setPrimaryClip(android.content.ClipData.newPlainText("Crowbox", value))
                            android.widget.Toast.makeText(ctx, tr("Скопировано: $value", "Copied: $value"), android.widget.Toast.LENGTH_SHORT).show()
                        }) {
                            Icon(Icons.Outlined.ContentCopy, contentDescription = tr("Скопировать", "Copy"), tint = Pal.Text)
                        }
                    }
                }
            }
            if (c.file.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                GhostButton(tr("📖  Открыть файл", "📖  Open file"), Modifier.fillMaxWidth()) { Share.openFile(ctx, c) }
            }
            if (c.link.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                val full = if (c.link.startsWith("http")) c.link else "https://${c.link}"
                val site = com.vladislavvest.crowbox.scan.LinkPreview.siteName(full)
                GhostButton(
                    if (site == "YouTube") tr("▶  Открыть в YouTube", "▶  Open in YouTube") else tr("🔗  Открыть ", "🔗  Open ") + site.ifBlank { tr("ссылку", "link") },
                    Modifier.fillMaxWidth(), onClick = onOpenLink,
                )
            }
            Spacer(Modifier.height(8.dp))
            val how = when (c.source) { "ai" -> tr("разобрал ИИ", "sorted by AI"); "manual" -> tr("с твоими правками", "edited by you"); "folder" -> tr("папка твоя", "folder picked by you"); else -> tr("разобрано без ИИ", "sorted without AI") }
            Text((if (c.imageUri.isBlank() || c.file.isNotBlank()) tr("Добавлено $date", "Added $date") else tr("Скрин от $date", "Screenshot from $date")) + ", " + how, style = MaterialTheme.typography.bodySmall)
        }
        if (c.source == "link") {
            Spacer(Modifier.height(10.dp))
            Text(tr("🌐 Нет интернета: название и картинку ворон подтянет позже сам", "🌐 No internet: the crow will fetch the title and picture later"), style = MaterialTheme.typography.bodySmall)
        }
        SmartActions(c)
        QrAction(c)
        var findQuery by remember(c.id) { mutableStateOf<String?>(null) }
        if (c.category != "FINANCE" && c.file.isBlank()) {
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
        Spacer(Modifier.height(14.dp))
        val remindAt = remember(c.id, CrowApp.instance.reminderTick.collectAsState().value) { com.vladislavvest.crowbox.notify.CardReminder.at(c.id) }
        FactRow(
            "🔔", tr("Напомню", "Reminder"),
            if (remindAt > System.currentTimeMillis()) SimpleDateFormat(tr("d MMMM в HH:mm", "MMM d, HH:mm"), com.vladislavvest.crowbox.L.locale).format(Date(remindAt)) else tr("выбрать день", "pick a day"),
            onClick = onRemind,
        )
        if (c.why.isBlank()) FactRow("📝", tr("Зачем сохранено", "Why I saved it"), tr("записать", "add a note"), onClick = onWhy)
        // заметке нужна вся ширина: в столбике справа она превращается в лесенку
        else Column(Modifier.fillMaxWidth().clickable(onClickLabel = tr("Изменить заметку", "Edit note")) { Sfx.pop(); onWhy() }) {
            Rule()
            Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Ico("📝", 22.dp)
                Text(c.why, style = MaterialTheme.typography.labelMedium, color = Pal.Amber, modifier = Modifier.weight(1f).padding(start = 14.dp))
            }
        }
        FactRow("🗂", tr("Папка", "Folder"), cat.title, onClick = onChangeCategory)
        Rule()
        val app = CrowApp.instance
        val ai by app.refiner.state.collectAsState()
        val canFix = c.ocrText.isNotBlank() && c.file.isBlank() && app.models.isReady
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            if (c.file.isNotBlank()) ToolButton("📤", tr("Поделиться файлом", "Share file")) { onShare(true) }
            else if (c.imageUri.isNotBlank()) ToolButton("📤", tr("Поделиться", "Share")) { onShare(true) }
            ToolButton("💬", tr("Только текст", "Text only")) { onShare(false) }
            if (canFix && !ai.running) ToolButton("✨", tr("Поправить ИИ", "Fix with AI")) { app.refiner.rewrite(onlyId = c.id) }
        }
        if (canFix) {
            if (ai.running) {
                ThinkingBar(ai.step)
            } else {
                ai.lastResult?.takeIf { ai.forCard == c.id }?.let {
                    Text("🧠 $it", style = MaterialTheme.typography.bodySmall, color = Pal.Muted)
                    Spacer(Modifier.height(8.dp))
                }
                if (com.vladislavvest.crowbox.BuildConfig.TEST_BUILD) {
                    Spacer(Modifier.height(8.dp))
                    var seen by remember(c.id) { mutableStateOf(false) }
                    GhostButton(tr("🔬  Что увидел ворон (тест)", "🔬  What the crow saw (test)"), Modifier.fillMaxWidth(), color = Pal.Muted) { seen = true }
                    if (seen) CrowSawDialog(c) { seen = false }
                }
                if (app.refiner.canUndoRewrite(c.id)) {
                    Spacer(Modifier.height(8.dp))
                    GhostButton(tr("↩  Вернуть надписи как было", "↩  Restore previous texts"), Modifier.fillMaxWidth(), color = Pal.Muted) { app.refiner.undoRewrite(c.id) }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
    // главное действие всегда под рукой, внизу экрана
    Box(Modifier.background(Pal.Night).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
        GlowButton(if (c.done) tr("Вернуть в планы", "Back to to-do") else if (Dedup.strict(c)) tr("Готово", "Done") else doneLabel(c.category), onClick = onToggleDone)
    }
    }
}

/** Ровный блок с крупной датой или суммой, как штамп на этикетке. */
@Composable
private fun Stamp(label: String, value: String, back: Color, front: Color, modifier: Modifier) {
    Column(modifier.clip(Corner).background(back).padding(horizontal = 14.dp, vertical = 9.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = front)
        Text(value, style = MaterialTheme.typography.titleLarge.let { if (Pal.old) it.copy(fontSize = 20.sp, lineHeight = 26.sp) else it.copy(fontSize = 28.sp, lineHeight = 31.sp) }, color = front)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditCard(c: Card, onDraft: (Card?) -> Unit, onCancel: () -> Unit, onSave: (Card) -> Unit) {
    var title by rememberSaveable { mutableStateOf(c.title) }
    var summary by rememberSaveable { mutableStateOf(c.summary) }
    var details by rememberSaveable { mutableStateOf(c.details) }
    var link by rememberSaveable { mutableStateOf(c.link) }
    var category by rememberSaveable { mutableStateOf(c.category) }
    // какой карточка была, когда начали править: ИИ мог поменять её за это время
    val before = remember { c }
    val typed = c.copy(title = title.trim(), summary = summary.trim(), details = details.trim(), link = link.trim(), category = category)
    val changed = title.trim() != before.title.trim() || summary.trim() != before.summary.trim() || details.trim() != before.details.trim() ||
        link.trim() != before.link.trim() || category != before.category
    androidx.compose.runtime.SideEffect { onDraft(typed.takeIf { changed }) }
    val cats by CrowApp.instance.categories.collectAsState()
    ScrollColumn(
        Modifier.padding(horizontal = 16.dp).navigationBarsPadding(),
        outer = Modifier.fillMaxSize().imePadding(),
    ) {
        Text(tr("Папка", "Folder"), style = MaterialTheme.typography.labelMedium, color = Pal.Amber)
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            cats.forEach { cat ->
                Chip("${cat.emoji} ${cat.title}", if (cat.key == category) Pal.Orange else Pal.Muted) { category = cat.key }
            }
        }
        Spacer(Modifier.height(12.dp))
        Field(tr("Название", "Title"), title) { title = it }
        Field(tr("Суть", "Summary"), summary, lines = 3) { summary = it }
        Field(tr("Важное: реквизиты, телефоны, суммы (каждое с новой строки)", "Important: bank details, phones, amounts (one per line)"), details, lines = 3) { details = it }
        Field(tr("Ссылка", "Link"), link) { link = it }
        Spacer(Modifier.height(12.dp))
        GlowButton(tr("Сохранить", "Save")) {
            onSave(typed)
        }
        Spacer(Modifier.height(10.dp))
        GhostButton(tr("Отмена", "Cancel"), Modifier.fillMaxWidth(), color = Pal.Muted, onClick = onCancel)
        Spacer(Modifier.height(24.dp))
    }
}

/** Уходят из правки, а набранное не сохранили. */
@Composable
internal fun SaveDialog(onSave: () -> Unit, onDrop: () -> Unit, onStay: () -> Unit) = AlertDialog(
    onDismissRequest = onStay,
    containerColor = Pal.Deep,
    title = { Text(tr("Сохранить правки?", "Save changes?"), style = MaterialTheme.typography.titleMedium) },
    confirmButton = {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostButton(tr("Сохранить", "Save"), Modifier.fillMaxWidth(), onClick = onSave)
            GhostButton(tr("Не сохранять", "Don't save"), Modifier.fillMaxWidth(), color = Pal.Soft, onClick = onDrop)
            GhostButton(tr("Править дальше", "Keep editing"), Modifier.fillMaxWidth(), color = Pal.Soft, onClick = onStay)
        }
    },
)

@Composable
private fun Field(label: String, value: String, lines: Int = 1, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, style = MaterialTheme.typography.bodySmall) },
        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp).heightIn(min = (56 * lines.coerceAtMost(2)).dp),
        minLines = lines,
        textStyle = MaterialTheme.typography.bodyLarge,
        shape = Corner,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Pal.Orange, unfocusedBorderColor = Pal.PanelBorder,
            focusedContainerColor = Pal.Panel, unfocusedContainerColor = Pal.Panel,
            cursorColor = Pal.Orange, focusedLabelColor = Pal.Orange,
        ),
    )
}

/** Короткая заметка своими словами: через месяц по самому скрину уже не вспомнить, зачем он. */
@Composable
internal fun WhyDialog(initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Pal.Deep,
        title = { Text(tr("Зачем сохранено?", "Why did you save it?"), style = MaterialTheme.typography.titleMedium) },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(WHY_MAX) },
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    placeholder = { Text(tr("Саня советовал", "Sam recommended it"), style = MaterialTheme.typography.bodyLarge, color = Pal.Muted) },
                    maxLines = 4,
                    textStyle = MaterialTheme.typography.bodyLarge,
                    shape = Corner,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Pal.Orange, unfocusedBorderColor = Pal.PanelBorder,
                        focusedContainerColor = Pal.Panel, unfocusedContainerColor = Pal.Panel, cursorColor = Pal.Orange,
                    ),
                )
                Spacer(Modifier.height(8.dp))
                Text(tr("Видишь только ты: когда делишься карточкой, заметка не уходит.", "Only you see it: the note is not sent when you share the card."), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = { Sfx.pop(); onSave(text.trim()) }) { Text(tr("Сохранить", "Save"), color = Pal.Orange) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Отмена", "Cancel"), color = Pal.Soft) } },
    )
}

private const val WHY_MAX = 200

/** Перед поиском можно поправить, что искать: скрин не всегда распознаётся идеально. */
@Composable
private fun FindDialog(initial: String, onDismiss: () -> Unit, onSearch: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Pal.Deep,
        title = { Text(tr("Что искать?", "What to search for?"), style = MaterialTheme.typography.titleMedium) },
        text = {
            Column {
                Text(tr("Поправь, если ворон прочитал название неточно.", "Fix it if the crow misread the title."), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                Field(tr("Название", "Title"), text) { text = it }
            }
        },
        confirmButton = {
            TextButton(enabled = text.isNotBlank(), onClick = { Sfx.pop(); onSearch(text) }) { Text(tr("Искать", "Search"), color = Pal.Orange) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Отмена", "Cancel"), color = Pal.Soft) } },
    )
}

/** «Посмотрено», «Прочитано»… вместо безликого «Готово». Без «посмотрел»: приложением пользуются не только мужчины. */
fun doneLabel(category: String) = when (category) {
    "MOVIES" -> tr("Посмотрено", "Watched")
    "BOOKS" -> tr("Прочитано", "Read")
    "MUSIC" -> tr("Послушано", "Listened")
    "FOOD" -> tr("Попробовано", "Visited / cooked")
    "SHOPPING" -> tr("Куплено", "Bought")
    "WORK" -> tr("Отклик отправлен", "Applied")
    "FINANCE" -> tr("Оплачено", "Paid")
    else -> tr("Готово", "Done")
}

/** Когда напомнить про карточку. */
@Composable
private fun ReminderDialog(c: com.vladislavvest.crowbox.data.Card, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    fun at(daysFromNow: Int, hour: Int): Long = java.util.Calendar.getInstance().apply {
        add(java.util.Calendar.DAY_OF_YEAR, daysFromNow)
        set(java.util.Calendar.HOUR_OF_DAY, hour); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0)
    }.timeInMillis
    fun set(t: Long) {
        com.vladislavvest.crowbox.notify.CardReminder.schedule(ctx, c, t)
        val noNotif = android.os.Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(
            ctx, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        android.widget.Toast.makeText(
            ctx,
            if (noNotif) tr("⏰ Запомнил, но уведомления для Crowbox выключены. Включи их в настройках телефона, иначе напоминание не придёт", "⏰ Saved, but notifications for Crowbox are off. Turn them on in phone settings, or the reminder won't arrive")
            else tr("⏰ Напомню ", "⏰ I'll remind you ") + SimpleDateFormat(tr("d MMMM в HH:mm", "MMM d 'at' HH:mm"), com.vladislavvest.crowbox.L.locale).format(Date(t)),
            android.widget.Toast.LENGTH_LONG,
        ).show()
        onDismiss()
    }
    val friday = run {
        val cal = java.util.Calendar.getInstance()
        var d = (java.util.Calendar.FRIDAY - cal.get(java.util.Calendar.DAY_OF_WEEK) + 7) % 7
        if (d == 0) d = 7
        d
    }
    val tonight = at(0, 20).let { if (it > System.currentTimeMillis() + 10 * 60_000) it else null }
    val current = com.vladislavvest.crowbox.notify.CardReminder.at(c.id)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Pal.Deep,
        title = { Text(tr("⏰ Когда напомнить?", "⏰ When to remind you?"), style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (tonight != null) GhostButton(tr("Сегодня вечером, в 20:00", "Tonight at 8 PM"), Modifier.fillMaxWidth()) { set(tonight) }
                GhostButton(tr("Завтра вечером", "Tomorrow evening"), Modifier.fillMaxWidth()) { set(at(1, 19)) }
                GhostButton(tr("В пятницу вечером", "Friday evening"), Modifier.fillMaxWidth()) { set(at(friday, 19)) }
                GhostButton(tr("В выходные", "On the weekend"), Modifier.fillMaxWidth()) {
                    val cal = java.util.Calendar.getInstance()
                    var d = (java.util.Calendar.SATURDAY - cal.get(java.util.Calendar.DAY_OF_WEEK) + 7) % 7
                    if (d == 0) d = 7
                    set(at(d, 12))
                }
                GhostButton(tr("Через неделю", "In a week"), Modifier.fillMaxWidth()) { set(at(7, 19)) }
                GhostButton(tr("📅  Выбрать день…", "📅  Pick a day…"), Modifier.fillMaxWidth(), color = Pal.Muted) {
                    val now = java.util.Calendar.getInstance()
                    android.app.DatePickerDialog(ctx, { _, y, m, d ->
                        android.app.TimePickerDialog(ctx, { _, h, min ->
                            val t = java.util.Calendar.getInstance().apply { set(y, m, d, h, min, 0) }.timeInMillis
                            if (t > System.currentTimeMillis()) set(t)
                        }, 19, 0, true).show()
                    }, now.get(java.util.Calendar.YEAR), now.get(java.util.Calendar.MONTH), now.get(java.util.Calendar.DAY_OF_MONTH)).apply {
                        datePicker.minDate = System.currentTimeMillis()
                    }.show()
                }
                if (current > System.currentTimeMillis()) {
                    GhostButton(tr("Не напоминать", "No reminder"), Modifier.fillMaxWidth(), color = Pal.Red) {
                        com.vladislavvest.crowbox.notify.CardReminder.cancel(ctx, c.id)
                        onDismiss()
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Закрыть", "Close"), color = Pal.Soft) } },
    )
}


/** Если на скрине есть QR-код — кнопка «Открыть QR». Перед открытием показываем, куда он ведёт. */
@Composable
private fun QrAction(c: Card) {
    if (c.imageUri.isBlank()) return
    val ctx = LocalContext.current
    val qr by androidx.compose.runtime.produceState<String?>(null, c.imageUri) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { com.vladislavvest.crowbox.scan.Qr.read(ctx, c.imageUri) }
    }
    val text = qr ?: return
    var ask by remember { mutableStateOf(false) }
    Spacer(Modifier.height(10.dp))
    Chip(tr("🔳 Открыть QR-код", "🔳 Open QR code"), Pal.Gold) { ask = true }
    if (ask) {
        val link = com.vladislavvest.crowbox.scan.Qr.isLink(text)
        AlertDialog(
            onDismissRequest = { ask = false },
            containerColor = Pal.Deep,
            title = { Text(if (link) tr("QR-код ведёт сюда", "The QR code leads here") else tr("В QR-коде написано", "The QR code says"), style = MaterialTheme.typography.titleMedium) },
            text = {
                Column {
                    Text(text.take(400), style = MaterialTheme.typography.bodyMedium)
                    if (link) {
                        Spacer(Modifier.height(8.dp))
                        Text(tr("Открывай, только если доверяешь этому адресу.", "Only open it if you trust this address."), style = MaterialTheme.typography.bodySmall, color = Pal.Muted)
                    }
                }
            },
            confirmButton = {
                if (link) TextButton(onClick = {
                    ask = false
                    val url = if (text.startsWith("www.", true)) "https://$text" else text
                    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                        .onFailure { qrToast(ctx, tr("Нет приложения, чтобы это открыть", "No app to open this")) }
                }) { Text(tr("Открыть", "Open"), color = Pal.Amber) }
                else TextButton(onClick = {
                    ask = false
                    val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
                    cm?.setPrimaryClip(android.content.ClipData.newPlainText("QR", text))
                    qrToast(ctx, tr("Скопировано", "Copied"))
                }) { Text(tr("Скопировать", "Copy"), color = Pal.Amber) }
            },
            dismissButton = {
                Row {
                    if (link) TextButton(onClick = {
                        ask = false
                        val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
                        cm?.setPrimaryClip(android.content.ClipData.newPlainText("QR", text))
                        qrToast(ctx, tr("Скопировано", "Copied"))
                    }) { Text(tr("Скопировать", "Copy"), color = Pal.Soft) }
                    TextButton(onClick = { ask = false }) { Text(tr("Закрыть", "Close"), color = Pal.Soft) }
                }
            },
        )
    }
}

private fun qrToast(ctx: android.content.Context, s: String) = android.widget.Toast.makeText(ctx, s, android.widget.Toast.LENGTH_SHORT).show()


/**
 * Тот же фильм (книга, игра) уже есть в другой карточке: ворон предлагает объединить.
 * Сам без спроса не объединяет. «Не надо» — больше про эту пару не спрашивает.
 */
@Composable
private fun TwinOffer(c: com.vladislavvest.crowbox.data.Card) {
    val app = CrowApp.instance
    val all by app.db.cards().all().collectAsState(initial = emptyList())
    var dismissed by remember(c.id) { mutableStateOf(app.prefs.notTwins) }
    val twin = remember(c, all, dismissed) { com.vladislavvest.crowbox.scan.Dedup.twinOf(c, all, dismissed) } ?: return
    val date = remember(twin.takenAt) { SimpleDateFormat(tr("d MMMM", "MMM d"), com.vladislavvest.crowbox.L.locale).format(Date(twin.takenAt)) }
    Spacer(Modifier.height(12.dp))
    Panel(Modifier.fillMaxWidth()) {
        Text(tr("🪶 Похоже, это уже есть: «${twin.title.take(40)}», скрин от $date", "🪶 Looks like you already have this: «${twin.title.take(40)}», screenshot from $date"), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip(tr("🔗 Объединить", "🔗 Merge"), Pal.Amber) {
                // оставляем ту, что открыта, к ней добавляем текст и описание второй; вторую убираем (можно вернуть)
                val keep = c; val drop = twin
                val merged = keep.copy(
                    summary = keep.summary.ifBlank { drop.summary },
                    details = listOf(keep.details, drop.details).filter { it.isNotBlank() }.distinct().joinToString("\n"),
                    link = keep.link.ifBlank { drop.link },
                    ocrText = (keep.ocrText + "\n" + drop.ocrText).trim().take(20000),
                    done = keep.done || drop.done,
                    why = listOf(keep.why, drop.why).filter { it.isNotBlank() }.distinct().joinToString("\n"),
                )
                app.scope.launch { app.db.cards().restore(merged) }
                app.deleteCards(listOf(drop))
                android.widget.Toast.makeText(app, tr("Объединил в одну карточку", "Merged into one card"), android.widget.Toast.LENGTH_SHORT).show()
            }
            Chip(tr("Это разное", "They're different"), Pal.Muted) {
                val s = app.prefs.notTwins + com.vladislavvest.crowbox.scan.Dedup.pairKey(c.id, twin.id)
                app.prefs.notTwins = s; dismissed = s
            }
        }
    }
}


/** Только в тестовых сборках: как ворон читает этот скрин прямо сейчас (для разбора ошибок). */
@Composable
private fun CrowSawDialog(c: com.vladislavvest.crowbox.data.Card, onClose: () -> Unit) {
    val app = CrowApp.instance
    var report by remember(c.id) { mutableStateOf<String?>(null) }
    androidx.compose.runtime.LaunchedEffect(c.id) {
        report = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val sb = StringBuilder("Crowbox ${com.vladislavvest.crowbox.BuildConfig.VERSION_NAME}\nКарточка: «${c.title}» / «${c.summary}» [${c.category}, ${c.source}]\n")
            runCatching {
                val ocr = com.vladislavvest.crowbox.scan.Ocr(app)
                try {
                    val t0 = System.currentTimeMillis()
                    val bmp = com.vladislavvest.crowbox.scan.ScreenshotSource.loadBitmap(app, android.net.Uri.parse(c.imageUri))
                    sb.append("Картинка ${bmp.width}×${bmp.height}\n")
                    val text = try { ocr.read(bmp) } finally { bmp.recycle() }
                    val heads = ocr.headlines
                    val a = com.vladislavvest.crowbox.ai.RuleAnalyzer.analyze(text, app.categories.value, heads)
                    sb.append("Чтение ${System.currentTimeMillis() - t0} мс\nКрупные строки: ${heads.joinToString(" | ")}\n")
                    sb.append("Правила: «${a.title}» / «${a.summary}» [${a.category}]\n\nТекст:\n${text.take(1500)}")
                } finally { runCatching { ocr.close() } }
            }.onFailure { sb.append("Ошибка чтения: $it\n") }
            app.refiner.lastReadError?.let { sb.append("\nПрошлая ошибка ИИ-перечитки: $it") }
            sb.toString()
        }
    }
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = Pal.Night,
        title = { Text(tr("🔬 Что увидел ворон", "🔬 What the crow saw"), style = MaterialTheme.typography.titleMedium) },
        text = {
            ScrollColumn(Modifier.heightIn(max = 420.dp)) {
                Text(report ?: tr("Читаю скрин…", "Reading the screenshot…"), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(enabled = report != null, onClick = {
                val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, report)
                app.startActivity(android.content.Intent.createChooser(send, null).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            }) { Text(tr("Отправить", "Share")) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(tr("Закрыть", "Close")) } },
    )
}
