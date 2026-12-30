package com.vladislavvest.netcrow

import android.animation.ObjectAnimator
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
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Одна фраза и одна большая кнопка. Окно только показывает то, что решил Engine. */
class MainActivity : Activity() {
    private lateinit var look: Look
    private lateinit var shownTheme: Theme
    private lateinit var stage: FrameLayout
    private lateinit var crow: ImageView
    private lateinit var bubble: TextView
    private lateinit var title: TextView
    private lateinit var body: TextView
    private lateinit var bar: ProgressBar
    private lateinit var rest: TextView
    private lateinit var buttons: LinearLayout
    private lateinit var gear: ImageView
    private lateinit var scroll: ScrollView
    private var shown: Stage? = null
    private var soundAt = 0L
    internal var demo: ShadeDemo? = null
    private var moving: ObjectAnimator? = null
    private var plugging: Runnable? = null
    private var plugEnd: Runnable? = null
    private val talk by lazy { Talk.from(this) }

    private val ui = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            time()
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
        if (Engine.prefs.theme != shownTheme) build()
        shown = null
        Engine.dropStale()
        Engine.onChange = ::draw
        Engine.askSystem = {
            @Suppress("DEPRECATION")
            startActivityForResult(it, ASK_VPN)
        }
        draw()
        tick.run()
        // ответ из окна Android приходит раньше onResume; если его всё ещё нет, он потерялся
        if (Engine.consentPending) ui.postDelayed({ if (Engine.consentPending) Engine.consentAnswer(false) }, 1500)
    }

    override fun onPause() {
        ui.removeCallbacksAndMessages(null)
        Engine.onChange = null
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
            is Stage.Asking, is Stage.Done -> Engine.home()
            is Stage.Work -> moveTaskToBack(true)
            is Stage.Home -> @Suppress("DEPRECATION") super.onBackPressed()
        }
    }

    // ---------- вид ----------

    private fun build() {
        shownTheme = Engine.prefs.theme
        look = Look.of(this, shownTheme)
        shown = null
        demo = null
        crow = ImageView(this).apply {
            contentDescription = "Ворон"
            setOnClickListener { poke() }
        }
        stage = FrameLayout(this).apply {
            if (look.glow != 0) background = GradientDrawable().apply {
                gradientType = GradientDrawable.RADIAL_GRADIENT
                gradientRadius = dp(125).toFloat()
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
        val text = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            if (look.picture != 0) {
                background = rounded(look.card)
                setPadding(dp(14), dp(12), dp(14), dp(14))
            }
            addView(title)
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
            alpha = .6f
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
    }

    private fun draw() {
        val s = Engine.screen
        if (s === shown) return
        shown?.let { sound(it, s) }
        shown = s
        bubble.visibility = View.GONE
        buttons.removeAllViews()
        gear.visibility = if (s is Stage.Home) View.VISIBLE else View.INVISIBLE
        val busy = s is Stage.Work
        if (busy) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        when (s) {
            is Stage.Home -> home()
            is Stage.Work -> { pic(s.pic); say(s.title, s.body) }
            is Stage.Asking -> {
                pic(s.q.pic); say(s.q.title, s.q.body)
                s.q.open?.let { (name, what) -> add(name, true) { open(what) } }
                s.q.yes?.let { add(it, s.q.open == null) { Engine.answer(Act.YES) } }
                s.q.third?.let { add(it, false) { Engine.answer(Act.THIRD) } }
                s.q.no?.let { add(it, false) { Engine.answer(Act.NO) } }
            }
            is Stage.Done -> done(s.o)
        }
        time()
        scroll.scrollTo(0, 0)
    }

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

    private fun home() {
        pic(Pic.HELLO)
        val soon = Engine.payment.soon()
        if (soon != null) {
            say("Нет интернета?", "$soon платить за домашний интернет.")
            add("Починить", true) { Engine.repair() }
            add("Уже оплатили", false) { Engine.payment.paid(); PayReminder.schedule(this); shown = null; draw() }
        } else {
            say("Нет интернета?", "Нажми, и я всё проверю.")
            add("Починить", true) { Engine.repair() }
        }
        if (BuildConfig.TEST_BUILD) add("Послушать звуки", false) { startActivity(Intent(this, SoundsActivity::class.java)) }
    }

    private fun done(o: Outcome) {
        val p = Engine.prefs
        pic(if (o.ok) Pic.JOY else if (o.helper && p.helperPhone.isNotEmpty()) Pic.CALL else Pic.SAD)
        val contract = if (o.isp && p.contract.isNotEmpty()) "\n\nНомер договора: ${p.contract}" else ""
        val since = System.currentTimeMillis() - p.smsAt
        val told = since in 0 until HOUR
        val clock = SimpleDateFormat("HH:mm", Locale.ROOT).format(Date(p.smsAt))
        say(o.title, o.body + contract + if (told && (!o.ok || o.tell)) "\n\nСообщение уже готовили в $clock, подождём ответа." else "")

        if (o.ok) {
            add("Спасибо", true) { Engine.home() }
            // чтобы человек сам убедился; Яндекс открывается и без VPN
            add("Открыть Яндекс", false) { go(Intent(Intent.ACTION_VIEW, Uri.parse("https://ya.ru"))) }
            if (o.tell && !told) add("Сообщить помощнику", false) { message(o.sms) }
        }
        if (o.isp && p.ispPhone.isNotEmpty()) add("Позвонить провайдеру", !o.ok) { dial(p.ispPhone) }
        if (o.helper && o.sms.isNotEmpty()) {
            val who = p.helper.ifEmpty { "на помощь" }
            val main = !o.ok && buttons.childCount == 0
            if (o.ok) add("Всё равно не работает", false) { help(o, who) }
            else {
                if (!told) add("Позвать $who", main) { message(o.sms) }
                if (p.helperPhone.isNotEmpty()) add("Позвонить", main && told) { dial(p.helperPhone) }
            }
        }
        if (!o.ok) {
            add("Проверить ещё раз", false) { Engine.repair() }
            add("Закрыть", false) { Engine.home() }
        }
    }

    /** Интернет есть, но человек недоволен: просто даём позвать помощника. */
    private fun help(o: Outcome, who: String) {
        pic(Pic.CALL)
        say("Позовём помощь?", "Сайты у меня открываются, а что не так, лучше посмотреть вдвоём.")
        buttons.removeAllViews()
        add("Позвать $who", true) { message(o.sms) }
        if (Engine.prefs.helperPhone.isNotEmpty()) add("Позвонить", false) { dial(Engine.prefs.helperPhone) }
        add("Закрыть", false) { Engine.home() }
    }

    private fun say(t: String, b: String) { title.text = t; body.text = b }

    private fun add(name: String, main: Boolean, press: () -> Unit) {
        val since = Engine.now()
        // экран только что сменился под пальцем: это нажатие было не ему
        buttons.addView(button(look, name, main) { if (Engine.now() - since > 600) { Sounds.play(Snd.TAP); press() } }, full(10))
    }

    private fun pic(p: Pic) {
        demo?.let { stage.removeView(it) }
        demo = null
        moving?.cancel()
        moving = null
        plugging?.let(ui::removeCallbacks)
        plugEnd?.let(ui::removeCallbacks)
        crow.animate().cancel()
        crow.rotation = 0f; crow.translationY = 0f; crow.scaleX = 1f; crow.scaleY = 1f
        val shade = p == Pic.SHADE_WIFI || p == Pic.SHADE_PLANE || p == Pic.SHADE_MOBILE
        crow.visibility = if (shade) View.GONE else View.VISIBLE
        if (shade) {
            demo = ShadeDemo(this, p, look)
            stage.addView(demo, FrameLayout.LayoutParams(MATCH_PARENT, dp(225), Gravity.CENTER))
            return
        }
        crow.setImageResource(
            when (p) {
                Pic.HELLO -> R.drawable.crow_hello
                Pic.SEARCH -> R.drawable.crow_search
                Pic.FIX -> R.drawable.crow_fix
                Pic.WAIT -> R.drawable.crow_wait
                Pic.JOY -> R.drawable.crow_joy
                Pic.SAD -> R.drawable.crow_sad
                Pic.CALL -> R.drawable.crow_call
                Pic.BOX -> R.drawable.crow_box
                Pic.LIGHT -> R.drawable.crow_light
                Pic.LAMP -> R.drawable.crow_red
                Pic.CABLE -> R.drawable.crow_cable
                Pic.BILL -> R.drawable.crow_bill
                Pic.PLUG -> R.drawable.crow_unplug
                Pic.UNPLUG -> R.drawable.crow_plug
                else -> R.drawable.crow_ask
            },
        )
        crow.pivotX = dp(100).toFloat(); crow.pivotY = dp(200).toFloat()
        if (p == Pic.JOY) hop()
        if (p == Pic.PLUG || p == Pic.UNPLUG) plug(p == Pic.PLUG)
        // пока работает, тихонько покачивается: видно, что не завис
        if (p == Pic.SEARCH || p == Pic.FIX || p == Pic.WAIT && Engine.screen is Stage.Work) {
            moving = ObjectAnimator.ofFloat(crow, "rotation", -2.5f, 2.5f).apply {
                duration = 900
                repeatMode = ObjectAnimator.REVERSE
                repeatCount = ObjectAnimator.INFINITE
                start()
            }
        }
    }

    /** Вилка туда и обратно: конечное положение держится дольше, чтобы было ясно, чего просят. */
    private fun plug(inserted: Boolean) {
        crow.setImageResource(if (inserted) R.drawable.crow_plug else R.drawable.crow_unplug)
        val end = Runnable { crow.setImageResource(if (inserted) R.drawable.crow_unplug else R.drawable.crow_plug); ui.postDelayed(plugging!!, 900) }
        plugging = Runnable { plug(inserted) }
        ui.postDelayed(end.also { plugEnd = it }, 1900)
    }

    private fun hop() {
        crow.animate().translationY(-dp(26).toFloat()).scaleY(1.05f).setDuration(170).withEndAction {
            crow.animate().translationY(0f).scaleY(1f).setDuration(320).setInterpolator(OvershootInterpolator(3f)).start()
        }.start()
    }

    /** Погладили ворона. Пока чинит, он не отвлекается. */
    private fun poke() {
        val s = Engine.screen
        if (s !is Stage.Home && s !is Stage.Done) return
        Sounds.play(Snd.CROW)
        bubble.text = talk.next()
        bubble.visibility = View.VISIBLE
        val side = if (Math.random() < .5) -9f else 9f
        crow.animate().rotation(side).translationY(-dp(18).toFloat()).setDuration(160).withEndAction {
            crow.animate().rotation(0f).translationY(0f).setDuration(380).setInterpolator(OvershootInterpolator(3f)).start()
        }.start()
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
            sec >= 60 -> "Осталось примерно ${sec / 60}:${"%02d".format(Locale.ROOT, sec % 60)}"
            else -> "Осталось примерно $sec с"
        }
    }

    // ---------- наружу ----------

    private fun open(what: Open) {
        val panel = Build.VERSION.SDK_INT >= 29
        go(
            when (what) {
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
        if (go(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(to))).putExtra("sms_body", text), share(text))) {
            Engine.prefs.smsAt = System.currentTimeMillis()
            Engine.note("Открыли готовое сообщение")
        }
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
        const val HOUR = 3_600_000L
    }
}
