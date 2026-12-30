package com.vladislavvest.netcrow

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout

/** Незнакомые слова, каждое в двух-трёх простых предложениях: что это, где найти, зачем нужно. scene = показывает ворон, иначе знак sign. */
enum class Word(val title: String, val scene: Scene?, val sign: Pic?, val text: String) {
    ROUTER(
        "Роутер", Scene.BOX, null,
        "Это коробочка с рожками и огоньками. Обычно она стоит в коридоре или возле телевизора.\n\nОна раздаёт интернет по всему дому без проводов. Иногда зависает, тогда её надо выключить и включить.",
    ),
    LAMPS(
        "Коробочка с лампочками", Scene.LAMPS, null,
        "Она поменьше и без рожков. Стоит рядом с роутером или у входной двери.\n\nЧерез неё интернет приходит в дом. Такая есть не у всех, и это нормально.",
    ),
    CABLE(
        "Шнур интернета", Scene.CABLE, null,
        "Это провод с прозрачным кончиком. Он вставлен в коробочку с рожками, обычно сзади.\n\nСидеть он должен плотно, до щелчка. Выпадет, и интернета не будет.",
    ),
    WIFI(
        "Вайфай", null, Pic.SHADE_WIFI,
        "Это домашний интернет без проводов. Его раздаёт коробочка с рожками, поэтому он ловится только рядом с домом.\n\nЗначок вайфая: три дужки веером.",
    ),
    MOBILE(
        "Мобильный интернет", null, Pic.SHADE_MOBILE,
        "Он приходит от сим-карты, как и звонки. Работает и дома, и на улице, но тратит гигабайты.\n\nЗначок: две стрелки, вверх и вниз.",
    ),
    PLANE(
        "Режим полёта", null, Pic.SHADE_PLANE,
        "Он выключает и звонки, и интернет. Нужен только в самолёте.\n\nЗначок: самолётик. Горит ярко, значит, режим включён. Один раз коротко коснись его, и он погаснет.",
    ),
    SHADE(
        "Шторка", null, null,
        "Это панель со значками. Она спрятана за верхним краем экрана.\n\nПоставь палец на самый верх, туда, где часы, и веди вниз. Шторка выедет. Чтобы убрать её, проведи пальцем снизу вверх.",
    ),
    VPN(
        "VPN", null, Pic.ASK,
        "Читается «ви-пи-эн». Это программа, которая пускает интернет через другой компьютер.\n\nЕсли она сломалась, сайты не открываются, хотя интернет есть. Пока она включена, наверху экрана виден ключик или буквы VPN.",
    ),
    PROVIDER(
        "Провайдер", Scene.CALL, null,
        "Это компания, которая провела интернет в дом. Ей платят каждый месяц.\n\nЕё телефон написан в договоре или в квитанции.",
    ),
    REBOOT(
        "Перезагрузка", Scene.UNPLUG, null,
        "Это значит выключить и снова включить. Техника отдыхает и часто начинает работать как надо.\n\nФотографии и сообщения никуда не денутся.",
    );

    companion object {
        /** Что может быть непонятно на этом вопросе. */
        fun of(a: Ask): List<Word> = when (a) {
            Ask.PLANE -> listOf(PLANE, SHADE)
            Ask.WIFI_ON -> listOf(WIFI, SHADE)
            Ask.MOBILE -> listOf(MOBILE, SHADE)
            Ask.VPN, Ask.VPN_BY_HAND -> listOf(VPN)
            Ask.AT_HOME, Ask.PICK_WIFI -> listOf(ROUTER, WIFI)
            Ask.RED_LAMP, Ask.RED_AGAIN -> listOf(ROUTER, LAMPS)
            Ask.CABLES -> listOf(ROUTER, LAMPS, CABLE)
            Ask.PLUG -> listOf(ROUTER)
            Ask.ROUTER -> listOf(ROUTER, LAMPS, REBOOT)
            Ask.ONE_REBOOT -> listOf(REBOOT)
            else -> emptyList()
        }
    }
}

/** Крупный знак в кружке, такой же, как в шторке телефона. */
class SignView(context: Context, private val pic: Pic, private val look: Look) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) {
        val r = minOf(width, height) * .46f
        p.style = Paint.Style.FILL
        p.color = look.main
        c.drawCircle(width / 2f, height / 2f, r, p)
        sign(c, p, pic, width / 2f, height / 2f, r * .55f, 0xFFFFFFFF.toInt())
    }
}

/** «Что это такое?»: список слов, а по касанию одно слово крупно. Открывается и посреди починки, «Назад» ведёт на тот же шаг. */
class WordsActivity : Activity() {
    private lateinit var look: Look
    private lateinit var list: List<Word>
    private var open: Word? = null
    private val fromStep get() = intent.hasExtra(ONLY)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        Engine.start(this)
        Sounds.init(this)
        look = Look.of(this, Engine.prefs.theme)
        list = intent.getStringArrayExtra(ONLY)?.map(Word::valueOf) ?: Word.entries
        open = state?.getString(OPEN)?.let(Word::valueOf) ?: list.singleOrNull()
        build()
    }

    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putString(OPEN, open?.name) }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (open == null || list.size == 1) finish() else { open = null; build() }
    }

    private fun build() {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(28))
        }
        fun tap(go: () -> Unit) = { Sounds.play(Snd.TAP); go() }
        val back = if (fromStep) "Вернуться к починке" else "Назад"
        val w = open
        if (w == null) {
            col.addView(card().apply {
                addView(label(look, 28f, true).apply { text = "Что это такое?" })
                addView(label(look, 20f).apply { text = "Один раз коротко коснись нужного слова, и я расскажу." }, full(6))
            })
            for (x in list) col.addView(row(x, tap { open = x; build() }), full(10))
            col.addView(button(look, back, true, tap { finish() }), full(16))
        } else {
            col.addView(big(w), LinearLayout.LayoutParams(MATCH_PARENT, dp(230)))
            col.addView(card().apply {
                addView(label(look, 30f, true).apply { text = w.title })
                addView(label(look, 22f).apply { text = w.text }, full(8))
            }, full(8))
            if (list.size > 1) col.addView(button(look, "Понятно", true, tap { open = null; build() }), full(14))
            else col.addView(button(look, back, true, tap { finish() }), full(14))
        }
        page(look, col)
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(look.card)
        setPadding(dp(16), dp(14), dp(16), dp(16))
    }

    private fun big(w: Word): View {
        val v = when {
            w.scene != null -> CrowView(this).apply { show(w.scene) }
            w.sign != null -> SignView(this, w.sign, look)
            else -> ShadeDemo(this, Pic.SHADE_WIFI, look)
        }
        v.contentDescription = w.title
        val side = dp(if (w.scene != null) 210 else if (w.sign != null) 150 else 225)
        return FrameLayout(this).apply { clipChildren = false; addView(v, FrameLayout.LayoutParams(side, side, Gravity.CENTER)) }
    }

    private fun row(w: Word, press: () -> Unit) = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        background = RippleDrawable(ColorStateList.valueOf(0x33000000), rounded(look.quiet), null)
        setPadding(dp(10), dp(8), dp(14), dp(8))
        minimumHeight = dp(84)
        contentDescription = w.title
        val v = when {
            w.scene != null -> ImageView(context).apply { setImageResource(w.scene.still.art) }
            w.sign != null -> SignView(context, w.sign, look)
            else -> ShadeDemo(context, Pic.SHADE_WIFI, look).apply { frozen = .75f }
        }
        v.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        addView(v, LinearLayout.LayoutParams(dp(68), dp(68)))
        addView(label(look, 22f, true).apply { text = w.title; gravity = Gravity.START }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = dp(14) })
        setOnClickListener { press() }
    }

    companion object {
        private const val ONLY = "only"
        private const val OPEN = "open"
        fun open(c: Context, only: List<Word>? = null) =
            c.startActivity(Intent(c, WordsActivity::class.java).apply { if (only != null) putExtra(ONLY, only.map { it.name }.toTypedArray()) })
    }
}
