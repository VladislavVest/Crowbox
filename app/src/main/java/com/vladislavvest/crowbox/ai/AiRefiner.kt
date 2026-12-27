package com.vladislavvest.crowbox.ai

import com.vladislavvest.crowbox.tr

import com.vladislavvest.crowbox.CrowApp
import com.vladislavvest.crowbox.data.Card
import com.vladislavvest.crowbox.data.Category
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/**
 * ИИ уточняет уже готовые карточки по одной, в фоне.
 * Карточки сразу видны и ими можно пользоваться, а ИИ потихоньку делает их точнее.
 */
class AiRefiner(private val app: CrowApp) {
    companion object {
    /**
     * Починка того, что испортили прошлые версии: оборванное название («Город Салем XVII века становится т»)
     * и описание-надпись из кадра («WORLD LIBRARY / HALLOWEEN 04»). Берём то, что сейчас дают правила.
     */
    internal fun repair(title: String, summary: String, a: Analysis): Pair<String?, String?> {
        val shop = a.category == Category.SHOPPING.name
        // название из чужого: кнопки уведомления, вывеска магазина, хвост «для умывания»
        val alien = ScreenParts.isAlien(title, shop)
        val t = a.title.trim().takeIf {
            (alien || !RuleAnalyzer.titleLike(title)) && it != title.trim() && RuleAnalyzer.isGoodTitle(it) && RuleAnalyzer.titleLike(it)
        }
        // у фильма описание со скрина: «Chaos Walking · 2021, фантастика», а не «Кино бесплатно»
        val movie = a.category == Category.MOVIES.name && a.summary != summary.trim() &&
            (" · " in a.summary || RuleAnalyzer.isGenreLine(a.summary)) &&
            (" · " !in summary || !RuleAnalyzer.origOk(summary.substringBefore(" · ")))
        // описание из чужого убираем, даже если взамен ничего нет
        if (ScreenParts.isNotice(summary) || shop && ScreenParts.isShopLine(summary)) {
            return t to a.summary.trim().takeUnless { summaryBroken(it, t ?: title) }.orEmpty()
        }
        val s = a.summary.trim().takeIf { (summaryBroken(summary, title) || movie) && it.isNotBlank() && !summaryBroken(it, t ?: title) }
        return t to s
    }

    /** Страница фильма узнана по строению: название и описание («Orig · год, жанры») берём от правил, ИИ их не меняет. */
    internal fun moviePage(a: Analysis, text: String): Pair<String, String>? {
        if (a.category != Category.MOVIES.name) return null
        val t = RuleAnalyzer.moviePageTitle(text) ?: return null
        if (a.title != t || !(" · " in a.summary || RuleAnalyzer.isGenreLine(a.summary))) return null
        return t to a.summary
    }

    internal fun summaryBroken(summary: String, title: String): Boolean {
        val n = { x: String -> x.lowercase().filter { it.isLetterOrDigit() } }
        val s = summary.trim()
        return s.isEmpty() || s.startsWith("·") || RuleAnalyzer.isLabelLine(s) || n(s) == n(title)
    }

    }


    data class State(
        val running: Boolean = false,
        val step: String = "",
        val done: Int = 0,
        val total: Int = 0,
        val lastResult: String? = null,
        /** Что ворон переложил в последний раз: (карточка, было, стало) — чтобы можно было отменить. */
        val moved: List<Triple<Long, String, String>> = emptyList(),
        /** Итог «Поправить надписи» для одной карточки: показываем его в самой карточке. */
        val forCard: Long? = null,
        /** Сколько карточек ворон проверил в последний раз (для облачка «Проверил N, переложил M»). */
        val checked: Int = 0,
        /** Что ворон переименовал: (карточка, было, стало). */
        val renamed: List<Triple<Long, String, String>> = emptyList(),
        /** У каких карточек ворон поменял только описание: (карточка, название, название). */
        val described: List<Triple<Long, String, String>> = emptyList(),
        /** Сколько карточек ворон не трогал: названия писал хозяин. */
        val skippedOwn: Int = 0,
        /** Папка, где ворон пропустил карточки с названиями хозяина (для кнопки «Поправить и их»). */
        val skippedCat: String? = null,
        /** Сколько скринов не удалось перечитать (тогда берётся старый текст). */
        val unread: Int = 0,
        /** Из них: скрина уже нет на телефоне (удалён). */
        val gone: Int = 0,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state
    private var job: Job? = null

    /** Слабый телефон и тяжёлая модель: ИИ сам после сканирования не запускаем, только по кнопке. */
    val weakPhone: Boolean get() = app.models.ramGb < 6.0 && app.models.kind == ModelManager.Kind.SMART

    /** Меньше 6 ГБ памяти: ИИ только выбирает папку (быстро), остальное делают правила. */
    val fastMode: Boolean get() = app.models.ramGb < 6.0

    /** Только папка одним словом: лёгкая модель на слабом телефоне. Средняя и умная проверяют карточку целиком. */
    val quickMode: Boolean get() = fastMode && app.models.kind == ModelManager.Kind.LIGHT && !app.models.customActive

    /** Название от правил годится: не обрывок, не кнопка, не «Скриншот»/«Картинка». */
    private fun titleOk(t: String): Boolean =
        RuleAnalyzer.isGoodTitle(t) && !t.startsWith("🖼") && !t.contains(tr("Скриншот", "Screenshot")) && t.count(Char::isLetter) >= 4

    /** Название слабое, ИИ может его переписать (см. RewriteCheck.weakTitle). */
    fun titleWeak(t: String): Boolean = !titleOk(t) || RewriteCheck.weakTitle(t) || !RuleAnalyzer.titleLike(t)

    /** Быстрый режим с лёгкой моделью: запускается сам после проверки скринов (своя настройка, по умолчанию включено). */
    private val fastLight: Boolean get() = fastMode && app.models.kind != ModelManager.Kind.SMART

    var auto: Boolean
        get() = if (fastLight) app.prefs.autoAiFast else app.prefs.autoAi(!weakPhone)
        set(v) { if (fastLight) app.prefs.autoAiFast = v else app.prefs.setAutoAi(v) }

    val canRun: Boolean get() = app.prefs.useAi && app.models.isReady

    fun startIfAuto() {
        if (auto) start()
    }

    /** Уточнить все карточки, сделанные по правилам. */
    fun start(onlyId: Long? = null) {
        if (!canRun && onlyId == null) return
        if (!app.models.isReady) return
        if (job?.isActive == true) return
        launchJob(if (onlyId != null) "run:$onlyId" else "run") { done ->
            val dao = app.db.cards()
            run((if (onlyId != null) listOfNotNull(dao.byIdOnce(onlyId)) else dao.pendingAi()).filter { it.id !in done }, force = false)
        }
    }

    /** Идёт работа ИИ (или проверка ИИ). */
    val busy: Boolean get() = job?.isActive == true || _check.value.running

    private var resumed = false

    /** Работа, которую прервал телефон (выгрузил свёрнутое приложение): продолжить один раз после запуска. */
    fun resumePending() {
        if (resumed) return
        resumed = true
        val tag = app.prefs.aiPending ?: return
        if (job?.isActive == true || !app.models.isReady) { app.prefs.aiPending = null; return }
        val p = tag.split(':')
        when (p[0]) {
            "run" -> start(p.getOrNull(1)?.toLongOrNull())
            "recheck" -> recheck(p.getOrNull(1)?.takeIf { it != "*" })
            "rewrite" -> when (p.getOrNull(1)) {
                "id" -> rewrite(onlyId = p.getOrNull(2)?.toLongOrNull())
                "own" -> rewrite(category = p.drop(2).joinToString(":"), includeOwn = true)
                else -> rewrite(category = p.drop(2).joinToString(":"))
            }
            else -> app.prefs.aiPending = null
        }
    }

    /**
     * Запуск работы ИИ: запоминаем её (чтобы продолжить, если телефон выгрузит приложение)
     * и держим уведомление, чтобы не выгрузил.
     */
    private fun launchJob(tag: String, block: suspend (done: Set<Long>) -> Unit) {
        val resuming = app.prefs.aiPending == tag
        val done = if (resuming) app.prefs.aiPendingDone else emptySet()
        if (!resuming) app.prefs.aiPendingDone = emptySet()
        app.prefs.aiPending = tag
        val j = app.scope.launch(Dispatchers.Default) { block(done) }
        job = j
        j.invokeOnCompletion {
            if (job === j) { app.prefs.aiPending = null; app.prefs.aiPendingDone = emptySet() }
        }
        AiWorkService.start(app)
    }

    /**
     * Команда ворону «перепроверь папку» ([category] = null — все папки).
     * Карточки, поправленные руками, не трогаем. Без ИИ перепроверяем по правилам.
     */
    fun recheck(category: String?) {
        if (job?.isActive == true) return
        launchJob("recheck:" + (category ?: "*")) { done ->
            val dao = app.db.cards()
            val own = app.prefs.titleExamples.map { it.second }
            // карточку, где человек и папку выбрал, и название написал сам, не трогаем
            val cards = dao.allOnce().filter { it.id !in done && it.source != Card.SURE && !(it.folderByHand && it.titleByHand(own)) && it.ocrText.isNotBlank() && !app.isLocked(it.category) && (category == null || it.category == category) }
            if (cards.isEmpty()) {
                _state.value = State(lastResult = tr("Перепроверять нечего: здесь только карточки, которые ты поправил сам", "Nothing to recheck: there are only cards you edited yourself"))
                return@launchJob
            }
            if (app.models.isReady && app.prefs.useAi) {
                run(cards, force = true)
            } else {
                _state.value = State(running = true, step = tr("Ворон перепроверяет по правилам…", "The crow is rechecking by rules…"), total = cards.size)
                val cats = app.categories.value
                val moved = ArrayList<Triple<Long, String, String>>()
                val renamed = ArrayList<Triple<Long, String, String>>()
                val described = ArrayList<Triple<Long, String, String>>()
                cards.forEachIndexed { i, card ->
                    coroutineContext.ensureActive()
                    // человек мог успеть поправить или удалить карточку
                    val c = dao.byIdOnce(card.id) ?: return@forEachIndexed
                    val r = if (c.file.isNotBlank()) DocAnalyzer.ofCard(c, cats) else RuleAnalyzer.analyze(c.ocrText, cats)
                    val move = !c.folderByHand && r.category != c.category && r.category != Category.OTHER.name
                    // испорченные надписи меняем, хорошие не трогаем; свои названия хозяина тоже
                    val (t, s) = if (c.file.isNotBlank() || c.titleByHand(own)) null to null else repair(c.title, c.summary, r)
                    if (move || t != null || s != null) {
                        dao.update(c.copy(
                            category = if (move) r.category else c.category,
                            action = if (move) r.action.ifBlank { c.action } else c.action,
                            title = t ?: c.title, summary = s ?: c.summary,
                        ))
                    }
                    if (move) moved += Triple(c.id, c.category, r.category)
                    noteTexts(c, t ?: c.title, s ?: c.summary, renamed, described)
                    _state.value = _state.value.copy(done = i + 1)
                }
                _state.value = State(
                    lastResult = tr("Ворон перепроверил карточек: ${cards.size}", "Cards rechecked: ${cards.size}") +
                        if (moved.isEmpty()) tr(". Все лежат на своих местах", ". Everything is in its place") else tr(". Переложил: ${moved.size}", ". Moved: ${moved.size}"),
                    moved = moved, checked = cards.size, renamed = renamed, described = described,
                )
                com.vladislavvest.crowbox.ui.Sfx.caw()
            }
        }
    }

    /** Запомнить прежние надписи (для «вернуть») и записать перемену в отчёт. */
    private fun noteTexts(old: Card, title: String, summary: String, renamed: MutableList<Triple<Long, String, String>>, described: MutableList<Triple<Long, String, String>>) {
        val t = title.trim() != old.title.trim()
        if (!t && summary.trim() == old.summary.trim()) return
        previous.putIfAbsent(old.id, old.title to old.summary)
        if (t) renamed += Triple(old.id, old.title, title) else described += Triple(old.id, old.title, old.title)
    }

    /** Остановить (например, на время сканирования). */
    /** Дождаться, пока ИИ доделает работу (для разбора в фоне). */
    suspend fun awaitIdle() { job?.join() }

    fun pause() {
        if (job?.isActive == true) {
            job?.cancel()
            _state.value = State(lastResult = tr("ИИ на паузе", "AI paused"))
        }
    }

    /** Вернуть карточки, которые ворон переложил, на прежние места. */
    fun undoMoves() {
        val moves = _state.value.moved
        if (moves.isEmpty() && _state.value.renamed.isEmpty() && _state.value.described.isEmpty()) return
        app.scope.launch {
            val dao = app.db.cards()
            moves.forEach { (id, from, to) -> moveBack(id, from, to) }
            val names = _state.value.renamed + _state.value.described
            names.forEach { (id, old, new) -> renameBack(id, old, new) }
            _state.value = State(lastResult = tr("Вернул как было: ${moves.size + names.size}. Запомнил, в следующий раз так не сделаю", "Undone: ${moves.size + names.size}. Noted, I won't do that again"))
        }
    }

    /** Вернуть одну карточку из облачка. Это как ручная правка: ворон запоминает и учится. */
    fun undoOne(id: Long) {
        val m = _state.value.moved.firstOrNull { it.first == id } ?: return
        _state.value = _state.value.copy(moved = _state.value.moved - m)
        app.scope.launch { moveBack(m.first, m.second, m.third) }
    }

    /** Вернуть прежнее название. Ворон запоминает, как хозяин называет такие скрины. */
    fun undoRename(id: Long) {
        val m = (_state.value.renamed + _state.value.described).firstOrNull { it.first == id } ?: return
        _state.value = _state.value.copy(renamed = _state.value.renamed - m, described = _state.value.described - m)
        app.scope.launch { renameBack(m.first, m.second, m.third) }
    }

    private suspend fun renameBack(id: Long, old: String, new: String) {
        val dao = app.db.cards()
        val c = dao.byIdOnce(id) ?: return
        if (c.title != new) return
        val prev = previous.remove(id)
        // «вернуть» — просто как было; своим названием хозяина это не считаем (своё — только то, что он напечатал)
        dao.update(c.copy(title = old, summary = prev?.second ?: c.summary))
    }

    private suspend fun moveBack(id: Long, from: String, to: String) {
        val dao = app.db.cards()
        val c = dao.byIdOnce(id) ?: return
        if (c.category != to) return
        dao.update(c.copy(category = from, source = c.movedByHand()))
        // как «Сменить» руками: похожие скрины ИИ дальше будет класть так же
        app.prefs.rememberCorrection(c.title + ". " + c.summary, from)
    }

    /** Убрать облачко с итогом. */
    fun clearResult() {
        if (job?.isActive != true) _state.value = State()
    }

    /** Надписи до «Поправить надписи»: карточка → (название, описание). Чтобы вернуть как было. */
    private val previous = java.util.concurrent.ConcurrentHashMap<Long, Pair<String, String>>()
    fun canUndoRewrite(id: Long) = previous.containsKey(id)

    /**
     * «✨ Поправить надписи»: ИИ переписывает название и описание (папку не трогает).
     * Одна карточка ([onlyId]) или вся папка ([category]); в папке пропускаем поправленные руками.
     */
    fun rewrite(onlyId: Long? = null, category: String? = null, includeOwn: Boolean = false) {
        if (!app.models.isReady) return
        if (job?.isActive == true) return
        launchJob(if (onlyId != null) "rewrite:id:$onlyId" else if (includeOwn) "rewrite:own:$category" else "rewrite:cat:$category") { done ->
            val dao = app.db.cards()
            val own = app.prefs.titleExamples.map { it.second }
            val inFolder = if (onlyId != null) emptyList() else dao.allOnce().filter { it.category == category && it.id !in done && it.source != Card.SURE && it.file.isBlank() }
            val skippedOwn = if (includeOwn) 0 else inFolder.count { it.titleByHand(own) }
            val queue = if (onlyId != null) listOfNotNull(dao.byIdOnce(onlyId)) else inFolder.filter { includeOwn || !it.titleByHand(own) }
            val cards = queue.filter { it.ocrText.isNotBlank() && !app.isLocked(it.category) }
            if (cards.isEmpty()) {
                _state.value = State(lastResult = tr("Тут нечего переписывать: нет текста со скрина", "Nothing to rewrite: no text from the screenshot"))
                return@launchJob
            }
            _state.value = State(running = true, step = tr("Просыпается ИИ (до минуты)…", "AI is waking up (up to a minute)…"), total = cards.size)
            var llm: LlmAnalyzer? = null
            var changed = 0
            var rejected = 0
            val renamedNow = ArrayList<Triple<Long, String, String>>()
            val describedNow = ArrayList<Triple<Long, String, String>>()
            var failure: String? = null
            val skipNote = if (skippedOwn > 0) tr(" (ещё $skippedOwn с твоими названиями не трогаю)", " ($skippedOwn more with your own titles are left alone)") else ""
            // скрины перечитываем до того, как проснётся ИИ: вместе с ним телефону может не хватить памяти
            val scans = prescan(cards)
            _state.value = State(running = true, step = tr("Просыпается ИИ (до минуты)…", "AI is waking up (up to a minute)…"), total = cards.size)
            try {
                app.prefs.aiLoading = true
                llm = withContext(Dispatchers.IO) { LlmAnalyzer.open(app, app.models.modelFile) }
                llm.examples = app.prefs.corrections
                llm.titleExamples = app.prefs.titleExamples
                llm.tuning = LlmAnalyzer.Tuning(app.prefs.aiTemp, app.prefs.aiTopK, app.prefs.aiMaxTokens)
                cards.forEachIndexed { i, card ->
                    coroutineContext.ensureActive()
                    _state.value = State(running = true, step = tr("Ворон думает над надписями ${i + 1} из ${cards.size}$skipNote: ${card.title.take(30)}", "The crow is working on texts ${i + 1} of ${cards.size}$skipNote: ${card.title.take(30)}"), done = i, total = cards.size)
                    val fresh = dao.byIdOnce(card.id) ?: return@forEachIndexed
                    app.prefs.markAiDone(fresh.id)
                    val cats = app.categories.value
                    val (text, heads) = scans[fresh.id] ?: rescan(fresh)
                    // крупный заголовок, который правила нашли надёжно, ставим даже если ИИ оставит старое
                    val head = headlineTitle(text, heads, cats)?.takeIf { headBetter(it.title, fresh.title, heads) }
                    val ruleNow = RuleAnalyzer.analyze(text, cats, heads)
                    val (fixTitle, fixSummary) = repair(fresh.title, fresh.summary, ruleNow)
                    val rules = ruleNow.copy(title = fixTitle ?: fresh.title, summary = fixSummary ?: fresh.summary, category = fresh.category)
                    val page = if (fresh.category == Category.MOVIES.name) moviePage(ruleNow, text) else null
                    val resAi = if (page != null) rules.copy(source = "rules") else try {
                        llm.similar = similarOf(fresh)
                        llm.analyze(text, rules, cats, heads)
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        if (head == null && fixTitle == null && fixSummary == null) {
                            failure = tr("ИИ не запустился: ${e.message ?: e.javaClass.simpleName}", "AI didn't start: ${e.message ?: e.javaClass.simpleName}")
                            return@forEachIndexed
                        }
                        rules.copy(source = "rules")
                    }
                    app.prefs.aiLoading = false
                    if (resAi.source != "ai" && head == null && fixTitle == null && fixSummary == null && page == null) {
                        failure = tr("ИИ ответил непонятно", "AI gave an unclear answer") + llm.lastAnswer.trim().take(60).let { if (it.isNotEmpty()) ": «$it»" else "" }
                        return@forEachIndexed
                    }
                    val shop = fresh.category == Category.SHOPPING.name || ruleNow.category == Category.SHOPPING.name
                    val title0 = when {
                        page != null -> page.first
                        head != null -> head.title
                        // в папке ИИ переписывает только слабые названия; в одной карточке — по просьбе хозяина
                        resAi.source == "ai" && (onlyId != null || titleWeak(fresh.title) || ScreenParts.isAlien(fresh.title, shop)) && RewriteCheck.titleOk(resAi.title, fresh.title, text) && !ScreenParts.isAlien(resAi.title, shop) && RuleAnalyzer.titleLike(resAi.title) && RuleAnalyzer.isGoodTitle(resAi.title) -> resAi.title
                        fixTitle != null -> fixTitle
                        else -> fresh.title
                    }.take(90)
                    // у страницы фильма суть от правил точнее: оригинальное название, год, жанры
                    val summary0 = when {
                        page != null -> page.second
                        ruleNow.summary.startsWith("💬") -> ruleNow.summary
                        head != null && head.category == Category.MOVIES.name && " · " in head.summary -> head.summary
                        fixSummary != null && (" · " in fixSummary || RuleAnalyzer.isGenreLine(fixSummary)) -> fixSummary
                        resAi.source == "ai" && RewriteCheck.summaryOk(resAi.summary) && !ScreenParts.isAlien(resAi.summary, shop) && !summaryBroken(resAi.summary, resAi.title) -> resAi.summary
                        head != null && head.summary.isNotBlank() && !summaryBroken(head.summary, head.title) -> head.summary
                        fixSummary != null -> fixSummary
                        else -> fresh.summary
                    }
                    val full = RewriteCheck.fullTitle(title0, summary0, text, fresh.category)
                    val newTitle = full ?: title0
                    val newSummary = if (full != null) "" else summary0
                    val titleChanged = newTitle.trim() != fresh.title.trim()
                    val summaryChanged = newSummary.trim() != fresh.summary.trim()
                    if (!titleChanged && !summaryChanged) { rejected++; return@forEachIndexed }
                    previous.putIfAbsent(fresh.id, fresh.title to fresh.summary)
                    dao.update(
                        (dao.byIdOnce(fresh.id) ?: fresh).copy(
                            title = newTitle,
                            summary = newSummary,
                            source = if (fresh.source == "rules") "ai" else fresh.source,
                        )
                    )
                    changed++
                    if (titleChanged) renamedNow += Triple(fresh.id, fresh.title, newTitle) else describedNow += Triple(fresh.id, fresh.title, fresh.title)
                }
                _state.value = State(
                    lastResult = when {
                        changed > 0 && onlyId != null -> tr("ИИ переписал надписи. Если стало хуже, ниже есть «Вернуть как было»", "AI rewrote the texts. If it got worse, there's «Restore previous texts» below")
                        changed > 0 -> tr("Ворон поправил надписи: $changed", "The crow fixed texts: $changed")
                        failure != null -> failure
                        rejected > 0 -> tr("ИИ не придумал лучше, оставил как было", "AI didn't come up with anything better, kept it as is")
                        else -> tr("ИИ не нашёл, что улучшить в надписях", "AI found nothing to improve in the texts")
                    } + (if (unread > 0 && onlyId != null) tr(". Скрин не перечитался, взял старый текст", ". Couldn't re-read the screenshot, used the old text") else ""),
                    forCard = onlyId,
                    checked = if (onlyId == null) cards.size else 0,
                    renamed = if (onlyId == null) renamedNow else emptyList(),
                    described = if (onlyId == null) describedNow else emptyList(),
                    skippedOwn = skippedOwn,
                    skippedCat = if (skippedOwn > 0) category else null,
                    unread = unread,
                    gone = gone,
                )
                if (changed > 0) com.vladislavvest.crowbox.ui.Sfx.caw()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.value = State(lastResult = tr("ИИ не запустился: ${e.message ?: "не хватило памяти"}", "AI didn't start: ${e.message ?: "not enough memory"}"), forCard = onlyId)
            } finally {
                app.prefs.aiLoading = false
                withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) { runCatching { llm?.close() } }
            }
        }
    }

    /**
     * «Ворон смотрит на прошлые карточки»: ищем по индексу похожие карточки, которые уже
     * разложены ИИ или поправлены руками, и показываем их ИИ как образец.
     */
    private suspend fun similarOf(card: Card): List<Pair<String, String>> = runCatching {
        val words = SimilarCards.keywords(card.title + " " + card.summary + " " + card.ocrText)
        if (words.size < 2) return emptyList()
        val dao = app.db.cards()
        val ids = dao.ftsIds(words.joinToString(" OR ") { "$it*" }, 40).filter { it != card.id }
        if (ids.isEmpty()) return emptyList()
        val cands = dao.byIds(ids).filter { (it.folderByHand || it.source == "ai") && !app.isLocked(it.category) }
        SimilarCards.pick(words, cands).map { it.title to it.category }
    }.getOrDefault(emptyList())

    /**
     * Читаем картинку ещё раз нынешним чтением (оно лучше старого): текст и крупные строки.
     * Если новый текст полнее, сохраняем его в карточку.
     */
    /** Скрины, которые в этот раз не удалось перечитать, и почему (для отчёта и «Что увидел ворон»). */
    private var unread = 0
    private var gone = 0
    var lastReadError: String? = null
        private set

    private suspend fun prescan(cards: List<Card>): Map<Long, Pair<String, List<String>>> {
        unread = 0; gone = 0
        val out = HashMap<Long, Pair<String, List<String>>>()
        cards.forEachIndexed { i, c ->
            coroutineContext.ensureActive()
            _state.value = State(running = true, step = tr("Ворон перечитывает скрины ${i + 1} из ${cards.size}", "The crow is re-reading screenshots ${i + 1} of ${cards.size}"), done = i, total = cards.size)
            out[c.id] = rescan(c)
        }
        return out
    }

    private suspend fun rescan(card: Card): Pair<String, List<String>> {
        // у документа картинка — только первая страница, а текст уже весь
        if (card.imageUri.isBlank() || card.file.isNotBlank()) return card.ocrText to emptyList()
        val r = withContext(Dispatchers.IO) {
            runCatching {
                val ocr = com.vladislavvest.crowbox.scan.Ocr(app)
                try {
                    val bmp = com.vladislavvest.crowbox.scan.ScreenshotSource.loadBitmap(app, android.net.Uri.parse(card.imageUri))
                    try { ocr.read(bmp) to ocr.headlines } finally { bmp.recycle() }
                } finally { runCatching { ocr.close() } }
            }.onFailure {
                lastReadError = it.toString().take(200)
                if (it is java.io.FileNotFoundException || it is SecurityException || it is IllegalArgumentException) gone++
            }.getOrNull()
        } ?: run { unread++; return card.ocrText to emptyList() }
        val text = if (r.first.count(Char::isLetter) >= card.ocrText.count(Char::isLetter) * 0.8) r.first else card.ocrText
        if (text != card.ocrText) app.db.cards().byIdOnce(card.id)?.let { app.db.cards().update(it.copy(ocrText = text)) }
        return text to r.second
    }

    /** Название из крупного заголовка скрина, если правила нашли его надёжно (заголовок есть и годится). */
    private fun headlineTitle(text: String, heads: List<String>, cats: List<com.vladislavvest.crowbox.data.Cat>): Analysis? {
        if (heads.isEmpty()) return null
        val a = RuleAnalyzer.analyze(text, cats, heads)
        val norm = { x: String -> x.lowercase().replace('ё', 'е').filter { it.isLetterOrDigit() } }
        val fromHead = heads.any { h -> norm(h).isNotEmpty() && norm(a.title).startsWith(norm(RuleAnalyzer.dropBadge(RuleAnalyzer.tidy(h))).take(6)) }
        return a.takeIf { fromHead && RuleAnalyzer.isGoodTitle(it.title) && RuleAnalyzer.titleLike(it.title) }
    }

    /**
     * Заголовок со скрина заменяет нынешнее название, только если оно хуже:
     * хорошее короткое название («Салем») на фразу «Город Салем XVII века…» не меняем.
     */
    private fun headBetter(head: String, current: String, heads: List<String>): Boolean {
        val n = { x: String -> x.lowercase().replace('ё', 'е').replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim() }
        val h = n(head); val c = n(current)
        if (h == c || h.isEmpty()) return false
        // хорошее название («На крючке») не меняем ни на что: заголовок скрина бывает и шапкой сервиса
        return titleWeak(current) || !RuleAnalyzer.titleLike(current)
    }


    /** «Проверить ИИ»: загрузить модель, задать короткий вопрос, показать ответ и время. */
    data class Check(val running: Boolean = false, val text: String = "", val ok: Boolean? = null, val busy: Boolean = false)
    private val _check = MutableStateFlow(Check())
    val check: StateFlow<Check> = _check

    private var checkJob: Job? = null

    fun clearCheck() { if (!_check.value.running) _check.value = Check() }

    fun stopSelfTest() {
        if (checkJob?.isActive == true) { checkJob?.cancel(); _check.value = Check(text = tr("Проверка остановлена", "Test stopped")) }
    }

    fun selfTest() {
        if (_check.value.running) return
        // ИИ уже занят другой работой (например, сам уточняет карточки) — говорим об этом, а не молчим
        if (job?.isActive == true) {
            val step = _state.value.step.ifBlank { tr("уточняет карточки", "refining cards") }
            _check.value = Check(
                text = tr("ИИ сейчас занят: $step. Дождись или нажми «Остановить работу ИИ», потом проверь снова",
                    "The AI is busy right now: $step. Wait, or tap «Stop AI work», then test again"),
                ok = false, busy = true,
            )
            return
        }
        if (!app.models.isReady) { _check.value = Check(text = tr("Модель не скачана. Выбери ИИ выше и нажми «Скачать»", "The model isn't downloaded. Choose an AI above and tap «Download»"), ok = false); return }
        _check.value = Check(running = true, text = if (app.prefs.useGpu) tr("Загружаю модель на видеочип… В первый раз это может занять 1–2 минуты", "Loading the model on the GPU… The first time can take 1–2 minutes") else tr("Загружаю модель…", "Loading the model…"))
        AiWorkService.start(app)
        checkJob = app.scope.launch(Dispatchers.Default) {
            val t0 = System.currentTimeMillis()
            var llm: LlmAnalyzer? = null
            try {
                app.prefs.aiLoading = true
                llm = withContext(Dispatchers.IO) { LlmAnalyzer.open(app, app.models.modelFile) }
                val load = (System.currentTimeMillis() - t0) / 1000.0
                _check.value = Check(running = true, text = tr("Модель загружена за %.1f с. Задаю вопрос…", "Model loaded in %.1f s. Asking a question…").format(load))
                val t1 = System.currentTimeMillis()
                val answer = llm.ping(tr("Как называется столица России? Ответь одним словом.", "What is the capital of Russia? Answer with one word."))
                app.prefs.aiLoading = false
                val think = (System.currentTimeMillis() - t1) / 1000.0
                val right = (answer.contains("москв", ignoreCase = true) || answer.contains("moscow", ignoreCase = true))
                _check.value = Check(
                    text = tr("✓ ИИ работает (${app.models.activeTitle}, " + (if (llm.onGpu) "на видеочипе" else "на процессоре") + ").\nЗагрузка: %.1f с, ответ: %.1f с.\nВопрос: столица России?\nОтвет: «%s»%s", "✓ AI works (${app.models.activeTitle}, " + (if (llm.onGpu) "on GPU" else "on CPU") + ").\nLoading: %.1f s, answer: %.1f s.\nQuestion: capital of Russia?\nAnswer: «%s»%s").format(
                        load, think, answer.take(80), if (right) "" else tr("\nОтвет странный: лёгкая модель слабая, но она запускается", "\nOdd answer: the light model is weak, but it runs"),
                    ),
                    ok = true,
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (app.models.customActive) {
                    // своя модель не запустилась — убираем её, чтобы ИИ дальше работал на обычной
                    kotlinx.coroutines.withContext(Dispatchers.Main) { app.models.removeCustom() }
                    _check.value = Check(text = tr("✗ Своя модель не запустилась: ${e.message ?: e.javaClass.simpleName}. Вернул обычную модель.",
                        "✗ The custom model didn't start: ${e.message ?: e.javaClass.simpleName}. Switched back to the regular model."), ok = false)
                    return@launch
                }
                _check.value = Check(text = tr("✗ ИИ не запустился: ${e.message ?: e.javaClass.simpleName}", "✗ AI didn't start: ${e.message ?: e.javaClass.simpleName}"), ok = false)
            } finally {
                app.prefs.aiLoading = false
                withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) { runCatching { llm?.close() } }
            }
        }
    }

    /** Вернуть надписи, которые были до «Поправить надписи». */
    fun undoRewrite(id: Long) {
        val old = previous.remove(id) ?: return
        app.scope.launch {
            val dao = app.db.cards()
            val c = dao.byIdOnce(id) ?: return@launch
            dao.update(c.copy(title = old.first, summary = old.second))
        }
    }

    fun stop() {
        job?.cancel()
        _state.value = State(lastResult = tr("Остановлено. Можно продолжить в любой момент", "Stopped. You can continue any time"))
    }

    private suspend fun run(all: List<Card>, force: Boolean) {
        val dao = app.db.cards()
        // секретные папки ворон не трогает
        val queue = all.filter { !app.isLocked(it.category) }
        if (queue.isEmpty()) {
            _state.value = State()
            return
        }
        _state.value = State(running = true, step = tr("Просыпается ИИ (до минуты)…", "AI is waking up (up to a minute)…"), total = queue.size)
        var llm: LlmAnalyzer? = null
        var improved = 0
        val renamed = ArrayList<Triple<Long, String, String>>()
        val described = ArrayList<Triple<Long, String, String>>()
        val moved = ArrayList<Triple<Long, String, String>>()
        val own0 = app.prefs.titleExamples.map { it.second }
        val scans = prescan(queue.filter { (force || it.source == "rules") && !it.titleByHand(own0) })
        _state.value = State(running = true, step = tr("Просыпается ИИ (до минуты)…", "AI is waking up (up to a minute)…"), total = queue.size)
        try {
            app.prefs.aiLoading = true
            llm = withContext(Dispatchers.IO) { LlmAnalyzer.open(app, app.models.modelFile) }
            llm.examples = app.prefs.corrections
                llm.titleExamples = app.prefs.titleExamples
                llm.tuning = LlmAnalyzer.Tuning(app.prefs.aiTemp, app.prefs.aiTopK, app.prefs.aiMaxTokens)
            queue.forEachIndexed { i, card ->
                coroutineContext.ensureActive()
                _state.value = State(
                    running = true,
                    step = (if (quickMode) tr("ИИ выбирает папку", "AI is picking a folder") else tr("ИИ уточняет карточку", "AI is refining a card")) + tr(" ${i + 1} из ${queue.size}: ${card.title.take(30)}", " ${i + 1} of ${queue.size}: ${card.title.take(30)}"),
                    done = i, total = queue.size,
                )
                // Человек мог успеть поправить или удалить карточку — перечитываем
                val fresh = dao.byIdOnce(card.id) ?: return@forEachIndexed
                app.prefs.markAiDone(fresh.id)
                val lockFolder = fresh.folderByHand
                // у документа название из имени файла: ИИ выбирает ему только папку
                val lockTitle = fresh.file.isNotBlank() || fresh.titleByHand(app.prefs.titleExamples.map { it.second })
                if ((lockFolder && lockTitle) || (!force && fresh.source != "rules")) return@forEachIndexed
                val cats = app.categories.value
                // слабое название (одно слово, капс): сначала пробуем крупный заголовок скрина
                // крупный заголовок со скрина (нынешним чтением) надёжнее и старого названия, и выдумки ИИ
                var fix: Pair<String?, String?> = null to null
                var page: Pair<String, String>? = null
                var chatSummary: String? = null
                val fromHeads = if (!lockTitle) {
                    val (text, heads) = scans[fresh.id] ?: rescan(fresh)
                    val ruleNow = RuleAnalyzer.analyze(text, cats, heads)
                    fix = repair(fresh.title, fresh.summary, ruleNow)
                    page = moviePage(ruleNow, text)
                    chatSummary = ruleNow.summary.takeIf { it.startsWith("💬") }
                    headlineTitle(text, heads, cats)?.takeIf { headBetter(it.title, fresh.title, heads) }
                } else null
                val base = when {
                    page != null -> fresh.copy(title = page!!.first, summary = page!!.second)
                    fromHeads != null -> fresh.copy(title = fromHeads.title, summary = fromHeads.summary.takeIf { it.isNotBlank() && !summaryBroken(it, fromHeads.title) } ?: fix.second ?: fresh.summary)
                    fix.first != null || fix.second != null -> fresh.copy(title = fix.first ?: fresh.title, summary = fix.second ?: fresh.summary)
                    else -> fresh
                }
                val fixed = base !== fresh
                // название и описание из карточки: они учитывали крупный шрифт скрина
                val rules0 = (if (fresh.file.isNotBlank()) DocAnalyzer.ofCard(fresh, cats) else RuleAnalyzer.analyze(fresh.ocrText, cats)).copy(title = base.title, summary = base.summary)
                // средняя и умная модель смотрят все карточки: «уверенность» правил (кроме переписки) ИИ не запрещает
                val rules = if (quickMode || rules0.confidence >= 12) rules0 else rules0.copy(confidence = minOf(rules0.confidence, 8))
                val res0 = runCatching {
                    llm.similar = similarOf(fresh)
                    // у документа имя файла часто говорит больше, чем первая страница
                    val seen = if (fresh.file.isBlank()) fresh.ocrText else "Файл: ${DocAnalyzer.niceName(fresh.file.substringAfterLast('/'))}\n${fresh.ocrText}"
                    if (quickMode) llm.classify(seen, rules, cats) else llm.analyze(seen, rules, cats)
                }.getOrNull()
                    ?: return@forEachIndexed
                // хорошее название от правил оставляем; слабое ИИ переписывает, если новое взято из слов со скрина
                val res1 = if (quickMode || res0.source != "ai") res0 else {
                    // баннер магазина или кнопки уведомления названием не ставим, даже если их выбрал ИИ
                    val shop = Category.SHOPPING.name.let { it == rules0.category || it == res0.category || it == fresh.category }
                    val rename = !lockTitle && (titleWeak(base.title) || ScreenParts.isAlien(base.title, shop)) &&
                        RewriteCheck.titleOk(res0.title, base.title, fresh.ocrText) && !ScreenParts.isAlien(res0.title, shop)
                    val sum = res0.summary.takeUnless { ScreenParts.isAlien(it, shop) }.orEmpty()
                    if (rename) res0.copy(summary = if (RewriteCheck.summaryOk(sum)) sum else base.summary)
                    else res0.copy(title = base.title, summary = base.summary.ifBlank { sum })
                }
                if (res1.source != "ai" && !fixed) return@forEachIndexed
                // ИИ не ответил, но заголовок со скрина нашёлся — его и ставим
                val res = when {
                    res1.source == "ai" -> res1
                    else -> res1.copy(category = fresh.category, title = base.title, summary = base.summary, action = fresh.action, details = fresh.details, link = fresh.link)
                }.let { r -> if (lockFolder) r.copy(category = fresh.category, action = fresh.action) else r }
                    .let { r -> if (lockTitle) r.copy(title = fresh.title, summary = fresh.summary) else r }
                    .let { r -> if (fresh.file.isNotBlank()) r.copy(details = fresh.details, link = fresh.link) else r }
                    .let { r -> page?.let { p -> r.copy(title = p.first, summary = p.second) } ?: r }
                    .let { r -> chatSummary?.let { s -> r.copy(summary = s) } ?: r }
                    .let { r -> if (lockTitle) r else RewriteCheck.fullTitle(r.title, r.summary, fresh.ocrText, r.category)?.let { r.copy(title = it, summary = "") } ?: r }
                if (res.category == fresh.category && res.title == fresh.title && res.summary == fresh.summary && fresh.source != "rules") { improved++; return@forEachIndexed }
                dao.update(
                    fresh.copy(
                        category = res.category,
                        title = res.title,
                        summary = res.summary,
                        action = res.action,
                        details = res.details,
                        link = res.link,
                        source = if (lockFolder) fresh.source else "ai",
                    )
                )
                improved++
                if (res.category != fresh.category) moved += Triple(fresh.id, fresh.category, res.category)
                noteTexts(fresh, res.title, res.summary, renamed, described)
                // Первая карточка прошла — значит памяти хватает, флаг «упало» больше не нужен
                app.prefs.aiLoading = false
            }
            _state.value = State(
                lastResult = (if (quickMode) tr("Ворон проверил карточек: $improved", "Cards checked by the crow: $improved") else tr("ИИ уточнил карточек: $improved", "Cards refined by AI: $improved")) +
                    if (moved.isNotEmpty()) tr(". Переложил в другие папки: ${moved.size}", ". Moved to other folders: ${moved.size}") else tr(". Все лежали на своих местах", ". Everything was in its place"),
                moved = moved, checked = improved, renamed = renamed, described = described,
            )
            if (improved > 0) com.vladislavvest.crowbox.ui.Sfx.caw()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            _state.value = State(lastResult = tr("ИИ не смог запуститься: ${e.message ?: "не хватило памяти"}", "AI couldn't start: ${e.message ?: "not enough memory"}"))
        } finally {
            app.prefs.aiLoading = false
            withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) { runCatching { llm?.close() } }
        }
    }
}
