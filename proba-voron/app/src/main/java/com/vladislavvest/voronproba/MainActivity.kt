package com.vladislavvest.voronproba

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Окно только показывает то, что решил Crow, и передаёт ему нажатия. */
class MainActivity : Activity() {
    private lateinit var crow: ImageView
    private lateinit var title: TextView
    private lateinit var body: TextView
    private lateinit var bar: ProgressBar
    private lateinit var timeLeft: TextView
    private lateinit var buttons: LinearLayout
    private lateinit var panel: TextView
    private lateinit var panelHead: TextView
    private lateinit var box: LinearLayout
    private lateinit var scroll: ScrollView
    private var shown: Screen? = null

    private val ui = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            Crow.refresh()
            ui.postDelayed(this, 1000)
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        Crow.start(this)
        build()
        draw()
    }

    override fun onResume() {
        super.onResume()
        Crow.onChange = ::draw
        tick.run()
        // ответ из окна Android приходит раньше onResume; если его всё ещё нет, он потерялся
        if (Crow.asking) ui.postDelayed({ Crow.noAnswer() }, 1500)
    }

    override fun onPause() {
        ui.removeCallbacksAndMessages(null)
        Crow.onChange = null
        super.onPause()
    }

    @Suppress("DEPRECATION")
    fun askSystem(ask: Intent) = startActivityForResult(ask, ASK_VPN)

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        if (request == ASK_VPN) Crow.answered(result == RESULT_OK)
    }

    fun copyReport() {
        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager)
            .setPrimaryClip(ClipData.newPlainText("Проба ворона", Crow.report()))
        Toast.makeText(this, "Отчёт скопирован, вставь его в чат", Toast.LENGTH_LONG).show()
    }

    private fun draw() {
        val s = Crow.screen
        if (s != shown) {
            shown = s
            crow.setImageResource(POSES.getValue(s.pose))
            title.text = s.title
            body.text = s.body
            buttons.removeAllViews()
            s.acts.forEachIndexed { i, (name, act) ->
                val main = i == 0 && act != Act.SKIP
                // экран только что сменился под пальцем: это нажатие было не ему
                buttons.addView(button(name, main) { if (Crow.now() - s.since > 700) Crow.press(act, this) }, full(10))
            }
            buttons.visibility = if (s.acts.isEmpty()) View.GONE else View.VISIBLE
            scroll.scrollTo(0, 0)
            if (s.work) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        val timed = s.work && s.until > 0
        bar.visibility = if (timed) View.VISIBLE else View.GONE
        timeLeft.visibility = bar.visibility
        if (timed) {
            val rest = s.until - Crow.now()
            bar.progress = (1000 - rest * 1000 / (s.until - s.since).coerceAtLeast(1)).toInt().coerceIn(30, 960)
            timeLeft.text = if (rest > 1500) "Осталось примерно ${(rest + 999) / 1000} с" else "Почти готово…"
        }
        val (head, text) = Crow.panel()
        panelHead.text = head
        panel.text = text
        box.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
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
        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000
            progressTintList = ColorStateList.valueOf(ORANGE)
            progressBackgroundTintList = ColorStateList.valueOf(0xFFB9A27A.toInt())
        }
        timeLeft = label(20f, true)
        buttons = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        panel = label(18f).apply {
            gravity = Gravity.START
            setLineSpacing(dp(4).toFloat(), 1f)
        }
        panelHead = label(18f, true).apply { gravity = Gravity.START }
        box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(0xFFFBF3E3.toInt()); cornerRadius = dp(20).toFloat() }
            setPadding(dp(18), dp(14), dp(18), dp(14))
            addView(panelHead)
            addView(panel)
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(12), dp(20), dp(24))
            addView(crow, LinearLayout.LayoutParams(dp(190), dp(190)))
            addView(title, full(8))
            addView(body, full(8))
            addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, dp(24)).apply { topMargin = dp(14) })
            addView(timeLeft, full(4))
            addView(buttons, full(8))
            addView(box, full(20))
        }
        scroll = ScrollView(this).apply {
            setBackgroundResource(R.color.fon)
            isFillViewport = true
            fitsSystemWindows = true
            addView(col, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        setContentView(scroll)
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
            GradientDrawable().apply { setColor(if (main) ORANGE else 0xFFDFCDAB.toInt()); cornerRadius = dp(22).toFloat() }, null,
        )
        setOnClickListener { press() }
    }

    private companion object {
        const val ASK_VPN = 7
        val INK = 0xFF33261B.toInt()
        val ORANGE = 0xFFB84E08.toInt()
        val POSES = mapOf(
            "hello" to R.drawable.crow_hello, "search" to R.drawable.crow_search, "wait" to R.drawable.crow_wait,
            "joy" to R.drawable.crow_joy, "sad" to R.drawable.crow_sad, "ask" to R.drawable.crow_ask,
        )
    }
}
