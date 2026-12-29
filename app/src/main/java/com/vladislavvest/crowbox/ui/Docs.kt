package com.vladislavvest.crowbox.ui

import android.Manifest
import android.os.Build
import android.provider.DocumentsContract
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.vladislavvest.crowbox.CrowApp
import com.vladislavvest.crowbox.scan.DocFolders
import com.vladislavvest.crowbox.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Включение разбора документов: объяснить, открыть настройку доступа, а после возврата спросить,
 * за какое время разобрать старые файлы. [ask] — человек нажал кнопку; [onAskDone] — окно закрыто.
 */
@Composable
fun DocsSetup(ask: Boolean, onAskDone: () -> Unit) {
    val app = CrowApp.instance
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var files by remember { mutableStateOf<List<File>?>(null) }

    fun showChoice() {
        app.prefs.docsWaiting = false
        scope.launch { files = withContext(Dispatchers.IO) { DocFolders.list(app.prefs.docFolders) } }
    }
    val oldPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) showChoice() }
    // вернулись из настроек телефона с включённым доступом
    LifecycleResumeEffect(Unit) {
        if (app.prefs.docsWaiting && DocFolders.granted(ctx)) showChoice()
        onPauseOrDispose { }
    }
    val granted = ask && DocFolders.granted(ctx)
    LaunchedEffect(granted) { if (granted) { onAskDone(); showChoice() } }

    if (ask && !granted) AlertDialog(
        onDismissRequest = onAskDone,
        containerColor = Pal.Deep,
        title = { Text(tr("Разбирать и документы?", "Sort documents too?"), style = MaterialTheme.typography.titleMedium) },
        text = {
            Text(
                tr("Ворон сам будет находить новые PDF, Word и Excel в «Загрузках» и «Документах» и раскладывать их по папкам, как скрины. Свою папку добавишь потом: Меню ☰ → «Скриншоты».\n\n", "The crow will find new PDF, Word and Excel files in Downloads and Documents and sort them like screenshots. Add your own folder later: Menu ☰ → «Screenshots».\n\n") +
                    (if (Build.VERSION.SDK_INT >= 30) tr("Сейчас откроется настройка телефона. Включи там Crowbox доступ к файлам и вернись назад.\n\n", "The phone settings will open. Turn on file access for Crowbox there and come back.\n\n") else "") +
                    tr("Сами файлы ворон не меняет и никуда не отправляет.", "The crow doesn't change your files or send them anywhere."),
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            TextButton(onClick = {
                onAskDone()
                if (Build.VERSION.SDK_INT >= 30) {
                    app.prefs.docsWaiting = true
                    DocFolders.openAccess(ctx)
                } else oldPermission.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
            }) { Text(tr("Включить", "Turn on"), color = Pal.Orange) }
        },
        dismissButton = { TextButton(onClick = onAskDone) { Text(tr("Не сейчас", "Not now"), color = Pal.Soft) } },
    )

    files?.let { all ->
        PeriodChoice(
            title = if (all.isEmpty()) tr("Доступ есть", "Access is on") else tr("Нашёл документов: ${all.size}", "Documents found: ${all.size}"),
            files = all, onDismiss = { files = null },
        ) { days -> files = null; app.scanner.enableDocs(all, days) }
    }
}

/** За какое время разобрать документы, которые уже лежат на телефоне. [onPick]: дней, 0 — все, -1 — ни одного. */
@Composable
private fun PeriodChoice(title: String, files: List<File>, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    // сколько файлов попадёт в каждый срок; одинаковые варианты не повторяем
    val options = listOf(
        7 to tr("За неделю", "Last week"), 30 to tr("За месяц", "Last month"), 0 to tr("Все", "All"),
    ).map { (d, label) -> Triple(d, label, DocFolders.within(files, d).size) }.filter { it.third > 0 }.distinctBy { it.third }
    CrowDialog(title, onDismiss, dismissText = tr("Отмена", "Cancel")) {
        Column {
            Text(
                if (files.isEmpty()) tr("Документов пока нет. Появятся новые, ворон их разберёт.", "No documents yet. The crow will sort new ones.")
                else tr("Какие разобрать сейчас? Новые дальше буду находить сам.", "Which ones should I sort now? I'll find new ones by myself."),
                style = MaterialTheme.typography.bodyMedium,
            )
            options.forEach { (days, label, n) ->
                Spacer(Modifier.height(8.dp))
                GhostButton("$label: $n", Modifier.fillMaxWidth()) { onPick(days) }
            }
            Spacer(Modifier.height(8.dp))
            GhostButton(if (files.isEmpty()) tr("Хорошо", "OK") else tr("Старые не надо, только новые", "Skip old ones, only new"), Modifier.fillMaxWidth()) { onPick(-1) }
        }
    }
}

/** Где ворон ищет документы: «Загрузки», «Документы» и свои папки. Свою можно добавить и убрать. */
@Composable
fun DocPlaces() {
    val app = CrowApp.instance
    val own by app.scanner.docFolders.collectAsState()
    var add by remember { mutableStateOf(false) }
    var remove by remember { mutableStateOf<File?>(null) }
    Text(tr("Где ищу", "Where I look"), style = MaterialTheme.typography.bodyMedium)
    Place(tr("Загрузки", "Downloads"), tr("смотрю всегда", "always"))
    Place(tr("Документы", "Documents"), tr("смотрю всегда", "always"))
    own.map(::File).forEach { dir -> Place(dir.name, DocFolders.place(dir)) { remove = dir } }
    Spacer(Modifier.height(8.dp))
    GhostButton(tr("＋  Добавить папку", "＋  Add a folder"), Modifier.fillMaxWidth()) { add = true }
    if (add) AddPlace { add = false }
    remove?.let { dir ->
        CrowDialog(
            tr("Не искать в «${dir.name}»?", "Stop looking in «${dir.name}»?"), { remove = null }, dismissText = tr("Отмена", "Cancel"),
            confirm = { TextButton(onClick = { app.scanner.removeDocFolder(dir.path); remove = null }) { Text(tr("Убрать", "Remove"), color = Pal.Orange) } },
        ) { Text(tr("Файлы и карточки останутся, ворон просто перестанет туда заглядывать.", "Files and cards stay, the crow just won't look there any more."), style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
private fun Place(name: String, note: String, onRemove: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Ico("📁", 22.dp)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 4.dp)) {
            Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(note, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (onRemove != null) IconButton(onClick = { Sfx.pop(); onRemove() }) { Icon(Icons.Filled.Close, tr("Убрать папку $name", "Remove the folder $name"), tint = Pal.Muted) }
    }
}

/** Выбор папки: сначала те, где документы точно есть, а для остальных окно телефона. Потом срок для старых файлов. */
@Composable
private fun AddPlace(onDone: () -> Unit) {
    val app = CrowApp.instance
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var found by remember { mutableStateOf<List<Pair<File, Int>>?>(null) }
    var chosen by remember { mutableStateOf<Pair<File, List<File>>?>(null) }
    var trouble by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { found = withContext(Dispatchers.IO) { runCatching { DocFolders.elsewhere(app.scanner.docFolders.value) }.getOrDefault(emptyList()) } }
    fun take(dir: File?) {
        trouble = when {
            dir == null || !dir.isDirectory || dir.list() == null -> tr("Эту папку телефон открыть не даёт. Выбери другую.", "The phone won't open this folder. Pick another one.")
            DocFolders.covered(dir, app.scanner.docFolders.value) -> tr("В «${dir.name}» я уже ищу.", "I already look in «${dir.name}».")
            else -> { scope.launch { chosen = dir to withContext(Dispatchers.IO) { DocFolders.find(listOf(dir)) } }; null }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) take(runCatching { DocFolders.fromPicker(DocumentsContract.getTreeDocumentId(uri)) }.getOrNull())
    }
    val pick = chosen
    if (pick != null) {
        val (dir, files) = pick
        PeriodChoice(if (files.isEmpty()) "«${dir.name}»" else tr("«${dir.name}», документов: ${files.size}", "«${dir.name}», documents: ${files.size}"), files, onDone) { days ->
            app.scanner.addDocFolder(dir, files, days)
            onDone()
        }
        return
    }
    CrowDialog(tr("Где ещё искать?", "Where else to look?"), onDone, dismissText = tr("Отмена", "Cancel")) {
        Column {
            val list = found
            Text(
                when {
                    list == null -> tr("Смотрю, где ещё лежат PDF, Word и Excel…", "Looking where else PDF, Word and Excel files are…")
                    list.isEmpty() -> tr("В других папках документов не вижу. Можно выбрать папку на будущее.", "I see no documents in other folders. You can pick one for the future.")
                    else -> tr("В этих папках тоже есть документы:", "These folders have documents too:")
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            list?.forEach { (dir, n) ->
                Row(Modifier.fillMaxWidth().clip(Corner).clickable { Sfx.pop(); take(dir) }.heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                    Ico("📁", 22.dp)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 6.dp)) {
                        Text(dir.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(DocFolders.place(dir), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Text("$n", style = MaterialTheme.typography.labelMedium, color = Pal.Orange)
                }
            }
            trouble?.let { Spacer(Modifier.height(8.dp)); Text(it, style = MaterialTheme.typography.bodyMedium, color = Pal.Red) }
            Spacer(Modifier.height(10.dp))
            GhostButton(tr("📂  Выбрать другую папку", "📂  Pick another folder"), Modifier.fillMaxWidth()) {
                runCatching { picker.launch(null) }.onFailure { trouble = tr("На этом телефоне нет окна выбора папки.", "This phone has no folder picker.") }
            }
        }
    }
}
