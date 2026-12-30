package com.vladislavvest.voronproba

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

/** Проба: может ли ворон сам включить вайфай и отключить чужой VPN на этом телефоне. */
class MainActivity : Activity() {
    private lateinit var phone: Phone
    private lateinit var crow: ImageView
    private lateinit var title: TextView
    private lateinit var body: TextView
    private lateinit var buttons: LinearLayout
    private lateinit var panel: TextView

    private val ui = Handler(Looper.getMainLooper())
    private val log = ArrayList<String>()
    private var seen: Seen? = null
    @Volatile private var net: Net? = null
    @Volatile private var checkingNet = false
    @Volatile private var busy = false
    @Volatile private var gone = false

    private val tick = object : Runnable {
        override fun run() {
            refresh()
            ui.postDelayed(this, 1500)
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        phone = Phone(this)
        build()
        note("${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}, ${Build.VERSION.INCREMENTAL}, ${packageManager.getPackageInfo(packageName, 0).versionName}")
        home()
    }

    override fun onResume() {
        super.onResume()
        net = null
        seen = null
        tick.run()
    }

    override fun onPause() {
        ui.removeCallbacks(tick)
        super.onPause()
    }

    override fun onDestroy() {
        gone = true
        super.onDestroy()
    }

    // ---------- экраны ----------

    private fun home() = show(
        R.drawable.crow_hello, "Привет! Что проверим?",
        "Это проба. Смотрим, что ворон умеет чинить сам.",
        "Включи вайфай" to ::wifiPressed,
        "Отключи VPN" to ::vpnPressed,
    )

    private fun wifiPressed() {
        val s = phone.look()
        if (s.wifiOn) {
            return show(
                R.drawable.crow_ask, "Вайфай уже включён",
                "Выключи его в шторке сверху, вернись сюда и нажми ещё раз.",
                "Включи вайфай" to ::wifiPressed, "Назад" to ::home,
            )
        }
        show(R.drawable.crow_search, "Включаю вайфай…", "Если телефон спросит разрешение, нажми «Разрешить».")
        work { turnWifiOn(s) }
    }

    private fun turnWifiOn(before: Seen) {
        note("Вайфай: был выключен, режим полёта ${onOff(before.airplane)}")
        val accepted = try {
            phone.askWifiOn().also { note("Просьба включить: ${if (it) "принята" else "отклонена"}") }
        } catch (e: Exception) {
            note("Просьба включить: ошибка ${e.javaClass.simpleName}: ${e.message}")
            false
        }
        // Приняли: даём время ответить на вопрос телефона. Отклонили: ждём чуть-чуть, на случай запоздалого вопроса.
        val on = waitFor(if (accepted) 30_000 else 6_000) { phone.look().wifiOn }
        if (!on) {
            note("Итог: вайфай НЕ включился")
            val why = if (before.airplane) "Включён режим полёта, он мешает. Выключи его и попробуй ещё раз."
            else "Телефон не дал это сделать. Если он спрашивал и ты нажал «Запретить», попробуй ещё раз."
            return done(false, "Не получилось", why, "Попробовать ещё раз" to ::wifiPressed, "Открыть вайфай" to ::openWifi)
        }
        note("Вайфай включился")
        ui.post { if (!gone) show(R.drawable.crow_wait, "Вайфай включился!", "Жду, когда он подключится к сети…") }
        waitFor(25_000) { phone.look().wifiChecked }
        val s = phone.look()
        val n = checkNet()
        note("Итог: вайфай включён, ${if (s.wifiConnected) "подключён" else "НЕ подключён"} к сети, ${words(n)}")
        done(
            true, "Получилось!",
            "Ворон сам включил вайфай. " + when {
                !s.wifiConnected -> "Но к сети телефон пока не подключился."
                n.any -> "Интернет работает."
                else -> "К сети подключился, но интернета нет."
            },
        )
    }

    private fun vpnPressed() {
        if (!phone.look().vpn) {
            return show(
                R.drawable.crow_ask, "VPN сейчас выключен",
                "Включи свой VPN, вернись сюда и нажми ещё раз.",
                "Отключи VPN" to ::vpnPressed, "Назад" to ::home,
            )
        }
        show(
            R.drawable.crow_ask, "Можно выключить VPN?",
            "Дальше телефон может спросить про «запрос на подключение». Это ворон, нажми «ОК».",
            "Да" to ::takeVpn, "Нет" to ::home,
        )
    }

    /** Сам вызов prepare может сразу отключить чужой VPN, поэтому он только после «Да». */
    private fun takeVpn() {
        note("VPN: был включён, человек разрешил отключить")
        show(R.drawable.crow_search, "Отключаю VPN…", "Если телефон спросит, нажми «ОК».")
        try {
            val ask = VpnService.prepare(this)
            if (ask == null) {
                note("Телефон разрешил без вопроса")
                work { dropVpn() }
            } else {
                busy = true
                @Suppress("DEPRECATION")
                startActivityForResult(ask, ASK_VPN)
            }
        } catch (e: Exception) {
            busy = false
            note("Запрос VPN: ошибка ${e.javaClass.simpleName}: ${e.message}")
            vpnFailed("Телефон не показал вопрос.")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        if (request != ASK_VPN) return
        busy = false
        if (result == RESULT_OK) {
            note("Телефон спросил, нажали «ОК»")
            show(R.drawable.crow_search, "Отключаю VPN…", "Подожди немного.")
            work { dropVpn() }
        } else {
            note("Итог: телефон НЕ разрешил (отмена или VPN постоянный)")
            vpnFailed("Если ты нажал «Отмена», попробуй ещё раз. Если вопроса не было, в настройках у VPN стоит «Постоянная VPN».")
        }
    }

    private fun dropVpn() {
        var how = "сразу после разрешения"
        var off = waitFor(6_000) { !phone.look().vpn }
        if (!off) {
            note("После разрешения чужой VPN ещё работает, включаю свой пустой")
            how = "после своего пустого VPN"
            OwnVpn.result = null
            try {
                startService(Intent(this, OwnVpn::class.java))
                waitFor(8_000) { OwnVpn.result != null }
            } catch (e: Exception) {
                OwnVpn.result = "ошибка ${e.javaClass.simpleName}: ${e.message}"
            }
            note("Свой пустой VPN: ${OwnVpn.result ?: "не ответил"}")
            off = waitFor(6_000) { !phone.look().vpn }
        }
        if (!off) {
            note("Итог: VPN НЕ отключился")
            return ui.post { if (!gone) vpnFailed("VPN всё ещё включён.") }.let {}
        }
        note("VPN отключился $how")
        ui.post { if (!gone) show(R.drawable.crow_wait, "VPN отключился!", "Смотрю, не включится ли он снова…") }
        val back = waitFor(12_000) { phone.look().vpn }
        val n = checkNet()
        note("Итог: VPN ${if (back) "включился СНОВА сам" else "отключён и не вернулся"}, ${words(n)}")
        if (back) done(
            false, "VPN вернулся",
            "Ворон его отключил, но он сам включился снова.",
            "Попробовать ещё раз" to ::vpnPressed, "Настройки VPN" to ::openVpn,
        ) else done(
            true, "Получилось!",
            "Ворон отключил VPN. " + if (n.any) "Интернет работает." else "Но интернета сейчас нет.",
        )
    }

    private fun vpnFailed(why: String) = show(
        R.drawable.crow_sad, "Не получилось", why,
        "Попробовать ещё раз" to ::vpnPressed, "Настройки VPN" to ::openVpn, "Назад" to ::home,
    )

    private fun done(ok: Boolean, t: String, b: String, vararg extra: Pair<String, () -> Unit>) {
        ui.post {
            if (!gone) show(if (ok) R.drawable.crow_joy else R.drawable.crow_sad, t, b, *extra, "Назад" to ::home)
        }
    }

    // ---------- работа ----------

    private fun work(job: () -> Unit) {
        if (busy) return
        busy = true
        thread {
            try {
                job()
            } catch (e: Exception) {
                note("Ошибка: ${e.javaClass.simpleName}: ${e.message}")
                done(false, "Не получилось", "Ворон споткнулся. Скопируй отчёт и пришли.")
            } finally {
                busy = false
            }
        }
    }

    private fun waitFor(ms: Long, ready: () -> Boolean): Boolean {
        val end = System.nanoTime() + ms * 1_000_000
        while (true) {
            if (ready()) return true
            if (gone || System.nanoTime() > end) return false
            Thread.sleep(300)
        }
    }

    private fun checkNet(): Net {
        var n = phone.internet()
        if (!n.any) { // сразу после переключения сеть бывает ещё не готова
            Thread.sleep(2000)
            n = phone.internet()
        }
        net = n
        return n
    }

    private fun refresh() {
        val now = phone.look()
        if (now != seen) {
            seen = now
            net = null
        }
        if (net == null && !checkingNet && !busy) {
            checkingNet = true
            thread {
                val n = phone.internet()
                ui.post {
                    checkingNet = false
                    if (now == seen) net = n // пока проверяли, связь могла смениться
                    draw()
                }
            }
        }
        draw()
    }

    private fun draw() {
        val s = seen ?: return
        panel.text = lines(s, net).joinToString("\n")
    }

    private fun lines(s: Seen, n: Net?) = listOfNotNull(
        "Вайфай: " + when {
            !s.wifiOn -> "выключен"
            !s.wifiConnected -> "включён, но не подключён"
            else -> "включён и подключён"
        },
        "VPN: " + onOff(s.vpn),
        "Мобильный интернет: " + (s.mobileData?.let { onOff(it) } ?: "не видно"),
        if (s.airplane) "Режим полёта: включён" else null,
        "Яндекс: " + opens(n?.yandex),
        "Википедия: " + opens(n?.wikipedia),
    )

    private fun opens(b: Boolean?) = when (b) { null -> "проверяю…"; true -> "открывается"; false -> "не открывается" }
    private fun onOff(b: Boolean) = if (b) "включён" else "выключен"
    private fun words(n: Net) = "Яндекс ${opens(n.yandex)}, Википедия ${opens(n.wikipedia)}"

    private fun note(s: String) {
        val line = SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(Date()) + " " + s
        synchronized(log) { log += line }
    }

    private fun copyReport() {
        val now = seen?.let { lines(it, net).joinToString("\n") }.orEmpty()
        val text = synchronized(log) { log.joinToString("\n") } + "\n\nСейчас:\n" + now
        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Проба ворона", text))
        Toast.makeText(this, "Отчёт скопирован, вставь его в чат", Toast.LENGTH_LONG).show()
    }

    private fun openWifi() = open(if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS)
    private fun openVpn() = open(Settings.ACTION_VPN_SETTINGS)
    private fun open(action: String) = try {
        startActivity(Intent(action))
    } catch (_: ActivityNotFoundException) {
        startActivity(Intent(Settings.ACTION_SETTINGS))
    }

    // ---------- вид ----------

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun label(size: Float, bold: Boolean = false) = TextView(this).apply {
        textSize = size
        setTextColor(INK)
        gravity = Gravity.CENTER
        if (bold) typeface = android.graphics.Typeface.DEFAULT_BOLD
    }

    private fun build() {
        crow = ImageView(this)
        title = label(30f, true)
        body = label(20f)
        buttons = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        panel = label(18f).apply {
            gravity = Gravity.START
            setLineSpacing(dp(4).toFloat(), 1f)
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(0xFFFFF4E2.toInt()); cornerRadius = dp(20).toFloat() }
            setPadding(dp(18), dp(14), dp(18), dp(14))
            addView(label(18f, true).apply { text = "Что видит телефон"; gravity = Gravity.START })
            addView(panel)
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(12), dp(20), dp(24))
            addView(crow, LinearLayout.LayoutParams(dp(190), dp(190)))
            addView(title, full(8))
            addView(body, full(8))
            addView(buttons, full(8))
            addView(box, full(20))
            addView(button("Скопировать отчёт", false, ::copyReport), full(12))
        }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(Color.WHITE)
            isFillViewport = true
            fitsSystemWindows = true
            addView(col, MATCH_PARENT, WRAP_CONTENT)
        })
    }

    private fun full(top: Int) = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(top) }

    private fun button(text: String, main: Boolean, press: () -> Unit) = Button(this).apply {
        this.text = text
        isAllCaps = false
        textSize = if (main) 24f else 20f
        setTextColor(if (main) Color.WHITE else INK)
        minHeight = dp(if (main) 72 else 60)
        stateListAnimator = null
        background = RippleDrawable(
            ColorStateList.valueOf(0x33000000),
            GradientDrawable().apply { setColor(if (main) ORANGE else 0xFFF1ECE4.toInt()); cornerRadius = dp(22).toFloat() }, null,
        )
        setOnClickListener { if (!busy) press() }
    }

    private fun show(pose: Int, t: String, b: String, vararg acts: Pair<String, () -> Unit>) {
        crow.setImageResource(pose)
        title.text = t
        body.text = b
        buttons.removeAllViews()
        val twoMain = acts.size > 1 && acts[1].first == "Отключи VPN"
        acts.forEachIndexed { i, (name, press) -> buttons.addView(button(name, i == 0 || twoMain, press), full(10)) }
        buttons.visibility = if (acts.isEmpty()) View.GONE else View.VISIBLE
    }

    private companion object {
        const val ASK_VPN = 7
        val INK = 0xFF33261B.toInt()
        val ORANGE = 0xFFC4560B.toInt()
    }
}
