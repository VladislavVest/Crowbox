package com.vladislavvest.crowbox

import android.app.Application
import com.vladislavvest.crowbox.ai.AiRefiner
import com.vladislavvest.crowbox.ai.ModelManager
import com.vladislavvest.crowbox.data.AppDb
import com.vladislavvest.crowbox.data.Cat
import com.vladislavvest.crowbox.data.Category
import com.vladislavvest.crowbox.data.Prefs
import com.vladislavvest.crowbox.scan.Scanner
import com.vladislavvest.crowbox.ui.Sfx
import com.vladislavvest.crowbox.update.Updater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

class CrowApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val db by lazy { AppDb.create(this) }
    val prefs by lazy { Prefs(this) }
    val models by lazy { ModelManager(this, scope) }
    val scanner by lazy { Scanner(this) }
    val updater by lazy { Updater(this, scope) }
    val refiner by lazy { AiRefiner(this) }
    /** Учит ворона на карточках, которые человек переложил сам. */
    val teacher by lazy { com.vladislavvest.crowbox.ai.Teacher(this) }

    /** Все категории (встроенные + свои), всегда свежие. */
    val categories: StateFlow<List<Cat>> by lazy {
        kotlinx.coroutines.flow.combine(db.cards().categories(), L.flow) { list, lang ->
            // стандартные папки, которые не переименовывали, — на языке интерфейса
            if (lang != "en") list else list.map { c ->
                val std = Category.entries.firstOrNull { it.name == c.key }
                if (c.builtin && std != null && c.title == std.title) c.copy(title = std.enTitle) else c
            }
        }.stateIn(scope, SharingStarted.Eagerly, Category.entries.map(Cat::from))
    }

    fun catOf(key: String?): Cat = categories.value.firstOrNull { it.key == key } ?: Cat.OTHER

    val wallpaperFile: File get() = File(filesDir, "wallpaper.img")
    val wallpaper = MutableStateFlow(0L)

    /** Меняется, когда ставят или снимают напоминание — чтобы экран карточки обновился. */
    val reminderTick = MutableStateFlow(0)

    /** Секретные папки открыты паролем (до ухода из приложения). */
    val secretOpen = MutableStateFlow(false)
    val lockedCats = MutableStateFlow(emptySet<String>())

    fun isLocked(category: String?) = category != null && category in lockedCats.value
    fun hidden(category: String?) = isLocked(category) && !secretOpen.value

    fun setPin(pin: String) {
        val salt = java.util.UUID.randomUUID().toString()
        prefs.pinSalt = salt
        prefs.pinHash = com.vladislavvest.crowbox.data.Secret.hash(pin, salt)
    }

    fun checkPin(pin: String) = prefs.pinHash.isNotBlank() && com.vladislavvest.crowbox.data.Secret.hash(pin, prefs.pinSalt) == prefs.pinHash

    fun setLocked(key: String, locked: Boolean) {
        prefs.lockedCats = if (locked) prefs.lockedCats + key else prefs.lockedCats - key
        lockedCats.value = prefs.lockedCats
    }

    /** Забыли пароль: карточки секретных папок удаляются, пароль сбрасывается. */
    suspend fun forgetPin() {
        val dao = db.cards()
        dao.allOnce().filter { it.category in lockedCats.value }.forEach { dao.delete(it) }
        prefs.lockedCats = emptySet(); lockedCats.value = emptySet()
        prefs.pinHash = ""; prefs.pinSalt = ""
        secretOpen.value = false
    }

    /** Выбранный ворон и снег — чтобы экраны сразу менялись. */
    val crowSkin = MutableStateFlow("black")
    /** Только что удалённые карточки: пару секунд внизу висит «Вернуть». */
    val justDeleted = MutableStateFlow<List<com.vladislavvest.crowbox.data.Card>>(emptyList())

    /** Удалить карточки с шорохом и возможностью вернуть. */
    fun deleteCards(cards: List<com.vladislavvest.crowbox.data.Card>) {
        if (cards.isEmpty()) return
        com.vladislavvest.crowbox.ui.Sfx.paper()
        scope.launch { cards.forEach { db.cards().delete(it) } }
        justDeleted.value = cards
    }

    /** Отметили «Готово»: ворон тихо каркает и подпрыгивает в углу. */
    val cheers = MutableStateFlow(0)
    fun cheer() {
        com.vladislavvest.crowbox.ui.Sfx.ding()
        com.vladislavvest.crowbox.ui.Sfx.cheer()
        com.vladislavvest.crowbox.data.CrowDeeds.last.value = null
        com.vladislavvest.crowbox.data.CrowDeeds.say("done")
        cheers.value = cheers.value + 1
    }

    fun undoDelete() {
        val cards = justDeleted.value
        justDeleted.value = emptyList()
        scope.launch { cards.forEach { db.cards().restore(it) } }
    }

    val snow = MutableStateFlow(true)

    /** Блестяшки в гнездо. */
    val shinies = MutableStateFlow(0)
    fun addShinies(n: Int) {
        prefs.shinies = (prefs.shinies + n).coerceAtLeast(0)
        shinies.value = prefs.shinies
        crowSkin.value = prefs.crowSkin
        snow.value = prefs.snow
    }

    /** Размер текста (1.0 — обычный). */
    val textScale = MutableStateFlow(1f)

    /** Затемнение фона (1.0 — как задумано). */
    val bgDim = MutableStateFlow(1f)

    /** Автопроверку скринов при открытии делаем один раз за запуск. */
    var autoScanDone = false

    override fun onCreate() {
        super.onCreate()
        instance = this
        L.apply(prefs.lang)
        textScale.value = prefs.textScale
        com.vladislavvest.crowbox.ui.Pal.look = com.vladislavvest.crowbox.ui.Look.of(prefs.shownLook)
        bgDim.value = prefs.bgDim
        wallpaper.value = if (wallpaperFile.exists()) prefs.wallpaperStamp else 0L
        Sfx.init(this)
        lockedCats.value = prefs.lockedCats
        shinies.value = prefs.shinies
        crowSkin.value = prefs.crowSkin
        snow.value = prefs.snow
        seedNest()
        addGamesFolder()
        cleanOldGarbage()
        teacher.start()
        fixFunCards()
        fixUndoneTitles()
        remindOldSubs()
        fillOldTitles()
        cleanDots()
        scope.launch { runCatching { scanner.cleanDocs() } }
        runCatching { com.vladislavvest.crowbox.notify.Reminder.schedule(this) }
        runCatching { com.vladislavvest.crowbox.notify.BgScan.schedule(this) }
        runCatching { com.vladislavvest.crowbox.watch.CrowWatchService.sync(this) }
        // ИИ скачался — включаем его и сразу перепроверяем то, что уже разложено правилами
        scope.launch {
            models.state.collect { st ->
                if (st is com.vladislavvest.crowbox.ai.ModelManager.State.Ready && prefs.aiAfterDownload) {
                    prefs.aiAfterDownload = false
                    prefs.useAi = true
                    prefs.aiCrashed = false
                    scanner.awaitIdle()
                    // тяжёлую модель на слабом телефоне сами не запускаем: только по кнопке
                    if (!refiner.weakPhone) refiner.start()
                }
            }
        }
        // Прошлый запуск ИИ уронил приложение (не хватило памяти) — выключаем ИИ, будут правила
        // Прошлый запуск закрылся, пока видеочип ещё ни разу не ответил (завис или упал) — выключаем видеочип
        if (prefs.gpuTrying) {
            prefs.gpuTrying = false
            if (prefs.useGpu) {
                prefs.useGpu = false
                prefs.gpuFailed = com.vladislavvest.crowbox.tr("в прошлый раз видеочип не ответил", "the GPU didn't answer last time")
            }
            prefs.aiLoading = false
        }
        // Если приложение было свёрнуто, его просто выгрузил телефон: это не падение, работу продолжим.
        if (prefs.aiLoading) {
            prefs.aiLoading = false
            if (prefs.bgSince == 0L && prefs.useGpu) {
                // упало на видеочипе — возвращаемся на процессор, ИИ не выключаем
                prefs.useGpu = false
                prefs.gpuFailed = "приложение закрылось, пока ИИ считал на видеочипе"
            } else if (prefs.bgSince == 0L && prefs.customModel) {
                // своя модель уронила приложение — возвращаем обычную, ИИ не выключаем
                prefs.customModel = false
            } else if (prefs.bgSince == 0L) {
                prefs.aiCrashed = true
                prefs.useAi = false
                prefs.aiPending = null
            }
        }
    }

    /**
     * Один раз после обновления правил: переложить карточки, которые лежат явно не там.
     * «Приколы» и «Другое» — если правила видят другую категорию; остальные — только если правила очень уверены.
     * Карточки, поправленные руками, не трогаем.
     */
    /**
     * До 0.2.1 «вернуть» в отчёте ворона считало возвращённое название своим: «ХАОСА» стало «поправлено тобой»
     * и образцом для ИИ. Слабые такие названия больше своими не считаем (папку при этом не трогаем).
     */
    private fun fixUndoneTitles() {
        val sp = getSharedPreferences("crowbox", MODE_PRIVATE)
        if (sp.getBoolean("fix9titles", false)) return
        scope.launch {
            runCatching {
                // только явно кривые: капс из кадра («ХАОСА») или обрывок фразы; короткие нормальные («Салем») остаются
                val weak = { t: String ->
                    val letters = t.filter(Char::isLetter)
                    (letters.length >= 3 && letters == letters.uppercase()) || !com.vladislavvest.crowbox.ai.RuleAnalyzer.titleLike(t)
                }
                prefs.titleExamples = prefs.titleExamples.filterNot { weak(it.second) }
                db.cards().allOnce().filter { it.source == "manual" && weak(it.title) }.forEach { c ->
                    db.cards().update(c.copy(source = "folder"))
                }
                sp.edit().putBoolean("fix9titles", true).apply()
            }
        }
    }

    private fun fixFunCards() {
        val sp = getSharedPreferences("crowbox", MODE_PRIVATE)
        if (sp.getBoolean("fix8", false)) return
        scope.launch {
            runCatching {
                val dao = db.cards()
                val cats = dao.categoriesOnce()
                dao.allOnce().filter { !it.folderByHand && it.ocrText.isNotBlank() }.forEach { c ->
                    val r = com.vladislavvest.crowbox.ai.RuleAnalyzer.analyze(c.ocrText, cats)
                    val better = when {
                        r.category == c.category -> false
                        c.category == Category.FUN.name -> true
                        c.category == Category.OTHER.name -> r.category != Category.OTHER.name
                        else -> r.confidence >= 9
                    }
                    // плохое название («© Заблокировано», «= ЕИНОПОИСК войти») меняем на новое
                    val badTitle = !com.vladislavvest.crowbox.ai.RuleAnalyzer.isGoodTitle(c.title) || r.title.startsWith("💬")
                    if (better || badTitle) {
                        dao.update(
                            c.copy(
                                category = if (better) r.category else c.category,
                                action = if (better) r.action.ifBlank { c.action } else c.action,
                                title = if (badTitle) r.title else c.title,
                                summary = if (badTitle) r.summary else c.summary,
                            )
                        )
                    }
                }
                sp.edit().putBoolean("fix8", true).apply()
            }
        }
    }

    /**
     * 0.1.25: стандартная папка «🎮 Игры» у тех, кто уже пользуется.
     * Если человек сам заводил папку «Игры», переносим её карточки в стандартную (название и значок оставляем его).
     */
    private fun addGamesFolder() {
        if (prefs.gamesAdded) return
        scope.launch {
            runCatching {
                val dao = db.cards()
                val cats = dao.categoriesOnce()
                if (cats.none { it.key == Category.GAMES.name }) {
                    val own = cats.firstOrNull { !it.builtin && it.title.trim().lowercase().let { t -> t.startsWith("игр") || t.startsWith("game") } }
                    val std = Cat.from(Category.GAMES)
                    dao.saveCategory(if (own != null) std.copy(title = own.title, emoji = own.emoji, sort = own.sort, words = own.words) else std.copy(sort = dao.maxSort() + 1))
                    if (own != null) {
                        dao.moveCards(own.key, std.key)
                        dao.deleteCategory(own.key)
                        if (own.key in prefs.lockedCats) { prefs.lockedCats = prefs.lockedCats - own.key + std.key; lockedCats.value = prefs.lockedCats }
                        prefs.corrections = prefs.corrections.map { (t, k) -> t to if (k == own.key) std.key else k }
                    }
                }
                prefs.gamesAdded = true
            }
        }
    }

    /** Один раз (0.2.4): подписки на скринах, разобранных раньше, — тоже напомнить за день. */
    private fun remindOldSubs() {
        if (prefs.subsChecked) return
        scope.launch {
            runCatching {
                db.cards().allOnce().filter { !it.done && it.ocrText.isNotBlank() }.forEach { c ->
                    val s = com.vladislavvest.crowbox.ai.Subscription.ofCard(c) ?: return@forEach
                    val at = com.vladislavvest.crowbox.ai.Subscription.remindAt(s) ?: return@forEach
                    // своё напоминание хозяина не трогаем
                    if (com.vladislavvest.crowbox.notify.CardReminder.at(c.id) < System.currentTimeMillis()) com.vladislavvest.crowbox.notify.CardReminder.schedule(this@CrowApp, c, at)
                }
                prefs.subsChecked = true
            }
        }
    }

    /** Один раз: названия, от которых осталось последнее слово, дополнить из сути («Фарси» → «Уроки Фарси»). */
    private fun fillOldTitles() {
        if (prefs.titlesFilled) return
        scope.launch {
            runCatching {
                val dao = db.cards()
                dao.allOnce().filter { (it.source == "ai" || it.source == "rules" || it.source == "folder") && it.file.isBlank() }.forEach { c ->
                    val full = com.vladislavvest.crowbox.ai.RewriteCheck.fullTitle(c.title, c.summary, c.ocrText, c.category) ?: return@forEach
                    dao.update(c.copy(title = full, summary = ""))
                }
                prefs.titlesFilled = true
            }
        }
    }

    /** Один раз: убрать лишнюю точку в начале описания («· 2014 - 2017, ужасы»), её оставляли старые версии. */
    private fun cleanDots() {
        if (prefs.dotsCleaned) return
        scope.launch {
            runCatching {
                val dao = db.cards()
                dao.allOnce().forEach { c ->
                    val s = c.summary.trimStart('·', '•', ' ')
                    if (s != c.summary && c.summary.trimStart().firstOrNull() in listOf('·', '•')) dao.update(c.copy(summary = s))
                }
                prefs.dotsCleaned = true
            }
        }
    }

    /** Один раз: начислить блестяшки за то, что уже разобрано до появления гнезда. */
    private fun seedNest() {
        if (prefs.nestSeeded) return
        scope.launch {
            runCatching {
                val all = db.cards().allOnce()
                addShinies(all.size * com.vladislavvest.crowbox.data.Nest.PER_CARD + all.count { it.done } * com.vladislavvest.crowbox.data.Nest.PER_DONE)
                prefs.nestSeeded = true
            }
        }
    }

    /** Один раз: убрать мусор строки состояния из карточек, сделанных старыми версиями. */
    private fun cleanOldGarbage() {
        val sp = getSharedPreferences("crowbox", MODE_PRIVATE)
        if (sp.getBoolean("cleanup2", false)) return
        scope.launch {
            runCatching {
                val dao = db.cards()
                val cats = categories.value
                fun nn(v: String) = if (v.trim().equals("null", true)) "" else v
                dao.allOnce().forEach { c ->
                    when (c.source) {
                        "rules" -> {
                            // переразобрать по новым правилам: без мусора, с коротким описанием
                            val text = com.vladislavvest.crowbox.scan.Ocr.clean(c.ocrText)
                            val a = com.vladislavvest.crowbox.ai.RuleAnalyzer.analyze(text, cats)
                            dao.update(c.copy(ocrText = text, category = a.category, title = a.title, summary = a.summary,
                                action = a.action, details = a.details, link = a.link.ifBlank { nn(c.link) }))
                        }
                        "ai" -> {
                            val cat = catOf(c.category)
                            dao.update(c.copy(details = nn(c.details), link = nn(c.link), summary = nn(c.summary),
                                action = cat.action.ifBlank { c.action }))
                        }
                    }
                }
                sp.edit().putBoolean("cleanup2", true).apply()
            }
        }
    }

    companion object {
        lateinit var instance: CrowApp
            private set

        /** Ссылка на «Поддержать автора». Пусто — кнопка покажет «скоро». */
        const val SUPPORT_URL = "https://boosty.to/vestimo/donate"
        const val TELEGRAM_URL = "https://t.me/vestimo13"
        /** Чат для отзывов. Меняется здесь, в одном месте. */
        const val FEEDBACK_URL = "https://t.me/vestimo_studio"
        /** Политика конфиденциальности (файл PRIVACY.md в репозитории). */
        const val PRIVACY_URL = "https://github.com/VladislavVest/Crowbox/blob/main/PRIVACY.md"
        /** Куда вести из подписи «Сохранено в Crowbox»: последняя версия на GitHub. */
        const val DOWNLOAD_URL = "https://github.com/VladislavVest/Crowbox/releases/latest"
        const val RUSTORE_URL = "https://www.rustore.ru/catalog/app/com.vladislavvest.crowbox"
    }
}
