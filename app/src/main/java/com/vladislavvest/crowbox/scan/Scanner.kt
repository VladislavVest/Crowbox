package com.vladislavvest.crowbox.scan

import android.net.Uri
import com.vladislavvest.crowbox.CrowApp
import com.vladislavvest.crowbox.ai.Analysis
import com.vladislavvest.crowbox.ai.LlmAnalyzer
import com.vladislavvest.crowbox.ai.RuleAnalyzer
import com.vladislavvest.crowbox.data.Card
import com.vladislavvest.crowbox.data.Processed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/** Находит новые скриншоты и делает из них карточки. */
class Scanner(private val app: CrowApp) {

    data class Progress(
        val running: Boolean = false,
        val step: String = "",
        val done: Int = 0,
        val total: Int = 0,
        val created: Int = 0,
        val lastResult: String? = null,
    )

    private val _progress = MutableStateFlow(Progress())
    val progress: StateFlow<Progress> = _progress
    private var job: Job? = null

    fun start() {
        if (job?.isActive == true) return
        job = app.scope.launch(Dispatchers.IO) { runScan() }
    }

    fun cancel() {
        job?.cancel()
        _progress.value = _progress.value.copy(running = false, lastResult = "Остановлено")
    }

    /** Разобрать одну картинку, выбранную вручную. */
    fun addManual(uri: Uri) {
        if (job?.isActive == true) return
        job = app.scope.launch(Dispatchers.IO) {
            _progress.value = Progress(running = true, step = "Читаю картинку…", total = 1)
            try {
                // Сохраняем копию: доступ к выбранной картинке у приложения временный
                val dir = java.io.File(app.filesDir, "manual").apply { mkdirs() }
                val copy = java.io.File(dir, "shot_${System.currentTimeMillis()}.img")
                app.contentResolver.openInputStream(uri)!!.use { inp -> copy.outputStream().use { inp.copyTo(it) } }
                withAnalyzers { ocr, llm ->
                    processOne(ocr, llm, mediaId = 0, uri = Uri.fromFile(copy), takenAtMs = System.currentTimeMillis())
                }
                _progress.value = Progress(lastResult = "Карточка готова")
            } catch (e: Exception) {
                _progress.value = Progress(lastResult = "Не получилось: ${e.message}")
            }
        }
    }

    private suspend fun runScan() {
        val prefs = app.prefs
        val dao = app.db.cards()
        _progress.value = Progress(running = true, step = "Ищу новые скриншоты…")
        try {
            var since = prefs.lastScanSec
            if (since == 0L) since = System.currentTimeMillis() / 1000 - prefs.firstScanDays * 86_400L
            val shots = ScreenshotSource.newShots(app, since).filterNot { dao.isProcessed(it.id) }
            if (shots.isEmpty()) {
                if (prefs.lastScanSec == 0L) prefs.lastScanSec = System.currentTimeMillis() / 1000
                _progress.value = Progress(lastResult = "Новых скриншотов нет")
                return
            }
            var created = 0
            withAnalyzers { ocr, llm ->
                shots.forEachIndexed { i, shot ->
                    coroutineContext.ensureActive()
                    _progress.value = _progress.value.copy(
                        step = "Разбираю скрин ${i + 1} из ${shots.size}", done = i, total = shots.size, created = created,
                    )
                    try {
                        processOne(ocr, llm, shot.id, shot.uri, shot.dateAddedSec * 1000)
                        created++
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                    }
                    dao.markProcessed(Processed(shot.id))
                    prefs.lastScanSec = maxOf(prefs.lastScanSec, shot.dateAddedSec)
                }
            }
            _progress.value = Progress(lastResult = "Готово! Новых карточек: $created")
        } catch (e: kotlinx.coroutines.CancellationException) {
            _progress.value = Progress(lastResult = "Остановлено")
            throw e
        } catch (e: SecurityException) {
            _progress.value = Progress(lastResult = "Нет доступа к фото. Разреши его в настройках")
        } catch (e: Exception) {
            _progress.value = Progress(lastResult = "Ошибка: ${e.message}")
        }
    }

    private suspend fun withAnalyzers(block: suspend (Ocr, LlmAnalyzer?) -> Unit) {
        val ocr = Ocr(app)
        var llm: LlmAnalyzer? = null
        try {
            if (app.prefs.useAi && app.models.isReady) {
                _progress.value = _progress.value.copy(step = "Просыпается ИИ (до полминуты)…")
                llm = runCatching { LlmAnalyzer.open(app, app.models.modelFile) }.getOrNull()
            }
            block(ocr, llm)
        } finally {
            withContext(Dispatchers.IO) {
                runCatching { llm?.close() }
                runCatching { ocr.close() }
            }
        }
    }

    private suspend fun processOne(ocr: Ocr, llm: LlmAnalyzer?, mediaId: Long, uri: Uri, takenAtMs: Long) {
        val bmp = ScreenshotSource.loadBitmap(app, uri)
        val text = try { ocr.read(bmp) } finally { bmp.recycle() }
        val cats = app.categories.value
        val rules = RuleAnalyzer.analyze(text, cats)
        val result: Analysis = llm?.let { runCatching { it.analyze(text, rules, cats) }.getOrNull() } ?: rules
        app.db.cards().insert(
            Card(
                mediaId = mediaId,
                imageUri = uri.toString(),
                takenAt = takenAtMs,
                category = result.category,
                title = result.title,
                summary = result.summary,
                action = result.action,
                details = result.details,
                link = result.link,
                ocrText = text,
                source = result.source,
            )
        )
    }
}
