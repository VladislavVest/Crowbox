package com.vladislavvest.netcrow

import android.annotation.SuppressLint
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.MatrixCursor
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.provider.Settings
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/** Обновления из выпусков GitHub. Тестовые сборки не обновляются: у них другое имя пакета. */
@SuppressLint("StaticFieldLeak") // хранит только applicationContext
object Update {
    val on get() = BuildConfig.UPDATE_REPO.isNotEmpty() && !BuildConfig.TEST_BUILD

    data class Fresh(val version: String, val apk: String)

    /** loading = проценты, -1 не качаем. */
    var fresh: Fresh? = null
        internal set
    var loading = -1
        private set
    var failed = false
        private set
    /** Экран, который надо перерисовать. */
    var onChange: (() -> Unit)? = null
    /** Тесты в сеть не ходят. */
    internal var quiet = false
    private var checkedAt = 0L
    private val ui = Handler(Looper.getMainLooper())

    /** Ответ GitHub releases/latest. null = новее ничего нет или APK ещё не приложен. */
    fun parse(json: String, mine: String): Fresh? {
        val o = JSONObject(json)
        val v = o.getString("tag_name").trimStart('v', 'V', '.')
        if (!newer(v, mine.substringBefore(' '))) return null
        val files = o.getJSONArray("assets")
        val url = (0 until files.length()).map { files.getJSONObject(it).getString("browser_download_url") }.firstOrNull { it.endsWith(".apk") } ?: return null
        return if (url.startsWith("https://github.com/${BuildConfig.UPDATE_REPO}/", ignoreCase = true)) Fresh(v, url) else null
    }

    fun newer(a: String, b: String): Boolean {
        val x = a.split('.').map { it.toIntOrNull() ?: return false }
        val y = b.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) (x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }).let { if (it != 0) return it > 0 }
        return false
    }

    /** Предложить на главном экране: версия найдена и «Позже» не нажимали сегодня. */
    fun offer(p: Prefs) = on && fresh != null && System.currentTimeMillis() > p.updateLater

    /** Тихо, не чаще раза в 6 часов. answer: true нашли, false новее нет, null не вышло спросить. */
    fun check(c: Context, now: Boolean = false, answer: (Boolean?) -> Unit = {}) {
        if (!on || quiet || !now && checkedAt > 0 && Engine.now() - checkedAt < 6 * 3_600_000) return
        checkedAt = Engine.now()
        val mine = c.packageManager.getPackageInfo(c.packageName, 0).versionName.orEmpty()
        thread(name = "update") {
            val r = try {
                val h = open("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest")
                if (h.responseCode == 404) Result.success(null) else Result.success(parse(h.inputStream.use { it.reader().readText() }, mine))
            } catch (e: Exception) {
                Result.failure(e)
            }
            ui.post {
                if (r.isSuccess) fresh = r.getOrNull() else checkedAt = 0
                answer(if (r.isFailure) null else fresh != null)
                onChange?.invoke()
            }
        }
    }

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000; readTimeout = 30_000
        setRequestProperty("User-Agent", "Vorontyor-Android")
    }

    fun file(c: Context) = File(c.cacheDir, "update.apk")

    fun load(c: Context) {
        val f = fresh ?: return
        if (loading >= 0) return
        val app = c.applicationContext
        loading = 0; failed = false
        onChange?.invoke()
        thread(name = "load") {
            val ok = try {
                val h = open(f.apk)
                val all = h.contentLengthLong
                val part = File(app.cacheDir, "update.part")
                var got = 0L
                h.inputStream.use { from ->
                    part.outputStream().use { to ->
                        val b = ByteArray(64 * 1024)
                        while (true) {
                            val n = from.read(b)
                            if (n < 0) break
                            to.write(b, 0, n); got += n
                            val p = if (all > 0) (got * 100 / all).toInt() else 0
                            if (p != loading) ui.post { if (loading >= 0) { loading = p; onChange?.invoke() } }
                        }
                    }
                }
                // тот ли это файл, смотрим сами, а подпись проверит Android
                val info = app.packageManager.getPackageArchiveInfo(part.path, 0)
                (all <= 0 || got == all) && info?.packageName == app.packageName && part.renameTo(file(app))
            } catch (_: Exception) { false }
            ui.post {
                loading = -1; failed = !ok
                onChange?.invoke()
                if (ok) try { install(c) } catch (_: Exception) { failed = true; onChange?.invoke() }
            }
        }
    }

    fun allowed(c: Context) = c.packageManager.canRequestPackageInstalls()

    fun permission(c: Context) = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${c.packageName}"))

    /** Обычное окно установки Android, как если открыть скачанный файл. */
    private fun install(c: Context) = c.startActivity(
        Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://${c.packageName}.update/update.apk"), "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
    )
}

/** Отдаёт установщику единственный файл: скачанное обновление. Другого через него не прочитать. */
class UpdateFile : ContentProvider() {
    private fun file() = Update.file(context!!)
    override fun onCreate() = true
    override fun getType(uri: Uri) = "application/vnd.android.package-archive"
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r" || !file().exists()) throw FileNotFoundException()
        return ParcelFileDescriptor.open(file(), ParcelFileDescriptor.MODE_READ_ONLY)
    }
    override fun query(uri: Uri, columns: Array<out String>?, s: String?, a: Array<out String>?, o: String?) =
        (columns ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).let { names ->
            MatrixCursor(names).apply { addRow(names.map { when (it) { OpenableColumns.DISPLAY_NAME -> "update.apk"; OpenableColumns.SIZE -> file().length(); else -> null } }) }
        }
    override fun insert(uri: Uri, v: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
}
