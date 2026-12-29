package com.vladislavvest.crowbox.data

import android.content.Context
import androidx.core.content.edit

class Prefs(ctx: Context) {
    companion object {
        const val DEF_TEMP = 0.1f
        const val DEF_TOPK = 1
        const val DEF_TOKENS = 220
    }

    private val sp = ctx.getSharedPreferences("crowbox", Context.MODE_PRIVATE)

    /** Время (в секундах) самого свежего разобранного скриншота. 0 — ещё не сканировали. */
    var lastScanSec: Long
        get() = sp.getLong("lastScanSec", 0L)
        set(v) = sp.edit { putLong("lastScanSec", v) }

    /** На первом запуске берём скрины только за последние N дней. */
    var firstScanDays: Int
        get() = sp.getInt("firstScanDays", 30)
        set(v) = sp.edit { putInt("firstScanDays", v) }

    var useAi: Boolean
        get() = sp.getBoolean("useAi", true)
        set(v) = sp.edit { putBoolean("useAi", v) }

    /** Запускать ИИ-уточнение сразу после сканирования. На слабых телефонах по умолчанию выключено. */
    fun autoAi(defaultValue: Boolean): Boolean = sp.getBoolean("autoAi", defaultValue)
    fun setAutoAi(v: Boolean) = sp.edit { putBoolean("autoAi", v) }

    /**
     * Исправления хозяина: «название → папка», последние 8. ИИ получает их как примеры,
     * так ворон учится раскладывать по-твоему.
     */
    var corrections: List<Pair<String, String>>
        get() = sp.getString("corrections", "").orEmpty().lines().filter { '\t' in it }
            .map { it.substringBefore('\t') to it.substringAfter('\t') }
        set(v) = sp.edit { putString("corrections", v.takeLast(8).joinToString("\n") { "${it.first.replace('\n', ' ').replace('\t', ' ')}\t${it.second}" }) }

    fun rememberCorrection(text: String, key: String) {
        val t = text.trim().take(80)
        if (t.isBlank()) return
        corrections = corrections.filterNot { it.first == t } + (t to key)
    }

    /** Уроки ворона (ai/Lessons): по каким словам хозяин раскладывает скрины. */
    var lessons: String
        get() = sp.getString("lessons", "").orEmpty()
        set(v) = sp.edit { putString("lessons", v) }

    var lessonsSeeded: Boolean
        get() = sp.getBoolean("lessonsSeeded", false)
        set(v) = sp.edit { putBoolean("lessonsSeeded", v) }

    /** Названия, которые хозяин поставил руками: (начало текста скрина, название). Последние 8 — образцы для ИИ. */
    var titleExamples: List<Pair<String, String>>
        get() = sp.getString("titleExamples", "").orEmpty().lines().filter { '\t' in it }
            .map { it.substringBefore('\t') to it.substringAfter('\t') }
        set(v) = sp.edit { putString("titleExamples", v.takeLast(8).joinToString("\n") { "${it.first.replace('\n', ' ').replace('\t', ' ')}\t${it.second.replace('\n', ' ').replace('\t', ' ')}" }) }

    fun rememberTitle(screenText: String, title: String) {
        val t = title.trim().take(70)
        val snippet = screenText.lines().map { it.trim() }.filter { it.count(Char::isLetter) >= 3 }.joinToString(" ").take(100)
        if (t.isBlank() || snippet.isBlank()) return
        titleExamples = titleExamples.filterNot { it.first == snippet } + (snippet to t)
    }

    /** Быстрый ИИ (только папка) на слабом телефоне: сам после проверки скринов. */
    var autoAiFast: Boolean
        get() = sp.getBoolean("autoAiFast", true)
        set(v) = sp.edit { putBoolean("autoAiFast", v) }

    var modelDownloadId: Long
        get() = sp.getLong("modelDownloadId", -1L)
        set(v) = sp.edit { putLong("modelDownloadId", v) }

    /** Какая модель качается: выбор могли поменять до того, как она скачалась. */
    var modelDownloadKind: String
        get() = sp.getString("modelDownloadKind", "") ?: ""
        set(v) = sp.edit { putString("modelDownloadKind", v) }

    /** В какой день показали заставку: одного раза в день хватит. */
    var splashDay: String
        get() = sp.getString("splashDay", "") ?: ""
        set(v) = sp.edit { putString("splashDay", v) }

    var sound: Boolean
        get() = sp.getBoolean("sound", true)
        set(v) = sp.edit { putBoolean("sound", v) }

    /** Время установки своих обоев (0 — обычный лес). */
    var wallpaperStamp: Long
        get() = sp.getLong("wallpaperStamp", 0L)
        set(v) = sp.edit { putLong("wallpaperStamp", v) }

    /** Папки (альбомы) со скриншотами, выбранные вручную. Пусто — искать автоматически. */
    var screenshotBuckets: Set<String>
        get() = sp.getStringSet("screenshotBuckets", emptySet()) ?: emptySet()
        set(v) = sp.edit { putStringSet("screenshotBuckets", v) }

    /** Ставим перед запуском ИИ и снимаем после. Если приложение упало посреди — ИИ слишком тяжёл для телефона. */
    var aiLoading: Boolean
        get() = sp.getBoolean("aiLoading", false)
        set(v) = sp.edit(commit = true) { putBoolean("aiLoading", v) }

    /** Когда приложение ушло с экрана (0 — сейчас на экране). Отличает «телефон выгрузил в фоне» от настоящего падения. */
    var bgSince: Long
        get() = sp.getLong("bgSince", 0L)
        set(v) = sp.edit(commit = true) { putLong("bgSince", v) }

    /** Незаконченная работа ИИ: «run», «recheck:<папка|*>», «rewrite:id:<n>», «rewrite:cat:<папка>». */
    var aiPending: String?
        get() = sp.getString("aiPending", null)
        set(v) = sp.edit(commit = true) { if (v == null) remove("aiPending") else putString("aiPending", v) }

    /** ИИ не ответил про карточку [id]. true — это уже второй раз. */
    fun aiMissed(id: Long): Boolean {
        val cur = sp.getStringSet("aiMissed", emptySet()).orEmpty()
        sp.edit { putStringSet("aiMissed", if ("$id" in cur) cur - "$id" else cur + "$id") }
        return "$id" in cur
    }

    /** Когда было установлено приложение, которое начало эту работу. */
    var aiPendingBuild: Long
        get() = sp.getLong("aiPendingBuild", 0L)
        set(v) = sp.edit { putLong("aiPendingBuild", v) }

    /** Карточки, которые незаконченная работа уже сделала. */
    var aiPendingDone: Set<Long>
        get() = sp.getString("aiPendingDone", "").orEmpty().split(',').mapNotNull { it.toLongOrNull() }.toSet()
        set(v) = sp.edit { putString("aiPendingDone", v.joinToString(",")) }

    fun markAiDone(id: Long) {
        val cur = sp.getString("aiPendingDone", "").orEmpty()
        sp.edit { putString("aiPendingDone", if (cur.isEmpty()) "$id" else "$cur,$id") }
    }

    /** Язык: "system", "ru" или "en". */
    var lang: String
        get() = sp.getString("lang", "system") ?: "system"
        set(v) = sp.edit { putString("lang", v) }

    /** Размер текста: 0.9, 1.0, 1.15, 1.3. */
    var textScale: Float
        get() = sp.getFloat("textScale", 1f)
        set(v) = sp.edit { putFloat("textScale", v) }

    /** «Считать на видеочипе» (GPU). По умолчанию выключено. */
    var useGpu: Boolean
        get() = sp.getBoolean("useGpu", false)
        set(v) = sp.edit(commit = true) { putBoolean("useGpu", v) }

    /** Видеочип сейчас пробуется (ещё ни разу не ответил). */
    var gpuTrying: Boolean
        get() = sp.getBoolean("gpuTrying", false)
        set(v) = sp.edit(commit = true) { putBoolean("gpuTrying", v) }

    /** Почему видеочип не подошёл (пусто — всё хорошо). */
    var gpuFailed: String
        get() = sp.getString("gpuFailed", "") ?: ""
        set(v) = sp.edit { putString("gpuFailed", v) }

    /** Затемнение фона: 0.5–1.5, 1.0 — как задумано. */
    var bgDim: Float
        get() = sp.getFloat("bgDim", 1f)
        set(v) = sp.edit { putFloat("bgDim", v) }

    /** «Для продвинутых»: настройки ИИ для разбора и «Поправить надписи». */
    var aiTemp: Float
        get() = sp.getFloat("aiTemp", DEF_TEMP)
        set(v) = sp.edit { putFloat("aiTemp", v) }
    var aiTopK: Int
        get() = sp.getInt("aiTopK", DEF_TOPK)
        set(v) = sp.edit { putInt("aiTopK", v) }
    var aiMaxTokens: Int
        get() = sp.getInt("aiMaxTokens", DEF_TOKENS)
        set(v) = sp.edit { putInt("aiMaxTokens", v) }

    fun resetAiTuning() { aiTemp = DEF_TEMP; aiTopK = DEF_TOPK; aiMaxTokens = DEF_TOKENS }

    /** Своя модель из файла включена (файл filesDir/models/custom.litertlm). */
    var customModel: Boolean
        get() = sp.getBoolean("customModel", false)
        set(v) = sp.edit(commit = true) { putBoolean("customModel", v) }
    var customModelName: String
        get() = sp.getString("customModelName", "") ?: ""
        set(v) = sp.edit { putString("customModelName", v) }

    /** Один раз предлагали снять ограничения батареи. */
    var batteryAsked: Boolean
        get() = sp.getBoolean("batteryAsked", false)
        set(v) = sp.edit { putBoolean("batteryAsked", v) }

    var aiCrashed: Boolean
        get() = sp.getBoolean("aiCrashed", false)
        set(v) = sp.edit { putBoolean("aiCrashed", v) }

    /** «Карр» по окончании разбора и «дзынь» на «Готово». */
    var eventSounds: Boolean
        get() = sp.getBoolean("eventSounds", true)
        set(v) = sp.edit { putBoolean("eventSounds", v) }

    /** Справку уже показывали при первом запуске. */
    var helpShown: Boolean
        get() = sp.getBoolean("helpShown", false)
        set(v) = sp.edit { putBoolean("helpShown", v) }

    /** Когда ворон последний раз просил поддержать автора и когда человек нажал «Поддержать». */
    var supportAskedAt: Long
        get() = sp.getLong("supportAskedAt", 0L)
        set(v) = sp.edit { putLong("supportAskedAt", v) }
    var supportOpenedAt: Long
        get() = sp.getLong("supportOpenedAt", 0L)
        set(v) = sp.edit { putLong("supportOpenedAt", v) }

    /** На ворона уже нажимали: подсказывать про это больше не надо. */
    var crowTapped: Boolean
        get() = sp.getBoolean("crowTapped", false)
        set(v) = sp.edit { putBoolean("crowTapped", v) }

    /** Подсказку «ткни в меня» показали хотя бы раз. */
    var pokeTold: Boolean
        get() = sp.getBoolean("pokeTold", false)
        set(v) = sp.edit { putBoolean("pokeTold", v) }

    /** Человек согласился, что карточки без скринов ворон убирает сам. */
    var goneAllowed: Boolean
        get() = sp.getBoolean("goneAllowed", false)
        set(v) = sp.edit { putBoolean("goneAllowed", v) }

    /** Для какой версии уже показали «Что нового и где». */
    var newsSeen: String
        get() = sp.getString("newsSeen", "").orEmpty()
        set(v) = sp.edit { putString("newsSeen", v) }

    var soundVolume: Float
        get() = sp.getFloat("soundVolume", 0.07f)
        set(v) = sp.edit { putFloat("soundVolume", v) }

    /** Проверять новые скрины сами при открытии приложения. */
    var autoScan: Boolean
        get() = sp.getBoolean("autoScan", true)
        set(v) = sp.edit { putBoolean("autoScan", v) }

    /** Раз в день на зарядке ворон сам ищет новые скрины (notify/BgScan). */
    /** 0.1.25: стандартная папка «Игры» уже добавлена. */
    /** Пары карточек «это не одно и то же» (хозяин нажал «Не надо»): "id1-id2". */
    var notTwins: Set<String>
        get() = sp.getStringSet("notTwins", emptySet()).orEmpty()
        set(v) = sp.edit { putStringSet("notTwins", v) }

    var gamesAdded: Boolean
        get() = sp.getBoolean("gamesAdded", false)
        set(v) = sp.edit { putBoolean("gamesAdded", v) }

    /** Подписки на старых скринах уже просмотрены (один раз после 0.2.4). */
    var subsChecked: Boolean
        get() = sp.getBoolean("subsChecked", false)
        set(v) = sp.edit { putBoolean("subsChecked", v) }

    /** Подпись со ссылкой на Crowbox, когда делишься карточкой. */
    var shareSignature: Boolean
        get() = sp.getBoolean("shareSignature", true)
        set(v) = sp.edit { putBoolean("shareSignature", v) }

    var bgScan: Boolean
        get() = sp.getBoolean("bgScan", true)
        set(v) = sp.edit { putBoolean("bgScan", v) }

    /** Карточка «Скачать бесплатный ИИ» на главном спрятана до этого времени («Не сейчас»). */
    var aiOfferHideUntil: Long
        get() = sp.getLong("aiOfferHideUntil", 0L)
        set(v) = sp.edit { putLong("aiOfferHideUntil", v) }

    /** Модель качается: как скачается, включить ИИ и сразу перепроверить разложенные скрины. */
    var aiAfterDownload: Boolean
        get() = sp.getBoolean("aiAfterDownload", false)
        set(v) = sp.edit { putBoolean("aiAfterDownload", v) }

    var weeklyReminder: Boolean
        get() = sp.getBoolean("weeklyReminder", true)
        set(v) = sp.edit { putBoolean("weeklyReminder", v) }

    var askedNotifications: Boolean
        get() = sp.getBoolean("askedNotifications", false)
        set(v) = sp.edit { putBoolean("askedNotifications", v) }

    /** Блестяшки в гнезде ворона. */
    var shinies: Int
        get() = sp.getInt("shinies", 0)
        set(v) = sp.edit { putInt("shinies", v) }

    var nestSeeded: Boolean
        get() = sp.getBoolean("nestSeeded", false)
        set(v) = sp.edit { putBoolean("nestSeeded", v) }

    /** Секретные папки: отпечаток пароля, соль и список папок. */
    var pinHash: String
        get() = sp.getString("pinHash", "") ?: ""
        set(v) = sp.edit { putString("pinHash", v) }

    var pinSalt: String
        get() = sp.getString("pinSalt", "") ?: ""
        set(v) = sp.edit { putString("pinSalt", v) }

    var lockedCats: Set<String>
        get() = sp.getStringSet("lockedCats", emptySet()) ?: emptySet()
        set(v) = sp.edit { putStringSet("lockedCats", v) }

    /** «Позже» в окошке обновления: не напоминать до этого времени. */
    var updateRemindAt: Long
        get() = sp.getLong("updateRemindAt", 0L)
        set(v) = sp.edit { putLong("updateRemindAt", v) }

    /** Карточки без скрина, которые человек велел оставить (id). */
    var keepGone: Set<String>
        get() = sp.getStringSet("keepGone", null) ?: emptySet()
        set(v) = sp.edit { putStringSet("keepGone", v) }

    /** Старый стиль (вид до 0.2.4), включён у всех изначально; новый включают в «Вид и звук». Тема нового стиля при этом не теряется. */
    var oldStyle: Boolean
        get() = sp.getBoolean("oldStyle", true)
        set(v) = sp.edit { putBoolean("oldStyle", v) }
    val shownLook get() = if (oldStyle) "old" else look
    /** Тема оформления: forest, night, winter, pumpkin (ui/Theme.kt). */
    var look: String
        get() = sp.getString("look", "forest") ?: "forest"
        set(v) = sp.edit { putString("look", v) }

    /** Какой ворон: black, grey, white. */
    var crowSkin: String
        get() = sp.getString("crowSkin", "black") ?: "black"
        set(v) = sp.edit { putString("crowSkin", v) }

    /** Ворон иногда говорит смешные фразы на главном. */
    var crowTalk: Boolean
        get() = sp.getBoolean("crowTalk", true)
        set(v) = sp.edit { putBoolean("crowTalk", v) }

    /** Снег на фоне. */
    var snow: Boolean
        get() = sp.getBoolean("snow", true)
        set(v) = sp.edit { putBoolean("snow", v) }

    /** Обрезанные названия («Фарси» вместо «Уроки Фарси») уже дополнены. */
    var dotsCleaned: Boolean
        get() = sp.getBoolean("dotsCleaned", false)
        set(v) = sp.edit { putBoolean("dotsCleaned", v) }

    var titlesFilled: Boolean
        get() = sp.getBoolean("titlesFilled", false)
        set(v) = sp.edit { putBoolean("titlesFilled", v) }

    /** Искать документы в «Загрузках» и «Документах». */
    var docsOn: Boolean
        get() = sp.getBoolean("docsOn", false)
        set(v) = sp.edit { putBoolean("docsOn", v) }

    /** Человек ушёл в настройки телефона включать доступ к файлам. */
    var docsWaiting: Boolean
        get() = sp.getBoolean("docsWaiting", false)
        set(v) = sp.edit { putBoolean("docsWaiting", v) }

    /** Папки, которые человек добавил к «Загрузкам» и «Документам» (полные пути, по порядку). */
    var docFolders: List<String>
        get() = sp.getString("docFolders", "").orEmpty().split('\n').filter { it.isNotEmpty() }
        set(v) = sp.edit { putString("docFolders", v.joinToString("\n")) }

    /** Документы, которые ворон уже смотрел (пути). */
    var docsSeen: Set<String>
        get() = sp.getStringSet("docsSeen", emptySet()) ?: emptySet()
        set(v) = sp.edit { putStringSet("docsSeen", v) }

    var skippedUpdate: String
        get() = sp.getString("skippedUpdate", "") ?: ""
        set(v) = sp.edit { putString("skippedUpdate", v) }

    /** Ворон сторожит время в ТикТоке, Ютубе и Инсте (watch/). По умолчанию выключено. */
    var watchOn: Boolean
        get() = sp.getBoolean("watchOn", false)
        set(v) = sp.edit { putBoolean("watchOn", v) }

    /** За чем следить: ключи Watched. */
    var watchApps: Set<String>
        get() = sp.getStringSet("watchApps", null) ?: setOf("tt", "yt", "ig")
        set(v) = sp.edit { putStringSet("watchApps", v) }

    /** Через сколько минут каркать. */
    var watchMinutes: Int
        get() = sp.getInt("watchMinutes", 10)
        set(v) = sp.edit { putInt("watchMinutes", v) }
}
