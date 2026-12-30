package com.vladislavvest.netcrow

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.os.Build
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/**
 * Обновления с GitHub. Заготовка: пока UPDATE_REPO в build.gradle.kts пуст, ничего не видно и не работает.
 * Когда появится репозиторий: вписать его туда, добавить в манифест REQUEST_INSTALL_PACKAGES и проверить установку на телефоне.
 */
object Update {
    val on get() = BuildConfig.UPDATE_REPO.isNotEmpty()

    data class Fresh(val version: String, val apk: String)

    /** Ответ GitHub releases/latest. null = новее ничего нет или к версии не приложен APK. */
    fun parse(json: String, mine: String): Fresh? {
        val o = JSONObject(json)
        val v = o.getString("tag_name").removePrefix("v")
        if (!newer(v, mine.substringBefore(' '))) return null
        val files = o.getJSONArray("assets")
        val url = (0 until files.length()).map { files.getJSONObject(it).getString("browser_download_url") }.firstOrNull { it.endsWith(".apk") } ?: return null
        return if (url.startsWith("https://github.com/")) Fresh(v, url) else null
    }

    fun newer(a: String, b: String): Boolean {
        val x = a.split('.').map { it.toIntOrNull() ?: return false }
        val y = b.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) (x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }).let { if (it != 0) return it > 0 }
        return false
    }

    fun check(a: Activity, tell: (String) -> Unit) {
        tell("Смотрю…")
        thread(name = "update") {
            fun say(s: String) = a.runOnUiThread { if (!a.isDestroyed) tell(s) }
            try {
                val mine = a.packageManager.getPackageInfo(a.packageName, 0).versionName.orEmpty()
                val f = parse(get("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest").inputStream.use { it.reader().readText() }, mine)
                if (f == null) return@thread say("У тебя самая новая версия.").let { }
                say("Скачиваю ${f.version}…")
                install(a.applicationContext, get(f.apk))
                say("Скачал. Телефон спросит, можно ли обновить.")
            } catch (_: Exception) {
                say("Не вышло. Проверь интернет и попробуй ещё раз.")
            }
        }
    }

    private fun get(url: String) = (URL(url).openConnection() as HttpURLConnection).apply { connectTimeout = 15_000; readTimeout = 30_000 }

    /** Подпись проверяет сам Android: чужой APK поверх нашего он не поставит. */
    private fun install(c: Context, from: HttpURLConnection) {
        val pi = c.packageManager.packageInstaller
        val id = pi.createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply { setAppPackageName(c.packageName) })
        val action = c.packageName + ".INSTALL"
        val r = object : BroadcastReceiver() {
            @Suppress("DEPRECATION")
            override fun onReceive(x: Context, i: Intent) {
                if (i.getIntExtra(PackageInstaller.EXTRA_STATUS, -1) == PackageInstaller.STATUS_PENDING_USER_ACTION)
                    i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)?.let { x.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                else x.unregisterReceiver(this)
            }
        }
        if (Build.VERSION.SDK_INT >= 33) c.registerReceiver(r, IntentFilter(action), Context.RECEIVER_NOT_EXPORTED)
        else @Suppress("UnspecifiedRegisterReceiverFlag") c.registerReceiver(r, IntentFilter(action))
        pi.openSession(id).use { s ->
            s.openWrite("app", 0, -1).use { out -> from.inputStream.use { it.copyTo(out) }; s.fsync(out) }
            val back = PendingIntent.getBroadcast(c, 9, Intent(action).setPackage(c.packageName), PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            s.commit(back.intentSender)
        }
    }
}
