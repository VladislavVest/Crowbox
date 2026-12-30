package com.vladislavvest.netcrow

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.SpannableString
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.concurrent.thread

/** Одна фраза и одна большая кнопка. Окно только показывает то, что решил Engine. */
class MainActivity : Activity() {
    private lateinit var look: Look
    private lateinit var shownTheme: Theme
    private lateinit var stage: FrameLayout
    private lateinit var crow: CrowView
    private lateinit var bubble: TextView
    private lateinit var title: TextView
    private lateinit var body: TextView
    private lateinit var step: TextView
    private lateinit var bar: ProgressBar
    private lateinit var rest: TextView
    private lateinit var buttons: LinearLayout
    private lateinit var gear: ImageView
    private lateinit var scroll: ScrollView
    private lateinit var more: TextView
    private var shown: Stage? = null
    private var greeting: Hello? = null
    private var wifiNet: Boolean? = null
    private var lastSeen: Seen? = null
    private var asking = false
    /** Поверх итога открыта подсказка: как звонить или как отправить сообщение. */
    private var aside = false
    private var updating = false
    private var askAt = 0L
    private var ticks = 0
    private var soundAt = 0L
    internal var demo: ShadeDemo? = null
    private val talk by lazy { Talk.from(this) }

    private val ui = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            time()
            // сеть на главном экране сменилась, значит, и слова должны смениться
            if (ticks++ % 2 == 0) when (val s = Engine.screen) { is Stage.Home -> watch(); is Stage.Done -> guard(s); else -> {} }
            ui.postDelayed(this, 500)
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        Engine.start(this)
        Sounds.init(this)
        build()
        if (!Engine.prefs.setupDone) {
            Engine.prefs.setupDone = true
            startActivity(Intent(this, SettingsActivity::class.java).putExtra(SettingsActivity.FIRST, true))
        }
    }

    override fun onResume() {
        super.onResume()
        Engine.awaySince = 0
        if (Engine.prefs.theme != shownTheme) build()
        shown = null
        val back = updating
        Engine.dropStale()
        Engine.onChange = ::draw
        Update.onChange = { if (updating) updatePage() else if (Engine.screen is Stage.Home && !aside) { shown = null; draw() } }
        Update.check(this)
        Engine.askSystem = {
            @Suppress("DEPRECATION")
            startActivityForResult(it, ASK_VPN)
        }
        draw()
        if (back && Engine.screen is Stage.Home) updatePage()
        tick.run()
        // ответ из окна Android приходит раньше onResume; если его всё ещё нет, он потерялся
        if (Engine.consentPending) ui.postDelayed({ if (Engine.consentPending) Engine.consentAnswer(false) }, 1500)
    }

    override fun onPause() {
        ui.removeCallbacksAndMessages(null)
        Engine.onChange = null
        Update.onChange = null
        Engine.askSystem = null
        super.onPause()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        if (request == ASK_VPN) Engine.consentAnswer(result == RESULT_OK)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when (Engine.screen) {
            is Stage.Asking -> if (Engine.page != 0) turn(if (Engine.page == Engine.HELP) 0 else Engine.page - 1) else Engine.home()
            is Stage.Done -> if (aside) { aside = false; shown = null; draw() } else Engine.home()
            is Stage.Work -> moveTaskToBack(true)
            is Stage.Home -> if (aside) { shown = null; draw() } else @Suppress("DEPRECATION") super.onBackPressed()
        }
    }

    // ---------- вид ----------

    private fun build() {
        shownTheme = Engine.prefs.theme
        look = Look.of(this, shownTheme)
        shown = null
        demo = null
        crow = CrowView(this).apply {
            contentDescription = "Ворон"
            setOnClickListener { stroke() } // не poke(): так звался бы метод самого CrowView, и ворон молчал бы
        }
        stage = FrameLayout(this).apply {
            if (look.glow != 0) background = GradientDrawable().apply {
                gradientType = GradientDrawable.RADIAL_GRADIENT
                gradientRadius = dp(112).toFloat()
                colors = intArrayOf(look.glow, look.glow and 0xFFFFFF)
            }
            clipChildren = false
            addView(crow, FrameLayout.LayoutParams(dp(200), dp(200), Gravity.CENTER))
        }
        bubble = label(look, 20f).apply {
            background = rounded(look.card or 0xFF000000.toInt(), 20)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            visibility = View.GONE
            setOnClickListener { visibility = View.GONE }
        }
        title = label(look, 30f, true)
        body = label(look, 21f)
        step = label(look, 19f, true).apply { alpha = .8f }
        val text = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            if (look.picture != 0) {
                background = rounded(look.card)
                setPadding(dp(14), dp(12), dp(14), dp(14))
            }
            addView(title)
            addView(step, full(4))
            addView(body, full(8))
        }
        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000
            progressTintList = ColorStateList.valueOf(if (look.dark) 0xFFF08A35.toInt() else look.main)
            progressBackgroundTintList = ColorStateList.valueOf(look.ink)
        }
        rest = label(look, 20f, true)
        val wait = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, dp(24)))
            addView(rest)
        }
        text.addView(wait, full(10))
        buttons = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        gear = ImageView(this).apply {
            setImageResource(R.drawable.ic_gear)
            imageTintList = ColorStateList.valueOf(look.ink)
            // на рисованном фоне шестерёнка терялась бы среди веток
            if (look.picture != 0) background = rounded(look.card, 26) else alpha = .6f
            contentDescription = "Настройки"
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setOnClickListener { startActivity(Intent(this@MainActivity, SettingsActivity::class.java)) }
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            clipChildren = false
            setPadding(dp(20), 0, dp(20), dp(24))
            addView(gear, LinearLayout.LayoutParams(dp(52), dp(52)).apply { gravity = Gravity.END })
            addView(bubble, full(0))
            addView(stage, LinearLayout.LayoutParams(MATCH_PARENT, dp(230)))
            addView(text, full(8))
            addView(buttons, full(10))
        }
        scroll = page(look, col)
        more = label(look, 18f, true).apply {
            this.text = "Ниже есть ещё. Проведи пальцем снизу вверх"
            background = rounded(look.card or 0xFF000000.toInt(), 0)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            visibility = View.GONE
            setOnClickListener { scroll.smoothScrollTo(0, col.height) }
        }
        (scroll.parent as FrameLayout).addView(more, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM))
        scroll.setOnScrollChangeListener { _, _, _, _, _ -> peek() }
        col.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> scroll.post(::peek) }
    }

    private fun draw() {
        val s = Engine.screen
        if (s === shown) return
        shown?.let { sound(it, s) }
        shown = s
        bubble.visibility = View.GONE
        buttons.removeAllViews()
        step.visibility = View.GONE
        aside = false
        updating = false
        gear.visibility = if (s is Stage.Home) View.VISIBLE else View.GONE
        val busy = s is Stage.Work
        if (busy) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        when (s) {
            is Stage.Home -> home()
            is Stage.Work -> { pic(s.pic); say(s.title, s.body) }
            is Stage.Asking -> ask(s.q)
            is Stage.Done -> done(s.o)
        }
        time()
        scroll.scrollTo(0, 0)
    }

    /** Один шаг на экран. У запасного пути свой экран, на него ведёт «Не получается». */
    private fun ask(q: Question) {
        val cant = "Не получается"
        if (Engine.page == Engine.HELP && q.help != null) {
            pic(Pic.ASK)
            say("Попробуем по-другому", q.help)
            q.open?.let { (name, what) -> add(name, true) { open(what) } }
            add("Вернуться назад", false) { turn(0) }
            add("Всё равно не получается", false) { Engine.answer(Act.NO) }
            words(q)
            return
        }
        val n = q.steps.size
        val page = Engine.page.coerceIn(0, maxOf(n - 1, 0))
        val now = q.steps.getOrNull(page)
        val last = page >= n - 1
        pic(now?.pic ?: q.pic)
        say(q.title, now?.text ?: q.body)
        if (n > 1) { step.text = "Шаг ${page + 1} из $n"; step.visibility = View.VISIBLE }
        val shade = q.pic == Pic.SHADE_WIFI || q.pic == Pic.SHADE_PLANE || q.pic == Pic.SHADE_MOBILE
        if (!last) add(now!!.next, true) { turn(page + 1) }
        // под шторкой кнопка настроек только путает: она ждёт на запасном экране
        if (last && !shade) q.open?.let { (name, what) -> add(name, true) { open(what) } }
        if (last || q.early) q.yes?.let { add(it, last && q.open == null) { Engine.answer(Act.YES) } }
        if (last) q.third?.let { add(it, false) { Engine.answer(Act.THIRD) } }
        if (q.help != null) add(cant, false) { turn(Engine.HELP) }
        if (q.no != null && (q.help == null || q.no != cant)) add(q.no, false) { Engine.answer(Act.NO) }
        if (page > 0) add("Шаг назад", false) { turn(page - 1) }
        words(q)
    }

    /** Слово на экране может быть незнакомым. Подсказка открывается поверх, шаг не теряется. */
    private fun words(q: Question) { Word.of(q.id).let { if (it.isNotEmpty()) small { WordsActivity.open(this, it) } } }

    private fun small(press: () -> Unit) {
        val since = Engine.now()
        val b = button(look, "Что это такое?", false) { if (Engine.now() - since > 600) { Sounds.play(Snd.TAP); press() } }
        b.textSize = 18f
        b.minHeight = dp(48)
        b.minimumHeight = dp(48)
        buttons.addView(b, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(12); gravity = Gravity.CENTER_HORIZONTAL })
    }

    private fun turn(page: Int) { Engine.page = page; shown = null; draw() }

    /** После возврата в окно shown пустой, и старый экран второй раз не звучит. */
    private fun sound(was: Stage, s: Stage) {
        val now = Engine.now()
        val what = when (s) {
            is Stage.Home -> return
            is Stage.Asking -> Snd.ASK
            is Stage.Done -> if (s.o.ok) Snd.FIXED else Snd.FAIL
            is Stage.Work -> if (was is Stage.Home || was is Stage.Done) Snd.START else if (now - soundAt < 2_000) return else Snd.STEP
        }
        soundAt = now
        // чуть позже, чтобы не слиться со звуком нажатия
        ui.postDelayed({ Sounds.play(what) }, 160)
    }

    /** Пока открыт главный экран, раз в секунду смотрим на сеть, а через вайфай ещё и пробуем сайты. */
    private fun watch() {
        val phone = Engine.phone!!
        val s = phone.look()
        if (s != lastSeen) { if (s.wifiConnected != lastSeen?.wifiConnected || s.vpn != lastSeen?.vpn) wifiNet = null; lastSeen = s; askAt = 0 }
        if (!aside && hello(s, wifiNet) != greeting) { shown = null; draw() }
        if (asking || !s.wifiConnected || s.vpn || Engine.now() < askAt) return
        asking = true
        thread(name = "wifi") {
            val ok = phone.wifiAlive()
            runOnUiThread { asking = false; askAt = Engine.now() + 8_000; if (ok != null) wifiNet = ok }
        }
    }

    /** Итог уже на экране, а интернет вернулся: говорим об этом сами, без «Проверить ещё раз». */
    private fun guard(s: Stage.Done) {
        if (s.o.ok && !s.o.needWifi || asking || Engine.now() < maxOf(askAt, s.at + 3_000)) return
        asking = true
        val phone = Engine.phone!!
        thread(name = "guard") {
            val back = try { if (s.o.needWifi) phone.wifiAlive() == true else phone.sites().link == Link.FULL } catch (_: Exception) { false }
            runOnUiThread { asking = false; askAt = Engine.now() + 5_000; if (back) Engine.cameBack(s) }
        }
    }

    private fun home() { homeButtons(); small { WordsActivity.open(this) } }

    private fun homeButtons() {
        pic(Pic.HELLO)
        val s = Engine.phone!!.look()
        val h = hello(s, wifiNet).also { greeting = it }
        val soon = Engine.payment.soon()
        if (soon != null) {
            say(h.title, "${h.body}\n\n$soon платить за домашний интернет.")
            add("Починить", true) { Engine.repair(h.wifi) }
            add("Уже оплатили", false) { Engine.payment.paid(); PayReminder.schedule(this); shown = null; draw() }
            return
        }
        say(h.title, h.body)
        if (h.fine) {
            add("Открыть Яндекс", true) { yandex() }
            add(ONE, false) { Engine.one() }
            add("Починить", false) { Engine.repair() }
            if (Update.offer(Engine.prefs)) add("Обновить ворона", false) { updatePage() }
            return
        }
        if (h.wifi) add("Починить вайфай", true) { Engine.repair(wifi = true) }
        add(if (h.wifi) "Проверить интернет" else "Починить", !h.wifi) { Engine.repair() }
    }

    private fun done(o: Outcome) {
        val p = Engine.prefs
        pic(if (o.still) Pic.HELLO else if (o.ok) Pic.JOY else if (o.helper && p.helperPhone.isNotEmpty()) Pic.CALL else Pic.SAD)
        val contract = if (o.isp && p.contract.isNotEmpty()) "\n\nНомер договора: ${p.contract}" else ""
        val try1 = if (o.ok && !o.one && !o.tell) "\n\nХочешь убедиться? Один раз коротко коснись кнопки «Открыть Яндекс»." else ""
        say(o.title, o.body + try1 + contract + if (o.ok || o.isp) "" else "\n\nЯ слежу: появится интернет, сразу скажу.")

        if (o.ok) {
            // чтобы человек сам убедился; Яндекс открывается и без VPN
            if (!o.still) add("Открыть Яндекс", true) { yandex() }
            add(if (o.still) "Понятно" else "Спасибо", o.still) { Engine.home() }
            if (o.one) add(ONE, false) { Engine.one() }
            if (o.wifi) add("Починить вайфай", false) { Engine.repair(wifi = true) }
            if (o.tell) add(callName(), false) { writeTo(o.sms) }
        }
        if (o.isp && p.ispPhone.isNotEmpty()) add("Позвонить провайдеру", !o.ok) { callTo("Звоним провайдеру", p.ispPhone, o.say) }
        if (o.helper && o.sms.isNotEmpty()) {
            val who = callName()
            val main = !o.ok && buttons.childCount == 0
            if (o.ok) add("Всё равно не работает", false) { help(o) }
            else {
                add(who, main) { writeTo(o.sms) }
                if (p.helperPhone.isNotEmpty()) add(dialName(), false) { callTo("Звоним другу", p.helperPhone, "") }
            }
        }
        if (!o.ok) {
            add("Проверить ещё раз", false) { Engine.repair() }
            add("Закрыть", false) { Engine.home() }
        }
    }

    /** Имя мелко второй строкой, как вписали: склонять его не умеем. */
    private fun callName() = named("Написать другу")

    private fun dialName() = named("Позвонить другу")

    private fun named(what: String): CharSequence = Engine.prefs.helper.trim().let { n ->
        if (n.isEmpty()) what
        else SpannableString("$what\n$n").apply { setSpan(RelativeSizeSpan(.8f), what.length, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
    }

    private fun yandex() { go(Intent(Intent.ACTION_VIEW, Uri.parse("https://ya.ru"))) }

    /** Интернет есть, но человек недоволен: просто даём позвать помощника. */
    private fun help(o: Outcome) {
        pic(Pic.CALL)
        say("Позовём помощь?", "Сайты у меня открываются, а что не так, лучше посмотреть вдвоём.")
        clean()
        add(callName(), true) { writeTo(o.sms) }
        if (Engine.prefs.helperPhone.isNotEmpty()) add(dialName(), false) { callTo("Звоним другу", Engine.prefs.helperPhone, "") }
        add("Закрыть", false) { Engine.home() }
    }

    /** Обновление предлагаем только тогда, когда интернет есть, и тоже по шагам. */
    private fun updatePage() {
        val f = Update.fresh ?: return
        val again = updating
        clean()
        updating = true
        if (!again) pic(Pic.FIX)
        if (Update.loading >= 0) {
            say("Скачиваю новую версию", "Готово ${Update.loading} из 100. Ничего не трогай, это недолго.")
            return
        }
        val can = Update.allowed(this)
        say(
            "Вышла версия ${f.version}", (if (Update.failed) "В прошлый раз не вышло, попробуем снова.\n\n" else "Настройки и записи останутся на месте.\n\n") +
                if (can) "1. Один раз коротко коснись большой кнопки ниже. Подожди, пока я скачаю.\n2. Телефон спросит, обновить ли приложение. Один раз коротко коснись слова «Обновить» или «Установить»."
                else "1. Один раз коротко коснись большой кнопки ниже. Откроются настройки.\n2. Там серый ползунок. Один раз коротко коснись его, он станет цветным. Так телефон разрешит мне обновляться.\n3. Потом вернись ко мне.",
        )
        if (can) add("Обновить", true) { Update.load(this) } else add("Открыть настройки", true) { go(Update.permission(this)) }
        add("Позже", false) { Engine.prefs.updateLater = System.currentTimeMillis() + 3 * 86_400_000L; shown = null; draw() }
    }

    private fun clean() { aside = true; bubble.visibility = View.GONE; buttons.removeAllViews(); scroll.scrollTo(0, 0) }

    /** Сначала рассказываем, что будет на экране телефона, потому что там нас уже не видно. */
    private fun callTo(name: String, number: String, words: String) {
        clean()
        pic(Pic.CALL)
        say(
            name, "1. Один раз коротко коснись большой кнопки ниже. Откроется телефон, номер уже будет набран.\n" +
                "2. Коснись зелёной трубки внизу и поднеси телефон к уху.\n" +
                if (words.isEmpty()) "3. Расскажи, что не работает интернет." else "3. Ответит робот? Скажи ему: «Оператор».\n4. Когда ответит человек, скажи: «$words».",
        )
        add("Набрать номер", true) { dial(number) }
        add("Назад", false) { shown = null; draw() }
    }

    private fun writeTo(text: String) {
        clean()
        pic(Pic.CALL)
        say(
            "Отправим сообщение", (if (Engine.prefs.helperPhone.isEmpty()) "1. Один раз коротко коснись большой кнопки ниже. Откроется сообщение, текст уже написан.\n2. Наверху впиши номер или имя того, кто поможет.\n3. "
            else "1. Один раз коротко коснись большой кнопки ниже. Откроется сообщение, оно уже написано.\n2. ") +
                "Справа от текста найди стрелку или самолётик. Один раз коротко коснись, и сообщение уйдёт. Второй раз отправлять не нужно.",
        )
        add("Открыть сообщение", true) { message(text) }
        add("Назад", false) { shown = null; draw() }
    }

    private fun say(t: String, b: String) {
        title.text = t
        body.text = steps(b)
        // пункты по порядку удобнее читать от левого края
        val list = "1. " in b
        body.gravity = if (list) Gravity.START else Gravity.CENTER
        // где много читать, ворон становится меньше, чтобы кнопка была видна без прокрутки
        val small = list && crow.visibility == View.VISIBLE
        stage.layoutParams = stage.layoutParams.apply { height = dp(if (small) 140 else 230) }
        crow.layoutParams = crow.layoutParams.apply { width = dp(if (small) 135 else 200); height = width }
        stage.background?.alpha = if (small) 0 else 255
        scroll.post(::peek)
    }

    /** Не все догадаются, что экран прокручивается: пока внизу спрятана кнопка, говорим об этом. */
    private fun peek() {
        val hidden = scroll.getChildAt(0).height - scroll.height - scroll.scrollY
        more.visibility = if (hidden > dp(44)) View.VISIBLE else View.GONE
    }

    /** Между пунктами воздух, чтобы не слипались в стену. */
    private fun steps(b: String) = b.replace(Regex("\n(?=\\d\\. )")) { if (it.range.first > 0 && b[it.range.first - 1] == '\n') "\n" else "\n\n" }

    private fun add(name: CharSequence, main: Boolean, press: () -> Unit) {
        val since = Engine.now()
        // экран только что сменился под пальцем: это нажатие было не ему
        buttons.addView(button(look, name, main) { if (Engine.now() - since > 600) { Sounds.play(Snd.TAP); press() } }, full(10))
    }

    private fun pic(p: Pic) {
        demo?.let { stage.removeView(it) }
        demo = null
        val shade = p == Pic.SHADE_WIFI || p == Pic.SHADE_PLANE || p == Pic.SHADE_MOBILE
        crow.visibility = if (shade) View.GONE else View.VISIBLE
        if (shade) {
            demo = ShadeDemo(this, p, look)
            stage.addView(demo, FrameLayout.LayoutParams(MATCH_PARENT, dp(225), Gravity.CENTER))
            return
        }
        crow.show(
            when (p) {
                Pic.HELLO -> Scene.HELLO
                Pic.SEARCH -> Scene.SEARCH
                Pic.FIX -> Scene.FIX
                Pic.WAIT -> Scene.WAIT
                Pic.JOY -> Scene.JOY
                Pic.SAD -> Scene.SAD
                Pic.CALL -> Scene.CALL
                Pic.BOX -> Scene.BOX
                Pic.LIGHT -> Scene.LIGHT
                Pic.LAMP -> Scene.LAMP
                Pic.CABLE -> Scene.CABLE
                Pic.BILL -> Scene.BILL
                Pic.PLUG -> Scene.PLUG
                Pic.UNPLUG -> Scene.UNPLUG
                else -> Scene.ASK
            },
        )
    }

    /** Погладили ворона. Пока чинит, он не отвлекается. */
    private fun stroke() {
        val s = Engine.screen
        if (s !is Stage.Home && s !is Stage.Done) return
        Sounds.play(Snd.CROW)
        bubble.text = talk.next()
        bubble.visibility = View.VISIBLE
        crow.poke()
    }

    private fun time() {
        val s = Engine.screen as? Stage.Work
        (bar.parent as View).visibility = if (s == null) View.GONE else View.VISIBLE
        if (s == null) return
        val ms = s.until - Engine.now()
        bar.progress = (1000 - ms * 1000 / (s.until - s.at).coerceAtLeast(1)).toInt().coerceIn(30, 960)
        val sec = (ms + 999) / 1000
        rest.text = when {
            ms <= 1500 -> "Почти готово…"
            sec >= 60 -> "Подожди ещё ${count((sec + 20) / 60, "минуту", "минуты", "минут")}"
            else -> "Подожди ещё ${count(sec, "секунду", "секунды", "секунд")}"
        }
    }

    // ---------- наружу ----------

    private fun open(what: Open) {
        val panel = Build.VERSION.SDK_INT >= 29
        Engine.awaySince = Engine.now()
        go(
            when (what) {
                Open.CLOCK -> Intent(Settings.ACTION_DATE_SETTINGS)
                Open.AIRPLANE -> Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)
                Open.WIFI -> Intent(if (panel) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS)
                Open.WIFI_LIST -> Intent(Settings.ACTION_WIFI_SETTINGS)
                Open.VPN -> Intent(Settings.ACTION_VPN_SETTINGS)
                Open.DNS -> Intent(Settings.ACTION_WIRELESS_SETTINGS)
                Open.MOBILE -> Intent(if (panel) Settings.Panel.ACTION_INTERNET_CONNECTIVITY else Settings.ACTION_WIRELESS_SETTINGS)
                // обычный http-адрес: сеть сама подменит его своей страницей
                Open.PORTAL -> Intent(Intent.ACTION_VIEW, Uri.parse("http://connectivitycheck.gstatic.com/generate_204"))
            },
            Intent(Settings.ACTION_SETTINGS),
        )
    }

    /** Только готовит сообщение. Отправляет человек сам, поэтому лишних СМС не бывает. */
    private fun message(text: String) {
        val to = Engine.prefs.helperPhone
        if (go(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(to))).putExtra("sms_body", text), share(text))) Engine.note("Открыли готовое сообщение")
    }

    private fun share(text: String) =
        Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Кому отправить")

    /** Только набирает номер, вызов человек нажимает сам. */
    private fun dial(number: String) { go(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number)))) }

    private fun go(vararg tries: Intent): Boolean {
        for (i in tries) try { startActivity(i); return true } catch (_: Exception) { }
        Toast.makeText(this, "Телефон не смог это открыть", Toast.LENGTH_LONG).show()
        return false
    }

    private companion object {
        const val ASK_VPN = 7
        const val ONE = "Не открывается что-то одно"
    }
}
