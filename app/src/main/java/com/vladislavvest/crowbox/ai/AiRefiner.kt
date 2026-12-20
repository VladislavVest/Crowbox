package com.vladislavvest.crowbox.ai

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

    data class State(
        val running: Boolean = false,
        val step: String = "",
        val done: Int = 0,
        val total: Int = 0,
        val lastResult: String? = null,
        /** Что ворон переложил в последний раз: (карточка, было, стало) — чтобы можно было отменить. */
        val moved: List<Triple<Long, String, String>> = emptyList(),
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state
    private var job: Job? = null

    /** Слабый телефон и тяжёлая модель: ИИ сам после сканирования не запускаем, только по кнопке. */
    val weakPhone: Boolean get() = app.models.ramGb < 6.0 && app.models.kind == ModelManager.Kind.SMART

    /** Меньше 6 ГБ памяти: ИИ только выбирает папку (быстро), остальное делают правила. */
    val fastMode: Boolean get() = app.models.ramGb < 6.0

    /** Быстрый режим с лёгкой моделью: запускается сам после проверки скринов (своя настройка, по умолчанию включено). */
    private val fastLight: Boolean get() = fastMode && app.models.kind == ModelManager.Kind.LIGHT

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
        job = app.scope.launch(Dispatchers.Default) {
            val dao = app.db.cards()
            run(if (onlyId != null) listOfNotNull(dao.byIdOnce(onlyId)) else dao.pendingAi(), force = false)
        }
    }

    /**
     * Команда ворону «перепроверь папку» ([category] = null — все папки).
     * Карточки, поправленные руками, не трогаем. Без ИИ перепроверяем по правилам.
     */
    fun recheck(category: String?) {
        if (job?.isActive == true) return
        job = app.scope.launch(Dispatchers.Default) {
            val dao = app.db.cards()
            val cards = dao.allOnce().filter { it.source != "manual" && it.ocrText.isNotBlank() && !app.isLocked(it.category) && (category == null || it.category == category) }
            if (cards.isEmpty()) {
                _state.value = State(lastResult = "Перепроверять нечего: здесь только карточки, которые ты поправил сам")
                return@launch
            }
            if (app.models.isReady && app.prefs.useAi) {
                run(cards, force = true)
            } else {
                _state.value = State(running = true, step = "Ворон перепроверяет по правилам…", total = cards.size)
                val cats = app.categories.value
                val moved = ArrayList<Triple<Long, String, String>>()
                cards.forEach { c ->
                    val r = RuleAnalyzer.analyze(c.ocrText, cats)
                    if (r.category != c.category && r.category != Category.OTHER.name) {
                        dao.update(c.copy(category = r.category, action = r.action.ifBlank { c.action }))
                        moved += Triple(c.id, c.category, r.category)
                    }
                }
                _state.value = State(
                    lastResult = "Ворон перепроверил карточек: ${cards.size}" +
                        if (moved.isEmpty()) ". Все лежат на своих местах" else ". Переложил: ${moved.size}",
                    moved = moved,
                )
                com.vladislavvest.crowbox.ui.Sfx.caw()
            }
        }
    }

    /** Остановить (например, на время сканирования). */
    fun pause() {
        if (job?.isActive == true) {
            job?.cancel()
            _state.value = State(lastResult = "ИИ на паузе")
        }
    }

    /** Вернуть карточки, которые ворон переложил, на прежние места. */
    fun undoMoves() {
        val moves = _state.value.moved
        if (moves.isEmpty()) return
        app.scope.launch {
            val dao = app.db.cards()
            moves.forEach { (id, from, to) ->
                val c = dao.byIdOnce(id) ?: return@forEach
                if (c.category == to) dao.update(c.copy(category = from, source = "manual"))
            }
            _state.value = State(lastResult = "Вернул на место: ${moves.size}")
        }
    }

    /** Надписи до «Поправить надписи»: карточка → (название, описание). Чтобы вернуть как было. */
    private val previous = java.util.concurrent.ConcurrentHashMap<Long, Pair<String, String>>()
    fun canUndoRewrite(id: Long) = previous.containsKey(id)

    /**
     * «✨ Поправить надписи»: ИИ переписывает название и описание (папку не трогает).
     * Одна карточка ([onlyId]) или вся папка ([category]); в папке пропускаем поправленные руками.
     */
    fun rewrite(onlyId: Long? = null, category: String? = null) {
        if (!app.models.isReady) return
        if (job?.isActive == true) return
        job = app.scope.launch(Dispatchers.Default) {
            val dao = app.db.cards()
            val queue = if (onlyId != null) listOfNotNull(dao.byIdOnce(onlyId))
            else dao.allOnce().filter { it.category == category && it.source != "manual" }
            val cards = queue.filter { it.ocrText.isNotBlank() && !app.isLocked(it.category) }
            if (cards.isEmpty()) {
                _state.value = State(lastResult = "Тут нечего переписывать: нет текста со скрина")
                return@launch
            }
            _state.value = State(running = true, step = "Просыпается ИИ (до минуты)…", total = cards.size)
            var llm: LlmAnalyzer? = null
            var changed = 0
            try {
                app.prefs.aiLoading = true
                llm = withContext(Dispatchers.IO) { LlmAnalyzer.open(app, app.models.modelFile) }
                llm.examples = app.prefs.corrections
                cards.forEachIndexed { i, card ->
                    coroutineContext.ensureActive()
                    _state.value = State(running = true, step = "ИИ переписывает надписи ${i + 1} из ${cards.size}: ${card.title.take(30)}", done = i, total = cards.size)
                    val fresh = dao.byIdOnce(card.id) ?: return@forEachIndexed
                    val cats = app.categories.value
                    val rules = RuleAnalyzer.analyze(fresh.ocrText, cats).copy(title = fresh.title, summary = fresh.summary, category = fresh.category)
                    val res = runCatching { llm.analyze(fresh.ocrText, rules, cats) }.getOrNull() ?: return@forEachIndexed
                    app.prefs.aiLoading = false
                    if (res.source != "ai" || res.title.isBlank()) return@forEachIndexed
                    if (res.title == fresh.title && res.summary == fresh.summary) return@forEachIndexed
                    previous.putIfAbsent(fresh.id, fresh.title to fresh.summary)
                    dao.update(fresh.copy(title = res.title.take(90), summary = res.summary, source = if (fresh.source == "rules") "ai" else fresh.source))
                    changed++
                }
                _state.value = State(lastResult = if (changed == 0) "ИИ не нашёл, что улучшить в надписях" else "ИИ переписал надписи: $changed. Если стало хуже, в карточке есть «Вернуть как было»")
                if (changed > 0) com.vladislavvest.crowbox.ui.Sfx.caw()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.value = State(lastResult = "ИИ не смог запуститься: ${e.message ?: "не хватило памяти"}")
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
        _state.value = State(lastResult = "Остановлено. Можно продолжить в любой момент")
    }

    private suspend fun run(all: List<Card>, force: Boolean) {
        val dao = app.db.cards()
        // секретные папки ворон не трогает
        val queue = all.filter { !app.isLocked(it.category) }
        if (queue.isEmpty()) {
            _state.value = State()
            return
        }
        _state.value = State(running = true, step = "Просыпается ИИ (до минуты)…", total = queue.size)
        var llm: LlmAnalyzer? = null
        var improved = 0
        val moved = ArrayList<Triple<Long, String, String>>()
        try {
            app.prefs.aiLoading = true
            llm = withContext(Dispatchers.IO) { LlmAnalyzer.open(app, app.models.modelFile) }
            llm.examples = app.prefs.corrections
            queue.forEachIndexed { i, card ->
                coroutineContext.ensureActive()
                _state.value = State(
                    running = true,
                    step = (if (fastMode) "ИИ выбирает папку" else "ИИ уточняет карточку") + " ${i + 1} из ${queue.size}: ${card.title.take(30)}",
                    done = i, total = queue.size,
                )
                // Человек мог успеть поправить или удалить карточку — перечитываем
                val fresh = dao.byIdOnce(card.id) ?: return@forEachIndexed
                if (fresh.source == "manual" || (!force && fresh.source != "rules")) return@forEachIndexed
                val cats = app.categories.value
                // название и описание из карточки: они учитывали крупный шрифт скрина
                val rules = RuleAnalyzer.analyze(fresh.ocrText, cats).copy(title = fresh.title, summary = fresh.summary)
                val res = runCatching {
                    if (fastMode) llm.classify(fresh.ocrText, rules, cats) else llm.analyze(fresh.ocrText, rules, cats)
                }.getOrNull()
                    ?: return@forEachIndexed
                if (res.source != "ai") return@forEachIndexed
                dao.update(
                    fresh.copy(
                        category = res.category,
                        title = res.title,
                        summary = res.summary,
                        action = res.action,
                        details = res.details,
                        link = res.link,
                        source = "ai",
                    )
                )
                improved++
                if (res.category != fresh.category) moved += Triple(fresh.id, fresh.category, res.category)
                // Первая карточка прошла — значит памяти хватает, флаг «упало» больше не нужен
                app.prefs.aiLoading = false
            }
            _state.value = State(
                lastResult = (if (fastMode) "Ворон проверил карточек: $improved" else "ИИ уточнил карточек: $improved") +
                    if (moved.isNotEmpty()) ". Переложил в другие папки: ${moved.size}" else ". Все лежали на своих местах",
                moved = moved,
            )
            if (improved > 0) com.vladislavvest.crowbox.ui.Sfx.caw()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            _state.value = State(lastResult = "ИИ не смог запуститься: ${e.message ?: "не хватило памяти"}")
        } finally {
            app.prefs.aiLoading = false
            withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) { runCatching { llm?.close() } }
        }
    }
}
