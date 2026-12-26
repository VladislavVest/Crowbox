package com.vladislavvest.crowbox.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
        scope.launch { files = withContext(Dispatchers.IO) { DocFolders.list() } }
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
                tr("Ворон сам будет находить новые PDF, Word и Excel в «Загрузках» и «Документах» и раскладывать их по папкам, как скрины.\n\n", "The crow will find new PDF, Word and Excel files in Downloads and Documents and sort them like screenshots.\n\n") +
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
        fun pick(days: Int) {
            files = null
            app.scanner.enableDocs(all, days)
        }
        // сколько файлов попадёт в каждый срок; одинаковые варианты не повторяем
        val options = listOf(
            7 to tr("За неделю", "Last week"), 30 to tr("За месяц", "Last month"), 0 to tr("Все", "All"),
        ).map { (d, label) -> Triple(d, label, DocFolders.within(all, d).size) }.filter { it.third > 0 }.distinctBy { it.third }
        AlertDialog(
            onDismissRequest = { files = null },
            containerColor = Pal.Deep,
            title = { Text(if (all.isEmpty()) tr("Доступ есть", "Access is on") else tr("Нашёл документов: ${all.size}", "Documents found: ${all.size}"), style = MaterialTheme.typography.titleMedium) },
            text = {
                Column {
                    Text(
                        if (all.isEmpty()) tr("Документов пока нет. Появятся новые, ворон их разберёт.", "No documents yet. The crow will sort new ones.")
                        else tr("Какие разобрать сейчас? Новые дальше буду находить сам.", "Which ones should I sort now? I'll find new ones by myself."),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    options.forEach { (days, label, n) ->
                        Spacer(Modifier.height(8.dp))
                        GhostButton("$label: $n", Modifier.fillMaxWidth()) { pick(days) }
                    }
                    Spacer(Modifier.height(8.dp))
                    GhostButton(if (all.isEmpty()) tr("Хорошо", "OK") else tr("Старые не надо, только новые", "Skip old ones, only new"), Modifier.fillMaxWidth()) { pick(-1) }
                }
            },
            confirmButton = { },
        )
    }
}
