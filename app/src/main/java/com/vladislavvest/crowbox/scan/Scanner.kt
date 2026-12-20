package com.vladislavvest.crowbox.scan

import android.net.Uri
import com.vladislavvest.crowbox.CrowApp
import com.vladislavvest.crowbox.ai.Analysis
import com.vladislavvest.crowbox.ai.LlmAnalyzer
import com.vladislavvest.crowbox.ai.RuleAnalyzer
import com.vladislavvest.crowbox.data.Card
import com.vladislavvest.crowbox.data.Category
import com.vladislavvest.crowbox.data.Processed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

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
        /** Есть новые карточки — показать результат зелёным. */
        val added: Boolean = false,
    )

    private val _progress = MutableStateFlow(Progress())
    val progress: StateFlow<Progress> = _progress
    private var job: Job? = null

    /** @param rescan пересмотреть и уже проверенные скрины (если их карточек больше нет). */
    fun start(rescan: Boolean = false) {
        if (job?.isActive == true) return
        app.refiner.pause()
        job = app.scope.launch(Dispatchers.IO) {
            runScan(rescan)
            app.refiner.startIfAuto()
        }
    }

    fun cancel() {
        job?.cancel()
        _progress.value = _progress.value.copy(running = false, lastResult = "Остановлено")
    }

    /** Разобрать одну картинку, выбранную вручную. */
    fun addManual(uri: Uri) {
        app.refiner.pause()
        val before = job
        job = app.scope.launch(Dispatchers.IO) {
            // Сначала копия: доступ к присланной картинке у приложения временный
            val dir = java.io.File(app.filesDir, "manual").apply { mkdirs() }
            val copy = java.io.File(dir, "shot_${System.nanoTime()}.img")
            val copied = runCatching {
                app.contentResolver.openInputStream(uri)!!.use { inp -> copy.outputStream().use { inp.copyTo(it) } }
            }.isSuccess
            before?.join() // если идёт проверка скринов или другая картинка, дождёмся
            if (!copied) {
                _progress.value = Progress(lastResult = "Не получилось открыть картинку")
                return@launch
            }
            _progress.value = Progress(running = true, step = "Читаю картинку…", total = 1)
            addedByCat.clear()
            try {
                known = app.db.cards().allOnce().toMutableList()
                var made = false
                withAnalyzers { ocr, _ ->
                    val (text, heads) = readText(ocr, Uri.fromFile(copy))
                    made = saveLock.withLock { save(text, mediaId = 0, uri = Uri.fromFile(copy), takenAtMs = System.currentTimeMillis(), headlines = heads) }
                }
                if (!made) copy.delete()
                _progress.value = Progress(
                    lastResult = if (made) "Карточка готова: ${addedSummary()}" else "Такая карточка уже есть, копию не делаю",
                    added = made,
                )
                app.refiner.startIfAuto()
            } catch (e: Exception) {
                _progress.value = Progress(lastResult = "Не получилось: ${e.message}")
            }
        }
    }

    private suspend fun runScan(rescan: Boolean) {
        val prefs = app.prefs
        val dao = app.db.cards()
        _progress.value = Progress(running = true, step = "Ищу новые скриншоты…")
        try {
            var since = prefs.lastScanSec
            if (since == 0L) since = System.currentTimeMillis() / 1000 - prefs.firstScanDays * 86_400L
            val access = ScreenshotSource.access(app)
            val (found, seen) = ScreenshotSource.newShots(app, since, prefs.screenshotBuckets)
            val shots = if (rescan) {
                // заново: пропускаем только скрины, у которых карточка ещё есть
                val withCards = dao.allOnce().map { it.mediaId }.toSet()
                found.filterNot { it.id in withCards }
            } else {
                found.filterNot { dao.isProcessed(it.id) }
            }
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
            var done = 0
            addedByCat.clear()
            known = dao.allOnce().toMutableList()
            // Читаем несколько скринов одновременно: у телефона несколько ядер
            val workers = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 3)
            val next = java.util.concurrent.atomic.AtomicInteger(0)
            _progress.value = _progress.value.copy(step = "Разбираю скрины: 0 из ${shots.size}", total = shots.size)
            coroutineScope {
                repeat(workers) {
                    launch(Dispatchers.Default) {
                        withAnalyzers { ocr, _ ->
                            while (true) {
                                ensureActive()
                                val i = next.getAndIncrement()
                                if (i >= shots.size) break
                                val shot = shots[i]
                                val read = runCatching { readText(ocr, shot.uri) }.getOrNull()
                                saveLock.withLock {
                                    if (read != null) {
                                        if (save(read.first, shot.id, shot.uri, shot.dateAddedSec * 1000, read.second)) created++ else dupes++
                                    }
                                    dao.markProcessed(Processed(shot.id))
                                    done++
                                    _progress.value = _progress.value.copy(
                                        step = "Разбираю скрины: $done из ${shots.size}", done = done, created = created,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            shots.maxOfOrNull { it.dateAddedSec }?.let {
                prefs.lastScanSec = minOf(System.currentTimeMillis() / 1000, maxOf(prefs.lastScanSec, it))
            }
            _progress.value = Progress(
                lastResult = (if (created > 0) "Добавлено карточек: $created. ${addedSummary()}" else "Новых карточек нет") +
                    if (dupes > 0) "\nЕщё $dupes скринов оказались повторами того, что уже есть, их пропустил" else "",
                added = created > 0,
            )
            if (created > 0) com.vladislavvest.crowbox.ui.Sfx.caw()
        } catch (e: kotlinx.coroutines.CancellationException) {
            _progress.value = Progress(lastResult = "Остановлено")
            throw e
        } catch (e: SecurityException) {
            _progress.value = Progress(lastResult = "Нет доступа к фото. Разреши его в настройках")
        } catch (e: Exception) {
            _progress.value = Progress(lastResult = "Ошибка: ${e.message}")
        }
    }

    /**
     * Сначала быстро: распознаём текст и делаем карточки по правилам.
     * ИИ потом спокойно уточняет их в фоне (см. AiRefiner), не задерживая сканирование.
     */
    private suspend fun withAnalyzers(block: suspend (Ocr, LlmAnalyzer?) -> Unit) {
        val ocr = Ocr(app)
        try {
            block(ocr, null)
        } finally {
            withContext(Dispatchers.IO) { runCatching { ocr.close() } }
        }
    }

    /** Карточки, которые уже есть (для поиска повторов). */
    private var known: MutableList<Card> = mutableListOf()

    private val saveLock = Mutex()

    /** Сколько карточек добавлено в каждую категорию за эту проверку. */
    private val addedByCat = LinkedHashMap<String, Int>()

    private fun addedSummary(): String = addedByCat.entries.sortedByDescending { it.value }
        .joinToString(", ") { (k, n) -> app.catOf(k).let { "${it.emoji} ${it.title} +$n" } }

    /** Текст или ссылка, присланные через «Поделиться». */
    fun addText(text: String) {
        app.scope.launch(Dispatchers.IO) {
            LinkPreview.sharedLink(text)?.let { (url, hint) -> addLink(url, hint); return@launch }
            saveLock.withLock {
                addedByCat.clear()
                known = app.db.cards().allOnce().toMutableList()
                val made = save(text.trim(), mediaId = 0, uri = null, takenAtMs = System.currentTimeMillis())
                _progress.value = Progress(
                    lastResult = if (made) "Добавлено из «Поделиться»: ${addedSummary()}" else "Такая карточка уже есть",
                    added = made,
                )
            }
            app.refiner.startIfAuto()
        }
    }

    /** Из ссылки и её превью — готовая карточка (без id). */
    private fun linkCard(url: String, fetched: LinkPreview.Preview?, base: Card, hint: String = ""): Card {
        val link = LinkPreview.tidyUrl(url)
        // со страницы ничего не пришло, но приложение прислало подпись — берём её
        // подпись от приложения (обычно точное название ролика) важнее заголовка страницы
        val f = fetched?.takeIf { it.title.isNotBlank() }
        val p = when {
            hint.isNotBlank() -> LinkPreview.Preview(
                hint,
                listOfNotNull(f?.title?.takeIf { !it.equals(hint, true) }, f?.description).filter { it.isNotBlank() }.joinToString(". "),
                f?.image.orEmpty(), LinkPreview.siteName(url),
            )
            else -> f
        }
        if (p == null) {
            return base.copy(
                category = Category.OTHER.name, title = LinkPreview.placeholder(url),
                summary = "Название подтяну, когда появится интернет", link = link, source = "link", ocrText = "",
            )
        }
        val text = listOf(p.title, p.description).filter { it.isNotBlank() }.joinToString("\n")
        val a = RuleAnalyzer.analyze(text, app.categories.value, listOf(p.title).filter { it.isNotBlank() })
        val title = p.title.ifBlank { a.title }.take(90)
        val summary = p.description.takeIf { it.isNotBlank() && !it.equals(p.title, true) }
            ?.let { if (it.length > 140) it.take(137).trimEnd() + "…" else it } ?: a.summary
        val image = LinkPreview.downloadImage(p.image, java.io.File(app.filesDir, "manual"))
        return base.copy(
            category = a.category, title = title, summary = summary, action = a.action, details = a.details,
            link = link, ocrText = text, source = "rules",
            imageUri = image?.let { Uri.fromFile(it).toString() } ?: base.imageUri,
        )
    }

    /** Прислали ссылку: заглядываем на страницу за названием и превью. */
    private suspend fun addLink(url: String, hint: String = "") {
        _progress.value = Progress(running = true, step = "Ворон заглядывает по ссылке…", total = 1)
        val p = LinkPreview.fetch(url)
        saveLock.withLock {
            addedByCat.clear()
            val dao = app.db.cards()
            val link = LinkPreview.tidyUrl(url)
            if (dao.allOnce().any { it.link.isNotBlank() && LinkPreview.tidyUrl(it.link) == link }) {
                _progress.value = Progress(lastResult = "Такая ссылка уже есть", added = false)
                return
            }
            val card = linkCard(url, p, Card(takenAt = System.currentTimeMillis(), fresh = 2), hint)
            dao.insert(card)
            app.addShinies(com.vladislavvest.crowbox.data.Nest.PER_CARD)
            addedByCat[card.category] = 1
            _progress.value = Progress(
                lastResult = if (card.source == "link") "Ссылка сохранена в «Другое». Название подтяну, когда появится интернет"
                else "Добавлено из «Поделиться»: ${addedSummary()}",
                added = true,
            )
        }
        app.refiner.startIfAuto()
    }

    /** Ссылки, сохранённые без интернета: пробуем ещё раз достать название. */
    fun retryLinks() {
        app.scope.launch(Dispatchers.IO) {
            val dao = app.db.cards()
            dao.allOnce().filter { it.link.isNotBlank() && (it.source == "link" || (it.source != "manual" && (it.title.startsWith("http") || (it.title.endsWith("Скриншот") && it.mediaId == 0L && it.imageUri.isBlank())))) }.forEach { c ->
                val p = LinkPreview.fetch(c.link) ?: return@forEach
                val upd = linkCard(c.link, p, c)
                if (upd.source != "link") saveLock.withLock { dao.update(upd.copy(fresh = 2, imageUri = upd.imageUri.ifBlank { c.imageUri })) }
            }
        }
    }

    /** Текст скрина и его самые крупные строки (заголовки). */
    private fun readText(ocr: Ocr, uri: Uri): Pair<String, List<String>> {
        val bmp = ScreenshotSource.loadBitmap(app, uri)
        return try { ocr.read(bmp) to ocr.headlines } finally { bmp.recycle() }
    }

    /** @return false, если такая карточка уже есть и копию делать не надо. */
    private suspend fun save(text: String, mediaId: Long, uri: Uri?, takenAtMs: Long, headlines: List<String> = emptyList()): Boolean {
        val cats = app.categories.value
        var result: Analysis = RuleAnalyzer.analyze(text, cats, headlines)
        if (uri == null && result.title.contains("Картинка")) {
            // короткий текст или ссылка из «Поделиться»: название — первая строка
            val first = text.lineSequence().map { it.trim() }.firstOrNull { it.isNotBlank() } ?: return false
            result = result.copy(title = first.take(60), summary = "Прислано через «Поделиться»")
        }
        if (known.any { Dedup.sameText(it.ocrText, text) }) return false
        if (known.any { Dedup.sameTitle(it.title, result.title) && it.category == result.category }) return false
        val card = Card(
            mediaId = mediaId,
            imageUri = uri?.toString() ?: "",
            takenAt = takenAtMs,
            category = result.category,
            title = result.title,
            summary = result.summary,
            action = result.action,
            details = result.details,
            link = result.link,
            ocrText = text,
            source = result.source,
            fresh = 2,
        )
        val id = app.db.cards().insert(card)
        app.addShinies(com.vladislavvest.crowbox.data.Nest.PER_CARD)
        known += card.copy(id = id)
        addedByCat[result.category] = (addedByCat[result.category] ?: 0) + 1
        return true
    }
}
