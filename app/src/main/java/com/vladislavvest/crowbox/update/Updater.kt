package com.vladislavvest.crowbox.update

import com.vladislavvest.crowbox.tr

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.vladislavvest.crowbox.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Автообновление через GitHub Releases (как electron-updater в Pumpky):
 * смотрим последний релиз, скачиваем APK и предлагаем установить.
 */
class Updater(private val ctx: Context, private val scope: CoroutineScope) {

    sealed interface State {
        data object Idle : State
        data object Checking : State
        data object UpToDate : State
        data class Preparing(val version: String) : State
        data class Available(val version: String, val notes: String, val apkUrl: String) : State
        /** [offline]: интернета нет, телефон ждёт и продолжит сам. */
        data class Downloading(val version: String, val percent: Int, val offline: Boolean = false) : State
        data class Downloaded(val version: String, val file: File) : State
        data class Error(val message: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state

    val currentVersion: String get() = BuildConfig.VERSION_NAME

    /** Скачивание запущено из окошка «Вышла новая версия» — показываем прогресс там же. */
    @Volatile var fromPrompt = false

    /** Когда проверяли последний раз (для проверки при возвращении в приложение). */
    @Volatile var lastCheckMs = 0L

    fun check(silent: Boolean = false) {
        if (!BuildConfig.SELF_UPDATE) return // версию из RuStore обновляет магазин
        if (_state.value is State.Checking || _state.value is State.Downloading) return
        if (silent && (_state.value is State.Available || _state.value is State.Downloaded)) return
        lastCheckMs = System.currentTimeMillis()
        wanted = null
        scope.launch(Dispatchers.IO) {
            if (!silent) _state.value = State.Checking
            try {
                val conn = (URL("https://api.github.com/repos/${BuildConfig.GITHUB_REPO}/releases/latest")
                    .openConnection() as HttpURLConnection).apply {
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "Crowbox-Android")
                    connectTimeout = 15_000
                    readTimeout = 15_000
                }
                if (conn.responseCode == 404) {
                    _state.value = if (silent) State.Idle else State.UpToDate
                    return@launch
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val obj = Json.parseToJsonElement(body).jsonObject
                val tag = cleanVersion(obj["tag_name"]?.jsonPrimitive?.content.orEmpty())
                val notes = obj["body"]?.jsonPrimitive?.content.orEmpty()
                val apk = obj["assets"]?.jsonArray
                    ?.map { it.jsonObject }
                    ?.firstOrNull { it["name"]?.jsonPrimitive?.content?.endsWith(".apk") == true }
                    ?.get("browser_download_url")?.jsonPrimitive?.content
                _state.value = if (apk != null && isNewer(tag, currentVersion)) {
                    State.Available(tag, notes, apk)
                } else if (apk == null && isNewer(tag, currentVersion)) {
                    if (silent) State.Idle else State.Preparing(tag)
                } else {
                    if (silent) State.Idle else State.UpToDate
                }
            } catch (e: Exception) {
                _state.value = if (silent) State.Idle else State.Error(trouble(e))
            }
        }
    }

    /** Ошибку сети говорим по-человечески, без адресов и английских слов. */
    private fun trouble(e: Exception): String = when {
        !online || e is java.net.UnknownHostException || e is java.net.ConnectException -> tr("Нет интернета. Включи его и нажми «Повторить».", "No internet. Turn it on and tap «Retry».")
        e is java.io.IOException -> tr("GitHub сейчас не отвечает. Попробуй чуть позже.", "GitHub isn't responding. Try again a bit later.")
        else -> tr("Не удалось проверить обновление: ${e.message}", "Couldn't check for updates: ${e.message}")
    }

    private val online: Boolean get() = ctx.getSystemService(android.net.ConnectivityManager::class.java).activeNetwork != null

    /** Что качаем: для «Отмена» и «Повторить». */
    private var wanted: State.Available? = null
    private var job: kotlinx.coroutines.Job? = null
    @Volatile private var downloadId = -1L

    private fun stopDownload() = synchronized(this) {
        job?.cancel(); job = null
        if (downloadId >= 0) runCatching { ctx.getSystemService(android.app.DownloadManager::class.java).remove(downloadId) }
        downloadId = -1L
    }

    /** «Отмена»: обновление остаётся в «Меню → Обновления», окно само не вернётся до завтра. */
    fun cancel() {
        stopDownload()
        fromPrompt = false
        com.vladislavvest.crowbox.CrowApp.instance.prefs.updateRemindAt = System.currentTimeMillis() + 24L * 3_600_000
        _state.value = wanted ?: State.Idle
    }

    /** «Повторить»: не вышло скачать — качаем заново, не вышло проверить — проверяем. */
    fun retry() {
        stopDownload()
        val w = wanted
        _state.value = State.Idle
        if (w != null) download(w) else check()
    }

    /**
     * Качаем через системный DownloadManager: он не обрывается, если свернуть приложение
     * (раньше на Xiaomi было «Software caused connection abort»).
     */
    fun download(available: State.Available) {
        if (!BuildConfig.SELF_UPDATE) return
        if (_state.value is State.Downloading) return
        wanted = available
        _state.value = State.Downloading(available.version, 0, !online)
        job = scope.launch(Dispatchers.IO) {
            try {
                val dm = ctx.getSystemService(android.app.DownloadManager::class.java)
                val dir = ctx.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS)
                dir?.listFiles()?.filter { it.name.endsWith(".apk") }?.forEach { it.delete() }
                val name = "Crowbox-${available.version}.apk"
                val req = android.app.DownloadManager.Request(Uri.parse(available.apkUrl))
                    .setTitle("Crowbox ${available.version}")
                    .setDescription(tr("Скачиваю обновление", "Downloading the update"))
                    .setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE)
                    .setDestinationInExternalFilesDir(ctx, android.os.Environment.DIRECTORY_DOWNLOADS, name)
                val id = dm.enqueue(req)
                // «Отмена» могла успеть раньше, чем скачивание началось
                val wantedStill = synchronized(this@Updater) { isActive.also { if (it) downloadId = id } }
                if (!wantedStill) { dm.remove(id); return@launch }
                // после «Отмена» старое скачивание уже не меняет то, что на экране
                fun show(s: State) = synchronized(this@Updater) { if (downloadId == id) _state.value = s }
                while (true) {
                    kotlinx.coroutines.delay(500)
                    val c = dm.query(android.app.DownloadManager.Query().setFilterById(id)) ?: break
                    c.use {
                        if (!it.moveToFirst()) {
                            show(available); return@launch
                        }
                        val status = it.getInt(it.getColumnIndexOrThrow(android.app.DownloadManager.COLUMN_STATUS))
                        val done = it.getLong(it.getColumnIndexOrThrow(android.app.DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                        val total = it.getLong(it.getColumnIndexOrThrow(android.app.DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                        when (status) {
                            android.app.DownloadManager.STATUS_SUCCESSFUL -> {
                                val out = File(dir, name)
                                show(State.Downloaded(available.version, out))
                                runCatching { install(out) }
                                return@launch
                            }
                            android.app.DownloadManager.STATUS_FAILED -> {
                                show(State.Error(if (online) tr("Не получилось скачать обновление. Может, на телефоне мало места?", "Couldn't download the update. Maybe the phone is low on space?") else tr("Интернет пропал, обновление не скачалось.", "The internet dropped, the update wasn't downloaded.")))
                                return@launch
                            }
                            else -> show(State.Downloading(
                                available.version, if (total > 0) ((done * 100) / total).toInt() else 0,
                                offline = !online || (status == android.app.DownloadManager.STATUS_PAUSED &&
                                    it.getInt(it.getColumnIndexOrThrow(android.app.DownloadManager.COLUMN_REASON)) == android.app.DownloadManager.PAUSED_WAITING_FOR_NETWORK),
                            ))
                        }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = State.Error(tr("Не удалось скачать обновление: ${e.message}", "Couldn't download the update: ${e.message}"))
            }
        }
    }

    fun install(file: File) {
        if (!BuildConfig.SELF_UPDATE) return
        val pm = ctx.packageManager
        if (!pm.canRequestPackageInstalls()) {
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return
        }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", file)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    fun dismiss() {
        _state.value = State.Idle
    }

    companion object {
        /** Строка описания с картинкой: в окне обновления она была бы набором букв. */
        private fun picture(line: String) = line.startsWith("<") || line.startsWith("![")

        /** Из описания релиза — только «Что нового», без разметки, несколько строк. */
        /** Весь раздел «Что нового» целиком: каждый пункт с пояснением, без разметки. */
        fun fullNotes(body: String): String {
            val lines = body.lines()
            val start = lines.indexOfFirst { it.contains("Что нового") }
            val section = if (start >= 0) lines.drop(start + 1).takeWhile { l -> !(l.contains("**") && !l.trimStart().startsWith("-")) && !l.startsWith("#") }
            else lines
            return section.map { it.trim() }.filter { it.isNotBlank() && !picture(it) }
                .joinToString("\n\n") { l -> if (l.startsWith("-") || l.startsWith("*")) "• " + l.drop(1).trim().replace("**", "") else l.replace("**", "") }
        }

        fun shortNotes(body: String, maxLines: Int = 10): String {
            val lines = body.lines()
            val start = lines.indexOfFirst { it.contains("Что нового") }
            val section = if (start >= 0) lines.drop(start + 1).takeWhile { l -> !(l.contains("**") && !l.trimStart().startsWith("-")) && !l.startsWith("#") }
            else lines
            // «- ✏️ **Ворон говорит, что переименовал**: длинное пояснение» → «✏️ Ворон говорит, что переименовал»
            val items = section.map { it.trim().removePrefix("-").removePrefix("*").trim() }
                .filter { it.isNotBlank() && !picture(it) }
                .map { l -> Regex("^(.*?)\\*\\*(.+?)\\*\\*\\s*:").find(l)?.let { m -> (m.groupValues[1] + m.groupValues[2]).trim() } ?: l.replace("**", "") }
            val shown = items.take(maxLines).joinToString("\n") { "• " + if (it.length > 140) it.take(137).trimEnd() + "…" else it }
            val more = items.size - maxLines
            return if (more > 0) shown + "\n" + tr("…и ещё $more", "…and $more more") else shown
        }

        /** «v.0.1.2», «V0.1.2», «0.1.2» → «0.1.2». */
        fun cleanVersion(raw: String): String =
            Regex("""\d+""").findAll(raw).map { it.value.trimStart('0').ifEmpty { "0" } }.take(3).joinToString(".")

        fun isNewer(remote: String, local: String): Boolean {
            fun parts(v: String) = cleanVersion(v).split('.').map { it.toIntOrNull() ?: 0 }
            val r = parts(remote)
            val l = parts(local)
            for (i in 0 until maxOf(r.size, l.size)) {
                val a = r.getOrElse(i) { 0 }
                val b = l.getOrElse(i) { 0 }
                if (a != b) return a > b
            }
            return false
        }
    }
}
