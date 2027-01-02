package com.vladislavvest.crowbox.scan

import com.vladislavvest.crowbox.tr

import android.net.Uri
import com.vladislavvest.crowbox.CrowApp
import com.vladislavvest.crowbox.ai.Analysis
import com.vladislavvest.crowbox.ai.LlmAnalyzer
import com.vladislavvest.crowbox.ai.RuleAnalyzer
import com.vladislavvest.crowbox.ai.Subscription
import com.vladislavvest.crowbox.data.Card
import com.vladislavvest.crowbox.data.Category
import com.vladislavvest.crowbox.data.Processed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext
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
        /** Есть картинки не из папки скринов: показать кнопку выбора папки. */
        val askFolder: Boolean = false,
        /** Есть новые карточки — показать результат зелёным. */
        val added: Boolean = false,
        /** Чем занят или что закончил (раздел crow_deeds): об этом ворон и пошутит. */
        val deed: String? = null,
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
            scanDocs()
            app.refiner.startIfAuto()
        }
    }

    /** Искать ли документы на телефоне (включается кнопкой на главном). */
    val docsOn = MutableStateFlow(app.prefs.docsOn)

    fun setDocsOn(on: Boolean) {
        app.prefs.docsOn = on
        docsOn.value = on
    }

    /** Человек выбрал, за какое время разобрать документы, которые уже лежат на телефоне. */
    fun enableDocs(files: List<java.io.File>, days: Int) {
        app.refiner.pause()
        val before = job
        job = app.scope.launch(Dispatchers.IO) {
            before?.join()
            DocFolders.choose(app.prefs, files, days, app.db.cards().allOnce().map { it.file }.toSet())
            setDocsOn(true)
            _progress.value = Progress(lastResult = tr("Готово. Новые документы буду находить сам", "Done. I'll find new documents by myself"))
            scanDocs()
            app.refiner.startIfAuto()
        }
    }

    /** Свои папки, где ворон ищет документы кроме «Загрузок» и «Документов». */
    val docFolders = MutableStateFlow(app.prefs.docFolders)

    /** Добавить папку и разобрать в ней документы [files] за выбранный срок. */
    fun addDocFolder(dir: java.io.File, files: List<java.io.File>, days: Int) {
        app.refiner.pause()
        docFolders.value = DocFolders.plus(docFolders.value, dir)
        val before = job
        job = app.scope.launch(Dispatchers.IO) {
            // начатая проверка дочитывает своё; папку запоминаем, даже если остановят следующую
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                before?.join()
                DocFolders.chooseMore(app.prefs, files, days, app.db.cards().allOnce().map { it.file }.toSet())
                app.prefs.docFolders = docFolders.value
            }
            _progress.value = Progress(lastResult = tr("Добавил папку «${dir.name}»", "Added the folder «${dir.name}»"))
            scanDocs()
            app.refiner.startIfAuto()
        }
    }

    /** Больше туда не смотреть. Карточки, которые уже есть, остаются. */
    fun removeDocFolder(path: String) {
        docFolders.value -= path
        app.prefs.docFolders = docFolders.value
    }

    /** Новые PDF, Word и Excel в папках с документами: читаем на месте, сам файл не копируем. */
    private suspend fun scanDocs() {
        if (!docsOn.value || !DocFolders.granted(app)) return
        val before = _progress.value
        var current: java.io.File? = null
        try {
            val all = DocFolders.list(app.prefs.docFolders)
            val seen = app.prefs.docsSeen
            val fresh = all.filter { it.path !in seen }
            if (fresh.isEmpty()) return
            addedByCat.clear()
            var made = 0
            var bad = 0
            fresh.forEachIndexed { i, f ->
                coroutineContext.ensureActive()
                _progress.value = Progress(running = true, deed = "read", done = i, total = fresh.size, step = tr("Читаю документы: ${i + 1} из ${fresh.size}", "Reading documents: ${i + 1} of ${fresh.size}"))
                // отмечаем заранее: если файл уронит приложение, второй раз за него не возьмёмся
                current = f
                app.prefs.docsSeen = app.prefs.docsSeen + f.path
                val dir = newDocDir()
                var keep = false
                try {
                    val r = DocReader(app).read(f, java.io.File(dir, "page.jpg"))
                    val (_, isNew) = saveDoc(r, f.name, f.path, f.lastModified())
                    keep = isNew && r.preview != null
                    if (isNew) made++
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    bad++
                } finally {
                    if (!keep) dir.deleteRecursively()
                }
                current = null
            }
            // удалённые с телефона файлы помнить незачем
            val alive = all.map { it.path }.toSet()
            app.prefs.docsSeen = app.prefs.docsSeen.filter { it in alive }.toSet()
            val lines = listOfNotNull(
                if (made > 0) tr("Документы разобраны: ${addedSummary()}", "Documents sorted: ${addedSummary()}") else null,
                if (bad > 0) tr("Не смог прочитать документов: $bad (под паролем или повреждены)", "Couldn't read documents: $bad (password-protected or damaged)") else null,
                before.lastResult,
            )
            _progress.value = before.copy(running = false, lastResult = lines.joinToString("\n").ifBlank { null }, added = before.added || made > 0, deed = if (made > 0) "docs" else before.deed)
            if (made > 0 && !before.added) com.vladislavvest.crowbox.ui.Sfx.caw()
        } catch (e: kotlinx.coroutines.CancellationException) {
            // остановили на середине файла: вернёмся к нему в следующий раз
            current?.let { app.prefs.docsSeen = app.prefs.docsSeen - it.path }
            _progress.value = Progress(lastResult = tr("Остановлено", "Stopped"))
            throw e
        } catch (e: Exception) {
            _progress.value = before
        }
    }

    /** Дождаться, пока закончится проверка скринов (для разбора в фоне). */
    suspend fun awaitIdle() { job?.join() }

    fun cancel() {
        job?.cancel()
        _progress.value = _progress.value.copy(running = false, lastResult = tr("Остановлено", "Stopped"))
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
                _progress.value = Progress(lastResult = tr("Не получилось открыть картинку", "Couldn't open the picture"))
                return@launch
            }
            _progress.value = Progress(running = true, deed = "scan", step = tr("Читаю картинку…", "Reading the picture…"), total = 1)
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
                    lastResult = if (made) tr("Карточка готова: ${addedSummary()}", "Card ready: ${addedSummary()}") else tr("Такая карточка уже есть, копию не делаю", "This card already exists, not making a copy"),
                    added = made, deed = if (made) "new" else null,
                )
                app.refiner.startIfAuto()
            } catch (e: Exception) {
                _progress.value = Progress(lastResult = tr("Не получилось: ${e.message}", "Didn't work: ${e.message}"))
            }
        }
    }

    /** Файлы из «Поделиться»: картинки разбираем как скрины, PDF, Word и Excel — как документы. */
    fun addShared(uris: List<Uri>, intentType: String?) {
        val (images, docs) = uris.partition { u ->
            (runCatching { app.contentResolver.getType(u) }.getOrNull() ?: intentType.orEmpty()).startsWith("image/")
        }
        images.forEach { addManual(it) }
        if (docs.isNotEmpty()) addDocs(docs)
    }

    /** Карточка, которую надо сразу показать: прислали один документ и он разобран (или уже был). */
    val openCard = MutableStateFlow<Long?>(null)

    /** Папка документов: у каждого своя подпапка, чтобы имя файла осталось как было. */
    private val docsDir get() = java.io.File(app.filesDir, "docs")

    private fun newDocDir() = java.io.File(docsDir, java.util.UUID.randomUUID().toString().take(12)).apply { mkdirs() }

    private fun displayName(uri: Uri): String = runCatching {
        app.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment.orEmpty()

    private fun addDocs(uris: List<Uri>) {
        app.refiner.pause()
        val before = job
        job = app.scope.launch(Dispatchers.IO) {
            // Сначала копии: доступ к присланным файлам у приложения временный
            val incoming = uris.map { uri ->
                val dir = newDocDir()
                Triple(dir, displayName(uri), runCatching {
                    app.contentResolver.openInputStream(uri)!!.use { inp -> java.io.File(dir, "in.tmp").outputStream().use { out -> copyLimited(inp, out) } }
                }.exceptionOrNull())
            }
            val kept = HashSet<java.io.File>()
            try {
                before?.join()
                addedByCat.clear()
                val problems = LinkedHashSet<String>()
                var made = 0
                var last = 0L
                incoming.forEachIndexed { i, (dir, shown, copyError) ->
                    ensureActive()
                    _progress.value = Progress(
                        running = true, deed = "read", done = i, total = incoming.size,
                        step = if (incoming.size == 1) tr("Ворон читает документ…", "The crow is reading the document…") else tr("Ворон читает документы: ${i + 1} из ${incoming.size}", "The crow is reading documents: ${i + 1} of ${incoming.size}"),
                    )
                    try {
                        copyError?.let { throw it }
                        val (id, isNew) = readDoc(dir, shown)
                        last = id
                        if (isNew) { made++; kept += dir } else problems += tr("Такой документ уже есть, копию не делаю", "This document already exists, not making a copy")
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        // большой документ может не поместиться в память (OutOfMemoryError) — говорим, а не падаем
                        problems += docProblem(e)
                    }
                }
                val ready = if (made > 0) tr("Документы разобраны: ${addedSummary()}", "Documents sorted: ${addedSummary()}") else null
                _progress.value = Progress(lastResult = (listOfNotNull(ready) + problems).joinToString("\n"), added = made > 0, deed = if (made > 0) "docs" else null)
                if (incoming.size == 1 && last > 0) openCard.value = last
                app.refiner.startIfAuto()
            } finally {
                incoming.forEach { (dir, _, _) -> if (dir !in kept) dir.deleteRecursively() }
            }
        }
    }

    /** Один документ: прочитать, назвать, положить в папку. @return карточка и новая ли она. */
    private suspend fun readDoc(dir: java.io.File, shown: String): Pair<Long, Boolean> {
        val raw = java.io.File(dir, "in.tmp")
        val r = DocReader(app).read(raw, java.io.File(dir, "page.jpg"))
        val base = shown.substringAfterLast('/').replace(Regex("[\\\\:*?\"<>|\\p{Cntrl}]"), " ").trim().trimStart('.').ifBlank { "document" }
        val name = (if (base.endsWith("." + r.kind.ext, true)) base.dropLast(r.kind.ext.length + 1) else base).take(80) + "." + r.kind.ext
        check(raw.renameTo(java.io.File(dir, name))) { "rename" }
        return saveDoc(r, name, "${dir.name}/$name", System.currentTimeMillis())
    }

    /** @param path где лежит файл: внутри docs/ (прислали) или полный путь (нашёл на телефоне). */
    private suspend fun saveDoc(r: DocReader.Result, name: String, path: String, at: Long): Pair<Long, Boolean> {
        val a = com.vladislavvest.crowbox.ai.DocAnalyzer.analyze(r.text, name, r.pages, app.categories.value)
        return saveLock.withLock {
            known = app.db.cards().allOnce().toMutableList()
            val isNew = insert(a, r.text, mediaId = 0, uri = r.preview?.let { Uri.fromFile(it) }, takenAtMs = at, file = path)
            lastCard to isNew
        }
    }

    private fun docProblem(e: Throwable): String = when {
        e is TooBig -> tr("Файл слишком большой, беру до $MAX_DOC_MB МБ", "The file is too big, the limit is $MAX_DOC_MB MB")
        e is DocText.Unsupported && e.reason == DocText.Reason.PASSWORD -> tr("Документ под паролем, ворон не может его открыть", "The document is password-protected, the crow can't open it")
        e is DocText.Unsupported && e.reason == DocText.Reason.OLD_EXCEL -> tr("Это старый Excel (.xls). Сохрани таблицу как .xlsx и добавь ещё раз", "This is an old Excel file (.xls). Save it as .xlsx and add it again")
        e is DocText.Unsupported -> tr("Такой файл ворон читать не умеет. Понимает PDF, Word, Excel и картинки", "The crow can't read this file. It understands PDF, Word, Excel and pictures")
        else -> tr("Не получилось прочитать документ", "Couldn't read the document")
    }

    private class TooBig : Exception()

    private fun copyLimited(inp: java.io.InputStream, out: java.io.OutputStream) {
        val buf = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = inp.read(buf)
            if (n < 0) return
            total += n
            if (total > MAX_DOC_MB * 1024L * 1024L) throw TooBig()
            out.write(buf, 0, n)
        }
    }

    /** Файлы удалённых карточек: убираем при запуске, спустя сутки (раньше карточку ещё можно вернуть). */
    suspend fun cleanDocs() {
        val dirs = docsDir.listFiles() ?: return
        // у найденных на телефоне здесь только картинка первой страницы
        val used = app.db.cards().allOnce().flatMap { c ->
            listOf(c.file.substringBefore('/'), c.imageUri.substringAfter("/docs/", "").substringBefore('/'))
        }.toSet()
        dirs.filter { it.name !in used && System.currentTimeMillis() - it.lastModified() > 86_400_000L }.forEach { it.deleteRecursively() }
    }

    private suspend fun runScan(rescan: Boolean) {
        val prefs = app.prefs
        val dao = app.db.cards()
        _progress.value = Progress(running = true, deed = "scan", step = tr("Ищу новые скриншоты…", "Looking for new screenshots…"))
        try {
            // убираем карточки без скрина, только пока человек смотрит: иначе он не увидит «Вернуть»
            if (prefs.bgSince == 0L) runCatching { Gone.clean(app) }
            var since = prefs.lastScanSec
            if (since == 0L) since = System.currentTimeMillis() / 1000 - prefs.firstScanDays * 86_400L
            val access = ScreenshotSource.access(app)
            val (found, allNew) = ScreenshotSource.newShots(app, since, prefs.screenshotBuckets)
            val seen = allNew.size
            // в каких папках лежат новые картинки, которые ворон не принял за скрины
            val otherFolders = allNew.filter { s -> found.none { it.id == s.id } }.map { it.bucket.ifBlank { "?" } }.distinct().take(3).joinToString(", ") { "«$it»" }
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
                val period = when {
                    since <= 1L -> tr("за всё время", "for all time")
                    !rescan && prefs.lastScanSec != 0L -> tr("с прошлой проверки", "since the last check")
                    days == 1L -> tr("за последний день", "for the last day")
                    else -> tr("за последние $days ${dayWord(days)}", "for the last $days days")
                }
                // скрины раньше уже находились: пара новых обычных картинок (фото, сохранёнки) — не повод звать выбирать папку
                val shotsFoundBefore = prefs.screenshotBuckets.isNotEmpty() || dao.allOnce().any { it.mediaId != 0L }
                _progress.value = when {
                    access == Access.PARTIAL -> Progress(
                        lastResult = tr("Телефону разрешено показывать мне только выбранные фото, поэтому скринов я не вижу. ", "The phone lets me see only selected photos, so I can't see screenshots. ") +
                            tr("Нажми кнопку ниже и выбери «Разрешить все».", "Tap the button below and choose «Allow all»."),
                        needFullAccess = true,
                    )
                    found.isNotEmpty() -> Progress(lastResult = tr("Новых скриншотов нет: все ${found.size} шт. $period уже разобраны", "No new screenshots: all ${found.size} $period are already sorted"), deed = "none")
                    seen > 0 && shotsFoundBefore -> Progress(
                        lastResult = tr("Новых скринов нет, в $otherFolders просто картинки", "No new screenshots, just pictures in $otherFolders"), deed = "none",
                        askFolder = true,
                    )
                    seen > 0 -> Progress(
                        lastResult = tr("Вижу $seen ${pictureWord(seen)} $period, но не понял, какие из них скриншоты", "I see $seen pictures $period, but can't tell which are screenshots"),
                        askFolder = true,
                    )
                    else -> Progress(lastResult = tr("Новых картинок $period нет. Скрины постарше разберу кнопкой «За период».", "No new pictures $period. For older screenshots tap «By period»."), deed = "none")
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
            _progress.value = _progress.value.copy(step = tr("Разбираю скрины: 0 из ${shots.size}", "Sorting screenshots: 0 of ${shots.size}"), total = shots.size)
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
                                        step = tr("Разбираю скрины: $done из ${shots.size}", "Sorting screenshots: $done of ${shots.size}"), done = done, created = created,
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
                lastResult = (if (created > 0) tr("Добавлено карточек: $created. ${addedSummary()}", "Cards added: $created. ${addedSummary()}") else tr("Новых карточек нет", "No new cards")) +
                    if (dupes > 0) tr("\nЕщё $dupes ${ruForm(dupes.toLong(), "скрин уже есть", "скрина уже есть", "скринов уже есть")} среди карточек, пропустил", "\nSkipped $dupes, already among your cards") else "",
                added = created > 0, deed = if (created > 0) "new" else "none",
            )
            if (created > 0) com.vladislavvest.crowbox.ui.Sfx.caw()
        } catch (e: kotlinx.coroutines.CancellationException) {
            _progress.value = Progress(lastResult = tr("Остановлено", "Stopped"))
            throw e
        } catch (e: SecurityException) {
            _progress.value = Progress(lastResult = tr("Нет доступа к фото. Разреши его в настройках", "No photo access. Allow it in settings"))
        } catch (e: Exception) {
            _progress.value = Progress(lastResult = tr("Ошибка: ${e.message}", "Error: ${e.message}"))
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

    /** Последняя сохранённая карточка или та, повтором которой оказалась новая (меняется под [saveLock]). */
    private var lastCard = 0L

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
                    lastResult = if (made) tr("Добавлено из «Поделиться»: ${addedSummary()}", "Added via «Share»: ${addedSummary()}") else tr("Такая карточка уже есть", "This card already exists"),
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
                summary = tr("Название подтяну, когда появится интернет", "I'll fetch the title when the internet is back"), link = link, source = "link", ocrText = "",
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
        _progress.value = Progress(running = true, step = tr("Ворон заглядывает по ссылке…", "The crow is peeking at the link…"), total = 1)
        val p = LinkPreview.fetch(url)
        saveLock.withLock {
            addedByCat.clear()
            val dao = app.db.cards()
            val link = LinkPreview.tidyUrl(url)
            if (dao.allOnce().any { it.link.isNotBlank() && LinkPreview.tidyUrl(it.link) == link }) {
                _progress.value = Progress(lastResult = tr("Такая ссылка уже есть", "This link is already saved"), added = false)
                return
            }
            val card = linkCard(url, p, Card(takenAt = System.currentTimeMillis(), fresh = 2), hint)
            dao.insert(card)
            app.addShinies(com.vladislavvest.crowbox.data.Nest.PER_CARD)
            addedByCat[card.category] = 1
            _progress.value = Progress(
                lastResult = if (card.source == "link") tr("Ссылка сохранена в «Другое». Название подтяну, когда появится интернет", "Link saved to «Other». I'll fetch the title when the internet is back")
                else tr("Добавлено из «Поделиться»: ${addedSummary()}", "Added via «Share»: ${addedSummary()}"),
                added = true,
            )
        }
        app.refiner.startIfAuto()
    }

    /** Ссылки, сохранённые без интернета: пробуем ещё раз достать название. */
    fun retryLinks() {
        app.scope.launch(Dispatchers.IO) {
            val dao = app.db.cards()
            dao.allOnce().filter { it.link.isNotBlank() && (it.source == "link" || (!it.folderByHand && (it.title.startsWith("http") || ((it.title.endsWith("Скриншот") || it.title.endsWith("Screenshot")) && it.mediaId == 0L && it.imageUri.isBlank())))) }.forEach { c ->
                val p = LinkPreview.fetch(c.link) ?: return@forEach
                val upd = linkCard(c.link, p, c)
                if (upd.source != "link") saveLock.withLock {
                    // пока ходили в интернет, человек мог удалить карточку или подписать её
                    val now = dao.byIdOnce(c.id) ?: return@withLock
                    dao.update(upd.copy(fresh = 2, imageUri = upd.imageUri.ifBlank { c.imageUri }, done = now.done, why = now.why, sorted = now.sorted))
                }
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
        if (uri == null && (result.title.contains("Картинка") || result.title.contains("Picture"))) {
            // короткий текст или ссылка из «Поделиться»: название — первая строка
            val first = text.lineSequence().map { it.trim() }.firstOrNull { it.isNotBlank() } ?: return false
            result = result.copy(title = first.take(60), summary = tr("Прислано через «Поделиться»", "Sent via «Share»"))
        }
        // «Ловец подписок»: пробный срок и сумма со скрина — в финансы, с понятным названием
        Subscription.find(text, ref = takenAtMs)?.let { s ->
            result = result.copy(
                category = Category.FINANCE.name, action = app.catOf(Category.FINANCE.name).action, title = Subscription.title(s),
                summary = Subscription.line(s) + tr(", если не отменить", " unless you cancel"), source = Card.SURE,
            )
        }
        return insert(result, text, mediaId, uri, takenAtMs)
    }

    /** Готовую карточку — в базу, если такой ещё нет, и ставим напоминание о сроке. */
    private suspend fun insert(result: Analysis, text: String, mediaId: Long, uri: Uri?, takenAtMs: Long, file: String = ""): Boolean {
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
            file = file,
        )
        known.firstOrNull { Dedup.same(it, card) }?.let { lastCard = it.id; return false }
        val id = app.db.cards().insert(card)
        lastCard = id
        // «Сроки сами»: промокод, билет, скидка с датой — напомним накануне
        runCatching {
            val sub = Subscription.ofCard(card)
            val at = if (sub != null) Subscription.remindAt(sub) else com.vladislavvest.crowbox.ai.Deadline.ofCard(card)?.let { com.vladislavvest.crowbox.ai.Deadline.remindAt(it) }
            at?.let { com.vladislavvest.crowbox.notify.CardReminder.schedule(app, card.copy(id = id), it) }
        }
        app.addShinies(com.vladislavvest.crowbox.data.Nest.PER_CARD)
        known += card.copy(id = id)
        addedByCat[result.category] = (addedByCat[result.category] ?: 0) + 1
        return true
    }

    private companion object {
        const val MAX_DOC_MB = DocFolders.MAX_MB
    }
}

internal fun ruForm(n: Long, one: String, few: String, many: String): String {
    val m100 = n % 100; val m10 = n % 10
    return when {
        m100 in 11..14 -> many
        m10 == 1L -> one
        m10 in 2..4 -> few
        else -> many
    }
}
private fun dayWord(n: Long) = ruForm(n, "день", "дня", "дней")
private fun pictureWord(n: Int) = ruForm(n.toLong(), "картинку", "картинки", "картинок")
