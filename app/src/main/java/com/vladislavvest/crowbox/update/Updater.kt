package com.vladislavvest.crowbox.update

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
        data class Downloading(val version: String, val percent: Int) : State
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
                _state.value = if (silent) State.Idle else State.Error("Не удалось проверить: ${e.message}")
            }
        }
    }

    fun download(available: State.Available) {
        if (!BuildConfig.SELF_UPDATE) return
        scope.launch(Dispatchers.IO) {
            try {
                val dir = File(ctx.cacheDir, "updates").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
                val out = File(dir, "Crowbox-${available.version}.apk")
                var url = URL(available.apkUrl)
                var conn: HttpURLConnection
                // GitHub отдаёт файл через перенаправление
                var hops = 0
                while (true) {
                    conn = (url.openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = false
                        setRequestProperty("User-Agent", "Crowbox-Android")
                        connectTimeout = 20_000
                        readTimeout = 30_000
                    }
                    val code = conn.responseCode
                    if (code in 300..399 && hops++ < 5) {
                        url = URL(url, conn.getHeaderField("Location"))
                        conn.disconnect()
                        continue
                    }
                    break
                }
                val total = conn.contentLengthLong
                var done = 0L
                conn.inputStream.use { input ->
                    out.outputStream().use { output ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            output.write(buf, 0, n)
                            done += n
                            val pct = if (total > 0) ((done * 100) / total).toInt() else 0
                            _state.value = State.Downloading(available.version, pct)
                        }
                    }
                }
                _state.value = State.Downloaded(available.version, out)
                install(out)
            } catch (e: Exception) {
                _state.value = State.Error("Не удалось скачать обновление: ${e.message}")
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
        /** Из описания релиза — только «Что нового», без разметки, несколько строк. */
        fun shortNotes(body: String, maxLines: Int = 6): String {
            val lines = body.lines()
            val start = lines.indexOfFirst { it.contains("Что нового") }
            val section = if (start >= 0) lines.drop(start + 1).takeWhile { l -> !(l.contains("**") && !l.trimStart().startsWith("-")) && !l.startsWith("#") }
            else lines
            return section.map { it.trim().removePrefix("-").removePrefix("*").trim().replace("**", "") }
                .filter { it.isNotBlank() }
                .take(maxLines)
                .joinToString("\n") { "• " + if (it.length > 140) it.take(137).trimEnd() + "…" else it }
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
