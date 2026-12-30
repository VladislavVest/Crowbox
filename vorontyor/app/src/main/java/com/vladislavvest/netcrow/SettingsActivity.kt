package com.vladislavvest.netcrow

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.concurrent.thread

/** Для того, кто ставит приложение родителям. Всё необязательно. */
class SettingsActivity : Activity() {
    private lateinit var look: Look
    private lateinit var col: LinearLayout
    private lateinit var helper: EditText
    private lateinit var helperPhone: EditText
    private lateinit var payDay: EditText
    private lateinit var ispPhone: EditText
    private lateinit var contract: EditText
    private lateinit var allowed: TextView

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        Engine.start(this)
        Sounds.init(this)
        build()
    }

    override fun onPause() {
        save()
        super.onPause()
    }

    private fun build() {
        val p = Engine.prefs
        val first = intent.getBooleanExtra(FIRST, false)
        look = Look.of(this, p.theme)
        col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(28))
        }
        col.addView(card().apply {
            addView(label(look, 28f, true).apply { text = if (first) "Сначала настроим" else "Настройки" })
            addView(label(look, 18f).apply {
                text = "Этот экран для того, кто помогает с телефоном. Всё можно пропустить и заполнить потом."
            }, full(6))
        })

        col.addView(card("Кого звать на помощь").apply {
            helper = field("Имя", p.helper, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS, "Введите имя")
            helperPhone = field("Телефон (например, 8 900 000-00-00)", p.helperPhone, InputType.TYPE_CLASS_PHONE)
            hint("Ворон только готовит сообщение и набирает номер. Отправить и позвонить человек нажимает сам.")
        }, full(12))

        col.addView(card("Домашний интернет").apply {
            payDay = field("Какого числа платить (например, 5)", Engine.payment.day.takeIf { it > 0 }?.toString().orEmpty(), InputType.TYPE_CLASS_NUMBER)
            val meant = label(look, 18f, true).apply { gravity = Gravity.START }
            addView(meant, full(6))
            fun explain() { meant.text = payWords(payDay.text.toString()) }
            payDay.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) = explain()
            })
            explain()
            ispPhone = field("Телефон провайдера (8 800 000-00-00)", p.ispPhone, InputType.TYPE_CLASS_PHONE)
            contract = field("Номер договора (есть в квитанции)", p.contract, InputType.TYPE_CLASS_TEXT)
            hint("Накануне оплаты ворон один раз напомнит. Мобильный интернет оплачивается отдельно, сюда его не надо.")
        }, full(12))

        col.addView(card("Разрешения заранее").apply {
            hint("Чтобы потом телефон не задавал пугающих вопросов. Вайфай моргнёт, а включённый VPN отключится.")
            addView(button(look, "Дать разрешения", false, ::prepare), full(10))
            allowed = label(look, 18f).apply { visibility = View.GONE }
            addView(allowed, full(8))
        }, full(12))

        col.addView(card("Как выглядит").apply {
            for (t in Theme.entries) addView(
                button(look, t.title, t == p.theme) {
                    save()
                    p.theme = t
                    intent.putExtra(FIRST, first)
                    build()
                },
                full(8),
            )
        }, full(12))

        col.addView(card("Звуки").apply {
            lateinit var b: android.widget.Button
            fun name() = if (p.sounds) "Включены" else "Выключены"
            b = button(look, name(), false) { p.sounds = !p.sounds; b.text = name(); Sounds.play(Snd.TAP) }
            addView(b, full(8))
            addView(button(look, "Выбрать звуки", false) { startActivity(Intent(this@SettingsActivity, SoundsActivity::class.java)) }, full(8))
            hint("Они тихие. Когда телефон в беззвучном режиме, ворон молчит.")
        }, full(12))

        col.addView(button(look, "Готово", true) { finish() }, full(16))

        col.addView(card("О программе").apply {
            val v = packageManager.getPackageInfo(packageName, 0).versionName
            addView(label(look, 19f).apply { text = "${getString(R.string.app_name)} $v\nVestimo Studio" }, full(4))
            addView(button(look, "Поддержать автора", false) { link("https://boosty.to/vestimo/donate") }, full(10))
            addView(button(look, "Написать отзыв", false) { link("https://t.me/vestimo_studio") }, full(8))
            addView(label(look, 19f, true).apply { text = "Что чинил ворон"; gravity = Gravity.START }, full(18))
            hint("Записи о каждой починке. Пригодятся, если ворон ошибся: скопируй и пришли нам.")
            addView(button(look, "Скопировать записи", false) {
                getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Журнал", Engine.report()))
                Toast.makeText(this@SettingsActivity, "Скопировано", Toast.LENGTH_LONG).show()
            }, full(8))
        }, full(20))
        page(look, col)
    }

    /** Сразу показываем, как поняли: и «1», и «01» это первое число. */
    private fun payWords(typed: String): String {
        val day = typed.toIntOrNull()
        return when {
            typed.isEmpty() -> "Пусто: напоминать не буду."
            day == null || day !in 1..31 -> "Нужно число от 1 до 31."
            day > 28 -> "Каждый месяц $day-го числа, в коротком месяце в последний день."
            else -> "Каждый месяц $day-го числа."
        }
    }

    private fun save() {
        val p = Engine.prefs
        p.helper = helper.text.toString()
        p.helperPhone = helperPhone.text.toString()
        p.ispPhone = ispPhone.text.toString()
        p.contract = contract.text.toString()
        val day = payDay.text.toString().toIntOrNull()?.takeIf { it in 1..31 } ?: 0
        if (day != Engine.payment.day) {
            Engine.payment.day = day
            if (day > 0) PayReminder.channel(this)
            PayReminder.schedule(this)
        }
    }

    /** Один раз моргнуть вайфаем и спросить про VPN, пока рядом тот, кто понимает. */
    private fun prepare() {
        tell("Моргаю вайфаем. Если телефон спросит, нажми «Разрешить».")
        thread {
            val ph = Engine.phone!!
            val was = ph.look().wifiOn
            fun turn(on: Boolean): Boolean {
                val ok = ph.setWifi(on)
                val end = Engine.now() + if (ok) 25_000 else 3_000
                while (ph.look().wifiOn != on && Engine.now() < end) Thread.sleep(200)
                return ph.look().wifiOn == on
            }
            val wifi = turn(!was)
            Thread.sleep(500)
            turn(was)
            Engine.note("Разрешения заранее: вайфай ${if (wifi) "можно" else "нельзя"}")
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                tell("Вайфай: ${if (wifi) "можно" else "телефон не дал"}. Теперь VPN, нажми «ОК».")
                wifiWord = if (wifi) "можно" else "телефон не дал"
                try {
                    val ask = VpnService.prepare(this)
                    if (ask == null) vpn(true) else @Suppress("DEPRECATION") startActivityForResult(ask, 1)
                } catch (_: Exception) {
                    vpn(false)
                }
            }
        }
    }

    private var wifiWord = ""
    private fun vpn(ok: Boolean) = tell("Вайфай: $wifiWord. VPN: ${if (ok) "можно" else "телефон не дал"}.")

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) = vpn(result == RESULT_OK)

    private fun tell(s: String) { allowed.text = s; allowed.visibility = View.VISIBLE }

    private fun link(url: String) = try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: Exception) {
        Toast.makeText(this, url, Toast.LENGTH_LONG).show()
    }

    // ---------- кирпичики ----------

    private fun card(head: String? = null) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(look.card, 20)
        setPadding(dp(16), dp(14), dp(16), dp(16))
        if (head != null) addView(label(look, 22f, true).apply { text = head; gravity = Gravity.START })
    }

    private fun LinearLayout.hint(s: String) = addView(label(look, 17f).apply { text = s; gravity = Gravity.START; alpha = .85f }, full(8))

    private fun LinearLayout.field(name: String, value: String, type: Int, empty: String = ""): EditText {
        addView(label(look, 17f).apply { text = name; gravity = Gravity.START }, full(10))
        val e = EditText(context).apply {
            setText(value)
            inputType = type
            hint = empty
            setHintTextColor(look.ink and 0xFFFFFF or 0x99000000.toInt())
            textSize = 21f
            setTextColor(look.ink)
            background = rounded(look.quiet or 0xFF000000.toInt(), 12)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            contentDescription = name
        }
        addView(e, full(4))
        return e
    }

    companion object { const val FIRST = "first" }
}
