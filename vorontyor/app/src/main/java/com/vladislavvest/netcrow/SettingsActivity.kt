package com.vladislavvest.netcrow

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/** Для того, кто ставит приложение родителям. Всё необязательно. */
class SettingsActivity : Activity() {
    private lateinit var look: Look
    private lateinit var col: LinearLayout
    private lateinit var helper: EditText
    private lateinit var helperPhone: EditText
    private lateinit var payDay: EditText
    private lateinit var ispPhone: EditText
    private lateinit var contract: EditText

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

        col.addView(card("Подготовить телефон").apply {
            hint("Пройди это один раз сам, на телефоне того, кому помогаешь. Потом телефон не будет задавать пугающих вопросов, и останется одна кнопка «Починить».")
            addView(button(look, if (p.prepared) "Пройти ещё раз" else "Подготовить", !p.prepared) { save(); startActivity(Intent(this@SettingsActivity, PrepareActivity::class.java)) }, full(10))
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
        if (Update.on) col.addView(card("Обновления").apply {
            val word = label(look, 18f).apply { gravity = Gravity.START; text = "Ворон сам смотрит, нет ли новой версии, и предлагает её на главном экране." }
            addView(word, full(6))
            addView(button(look, "Проверить обновления", false) {
                word.text = "Смотрю…"
                Update.check(this@SettingsActivity, now = true) {
                    p.updateLater = 0
                    word.text = when (it) {
                        true -> "Есть версия ${Update.fresh?.version}. Вернись на главный экран и коснись «Обновить ворона»."
                        false -> "Стоит самая новая версия."
                        null -> "Не вышло спросить. Проверь интернет и попробуй ещё раз."
                    }
                }
            }, full(8))
        }, full(12))

        col.addView(card("О программе").apply {
            val v = packageManager.getPackageInfo(packageName, 0).versionName
            addView(label(look, 19f).apply { text = "${getString(R.string.app_name)} $v\nVestimo Studio" }, full(4))
            addView(button(look, "Поддержать автора", false) { link("https://boosty.to/vestimo/donate") }, full(10))
            addView(button(look, "Написать отзыв", false) { link("https://t.me/vestimo_studio") }, full(8))
            addView(button(look, "Ворон ошибся", false, ::wrong), full(8))
            hint("Скопирую записи о проверках и открою наш чат в Телеграме, там их надо вставить. Имён, телефонов и номера договора в записях нет. Старые записи удаляются сами через 30 дней.")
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

    private fun wrong() {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Записи ворона", Engine.report()))
        Toast.makeText(this, "Записи скопированы, вставь их в чат", Toast.LENGTH_LONG).show()
        link("https://t.me/vestimo_studio")
    }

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
