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
        /** Доступ дан только к части фото — показать кнопку «Разрешить все». */
        val needFullAccess: Boolean = false,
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
                known = app.db.cards().allOnce().toMutableList()
                var made = false
                withAnalyzers { ocr, llm ->
                    made = processOne(ocr, llm, mediaId = 0, uri = Uri.fromFile(copy), takenAtMs = System.currentTimeMillis())
                }
                if (!made) copy.delete()
                _progress.value = Progress(lastResult = if (made) "Карточка готова" else "Такая карточка уже есть, копию не делаю")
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
            val access = ScreenshotSource.access(app)
            val (found, seen) = ScreenshotSource.newShots(app, since, prefs.screenshotBuckets)
            val shots = found.filterNot { dao.isProcessed(it.id) }
            if (shots.isEmpty()) {
                if (prefs.lastScanSec == 0L) prefs.lastScanSec = System.currentTimeMillis() / 1000
                val days = ((System.currentTimeMillis() / 1000 - since) / 86_400).coerceAtLeast(1)
                val period = if (since <= 1L) "за всё время" else "за последние $days дн."
                _progress.value = when {
                    access == Access.PARTIAL -> Progress(
                        lastResult = "Телефону разрешено показывать мне только выбранные фото, поэтому скринов я не вижу. " +
                            "Нажми кнопку ниже и выбери «Разрешить все».",
                        needFullAccess = true,
                    )
                    found.isNotEmpty() -> Progress(lastResult = "Новых скриншотов нет: все ${found.size} шт. $period уже разобраны")
                    seen > 0 -> Progress(
                        lastResult = "Вижу $seen картинок $period, но не понял, какие из них скриншоты. " +
                            "Выбери папку со скринами: Меню ☰ → Скриншоты → Папки."
                    )
                    else -> Progress(lastResult = "Новых картинок $period нет. Можно пересмотреть скрины за больший срок в Меню ☰ → Скриншоты.")
                }
                return
            }
            var created = 0
            var dupes = 0
            known = dao.allOnce().toMutableList()
            withAnalyzers { ocr, llm ->
                shots.forEachIndexed { i, shot ->
                    coroutineContext.ensureActive()
                    _progress.value = _progress.value.copy(
                        step = "Разбираю скрин ${i + 1} из ${shots.size}", done = i, total = shots.size, created = created,
                    )
                    try {
                        if (processOne(ocr, llm, shot.id, shot.uri, shot.dateAddedSec * 1000)) created++ else dupes++
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                    }
                    dao.markProcessed(Processed(shot.id))
                    prefs.lastScanSec = minOf(System.currentTimeMillis() / 1000, maxOf(prefs.lastScanSec, shot.dateAddedSec))
                }
            }
            _progress.value = Progress(
                lastResult = "Готово! Новых карточек: $created" + if (dupes > 0) ". Повторы пропущены: $dupes" else ""
            )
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
                app.prefs.aiLoading = true
                llm = runCatching { LlmAnalyzer.open(app, app.models.modelFile) }.getOrNull()
            }
            block(ocr, llm)
        } finally {
            app.prefs.aiLoading = false
            withContext(Dispatchers.IO) {
                runCatching { llm?.close() }
                runCatching { ocr.close() }
            }
        }
    }

    /** Карточки, которые уже есть (для поиска повторов). */
    private var known: MutableList<Card> = mutableListOf()

    /** @return false, если такая карточка уже есть и копию делать не надо. */
    private suspend fun processOne(ocr: Ocr, llm: LlmAnalyzer?, mediaId: Long, uri: Uri, takenAtMs: Long): Boolean {
        val bmp = ScreenshotSource.loadBitmap(app, uri)
        val text = try { ocr.read(bmp) } finally { bmp.recycle() }
        val cats = app.categories.value
        val rules = RuleAnalyzer.analyze(text, cats)
        if (known.any { Dedup.sameText(it.ocrText, text) }) return false
        val result: Analysis = llm?.let { runCatching { it.analyze(text, rules, cats) }.getOrNull() } ?: rules
        if (known.any { Dedup.sameTitle(it.title, result.title) && it.category == result.category }) return false
        val card = Card(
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
        val id = app.db.cards().insert(card)
        known += card.copy(id = id)
        return true
    }
}
