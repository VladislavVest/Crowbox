package com.vladislavvest.netcrow

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout

/** Послушать варианты звуков и выбрать. Открывается из настроек, выбранный сразу звучит в приложении. */
class SoundsActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        Engine.start(this)
        Sounds.init(this)
    }

    /** Сходили включить звук и вернулись: надпись должна это заметить. */
    override fun onResume() {
        super.onResume()
        build(again())
    }

    private var again: () -> Int = { 0 }

    private fun build(scrollTo: Int) {
        val p = Engine.prefs
        val look = Look.of(this, p.theme)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(28))
        }
        fun card(head: String, names: List<String>, chosen: Int, press: (Int) -> Unit) = col.addView(
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = rounded(look.card, 20)
                setPadding(dp(14), dp(12), dp(14), dp(14))
                addView(label(look, 20f, true).apply { text = head; gravity = Gravity.START })
                addView(LinearLayout(context).apply {
                    names.forEachIndexed { i, n ->
                        addView(
                            button(look, n, i == chosen) { press(i) }.apply {
                                textSize = if (n.length > 1) 16f else 19f
                                minHeight = dp(58)
                                setPadding(dp(4), dp(8), dp(4), dp(8))
                                maxLines = 1
                            },
                            LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { if (i > 0) leftMargin = dp(8) },
                        )
                    }
                }, full(8))
            }, full(12),
        )
        col.addView(label(look, 28f, true).apply { text = "Выбрать звуки" })
        col.addView(label(look, 18f).apply {
            text = Sounds.why() ?: "Нажимай 1, 2, 3 и слушай. Какой нажат последним, тот и выбран."
        }, full(6))
        card("Громкость", Sounds.LOUD.map { it.first }, p.loud) { p.loud = it; Sounds.play(Snd.FIXED); build(again()) }
        for (s in Snd.entries) if (s != Snd.CROW) card(s.title, listOf("1", "2", "3"), p.sound(s) - 1) {
            p.sound(s, it + 1)
            Sounds.play(s)
            build(again())
        }
        card("Карканье, каждый раз другое", listOf("Каркни"), -1) { Sounds.play(Snd.CROW) }
        col.addView(button(look, "Назад", false) { finish() }, full(16))
        val scroll = page(look, col)
        again = { scroll.scrollY }
        scroll.post { scroll.scrollTo(0, scrollTo) }
    }
}
