package com.vladislavvest.crowbox.ai

import com.vladislavvest.crowbox.CrowApp
import com.vladislavvest.crowbox.data.Card
import com.vladislavvest.crowbox.data.Category
import com.vladislavvest.crowbox.data.Nest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Человек переложил карточки: ворон переносит их, разбирает свою ошибку и рассказывает, что понял. */
class Teacher(private val app: CrowApp) {
    /** Что ворон понял из переноса (для окошка). */
    data class Learned(
        val ids: List<Long>,
        val from: String,
        val to: String,
        val clues: List<Lessons.Clue>,
        /** Все слова, из которых можно выбрать приметы самому. */
        val words: List<Lessons.Clue>,
        /** Слово, которое сбило правила. */
        val culprit: String? = null,
        /** Правила положили бы верно, папку перепутал ИИ. */
        val aiFault: Boolean = false,
        /** Похожие карточки в других папках. */
        val similar: List<Card> = emptyList(),
        val picked: Boolean = false,
    )

    private val _learned = MutableStateFlow<Learned?>(null)
    val learned: StateFlow<Learned?> = _learned
    fun close() { _learned.value = null }

    private val lock = Mutex()

    private fun save(l: List<Lessons.Lesson>) { app.prefs.lessons = Lessons.toJson(l); Lessons.active = l }

    /** Перенести карточки в папку [to] и сделать вывод. */
    fun move(cards: List<Card>, to: String) {
        app.scope.launch {
            val dao = app.db.cards()
            cards.forEach { c -> dao.byIdOnce(c.id)?.let { dao.update(it.copy(category = to, source = it.movedByHand())) } }
            learn(cards, to)
        }
    }

    /** [cards] — какими они были до переноса. [show] — показать окошко «Ворон понял». */
    suspend fun learn(cards: List<Card>, to: String, show: Boolean = true) = withContext(Dispatchers.Default) {
        val moved = cards.filter { it.category != to }
        if (moved.isEmpty()) return@withContext
        lock.withLock {
            moved.forEach { app.prefs.rememberCorrection(it.title + ". " + it.summary, to) }
            if (show) app.addShinies(Nest.PER_LESSON * moved.size)
            val all = app.db.cards().allOnce().filter { !app.isLocked(it.category) }
            val cats = app.categories.value
            var lessons = Lessons.active
            val fresh = ArrayList<Lessons.Lesson>()
            // что решили бы одни правила, без уроков: так видно, кто ошибся
            val ruled = moved.first().let { c -> if (c.file.isNotBlank()) null else RuleAnalyzer.analyze(c.ocrText, cats, lessons = emptyList()) }
            moved.forEach { c ->
                // «Другое» значит только «сюда не подходит»: приметой это не станет
                val l = if (to == Category.OTHER.name || c.ocrText.isBlank()) null else Lessons.learn(c, c.category, to, all)
                lessons = Lessons.add(lessons, c, to, l)
                if (l != null && l.clues.isNotEmpty()) fresh += l
            }
            save(lessons)
            if (!show) return@withContext
            val first = moved.first()
            // общие для нескольких карточек слова важнее
            val clues = fresh.flatMap { it.clues }.groupBy { it.stem }.values.sortedByDescending { it.size }.map { it.first() }
            _learned.value = Learned(
                ids = moved.map { it.id }, from = first.category, to = to, clues = clues.take(8),
                words = if (to == Category.OTHER.name) emptyList() else moved.take(5).flatMap { Lessons.candidates(it, to, all, 12) }.distinctBy { it.stem }.take(14),
                culprit = if (ruled?.category == first.category) Lessons.culprit(first, first.category) else null,
                aiFault = first.source == "ai" && ruled?.category == to,
                similar = similar(to, moved.map { it.id }, fresh),
            )
        }
    }

    /** Карточки в других папках, которые подходят под новые уроки. Положенное руками не предлагаем. */
    private suspend fun similar(to: String, ids: List<Long>, fresh: List<Lessons.Lesson>): List<Card> {
        if (fresh.isEmpty()) return emptyList()
        val mine = fresh.map { it.cardId }.toSet()
        return app.db.cards().allOnce().filter { c ->
            c.id !in ids && c.category != to && !c.folderByHand && c.ocrText.isNotBlank() && !app.isLocked(c.category) &&
                !(c.file.isBlank() && ScreenParts.isOwnScreen(c.ocrText)) &&
                Lessons.match(Lessons.textOf(c), Lessons.kindOf(c), setOf(to), c.category)?.lesson?.cardId in mine
        }
    }

    /** «Переложить»: человек согласился, это его выбор папки. */
    fun moveSimilar() {
        val l = _learned.value ?: return
        _learned.value = null
        app.scope.launch {
            val dao = app.db.cards()
            l.similar.forEach { c -> dao.byIdOnce(c.id)?.takeIf { it.category == c.category }?.let { dao.update(it.copy(category = l.to, source = it.movedByHand())) } }
        }
    }

    /** «Не то»: приметы выбрал сам человек. Ничего не выбрал — урок забываем. */
    fun correct(clues: List<Lessons.Clue>) {
        val l = _learned.value ?: return
        app.scope.launch(Dispatchers.Default) {
            lock.withLock {
                val old = Lessons.active.filter { it.cardId in l.ids && it.to == l.to }
                val rest = Lessons.active - old.toSet()
                if (clues.isEmpty()) { save(rest); _learned.value = null; return@withLock }
                val kind = old.firstOrNull()?.kind ?: app.db.cards().byIdOnce(l.ids.first())?.let(Lessons::kindOf) ?: Lessons.Kind.SCREEN
                val new = Lessons.Lesson(l.ids.first(), l.from, l.to, kind, clues, picked = true)
                save((rest + new).takeLast(Lessons.MAX))
                _learned.value = l.copy(clues = clues, picked = true, similar = similar(l.to, l.ids, listOf(new)))
            }
        }
    }

    /** При запуске: вспомнить уроки. Один раз учимся и на карточках, которые человек переложил раньше. */
    fun start() {
        Lessons.active = Lessons.fromJson(app.prefs.lessons)
        if (app.prefs.lessonsSeeded) return
        app.scope.launch(Dispatchers.Default) {
            runCatching {
                lock.withLock {
                    val all = app.db.cards().allOnce().filter { !app.isLocked(it.category) }
                    val cats = app.db.cards().categoriesOnce()
                    var lessons = Lessons.active
                    all.filter { it.folderByHand && it.file.isBlank() && it.ocrText.isNotBlank() && it.category != Category.OTHER.name }.takeLast(30).forEach { c ->
                        val r = RuleAnalyzer.analyze(c.ocrText, cats, lessons = emptyList())
                        if (r.category != c.category && !ScreenParts.isOwnCard(r)) lessons = Lessons.add(lessons, c, c.category, Lessons.learn(c, r.category, c.category, all))
                    }
                    save(lessons)
                }
                app.prefs.lessonsSeeded = true
            }
        }
    }
}
