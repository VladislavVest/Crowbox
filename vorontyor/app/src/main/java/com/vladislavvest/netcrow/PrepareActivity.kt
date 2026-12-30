package com.vladislavvest.netcrow

import android.annotation.SuppressLint
import android.app.Activity
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.Toast
import kotlin.concurrent.thread

/** Один раз на телефоне мамы, руками того, кто понимает: все окна с вопросами появляются здесь, а не посреди починки. */
class PrepareActivity : Activity() {
    private class Part(val title: String, val text: String, val button: String, val go: () -> Unit)

    private val xiaomi = listOf("xiaomi", "redmi", "poco").any { it in (Build.MANUFACTURER + " " + Build.BRAND).lowercase() }
    private var at = 0
    /** Что вышло на этом шаге, пусто = ещё не пробовали. */
    private var said = ""
    private var busy = false
    private val results = LinkedHashMap<String, String>()

    private val parts by lazy {
        listOfNotNull(
            Part("Вайфай", "Ворон на пару секунд выключит вайфай и включит обратно. Если телефон спросит, выбери «Разрешить» или «Всегда».", "Проверить вайфай", ::wifi),
            Part(
                "VPN", "Чтобы ворон мог выключить зависший VPN, телефон один раз спросит про подключение. Нажми «ОК». Ничего через ворона не идёт, он только освобождает место.\n\n" +
                    "Если VPN сейчас включён, он отключится. Нужен, включи его потом обратно.",
                "Дать разрешение", ::vpn,
            ),
            Part("Напоминание об оплате", "Одно уведомление накануне срока, если в настройках вписано число. Телефон спросит, можно ли показывать уведомления.", "Разрешить уведомления", ::askNotify),
            if (!Update.on) null else Part(
                "Обновления", "Чтобы новые версии ставились прямо из ворона, включи ползунок «Разрешить установку из этого источника» и вернись сюда.",
                "Разрешить обновления", ::updates,
            ),
            if (!xiaomi) null else Part(
                "Автозапуск", "На Xiaomi, Redmi и POCO без этого напоминание не придёт. Найди в списке «${getString(R.string.app_name)}» и включи ползунок. Проверить сам ворон это не может.",
                "Открыть автозапуск", ::autostart,
            ),
        )
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        Engine.start(this)
        Sounds.init(this)
        build()
    }

    override fun onResume() {
        super.onResume()
        if (parts.getOrNull(at)?.title == "Обновления" && said.isNotEmpty()) done(if (Update.allowed(this)) "можно" else "пока нельзя")
        if (parts.getOrNull(at)?.title == "Напоминание об оплате" && said.isNotEmpty()) done(if (allowed()) "можно" else "пока нельзя")
    }

    private fun build() {
        val look = Look.of(this, Engine.prefs.theme)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(24), dp(16), dp(28))
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(look.card, 20)
            setPadding(dp(16), dp(16), dp(16), dp(18))
        }
        col.addView(card)
        fun text(s: String, size: Float = 20f, bold: Boolean = false, top: Int = 8) =
            card.addView(label(look, size, bold).apply { text = s; gravity = Gravity.START }, full(top))
        val part = parts.getOrNull(at)
        if (part == null) {
            Engine.prefs.prepared = true
            text("Телефон готов", 28f, true, 0)
            for ((k, v) in results) text("$k: $v")
            val p = Engine.prefs
            if (p.helperPhone.isEmpty()) text("Не вписан телефон друга, который поможет. Это в настройках, раздел «Кого звать на помощь».")
            if (p.ispPhone.isEmpty()) text("Не вписан телефон провайдера, это раздел «Домашний интернет».")
            text("Перенеси значок ворона на первый экран, чтобы его было видно сразу. И один раз вместе коснитесь «Починить», чтобы было не страшно.")
            col.addView(button(look, "Готово", true) { finish() }, full(14))
            col.addView(button(look, "Пройти ещё раз", false) { at = 0; said = ""; results.clear(); build() }, full(10))
        } else {
            text("Шаг ${at + 1} из ${parts.size}", 18f, true, 0)
            text(part.title, 28f, true, 2)
            text(part.text)
            if (said.isNotEmpty()) text("Ответ: $said", 20f, true, 12)
            col.addView(button(look, part.button, said.isEmpty()) { if (!busy) part.go() }, full(14))
            col.addView(button(look, if (said.isEmpty()) "Пропустить" else "Дальше", said.isNotEmpty()) {
                if (!busy) { results.getOrPut(part.title) { "пропустили" }; at++; said = ""; build() }
            }, full(10))
        }
        page(look, col)
    }

    private fun done(s: String) {
        val part = parts.getOrNull(at) ?: return
        busy = false
        said = s
        results[part.title] = s
        Engine.note("Подготовка, ${part.title}: $s")
        if (!isDestroyed) build()
    }

    private fun wifi() {
        busy = true
        said = "проверяю…"; build()
        thread {
            val ph = Engine.phone!!
            val was = ph.look().wifiOn
            fun turn(on: Boolean): Boolean {
                val ok = ph.setWifi(on)
                val end = Engine.now() + if (ok) 25_000 else 3_000
                while (ph.look().wifiOn != on && Engine.now() < end) Thread.sleep(200)
                return ph.look().wifiOn == on
            }
            val ok = turn(!was)
            Thread.sleep(500)
            turn(was)
            runOnUiThread { done(if (ok) "можно" else "телефон не дал. Ворон попросит включить вайфай руками и покажет как") }
        }
    }

    private fun vpn() = try {
        val ask = VpnService.prepare(this)
        if (ask == null) done("можно") else @Suppress("DEPRECATION") startActivityForResult(ask, 1)
    } catch (_: Exception) {
        done("телефон не дал")
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        if (request == 1) done(if (result == RESULT_OK) "можно" else "отказ. Если окошка не было, в настройках телефона включена «Постоянная VPN»")
    }

    private fun allowed() = getSystemService(NotificationManager::class.java).areNotificationsEnabled()

    /** На Android 13 окно с вопросом показывает сам телефон, когда появляется первый канал. */
    private fun askNotify() {
        PayReminder.channel(this)
        if (allowed()) return done("можно")
        said = "спрашиваю…"
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 2) else notifySettings()
    }

    private fun notifySettings() = open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))

    override fun onRequestPermissionsResult(code: Int, names: Array<out String>, got: IntArray) {
        if (code != 2) return
        // окно могло и не показаться: тогда ведём в настройки
        if (allowed()) done("можно") else { said = "пока нельзя"; notifySettings() }
    }

    private fun updates() {
        if (Update.allowed(this)) return done("можно")
        said = "пока нельзя"
        open(Update.permission(this))
    }

    @SuppressLint("BatteryLife")
    private fun autostart() {
        val ok = open(
            Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")),
        )
        done(if (ok) "открывали настройку" else "телефон не открыл настройку")
    }

    private fun open(vararg tries: Intent): Boolean {
        for (i in tries) try { startActivity(i); return true } catch (_: Exception) { }
        Toast.makeText(this, "Телефон не смог это открыть", Toast.LENGTH_LONG).show()
        return false
    }
}
