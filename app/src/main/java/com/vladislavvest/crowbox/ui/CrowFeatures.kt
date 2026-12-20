package com.vladislavvest.crowbox.ui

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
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
private fun CrowDialog(title: String, onDismiss: () -> Unit, confirm: @Composable () -> Unit = {}, dismissText: String = "Закрыть", crow: Boolean = false, body: @Composable () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Pal.Deep,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (crow) { CrowPicture(Modifier.size(40.dp)); Spacer(Modifier.width(8.dp)) }
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
        },
        text = { Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) { body() } },
        confirmButton = confirm,
        dismissButton = { TextButton(onClick = onDismiss) { Text(dismissText, color = Pal.Soft) } },
    )
}

/** Задания ворону. */
@Composable
fun CrowCommands(onDismiss: () -> Unit, openHelp: () -> Unit, openCard: (Long) -> Unit) {
    val ctx = LocalContext.current
    val app = CrowApp.instance
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf("menu") }
    fun close(block: () -> Unit = {}) { onDismiss(); block() }
    when (page) {
        "rewrite" -> PickFolderDialog(onDismiss, title = "✨ В какой папке поправить надписи?") { key ->
            close {
                if (!app.models.isReady) toast(ctx, "Сначала скачай лёгкий ИИ: Меню ☰ → ИИ")
                else {
                    app.refiner.rewrite(category = key)
                    toast(ctx, "ИИ переписывает надписи в «${app.catOf(key).title}». Около минуты на скрин, лучше на зарядке")
                }
            }
        }
        "folder" -> PickFolderDialog(onDismiss) { key ->
            close { app.refiner.recheck(key); toast(ctx, "Ворон перепроверяет «${app.catOf(key).title}»…") }
        }
        "clean" -> CleanupDialog(onDismiss)
        "tonight" -> TonightDialog(onDismiss) { id -> close { openCard(id) } }
        "month" -> MonthDialog(onDismiss)
        "nest" -> NestDialog(onDismiss)
        else -> CrowDialog("Что сделать?", onDismiss, crow = true) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Разобрать", style = MaterialTheme.typography.labelMedium, color = Pal.Amber)
                GhostButton("🔄  Перепроверь все папки", Modifier.fillMaxWidth()) {
                    close { app.refiner.recheck(null); toast(ctx, "Ворон перепроверяет все папки…") }
                }
                GhostButton("📂  Перепроверь папку…", Modifier.fillMaxWidth()) { page = "folder" }
                GhostButton("🔁  Найди повторы", Modifier.fillMaxWidth()) {
                    // окно сразу закрывается, поэтому работаем в общем потоке приложения, а не в окне
                    val appCtx = ctx.applicationContext
                    toast(appCtx, "Ищу повторы…")
                    close {
                        app.scope.launch {
                            val n = withContext(Dispatchers.IO) { Dedup.removeExisting(app) }
                            withContext(Dispatchers.Main) { toast(appCtx, if (n == 0) "Повторов не нашёл 👍" else "Убрал повторов: $n") }
                        }
                    }
                }
                GhostButton("✨  Поправить надписи в папке…", Modifier.fillMaxWidth()) { page = "rewrite" }
                GhostButton("🧹  Уборка", Modifier.fillMaxWidth()) { page = "clean" }
                Spacer(Modifier.height(4.dp))
                Text("Для души", style = MaterialTheme.typography.labelMedium, color = Pal.Amber)
                GhostButton("🎲  Что посмотреть сегодня?", Modifier.fillMaxWidth()) { page = "tonight" }
                GhostButton("📊  Итоги месяца", Modifier.fillMaxWidth()) { page = "month" }
                GhostButton("🪺  Гнездо ворона", Modifier.fillMaxWidth()) { page = "nest" }
                GhostButton("❓  Как это работает", Modifier.fillMaxWidth(), color = Pal.Muted) { close(openHelp) }
                Text(
                    "Перепроверка идёт в фоне. Карточки, которые ты поправил сам, и секретные папки ворон не трогает.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PickFolderDialog(onDismiss: () -> Unit, title: String = "📂 Какую папку перепроверить?", onPick: (String) -> Unit) {
    val app = CrowApp.instance
    val cats by app.categories.collectAsState()
    val locked by app.lockedCats.collectAsState()
    CrowDialog(title, onDismiss, dismissText = "Отмена") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            cats.filter { it.key !in locked }.forEach { c -> Chip("${c.emoji} ${c.title}") { onPick(c.key) } }
        }
    }
}

/** Уборка: ворон находит ненужное и предлагает удалить. */
@Composable
private fun CleanupDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val app = CrowApp.instance
    val dao = app.db.cards()
    val scope = rememberCoroutineScope()
    var all by remember { mutableStateOf<List<Card>?>(null) }
    LaunchedEffect(Unit) { all = withContext(Dispatchers.IO) { dao.allOnce() } }
    val cards = all
    if (cards == null) {
        CrowDialog("🧹 Уборка", onDismiss) { Text("Ворон осматривает гнездо…", style = MaterialTheme.typography.bodyMedium) }
        return
    }
    val month = 30L * 86_400_000
    val now = System.currentTimeMillis()
    val groups = remember(cards) {
        val free = cards.filter { !app.isLocked(it.category) && it.source != "manual" }
        listOf(
            Triple("🔁 Повторы", Dedup.duplicates(cards.filter { !app.isLocked(it.category) }), true),
            Triple("😂 Приколы старше месяца", free.filter { it.category == Category.FUN.name && it.takenAt < now - month }, true),
            Triple("📦 Картинки без текста в «Другом»", free.filter { it.category == Category.OTHER.name && it.ocrText.isBlank() && it.imageUri.isNotBlank() }, false),
            Triple("✓ Уже сделанное, старше месяца", free.filter { it.done && it.takenAt < now - month }, false),
        ).filter { it.second.isNotEmpty() }
    }
    var checked by remember(groups) { mutableStateOf(groups.filter { it.third }.map { it.first }.toSet()) }
    var withScreens by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    val chosen = groups.filter { it.first in checked }.flatMap { it.second }.distinctBy { it.id }

    val trash = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        if (res.resultCode == android.app.Activity.RESULT_OK) {
            app.scope.launch { chosen.forEach { dao.delete(it) } }
            toast(ctx, "🧹 Убрано: ${chosen.size}. Скрины в корзине галереи, их можно вернуть 30 дней")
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
            }.onFailure { toast(ctx, "Телефон не дал удалить скрины"); onDismiss() }
        } else {
            app.scope.launch { chosen.forEach { dao.delete(it) } }
            toast(ctx, "🧹 Убрано карточек: ${chosen.size}")
            onDismiss()
        }
    }

    if (groups.isEmpty()) {
        CrowDialog("🧹 Уборка", onDismiss) { Text("Всё чисто, убирать нечего 👍", style = MaterialTheme.typography.bodyMedium) }
        return
    }
    if (confirm) {
        CrowDialog(
            "⚠️ Точно удалить?", onDismiss = { confirm = false }, dismissText = "Отмена",
            confirm = { TextButton(onClick = { confirm = false; doIt() }) { Text("Удалить ${chosen.size}", color = Pal.Red) } },
        ) {
            Text(
                "Удалится карточек: ${chosen.size}." +
                    if (withScreens) "\nСами скриншоты уйдут в корзину галереи, телефон ещё раз спросит разрешение." else "\nСкриншоты в галерее останутся.",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        return
    }
    CrowDialog(
        "🧹 Уборка", onDismiss, dismissText = "Отмена",
        confirm = { if (chosen.isNotEmpty()) TextButton(onClick = { confirm = true }) { Text("Убрать ${chosen.size}", color = Pal.Red) } },
    ) {
        Text("Ворон нашёл, что можно убрать. Отметь, что не жалко:", style = MaterialTheme.typography.bodyMedium)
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
                Text("И сами скрины из галереи (в корзину)", style = MaterialTheme.typography.bodySmall, color = if (withScreens) Pal.Gold else Pal.Muted)
            }
        }
        Text("Карточки, которые ты поправил сам, и секретные папки уборка не трогает.", style = MaterialTheme.typography.bodySmall)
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
        "🎲 Что сегодня?", onDismiss,
        confirm = { pick?.let { p -> TextButton(onClick = { openCard(p.id) }) { Text("Открыть", color = Pal.Orange) } } },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            kinds.forEach { k -> Chip(k.emoji, if (k.name == kind) Pal.Orange else Pal.Muted) { kind = k.name } }
        }
        Spacer(Modifier.height(14.dp))
        val p = pick
        if (pool == null) Text("Ворон роется в гнезде…", style = MaterialTheme.typography.bodyMedium)
        else if (p == null) Text("В планах тут пусто. Наскринь что-нибудь интересное! 📸", style = MaterialTheme.typography.bodyMedium)
        else {
            Text("Ворон советует:", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(4.dp))
            Text(p.title, style = MaterialTheme.typography.titleLarge, color = Pal.Gold)
            if (p.summary.isNotBlank()) Text(p.summary, style = MaterialTheme.typography.bodyMedium, maxLines = 3)
            Spacer(Modifier.height(12.dp))
            if (list.size > 1) GhostButton("🎲  Другое", Modifier.fillMaxWidth()) { pick = list.filter { it.id != p.id }.random() }
            Text("В планах тут: ${list.size}", style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Итоги месяца — только по кнопке. */
@Composable
private fun MonthDialog(onDismiss: () -> Unit) {
    val app = CrowApp.instance
    var rows by remember { mutableStateOf<List<MonthStats.Row>?>(null) }
    LaunchedEffect(Unit) { rows = withContext(Dispatchers.IO) { MonthStats.rows(app.db.cards().allOnce().filter { !app.hidden(it.category) }) } }
    val month = remember { java.text.SimpleDateFormat("LLLL", java.util.Locale("ru")).format(java.util.Date()) }
    CrowDialog("📊 Итоги: $month", onDismiss) {
        val r = rows
        if (r == null) { Text("Ворон считает…", style = MaterialTheme.typography.bodyMedium); return@CrowDialog }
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
            Text("Всего за месяц: ${r.sumOf { it.added }}, сделано: ${r.sumOf { it.done }}", style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Гнездо ворона с блестяшками. */
@Composable
private fun NestDialog(onDismiss: () -> Unit) {
    val shinies by CrowApp.instance.shinies.collectAsState()
    val lvl = Nest.levels[Nest.levelOf(shinies)]
    val next = Nest.toNext(shinies)
    CrowDialog("🪺 Гнездо ворона", onDismiss) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Text(lvl.emoji, fontSize = 64.sp)
            Text(lvl.name, style = MaterialTheme.typography.titleMedium, color = Pal.Gold)
            Text("✨ Блестяшек: $shinies", style = MaterialTheme.typography.bodyLarge, color = Pal.Amber)
            Spacer(Modifier.height(10.dp))
            next?.let { (left, frac) ->
                LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth(), color = Pal.Gold, trackColor = Pal.Dusk)
                Spacer(Modifier.height(4.dp))
                Text("До нового сокровища: $left", style = MaterialTheme.typography.bodySmall)
            } ?: Text("Ты собрал все сокровища леса! 🎃", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(12.dp))
            val t = Nest.treasures(shinies)
            Text(if (t.isEmpty()) "Сокровищ пока нет" else "В гнезде: " + t.joinToString(", "), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            Text(
                "Как получить блестяшки:\n📸 новая карточка: +${Nest.PER_CARD}\n✓ отметил «Готово»: +${Nest.PER_DONE}\n🎓 научил ворона (сменил папку): +${Nest.PER_LESSON}",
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
            "⚠️ Забыл пароль?", onDismiss = { forgot = false }, dismissText = "Отмена",
            confirm = {
                TextButton(onClick = {
                    app.scope.launch { app.forgetPin(); withContext(Dispatchers.Main) { toast(ctx.applicationContext, "Пароль сброшен, секретные карточки удалены") } }
                    onDismiss()
                }) { Text("Сбросить и удалить", color = Pal.Red) }
            },
        ) {
            Text(
                "Пароль нигде не хранится, поэтому вспомнить его ворон не может. Можно сбросить пароль, " +
                    "но тогда карточки из секретных папок удалятся (скриншоты в галерее останутся).",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        return
    }
    fun submit() {
        if (mode == "set") {
            when {
                !Secret.validPin(pin) -> error = "Нужно от 4 до 8 цифр"
                pin != pin2 -> error = "Пароли не совпали"
                else -> { app.setPin(pin); app.secretOpen.value = true; onOk() }
            }
        } else {
            if (app.checkPin(pin)) { app.secretOpen.value = true; onOk() } else { error = "Неверный пароль"; pin = "" }
        }
    }
    CrowDialog(
        if (mode == "set") "🔒 Придумай пароль" else "🔒 Секретная папка", onDismiss, dismissText = "Отмена",
        confirm = { TextButton(onClick = ::submit) { Text("ОК", color = Pal.Orange) } },
    ) {
        if (mode == "set") {
            Text("Пароль из цифр (4–8). Он нужен, чтобы открыть секретные папки. Запиши его где-нибудь: восстановить его нельзя.", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))
        }
        OutlinedTextField(
            pin, { pin = it.filter(Char::isDigit).take(8); error = null },
            label = { Text("Пароль") }, singleLine = true, colors = fieldColors,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        )
        if (mode == "set") {
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                pin2, { pin2 = it.filter(Char::isDigit).take(8); error = null },
                label = { Text("Ещё раз") }, singleLine = true, colors = fieldColors,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            )
        }
        error?.let { Spacer(Modifier.height(6.dp)); Text(it, color = Pal.Red, style = MaterialTheme.typography.bodySmall) }
        if (mode != "set") {
            Spacer(Modifier.height(8.dp))
            Text("Забыл пароль?", style = MaterialTheme.typography.bodySmall, color = Pal.Muted, modifier = Modifier.clickable { forgot = true })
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
    Text("Сразу в дело", style = MaterialTheme.typography.labelMedium, color = Pal.Amber)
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
                        .putExtra(CalendarContract.Events.DESCRIPTION, c.summary + "\n\nИз Crowbox")
                        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, a.atMs)
                        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, a.atMs + if (a.allDay) 86_400_000L else 3_600_000L)
                        .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, a.allDay)
                }
                runCatching { ctx.startActivity(intent) }.onFailure {
                    if (a is Actions.Act.Map) runCatching {
                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://yandex.ru/maps/?text=" + Uri.encode(a.address))))
                    }.onFailure { toast(ctx, "Нет приложения, чтобы это открыть") }
                    else toast(ctx, "Нет приложения, чтобы это открыть")
                }
            }
        }
    }
}
