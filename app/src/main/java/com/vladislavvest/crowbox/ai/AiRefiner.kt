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
    internal fun repair(title: String, summary: String, a: Analysis, category: String = a.category, text: String = ""): Pair<String?, String?> {
        // экран самого Crowbox: слова на нём с плиток и чужих карточек
        if (ScreenParts.isOwnCard(a)) return a.title.takeIf { it != title.trim() } to a.summary.takeIf { it != summary.trim() }
        // карточка в «Покупках» по ошибке (правила видят другую папку) товаром не считается
        val shop = a.category == Category.SHOPPING.name || category == Category.SHOPPING.name && a.category == Category.OTHER.name
        // название из чужого: кнопки уведомления, вывеска магазина, хвост «для умывания»
        val alien = ScreenParts.isAlien(title, shop)
        // «Control, для умывания»: собирал сам ворон, теперь он собирает лучше
        val stale = shop && (ScreenParts.isAssembled(title) || title.startsWith(ScreenParts.productWord) && !a.title.startsWith(ScreenParts.productWord))
        val t = a.title.trim().takeIf {
            (alien || stale || !RuleAnalyzer.titleLike(title)) && it != title.trim() && RuleAnalyzer.isGoodTitle(it) && RuleAnalyzer.titleLike(it)
        }
            // правила сами не нашли ничего лучше чужой надписи: товар хотя бы называем товаром
            ?.takeUnless { ScreenParts.isAlien(it, shop) && !it.startsWith(ScreenParts.productWord) }
            ?: someTitle(title, alien && shop, text)
        // у фильма описание со скрина: «Chaos Walking · 2021, фантастика», а не «Кино бесплатно»
        val movie = a.category == Category.MOVIES.name && a.summary != summary.trim() &&
            (" · " in a.summary || RuleAnalyzer.isGenreLine(a.summary)) &&
            (" · " !in summary || !RuleAnalyzer.origOk(summary.substringBefore(" · ")))
        // «💬 Советуют в переписке», а никто ничего не советует
        if (summary.startsWith("💬") && a.summary.startsWith("💬") && a.summary != summary.trim()) return t to a.summary
        // описание из чужого убираем, даже если взамен ничего нет
        if (ScreenParts.isNotice(summary) || shop && ScreenParts.isShopLine(summary)) {
            return t to a.summary.trim().takeUnless { summaryBroken(it, t ?: title) || ScreenParts.isAlien(it, shop) }.orEmpty()
        }
        val s = a.summary.trim().takeIf { (summaryBroken(summary, title) || movie || stale && t != null && it != summary.trim()) && it.isNotBlank() && !summaryBroken(it, t ?: title) }
        return t to s
    }

    private val named = setOf(Category.MOVIES.name, Category.BOOKS.name, Category.GAMES.name, Category.MUSIC.name)

    private fun someTitle(old: String, need: Boolean, text: String): String? {
        if (!need || text.isBlank()) return null
        val t = ScreenParts.productTitle(text) { RuleAnalyzer.isGoodTitle(it) } ?: ScreenParts.someProduct(text)
        return t.takeIf { it != old.trim() }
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
        /** Что за работа: «Перепроверяю все папки». */
        val scope: String = "",
        /** Что делается с карточкой прямо сейчас: «ИИ сверяет папку, название и описание». */
        val stage: String = "",
        /** Когда ИИ взялся за эту карточку (видно, что он не завис). 0 — счёт времени не нужен. */
        val since: Long = 0,
        /** Сколько примерно секунд осталось; 0 — пока неизвестно. */
        val leftSec: Int = 0,
        /** ИИ не запустился или не участвовал: причина простыми словами. */
        val noAi: String? = null,
        /** На сколько карточек ИИ не ответил. */
        val failed: Int = 0,
        /** Про какую карточку ИИ не ответил последней и почему. */
        val failedWhat: String = "",
        /** Когда закончили: у двух одинаковых итогов оно разное. */
        val at: Long = 0,
    )

    /** Чем думаем. В проверках вместо настоящей модели стоит поддельная. */
    internal var openAi: () -> Brain = { LlmAnalyzer.open(app, app.models.modelFile) }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state
    @Volatile private var job: Job? = null
    @Volatile private var jobTag = ""
    /** Работу прервало сканирование: после него продолжим с того же места. */
    @Volatile private var paused = false

    /** Что поменяли за эту работу: живёт и через паузу, чтобы в итоге было видно всё. */
    private val moved = java.util.concurrent.CopyOnWriteArrayList<Triple<Long, String, String>>()
    private val renamed = java.util.concurrent.CopyOnWriteArrayList<Triple<Long, String, String>>()
    private val described = java.util.concurrent.CopyOnWriteArrayList<Triple<Long, String, String>>()

    /** Показать, что сейчас происходит, не теряя название работы и счёт перемен. */
    private fun show(step: String, stage: String, done: Int, total: Int, since: Long = 0, leftSec: Int = 0) {
        _state.value = _state.value.copy(
            running = true, step = step, stage = stage, done = done, total = total, since = since, leftSec = leftSec,
            moved = moved.toList(), renamed = renamed.toList(), described = described.toList(),
        )
    }

    /** Почему ИИ сейчас не поможет (null — готов работать). */
    fun whyNoAi(): String? = when {
        app.models.state.value is ModelManager.State.Downloading -> tr("ИИ ещё скачивается", "the AI is still downloading")
        !app.models.isReady -> tr("ИИ не скачан", "the AI isn't downloaded")
        !app.prefs.useAi && app.prefs.aiCrashed -> tr("ИИ выключен: в прошлый раз телефону не хватило на него памяти", "the AI is off: last time the phone ran out of memory for it")
        !app.prefs.useAi -> tr("ИИ выключен в настройках", "the AI is off in settings")
        else -> null
    }

    /** Слабый телефон и тяжёлая модель: ИИ сам после сканирования не запускаем, только по кнопке. */
    val weakPhone: Boolean get() = app.models.ramGb < 6.0 && app.models.kind == ModelManager.Kind.SMART

    /** Меньше 6 ГБ памяти: ИИ только выбирает папку (быстро), остальное делают правила. */
    val fastMode: Boolean get() = app.models.ramGb < 6.0

    /** Лёгкая модель ошибается чаще: там, где правила уверены, папку выбирают они. */
    private val lightModel: Boolean get() = app.models.kind == ModelManager.Kind.LIGHT && !app.models.customActive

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
        // сканирование прервало работу, о которой просил человек («Перепроверь все папки»): доделываем её
        val tag = app.prefs.aiPending
        if (paused && tag != null) { resume(tag); return }
        paused = false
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
        resume(tag)
    }

    private fun resume(tag: String) {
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
        // обновилось приложение — проверенное старой версией проверяем заново
        val resuming = app.prefs.aiPending == tag && app.prefs.aiPendingBuild == build
        val done = if (resuming) app.prefs.aiPendingDone else emptySet()
        if (!resuming) app.prefs.aiPendingDone = emptySet()
        app.prefs.aiPending = tag
        app.prefs.aiPendingBuild = build
        if (!resuming) { moved.clear(); renamed.clear(); described.clear() }
        paused = false
        jobTag = tag
        _state.value = State(running = true, scope = scopeOf(tag), step = tr("Ворон берётся за дело…", "The crow is getting started…"))
        val j = app.scope.launch(Dispatchers.Default) { block(done) }
        job = j
        j.invokeOnCompletion {
            if (job === j && !paused) { app.prefs.aiPending = null; app.prefs.aiPendingDone = emptySet() }
        }
        AiWorkService.start(app)
    }

    private val build: Long by lazy { runCatching { app.packageManager.getPackageInfo(app.packageName, 0).lastUpdateTime }.getOrDefault(0L) }

    private fun scopeOf(tag: String): String = when {
        tag == "recheck:*" -> tr("Перепроверяю все папки", "Rechecking all folders")
        tag.startsWith("recheck:") -> tr("Перепроверяю папку «${app.catOf(tag.substringAfter(':')).title}»", "Rechecking «${app.catOf(tag.substringAfter(':')).title}»")
        tag.startsWith("rewrite") -> tr("Поправляю надписи", "Fixing texts")
        else -> tr("ИИ проверяет новые карточки", "The AI is checking new cards")
    }

    /**
     * Команда ворону «перепроверь папку» ([category] = null — все папки).
     * Карточки, поправленные руками, не трогаем. Без ИИ перепроверяем по правилам.
     */
    fun recheck(category: String?) {
        val tag = "recheck:" + (category ?: "*")
        val old = job?.takeIf { it.isActive }
        if (old != null) {
            // ИИ сам взялся за новые карточки: просьба человека важнее. Другую просьбу не перебиваем
            if (!jobTag.startsWith("run")) return
            job = null
            old.cancel()
        }
        launchJob(tag) { done ->
            old?.join()
            val dao = app.db.cards()
            val own = app.prefs.titleExamples.map { it.second }
            val all = dao.allOnce().filter { it.ocrText.isNotBlank() && !app.isLocked(it.category) && (category == null || it.category == category || it.id in done) }
            // карточку, где человек и папку выбрал, и название написал сам, не трогаем
            val cards = all.filter { it.source != Card.SURE && !(it.folderByHand && it.titleByHand(own) && it.summary.isNotBlank()) }
            val sureDocs = all.filter { it.source == Card.SURE && it.file.isNotBlank() }
            if (cards.isEmpty() && sureDocs.isEmpty()) {
                _state.value = State(lastResult = tr("Перепроверять нечего: здесь только карточки с твоими правками", "Nothing to recheck: there are only cards you edited yourself"))
                return@launchJob
            }
            val noAi = whyNoAi()
            // сначала правила: это секунды, и явные промахи исправлены, даже если ИИ потом не запустится
            rulePass(cards + sureDocs, own, onlySure = noAi == null)
            if (noAi == null && cards.isNotEmpty()) {
                run(cards.filter { it.id !in done }.mapNotNull { dao.byIdOnce(it.id) }, force = true, before = cards.count { it.id in done }, extra = sureDocs.size)
            } else {
                finish(cards.size + sureDocs.size, noAi = noAi)
            }
        }
    }

    /** Итог работы: сколько проверено и что поменялось. */
    private fun finish(checked: Int, noAi: String? = null, failed: Int = 0, failedWhat: String = "") {
        _state.value = State(
            lastResult = tr("Готово, проверил карточек: $checked", "Done, cards checked: $checked"),
            at = System.currentTimeMillis(), checked = checked, moved = moved.toList(), renamed = renamed.toList(), described = described.toList(),
            noAi = noAi, failed = failed, failedWhat = failedWhat, unread = unread, gone = gone,
        )
        com.vladislavvest.crowbox.ui.Sfx.caw()
    }

    /** Быстрая проверка правилами. [onlySure] — следом пойдёт ИИ, поэтому меняем только то, в чём правила уверены. */
    private suspend fun rulePass(cards: List<Card>, own: List<String>, onlySure: Boolean) {
        val dao = app.db.cards()
        val cats = app.categories.value
        unread = 0; gone = 0
        cards.forEachIndexed { i, card ->
            coroutineContext.ensureActive()
            show(tr("Карточка ${i + 1} из ${cards.size}", "Card ${i + 1} of ${cards.size}"), tr("Быстро смотрю по правилам", "Quick look by rules"), i, cards.size)
            // человек мог успеть поправить или удалить карточку
            val c = dao.byIdOnce(card.id) ?: return@forEachIndexed
            val doc = c.file.isNotBlank()
            val r = if (doc) DocAnalyzer.ofCard(c, cats) else RuleAnalyzer.analyze(c.ocrText, cats)
            val sure = r.confidence >= 12
            val move = !c.folderByHand && r.category != c.category && (sure || (!onlySure && c.source != Card.SURE && r.category != Category.OTHER.name))
            // испорченные надписи меняем, хорошие не трогаем; свои названия хозяина тоже
            val (t, s) = when {
                doc -> null to null
                // название своё не трогаем, но пустое описание под ним можно заполнить
                c.titleByHand(own) -> null to r.summary.takeIf { c.summary.isBlank() && it.isNotBlank() && r.confidence > 0 && !summaryBroken(it, c.title) }
                else -> repair(c.title, c.summary, r, c.category, c.ocrText)
            }
            // адрес раньше обрезался до «site.ru» от «jobs.site.ru»
            val link = r.link.takeIf { !doc && c.link.isNotBlank() && it.endsWith("." + c.link) } ?: c.link
            if (move || t != null || s != null || link != c.link) {
                dao.update(c.copy(
                    category = if (move) r.category else c.category,
                    action = if (move) r.action.ifBlank { c.action } else c.action,
                    title = t ?: c.title, summary = s ?: c.summary, link = link,
                ))
            }
            if (move) noteMove(c.id, c.category, r.category)
            noteTexts(c, t ?: c.title, s ?: c.summary)
        }
    }

    /** Карточку могли переложить дважды (правила, потом ИИ): в отчёте одна строка, «вернуть» возвращает в самое начало. */
    private fun noteMove(id: Long, from: String, to: String) {
        val first = moved.firstOrNull { it.first == id }
        moved.removeAll { it.first == id }
        if ((first?.second ?: from) != to) moved += Triple(id, first?.second ?: from, to)
    }

    /** Запомнить прежние надписи (для «вернуть») и записать перемену в отчёт. */
    private fun noteTexts(old: Card, title: String, summary: String) {
        val t = title.trim() != old.title.trim()
        if (!t && summary.trim() == old.summary.trim()) return
        previous.putIfAbsent(old.id, old.title to old.summary)
        val first = renamed.firstOrNull { it.first == old.id }?.second ?: old.title
        renamed.removeAll { it.first == old.id }
        described.removeAll { it.first == old.id }
        if (first.trim() != title.trim()) renamed += Triple(old.id, first, title) else described += Triple(old.id, title, title)
    }

    /** Остановить (например, на время сканирования). */
    /** Дождаться, пока ИИ доделает работу (для разбора в фоне). */
    suspend fun awaitIdle() { job?.join() }

    fun pause() {
        if (job?.isActive == true) {
            paused = true
            job?.cancel()
            _state.value = State(lastResult = tr("Сначала проверю новые скрины, потом ИИ продолжит", "New screenshots first, then the AI will go on"))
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
        app.teacher.learn(listOf(c), from, show = false)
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
            show(tr("Просыпается ИИ, это до минуты", "The AI is waking up, up to a minute"), "", 0, cards.size, since = System.currentTimeMillis())
            var llm: Brain? = null
            var changed = 0
            var rejected = 0
            val renamedNow = ArrayList<Triple<Long, String, String>>()
            val describedNow = ArrayList<Triple<Long, String, String>>()
            var failure: String? = null
            val skipNote = if (skippedOwn > 0) tr(" (ещё $skippedOwn с твоими названиями не трогаю)", " ($skippedOwn more with your own titles are left alone)") else ""
            // скрины перечитываем до того, как проснётся ИИ: вместе с ним телефону может не хватить памяти
            val scans = prescan(cards)
            show(tr("Просыпается ИИ, это до минуты", "The AI is waking up, up to a minute"), "", 0, cards.size, since = System.currentTimeMillis())
            try {
                app.prefs.aiLoading = true
                llm = withContext(Dispatchers.IO) { openAi() }
                llm.examples = app.prefs.corrections
                llm.titleExamples = app.prefs.titleExamples
                llm.tuning = LlmAnalyzer.Tuning(app.prefs.aiTemp, app.prefs.aiTopK, app.prefs.aiMaxTokens)
                cards.forEachIndexed { i, card ->
                    coroutineContext.ensureActive()
                    show(tr("Карточка ${i + 1} из ${cards.size}$skipNote: «${card.title.take(30)}»", "Card ${i + 1} of ${cards.size}$skipNote: «${card.title.take(30)}»"), tr("ИИ думает над названием и описанием", "The AI is working on the title and summary"), i, cards.size, since = System.currentTimeMillis())
                    val fresh = dao.byIdOnce(card.id) ?: return@forEachIndexed
                    app.prefs.markAiDone(fresh.id)
                    val cats = app.categories.value
                    val (text, heads) = scans[fresh.id] ?: rescan(fresh)
                    // крупный заголовок, который правила нашли надёжно, ставим даже если ИИ оставит старое
                    val head = headlineTitle(text, heads, cats)?.takeIf { headBetter(it, fresh.title, heads) }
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
                        resAi.source == "ai" && (onlyId != null || titleWeak(fresh.title) || ScreenParts.isAlien(fresh.title, shop)) && RewriteCheck.titleOk(resAi.title, fresh.title, text) && !(RewriteCheck.isHeadline(fresh.title, heads) && RewriteCheck.phraseInstead(resAi.title, fresh.title)) && !ScreenParts.isAlien(resAi.title, shop) && RuleAnalyzer.titleLike(resAi.title) && RuleAnalyzer.isGoodTitle(resAi.title) -> resAi.title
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
            show(tr("Скрин ${i + 1} из ${cards.size}: «${c.title.take(30)}»", "Screenshot ${i + 1} of ${cards.size}: «${c.title.take(30)}»"), tr("Шаг 1 из 2: перечитываю текст на скринах", "Step 1 of 2: re-reading the text"), i, cards.size)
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
    private fun headBetter(found: Analysis, current: String, heads: List<String>): Boolean {
        val head = found.title
        val n = { x: String -> x.lowercase().replace('ё', 'е').replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim() }
        val h = n(head); val c = n(current)
        if (h == c || h.isEmpty()) return false
        // хорошее название («На крючке») не меняем ни на что: заголовок скрина бывает и шапкой сервиса
        if (titleWeak(current) || !RuleAnalyzer.titleLike(current)) return !RewriteCheck.isHeadline(current, heads)
        // у фильма, книги, игры, песни короткий крупный заголовок вернее фразы из описания
        return found.category in named && RewriteCheck.headInstead(head, current, heads)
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
        val s = _state.value
        paused = false
        app.prefs.aiPending = null
        job?.cancel()
        _state.value = State(
            lastResult = tr("Остановлено на ${s.done} из ${s.total}. Можно запустить снова в любой момент", "Stopped at ${s.done} of ${s.total}. You can start again any time"),
            moved = moved.toList(), renamed = renamed.toList(), described = described.toList(),
        )
    }

    /** [before] — сколько карточек сделано до паузы, [extra] — сколько проверили одни правила. */
    private suspend fun run(all: List<Card>, force: Boolean, before: Int = 0, extra: Int = 0) {
        val dao = app.db.cards()
        // секретные папки ворон не трогает
        val queue = all.filter { !app.isLocked(it.category) }
        if (queue.isEmpty()) {
            if (before + extra > 0) finish(before + extra) else _state.value = State()
            return
        }
        val total = before + queue.size
        var llm: Brain? = null
        var failed = 0
        var failedInRow = 0
        var lastError = ""
        var failedWhat = ""
        var spentMs = 0L
        val own0 = app.prefs.titleExamples.map { it.second }
        val scans = prescan(queue.filter { (force || it.source == "rules") && !it.titleByHand(own0) })
        show(tr("Просыпается ИИ, это до минуты", "The AI is waking up, up to a minute"), tr("Шаг 2 из 2: запускаю ИИ", "Step 2 of 2: starting the AI"), before, total, since = System.currentTimeMillis())
        try {
            app.prefs.aiLoading = true
            llm = withContext(Dispatchers.IO) { openAi() }
            llm.examples = app.prefs.corrections
                llm.titleExamples = app.prefs.titleExamples
                llm.tuning = LlmAnalyzer.Tuning(app.prefs.aiTemp, app.prefs.aiTopK, app.prefs.aiMaxTokens)
            queue.forEachIndexed { i, card ->
                coroutineContext.ensureActive()
                val t0 = System.currentTimeMillis()
                show(
                    tr("Карточка ${before + i + 1} из $total: «${card.title.take(30)}»", "Card ${before + i + 1} of $total: «${card.title.take(30)}»"),
                    tr("Шаг 2 из 2: ИИ сверяет папку, название и описание", "Step 2 of 2: the AI is checking the folder, title and summary"),
                    before + i, total, since = t0, leftSec = if (i == 0) 0 else (spentMs / i * (queue.size - i) / 1000).toInt(),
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
                var seenHeads = emptyList<String>()
                val fromHeads = if (!lockTitle) {
                    val (text, heads) = scans[fresh.id] ?: rescan(fresh)
                    seenHeads = heads
                    val ruleNow = RuleAnalyzer.analyze(text, cats, heads)
                    fix = repair(fresh.title, fresh.summary, ruleNow, fresh.category, text)
                    page = if (ScreenParts.isOwnCard(ruleNow)) ruleNow.title to ruleNow.summary else moviePage(ruleNow, text)
                    chatSummary = ruleNow.summary.takeIf { it.startsWith("💬") }
                    headlineTitle(text, heads, cats)?.takeIf { headBetter(it, fresh.title, heads) }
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
                val rules = if (lightModel || rules0.confidence >= 12) rules0 else rules0.copy(confidence = minOf(rules0.confidence, 8))
                val res0 = if (ScreenParts.isOwnCard(rules0) && fresh.file.isBlank()) rules.copy(source = "ai") else try {
                    llm.similar = similarOf(fresh)
                    // у документа имя файла часто говорит больше, чем первая страница
                    val seen = if (fresh.file.isBlank()) fresh.ocrText else "Файл: ${DocAnalyzer.niceName(fresh.file.substringAfterLast('/'))}\n${fresh.ocrText}"
                    llm.analyze(seen, rules, cats).also {
                        failedInRow = 0
                        if (it.source != "ai") {
                            failed++
                            failedWhat = "«${fresh.title.take(30)}»: " + if (llm.lastAnswer.isBlank()) tr("пустой ответ", "empty answer") else tr("ответил непонятно", "unclear answer")
                        }
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    // ИИ споткнулся: то, что уже исправили правила, всё равно сохраняем
                    failed++; failedInRow++
                    lastError = e.message ?: e.javaClass.simpleName
                    failedWhat = "«${fresh.title.take(30)}»: " + lastError.take(80)
                    if (failedInRow >= 3) throw IllegalStateException(lastError)
                    rules
                }
                // ответил — значит памяти хватает, флаг «упало» больше не нужен
                if (failedInRow == 0) app.prefs.aiLoading = false
                spentMs += System.currentTimeMillis() - t0
                // хорошее название от правил оставляем; слабое ИИ переписывает, если новое взято из слов со скрина
                val res1 = if (res0.source != "ai") res0 else {
                    // баннер магазина или кнопки уведомления названием не ставим, даже если их выбрал ИИ
                    val shop = Category.SHOPPING.name.let { it == rules0.category || it == res0.category || it == fresh.category }
                    // верное короткое название («Апостол») ИИ на фразу из описания не меняет
                    val rename = !lockTitle && !RewriteCheck.isHeadline(base.title, seenHeads) && !RewriteCheck.phraseInstead(res0.title, base.title) && (titleWeak(base.title) || ScreenParts.isAlien(base.title, shop)) &&
                        RewriteCheck.titleOk(res0.title, base.title, fresh.ocrText) && !ScreenParts.isAlien(res0.title, shop)
                    val sum = res0.summary.takeUnless { ScreenParts.isAlien(it, shop) }.orEmpty()
                    if (rename) res0.copy(summary = if (RewriteCheck.summaryOk(sum)) sum else base.summary)
                    else res0.copy(title = base.title, summary = base.summary.ifBlank { sum })
                }
                if (res1.source != "ai") {
                    // дважды не ответил про одну карточку — больше сам к ней не возвращается, решение правил остаётся
                    val given = app.prefs.aiMissed(fresh.id) && fresh.source == "rules"
                    if (!fixed) {
                        if (given) dao.update(fresh.copy(source = "ai"))
                        return@forEachIndexed
                    }
                }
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
                if (res.category == fresh.category && res.title == fresh.title && res.summary == fresh.summary && fresh.source != "rules") return@forEachIndexed
                // ИИ думает минутами: за это время человек мог удалить карточку, подписать её или отметить «Готово»
                val now = dao.byIdOnce(fresh.id) ?: return@forEachIndexed
                dao.update(
                    fresh.copy(
                        done = now.done, why = now.why, sorted = now.sorted, fresh = now.fresh,
                        category = res.category,
                        title = res.title,
                        summary = res.summary,
                        action = res.action,
                        details = res.details,
                        // ссылку берём со скрина: ИИ её иногда обрезает
                        link = if (fresh.file.isNotBlank()) res.link else rules0.link.ifBlank { res.link },
                        source = if (lockFolder) fresh.source else "ai",
                    )
                )
                if (res.category != fresh.category) noteMove(fresh.id, fresh.category, res.category)
                noteTexts(fresh, res.title, res.summary)
            }
            finish(total + extra, failed = failed, failedWhat = failedWhat)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            // то, что успели правила и ИИ, остаётся в отчёте
            finish(if (force) total + extra else _state.value.done, noAi = tr("ИИ не запустился: ${e.message?.take(120) ?: "не хватило памяти"}", "the AI didn't start: ${e.message?.take(120) ?: "not enough memory"}"), failed = failed)
        } finally {
            app.prefs.aiLoading = false
            withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) { runCatching { llm?.close() } }
        }
    }
}
