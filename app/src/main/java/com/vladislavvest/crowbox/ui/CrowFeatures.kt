package com.vladislavvest.crowbox.ui

import com.vladislavvest.crowbox.tr

import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vladislavvest.crowbox.CrowApp
import com.vladislavvest.crowbox.ai.Actions
import com.vladislavvest.crowbox.data.Card
import com.vladislavvest.crowbox.data.Category
import com.vladislavvest.crowbox.data.MonthStats
import com.vladislavvest.crowbox.data.Nest
import com.vladislavvest.crowbox.data.Secret
import com.vladislavvest.crowbox.scan.Dedup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun toast(ctx: android.content.Context, s: String) = Toast.makeText(ctx, s, Toast.LENGTH_SHORT).show()

@Composable
internal fun CrowDialog(title: String, onDismiss: () -> Unit, confirm: @Composable () -> Unit = {}, dismissText: String = tr("Закрыть", "Close"), crow: Boolean = false, body: @Composable () -> Unit) {
    // заголовок и кнопки растут вместе с шрифтом, а окну нельзя быть выше экрана
    val room = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp - 260.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Pal.Deep,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (crow) { CrowPicture(Modifier.size(40.dp)); Spacer(Modifier.width(8.dp)) }
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
        },
        text = { ScrollColumn(outer = Modifier.heightIn(max = room.coerceIn(200.dp, 520.dp)), fill = false) { body() } },
        confirmButton = confirm,
        dismissButton = { TextButton(onClick = onDismiss) { Text(dismissText, color = Pal.Soft) } },
    )
}

/** Задания ворону. [onTask] — дело выбрано, ворон полетел выполнять. */
@Composable
fun CrowCommands(onDismiss: () -> Unit, openHelp: () -> Unit, openCard: (Long) -> Unit, onTask: () -> Unit = {}, openReview: () -> Unit = {}) {
    val ctx = LocalContext.current
    val app = CrowApp.instance
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf("menu") }
    fun close(block: () -> Unit = {}) { onDismiss(); block() }
    when (page) {
        "rewrite" -> PickFolderDialog(onDismiss, title = tr("✨ В какой папке поправить надписи?", "✨ Which folder should get new texts?")) { key ->
            close {
                if (!app.models.isReady) toast(ctx, tr("Сначала скачай лёгкий ИИ: Меню ☰ → ИИ", "First download the light AI: Menu ☰ → AI"))
                else {
                    onTask()
                    app.refiner.rewrite(category = key)
                    toast(ctx, tr("ИИ переписывает надписи в «${app.catOf(key).title}». Около минуты на скрин, лучше на зарядке", "AI is rewriting texts in «${app.catOf(key).title}». About a minute per screenshot, better on a charger"))
                }
            }
        }
        "folder" -> PickFolderDialog(onDismiss) { key ->
            close { onTask(); app.refiner.recheck(key); toast(ctx, tr("Ворон перепроверяет «${app.catOf(key).title}»…", "The crow is rechecking «${app.catOf(key).title}»…")) }
        }
        "clean" -> CleanupDialog(onDismiss, onTask)
        "dups" -> DuplicatesDialog(onDismiss, onTask)
        "tonight" -> TonightDialog(onDismiss) { id -> close { openCard(id) } }
        "month" -> MonthDialog(onDismiss)
        "nest" -> NestDialog(onDismiss)
        "watch" -> WatchDialog(onDismiss)
        else -> CrowDialog(tr("Что сделать?", "What should I do?"), onDismiss, crow = true) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr("Разобрать", "Sorting"), style = MaterialTheme.typography.labelMedium, color = Pal.Amber)
                GhostButton(tr("👍  Оставить или выкинуть?", "👍  Keep or toss?"), Modifier.fillMaxWidth()) { close(openReview) }
                GhostButton(tr("🔄  Перепроверь все папки", "🔄  Recheck all folders"), Modifier.fillMaxWidth()) {
                    close { onTask(); app.refiner.recheck(null); toast(ctx, tr("Ворон перепроверяет все папки…", "The crow is rechecking all folders…")) }
                }
                GhostButton(tr("📂  Перепроверь папку…", "📂  Recheck a folder…"), Modifier.fillMaxWidth()) { page = "folder" }
                GhostButton(tr("🔁  Найди повторы", "🔁  Find duplicates"), Modifier.fillMaxWidth()) { page = "dups" }
                GhostButton(tr("✨  Поправить надписи в папке…", "✨  Fix texts in a folder…"), Modifier.fillMaxWidth()) { page = "rewrite" }
                GhostButton(tr("🧹  Уборка", "🧹  Clean up"), Modifier.fillMaxWidth()) { page = "clean" }
                Spacer(Modifier.height(4.dp))
                Text(tr("Для души", "Just for fun"), style = MaterialTheme.typography.labelMedium, color = Pal.Amber)
                if (com.vladislavvest.crowbox.BuildConfig.CROW_WATCH) {
                    GhostButton(tr("⏱  Посторожи меня в соцсетях…", "⏱  Keep an eye on my social media…"), Modifier.fillMaxWidth()) { page = "watch" }
                }
                GhostButton(tr("🎲  Что посмотреть сегодня?", "🎲  What to watch tonight?"), Modifier.fillMaxWidth()) { page = "tonight" }
                GhostButton(tr("📊  Итоги месяца", "📊  Month in review"), Modifier.fillMaxWidth()) { page = "month" }
                GhostButton(tr("🪺  Гнездо ворона", "🪺  Crow's nest"), Modifier.fillMaxWidth()) { page = "nest" }
                GhostButton(tr("❓  Как всё работает", "❓  How it all works"), Modifier.fillMaxWidth(), color = Pal.Muted) { close(openHelp) }
                Text(
                    tr("Перепроверка идёт в фоне. Карточки с твоими правками и секретные папки ворон не трогает.", "Rechecking runs in the background. The crow won't touch cards you edited yourself or secret folders."),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PickFolderDialog(onDismiss: () -> Unit, title: String = tr("📂 Какую папку перепроверить?", "📂 Which folder to recheck?"), onPick: (String) -> Unit) {
    val app = CrowApp.instance
    val cats by app.categories.collectAsState()
    val locked by app.lockedCats.collectAsState()
    CrowDialog(title, onDismiss, dismissText = tr("Отмена", "Cancel")) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            cats.filter { it.key !in locked }.forEach { c -> Chip("${c.emoji} ${c.title}") { onPick(c.key) } }
        }
    }
}

/** Повторы: ворон показывает, что нашёл, а удаляет только после «Убрать». Потом внизу есть «Вернуть». */
@Composable
internal fun DuplicatesDialog(onDismiss: () -> Unit, onTask: () -> Unit = {}) {
    val app = CrowApp.instance
    var found by remember { mutableStateOf<List<Dedup.Twin>?>(null) }
    LaunchedEffect(Unit) {
        found = withContext(Dispatchers.IO) { Dedup.find(app) }.also { if (it.isEmpty()) com.vladislavvest.crowbox.data.CrowDeeds.say("dups0") }
    }
    found?.let { DuplicatesList(it, onDismiss) { cards -> onTask(); app.deleteCards(cards); com.vladislavvest.crowbox.data.CrowDeeds.say("dups"); onDismiss() } }
        ?: CrowDialog(tr("🔁 Повторы", "🔁 Duplicates"), onDismiss) { Text(tr("Сверяю карточки…", "Comparing cards…"), style = MaterialTheme.typography.bodyMedium) }
}

/** Сколько повторов показываем за раз: больше в окне не разглядеть, остальные найдутся в следующий раз. */
private const val DUPS_AT_ONCE = 60

@Composable
internal fun DuplicatesList(all: List<Dedup.Twin>, onDismiss: () -> Unit, onRemove: (List<Card>) -> Unit) {
    val list = all.take(DUPS_AT_ONCE)
    var keep by remember(all) { mutableStateOf(emptySet<Long>()) }
    val chosen = list.map { it.extra }.filter { it.id !in keep }
    if (list.isEmpty()) {
        CrowDialog(tr("🔁 Повторы", "🔁 Duplicates"), onDismiss) { Text(tr("Повторов не нашёл 👍", "No duplicates found 👍"), style = MaterialTheme.typography.bodyMedium) }
        return
    }
    val date = remember { java.text.SimpleDateFormat("d MMMM", com.vladislavvest.crowbox.L.locale) }
    CrowDialog(
        tr("🔁 Повторы", "🔁 Duplicates") + ": ${all.size}", onDismiss, dismissText = tr("Отмена", "Cancel"),
        confirm = { if (chosen.isNotEmpty()) TextButton(onClick = { onRemove(chosen) }) { Text(tr("Убрать ${chosen.size}", "Remove ${chosen.size}"), color = Pal.Red) } },
    ) {
        Text(tr("На этих карточках тот же текст, что на других. Сними галочку, если карточка нужна.", "These cards have the same text as others. Untick the ones you need."), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(6.dp))
        list.forEach { (c, stays) ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp).clickable { keep = if (c.id in keep) keep - c.id else keep + c.id }) {
                Checkbox(c.id !in keep, onCheckedChange = { keep = if (it) keep - c.id else keep + c.id },
                    colors = CheckboxDefaults.colors(checkedColor = Pal.Orange, uncheckedColor = Pal.Muted))
                Column {
                    Text(c.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text(
                        tr("${folder(c)}, ${date.format(c.takenAt)}\nОстанется от ${date.format(stays.takenAt)}", "${folder(c)}, ${date.format(c.takenAt)}\nThe one from ${date.format(stays.takenAt)} stays"),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        if (all.size > list.size) Text(tr("Показал первые ${list.size}, остальные потом.", "Showing the first ${list.size}, the rest later."), style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(4.dp))
        Text(tr("Скрины в галерее останутся.", "The screenshots stay in the gallery."), style = MaterialTheme.typography.bodySmall)
    }
}

private fun folder(c: Card) = CrowApp.instance.catOf(c.category).title

/** Уборка: ворон находит ненужное и предлагает удалить. */
@Composable
private fun CleanupDialog(onDismiss: () -> Unit, onTask: () -> Unit) {
    val ctx = LocalContext.current
    val app = CrowApp.instance
    val dao = app.db.cards()
    val scope = rememberCoroutineScope()
    var all by remember { mutableStateOf<List<Card>?>(null) }
    LaunchedEffect(Unit) { all = withContext(Dispatchers.IO) { dao.allOnce() } }
    val cards = all
    if (cards == null) {
        CrowDialog(tr("🧹 Уборка", "🧹 Clean up"), onDismiss) { Text(tr("Ворон осматривает гнездо…", "The crow is inspecting the nest…"), style = MaterialTheme.typography.bodyMedium) }
        return
    }
    val month = 30L * 86_400_000
    val now = System.currentTimeMillis()
    val groups = remember(cards) {
        val free = cards.filter { !app.isLocked(it.category) && !it.folderByHand && it.why.isBlank() }
        listOf(
            Triple(tr("🔁 Повторы", "🔁 Duplicates"), Dedup.duplicates(cards.filter { !app.isLocked(it.category) }), true),
            Triple(tr("😂 Приколы старше месяца", "😂 Funny ones older than a month"), free.filter { it.category == Category.FUN.name && it.takenAt < now - month }, true),
            Triple(tr("📦 Картинки без текста в «Другом»", "📦 Pictures without text in «Other»"), free.filter { it.category == Category.OTHER.name && it.ocrText.isBlank() && it.imageUri.isNotBlank() && it.file.isBlank() }, false),
            Triple(tr("✓ Уже сделанное, старше месяца", "✓ Done items older than a month"), free.filter { it.done && it.takenAt < now - month }, false),
        ).filter { it.second.isNotEmpty() }
    }
    var checked by remember(groups) { mutableStateOf(groups.filter { it.third }.map { it.first }.toSet()) }
    var withScreens by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    val chosen = groups.filter { it.first in checked }.flatMap { it.second }.distinctBy { it.id }

    val trash = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        if (res.resultCode == android.app.Activity.RESULT_OK) {
            onTask()
            app.deleteCards(chosen.toList())
            toast(ctx, tr("🧹 Убрано: ${chosen.size}. Скрины в корзине галереи, их можно вернуть 30 дней", "🧹 Removed: ${chosen.size}. Screenshots are in the gallery trash, you can restore them for 30 days"))
        }
        onDismiss()
    }

    fun doIt() {
        val media = chosen.filter { it.mediaId > 0 }
        if (withScreens && media.isNotEmpty() && android.os.Build.VERSION.SDK_INT >= 30) {
            val uris = media.map { android.content.ContentUris.withAppendedId(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, it.mediaId) }
            runCatching {
                val pi = android.provider.MediaStore.createTrashRequest(ctx.contentResolver, uris, true)
                trash.launch(IntentSenderRequest.Builder(pi.intentSender).build())
            }.onFailure { toast(ctx, tr("Телефон не дал удалить скрины", "The phone didn't allow deleting the screenshots")); onDismiss() }
        } else {
            onTask()
            app.deleteCards(chosen.toList())
            toast(ctx, tr("🧹 Убрано карточек: ${chosen.size}", "🧹 Cards removed: ${chosen.size}"))
            onDismiss()
        }
    }

    if (groups.isEmpty()) {
        CrowDialog(tr("🧹 Уборка", "🧹 Clean up"), onDismiss) { Text(tr("Всё чисто, убирать нечего 👍", "All clean, nothing to remove 👍"), style = MaterialTheme.typography.bodyMedium) }
        return
    }
    if (confirm) {
        CrowDialog(
            tr("⚠️ Точно удалить?", "⚠️ Delete for sure?"), onDismiss = { confirm = false }, dismissText = tr("Отмена", "Cancel"),
            confirm = { TextButton(onClick = { confirm = false; doIt() }) { Text(tr("Удалить ${chosen.size}", "Delete ${chosen.size}"), color = Pal.Red) } },
        ) {
            Text(
                tr("Удалится карточек: ${chosen.size}.", "Cards to delete: ${chosen.size}.") +
                    if (withScreens) tr("\nСами скриншоты уйдут в корзину галереи, телефон ещё раз спросит разрешение.", "\nThe screenshots will go to the gallery trash, the phone will ask again.") else tr("\nСкриншоты в галерее останутся.", "\nThe screenshots stay in the gallery."),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        return
    }
    CrowDialog(
        tr("🧹 Уборка", "🧹 Clean up"), onDismiss, dismissText = tr("Отмена", "Cancel"),
        confirm = { if (chosen.isNotEmpty()) TextButton(onClick = { confirm = true }) { Text(tr("Убрать ${chosen.size}", "Remove ${chosen.size}"), color = Pal.Red) } },
    ) {
        Text(tr("Ворон нашёл, что можно убрать. Отметь, что не жалко:", "The crow found things to remove. Check what you don't need:"), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(6.dp))
        groups.forEach { (name, list, _) ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable {
                checked = if (name in checked) checked - name else checked + name
            }) {
                Checkbox(name in checked, onCheckedChange = { checked = if (it) checked + name else checked - name },
                    colors = CheckboxDefaults.colors(checkedColor = Pal.Orange, uncheckedColor = Pal.Muted))
                Column {
                    Text("$name: ${list.size}", style = MaterialTheme.typography.bodyMedium)
                    Text(list.take(3).joinToString(", ") { it.title.take(24) }, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                }
            }
        }
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { withScreens = !withScreens }) {
                Checkbox(withScreens, onCheckedChange = { withScreens = it }, colors = CheckboxDefaults.colors(checkedColor = Pal.Red, uncheckedColor = Pal.Muted))
                Text(tr("И сами скрины из галереи (в корзину)", "Also the screenshots from the gallery (to trash)"), style = MaterialTheme.typography.bodySmall, color = if (withScreens) Pal.Gold else Pal.Muted)
            }
        }
        Text(tr("Карточки с твоими правками или заметкой и секретные папки уборка не трогает.", "Clean up doesn't touch cards you edited or added a note to, or secret folders."), style = MaterialTheme.typography.bodySmall)
    }
}

/** «Что посмотреть сегодня?» — случайная карточка из планов. */
@Composable
private fun TonightDialog(onDismiss: () -> Unit, openCard: (Long) -> Unit) {
    val app = CrowApp.instance
    var pool by remember { mutableStateOf<List<Card>?>(null) }
    var kind by remember { mutableStateOf(Category.MOVIES.name) }
    LaunchedEffect(Unit) { pool = withContext(Dispatchers.IO) { app.db.cards().allOnce().filter { !it.done && !app.hidden(it.category) } } }
    val kinds = listOf(Category.MOVIES, Category.BOOKS, Category.MUSIC, Category.FOOD)
    val list = pool.orEmpty().filter { it.category == kind }
    var pick by remember(kind, pool) { mutableStateOf(list.randomOrNull()) }
    CrowDialog(
        tr("🎲 Что сегодня?", "🎲 What's for tonight?"), onDismiss,
        confirm = { pick?.let { p -> TextButton(onClick = { openCard(p.id) }) { Text(tr("Открыть", "Open"), color = Pal.Orange) } } },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            kinds.forEach { k -> Chip(k.emoji, if (k.name == kind) Pal.Orange else Pal.Muted) { kind = k.name } }
        }
        Spacer(Modifier.height(14.dp))
        val p = pick
        if (pool == null) Text(tr("Ворон роется в гнезде…", "The crow is digging through the nest…"), style = MaterialTheme.typography.bodyMedium)
        else if (p == null) Text(tr("В планах тут пусто. Наскринь что-нибудь интересное! 📸", "Your to-do list is empty here. Screenshot something interesting! 📸"), style = MaterialTheme.typography.bodyMedium)
        else {
            Text(tr("Ворон советует:", "The crow suggests:"), style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(4.dp))
            Text(p.title, style = MaterialTheme.typography.titleLarge, color = Pal.Gold)
            if (p.summary.isNotBlank()) Text(p.summary, style = MaterialTheme.typography.bodyMedium, maxLines = 3)
            Spacer(Modifier.height(12.dp))
            if (list.size > 1) GhostButton(tr("🎲  Другое", "🎲  Something else"), Modifier.fillMaxWidth()) { pick = list.filter { it.id != p.id }.random() }
            Text(tr("В планах тут: ${list.size}", "To do here: ${list.size}"), style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Итоги месяца — только по кнопке. */
@Composable
private fun MonthDialog(onDismiss: () -> Unit) {
    val app = CrowApp.instance
    var rows by remember { mutableStateOf<List<MonthStats.Row>?>(null) }
    LaunchedEffect(Unit) { rows = withContext(Dispatchers.IO) { MonthStats.rows(app.db.cards().allOnce().filter { !app.hidden(it.category) }) } }
    val month = remember { java.text.SimpleDateFormat("LLLL", com.vladislavvest.crowbox.L.locale).format(java.util.Date()) }
    CrowDialog(tr("📊 Итоги: $month", "📊 Review: $month"), onDismiss) {
        val r = rows
        if (r == null) { Text(tr("Ворон считает…", "The crow is counting…"), style = MaterialTheme.typography.bodyMedium); return@CrowDialog }
        Text(MonthStats.verdict(r), style = MaterialTheme.typography.titleSmall, color = Pal.Gold)
        Spacer(Modifier.height(12.dp))
        r.forEach { row ->
            val c = app.catOf(row.key)
            Row(Modifier.fillMaxWidth()) {
                Text("${c.emoji} ${c.title}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Text("${row.added}", style = MaterialTheme.typography.bodyMedium, color = Pal.Amber)
                Spacer(Modifier.width(10.dp))
                Text("✓ ${row.done}", style = MaterialTheme.typography.bodyMedium, color = Pal.Green)
            }
        }
        if (r.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text(tr("Всего за месяц: ${r.sumOf { it.added }}, сделано: ${r.sumOf { it.done }}", "Total this month: ${r.sumOf { it.added }}, done: ${r.sumOf { it.done }}"), style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Гнездо ворона с блестяшками. */
@Composable
internal fun NestDialog(onDismiss: () -> Unit) {
    val shinies by CrowApp.instance.shinies.collectAsState()
    val lvl = Nest.levels[Nest.levelOf(shinies)]
    val next = Nest.toNext(shinies)
    CrowDialog(tr("🪺 Гнездо ворона", "🪺 Crow's nest"), onDismiss) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Ico(lvl.emoji, 84.dp, color = Pal.Orange)
            Text(lvl.name, style = MaterialTheme.typography.titleMedium, color = Pal.Gold)
            Text(tr("✨ Блестяшек: $shinies", "✨ Shinies: $shinies"), style = MaterialTheme.typography.bodyLarge, color = Pal.Amber)
            Spacer(Modifier.height(10.dp))
            next?.let { (left, frac) ->
                LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth(), color = Pal.Gold, trackColor = Pal.Dusk, drawStopIndicator = {})
                Spacer(Modifier.height(4.dp))
                Text(tr("До нового сокровища: $left", "Until the next treasure: $left"), style = MaterialTheme.typography.bodySmall)
            } ?: Text(tr("Ты собрал все сокровища леса! 🎃", "You collected all the forest treasures! 🎃"), style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(12.dp))
            val t = Nest.treasures(shinies)
            Text(if (t.isEmpty()) tr("Сокровищ пока нет", "No treasures yet") else tr("В гнезде: ", "In the nest: ") + t.joinToString(", "), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            Text(
                tr("Как получить блестяшки:\n📸 новая карточка: +${Nest.PER_CARD}\n✓ отметка «Готово»: +${Nest.PER_DONE}\n🎓 урок ворону (карточка в другую папку): +${Nest.PER_LESSON}", "How to get shinies:\n📸 new card: +${Nest.PER_CARD}\n✓ marked «Done»: +${Nest.PER_DONE}\n🎓 taught the crow (changed folder): +${Nest.PER_LESSON}"),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

/** Ввод пароля. mode: "check" — открыть, "set" — придумать новый. */
@Composable
fun PinDialog(mode: String, onDismiss: () -> Unit, onOk: () -> Unit) {
    val ctx = LocalContext.current
    val app = CrowApp.instance
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var pin2 by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var forgot by remember { mutableStateOf(false) }
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = Pal.Orange, unfocusedBorderColor = Pal.PanelBorder, cursorColor = Pal.Orange,
    )
    if (forgot) {
        CrowDialog(
            tr("⚠️ Не помнишь пароль?", "⚠️ Forgot the PIN?"), onDismiss = { forgot = false }, dismissText = tr("Отмена", "Cancel"),
            confirm = {
                TextButton(onClick = {
                    app.scope.launch { app.forgetPin(); withContext(Dispatchers.Main) { toast(ctx.applicationContext, tr("Пароль сброшен, секретные карточки удалены", "PIN reset, secret cards deleted")) } }
                    onDismiss()
                }) { Text(tr("Сбросить и удалить", "Reset and delete"), color = Pal.Red) }
            },
        ) {
            Text(
                tr("Пароль нигде не хранится, поэтому вспомнить его ворон не может. Можно сбросить пароль, ", "The PIN isn't stored anywhere, so the crow can't recall it. You can reset it, ") +
                    tr("но тогда карточки из секретных папок удалятся (скриншоты в галерее останутся).", "but then cards from secret folders will be deleted (screenshots in the gallery stay)."),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        return
    }
    fun submit() {
        if (mode == "set") {
            when {
                !Secret.validPin(pin) -> error = tr("Нужно от 4 до 8 цифр", "Use 4 to 8 digits")
                pin != pin2 -> error = tr("Пароли не совпали", "PINs don't match")
                else -> { app.setPin(pin); app.secretOpen.value = true; onOk() }
            }
        } else {
            if (app.checkPin(pin)) { app.secretOpen.value = true; onOk() } else { error = tr("Неверный пароль", "Wrong PIN"); pin = "" }
        }
    }
    CrowDialog(
        if (mode == "set") tr("🔒 Придумай пароль", "🔒 Create a PIN") else tr("🔒 Секретная папка", "🔒 Secret folder"), onDismiss, dismissText = tr("Отмена", "Cancel"),
        confirm = { TextButton(onClick = ::submit) { Text(tr("ОК", "OK"), color = Pal.Orange) } },
    ) {
        if (mode == "set") {
            Text(tr("Пароль из цифр (4–8). Он нужен, чтобы открыть секретные папки. Запиши его где-нибудь: восстановить его нельзя.", "A PIN of 4–8 digits. You need it to open secret folders. Write it down somewhere: it can't be recovered."), style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))
        }
        OutlinedTextField(
            pin, { pin = it.filter(Char::isDigit).take(8); error = null },
            label = { Text(tr("Пароль", "PIN")) }, singleLine = true, colors = fieldColors,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        )
        if (mode == "set") {
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                pin2, { pin2 = it.filter(Char::isDigit).take(8); error = null },
                label = { Text(tr("Ещё раз", "Once more")) }, singleLine = true, colors = fieldColors,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            )
        }
        error?.let { Spacer(Modifier.height(6.dp)); Text(it, color = Pal.Red, style = MaterialTheme.typography.bodySmall) }
        if (mode != "set") {
            Spacer(Modifier.height(8.dp))
            Text(tr("Не помнишь пароль?", "Forgot the PIN?"), style = MaterialTheme.typography.bodySmall, color = Pal.Muted, modifier = Modifier.clickable { forgot = true })
        }
    }
}

/** Закрытая секретная папка или карточка: сначала пароль. */
@Composable
fun SecretGate(category: String?, onBack: () -> Unit, content: @Composable () -> Unit) {
    val app = CrowApp.instance
    val open by app.secretOpen.collectAsState()
    val locked by app.lockedCats.collectAsState()
    if (category != null && category in locked && !open) {
        ForestBackground(dim = 0.85f) {}
        PinDialog("check", onDismiss = onBack, onOk = {})
    } else content()
}

/** «Скрин сразу в дело»: кнопки позвонить, карта, календарь, ссылка. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SmartActions(c: Card) {
    val ctx = LocalContext.current
    val acts = remember(c.id, c.title, c.details, c.ocrText, c.link) {
        // ссылку карточки уже открывает своя кнопка — здесь её не повторяем
        val own = Actions.normLink(c.link)
        Actions.of(c.title, c.details, c.ocrText, "").filter { it !is Actions.Act.Link || Actions.normLink(it.url) != own }
    }
    if (acts.isEmpty()) return
    Spacer(Modifier.height(10.dp))
    Text(tr("Сразу в дело", "Act on it"), style = MaterialTheme.typography.labelMedium, color = Pal.Amber)
    Spacer(Modifier.height(6.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        acts.forEach { a ->
            Chip(a.label, Pal.Gold) {
                val intent = when (a) {
                    is Actions.Act.Call -> Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + a.phone.filter { it.isDigit() || it == '+' }))
                    is Actions.Act.Map -> Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(a.address)))
                    is Actions.Act.Link -> Intent(Intent.ACTION_VIEW, Uri.parse(a.url))
                    is Actions.Act.Event -> Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
                        .putExtra(CalendarContract.Events.TITLE, c.title)
                        .putExtra(CalendarContract.Events.DESCRIPTION, c.summary + tr("\n\nИз Crowbox", "\n\nFrom Crowbox"))
                        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, a.atMs)
                        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, a.atMs + if (a.allDay) 86_400_000L else 3_600_000L)
                        .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, a.allDay)
                }
                runCatching { ctx.startActivity(intent) }.onFailure {
                    if (a is Actions.Act.Map) runCatching {
                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://yandex.ru/maps/?text=" + Uri.encode(a.address))))
                    }.onFailure { toast(ctx, tr("Нет приложения, чтобы это открыть", "No app to open this")) }
                    else toast(ctx, tr("Нет приложения, чтобы это открыть", "No app to open this"))
                }
            }
        }
    }
}
