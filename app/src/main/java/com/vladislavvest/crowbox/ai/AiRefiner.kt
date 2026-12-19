package com.vladislavvest.crowbox.ai

import com.vladislavvest.crowbox.CrowApp
import com.vladislavvest.crowbox.data.Card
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
        job = app.scope.launch(Dispatchers.Default) { run(onlyId) }
    }

    /** Остановить (например, на время сканирования). */
    fun pause() {
        if (job?.isActive == true) {
            job?.cancel()
            _state.value = State(lastResult = "ИИ на паузе")
        }
    }

    fun stop() {
        job?.cancel()
        _state.value = State(lastResult = "Остановлено. Можно продолжить в любой момент")
    }

    private suspend fun run(onlyId: Long?) {
        val dao = app.db.cards()
        val queue: List<Card> = if (onlyId != null) listOfNotNull(dao.byIdOnce(onlyId)) else dao.pendingAi()
        if (queue.isEmpty()) {
            _state.value = State()
            return
        }
        _state.value = State(running = true, step = "Просыпается ИИ (до минуты)…", total = queue.size)
        var llm: LlmAnalyzer? = null
        var improved = 0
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
                if (fresh.source != "rules") return@forEachIndexed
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
                // Первая карточка прошла — значит памяти хватает, флаг «упало» больше не нужен
                app.prefs.aiLoading = false
            }
            _state.value = State(lastResult = (if (fastMode) "ИИ проверил папки у карточек: " else "ИИ уточнил карточек: ") + improved)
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
