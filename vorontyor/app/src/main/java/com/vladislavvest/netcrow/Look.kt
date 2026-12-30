package com.vladislavvest.netcrow

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.media.AudioManager
import android.util.TypedValue
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Краски темы. picture = рисованный фон, тогда текст лежит на полупрозрачной подложке. */
class Look(val dark: Boolean, val back: Int, val picture: Int, val ink: Int, val card: Int, val quiet: Int, val glow: Int, val air: Air? = null) {
    val main = 0xFFB84E08.toInt()

    companion object {
        fun of(c: Context, t: Theme): Look = when (t) {
            Theme.AUTO -> of(
                c,
                if (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES) Theme.NIGHT else Theme.DAY,
            )
            Theme.DAY -> Look(false, 0xFFF1E4CC.toInt(), 0, 0xFF33261B.toInt(), 0xFFFBF3E3.toInt(), 0xFFDFCDAB.toInt(), 0)
            Theme.NIGHT -> Look(true, 0xFF231C17.toInt(), 0, 0xFFF3E4CC.toInt(), 0xFF33291F.toInt(), 0xFF4A3B2D.toInt(), 0xFF8A5A2B.toInt())
            Theme.WINTER -> Look(false, 0xFFE9B79A.toInt(), R.drawable.bg_winter, 0xFF33261B.toInt(), 0xE6FFF4E6.toInt(), 0xF2EBCFAF.toInt(), 0, Air.WINTER)
            Theme.SPRING -> Look(false, 0xFFDDB9A6.toInt(), R.drawable.bg_spring, 0xFF33261B.toInt(), 0xEBFFF6E6.toInt(), 0xF5F0D5AE.toInt(), 0, Air.SPRING)
            Theme.SUMMER -> Look(false, 0xFFE0AC97.toInt(), R.drawable.bg_summer, 0xFF33261B.toInt(), 0xEBFFF6E6.toInt(), 0xF5F0D5AE.toInt(), 0, Air.SUMMER)
            Theme.FOREST -> Look(true, 0xFF24362F.toInt(), R.drawable.bg_forest, 0xFFFBEBD0.toInt(), 0xD9231A12.toInt(), 0xF24D3A26.toInt(), 0xFFB9803F.toInt(), Air.FOREST)
        }
    }
}

/** Крупный шрифт на узком экране рвёт слова посередине. Тогда чуть уменьшаем, чтобы самое длинное слово влезло в строку. */
private fun TextView.fitWords(spec: Int, base: Float): Float {
    if (View.MeasureSpec.getMode(spec) == View.MeasureSpec.UNSPECIFIED || base <= 0) return paint.textSize
    val was = paint.textSize
    paint.textSize = base
    val room = View.MeasureSpec.getSize(spec) - totalPaddingLeft - totalPaddingRight - 2
    val word = text.split(' ', '\n').maxOf { paint.measureText(it) }
    paint.textSize = was
    return if (room > 0 && word > room) base * room / word else base
}

@SuppressLint("AppCompatCustomView")
private class WordText(c: Context) : TextView(c) {
    private var base = 0f
    override fun setTextSize(unit: Int, size: Float) { super.setTextSize(unit, size); base = paint.textSize }
    override fun onTextChanged(t: CharSequence?, a: Int, b: Int, n: Int) { super.onTextChanged(t, a, b, n); requestLayout() }
    override fun onMeasure(w: Int, h: Int) {
        fitWords(w, base).let { if (it != paint.textSize) super.setTextSize(TypedValue.COMPLEX_UNIT_PX, it) }
        super.onMeasure(w, h)
    }
}

@SuppressLint("AppCompatCustomView")
private class WordButton(c: Context) : Button(c) {
    private var base = 0f
    override fun setTextSize(unit: Int, size: Float) { super.setTextSize(unit, size); base = paint.textSize }
    override fun onTextChanged(t: CharSequence?, a: Int, b: Int, n: Int) { super.onTextChanged(t, a, b, n); requestLayout() }
    override fun onMeasure(w: Int, h: Int) {
        fitWords(w, base).let { if (it != paint.textSize) super.setTextSize(TypedValue.COMPLEX_UNIT_PX, it) }
        super.onMeasure(w, h)
    }
}

fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()

fun Context.label(look: Look, size: Float, bold: Boolean = false): TextView = WordText(this).apply {
    textSize = size
    setTextColor(look.ink)
    gravity = Gravity.CENTER
    if (bold) typeface = Typeface.DEFAULT_BOLD
}

fun Context.rounded(color: Int, radius: Int = 22) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }

fun Context.button(look: Look, text: CharSequence, main: Boolean, press: () -> Unit): Button = WordButton(this).apply {
    this.text = text
    isAllCaps = false
    textSize = if (main) 24f else 20f
    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    setTextColor(if (main) Color.WHITE else look.ink)
    minHeight = dp(if (main) 72 else 60)
    setPadding(dp(12), dp(8), dp(12), dp(8))
    stateListAnimator = null
    background = RippleDrawable(ColorStateList.valueOf(0x33000000), rounded(if (main) look.main else look.quiet), null)
    setOnClickListener { press() }
}

fun Context.full(top: Int) = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(top) }

/** Нажатие мимо кнопок и подложек достаётся фону. Прокрутке не мешает: сами касания не забираем. */
@SuppressLint("ClickableViewAccessibility") // украшение, ничего важного за ним нет
private fun touchBack(scroll: ScrollView, drift: Drift) {
    fun covered(v: View, x: Float, y: Float): Boolean {
        if (v.visibility != View.VISIBLE || x < 0 || y < 0 || x >= v.width || y >= v.height) return false
        if (v.isClickable || v.background is GradientDrawable && (v.background as GradientDrawable).gradientType != GradientDrawable.RADIAL_GRADIENT) return true
        return v is ViewGroup && (0 until v.childCount).any { i -> v.getChildAt(i).let { covered(it, x - it.left, y - it.top) } }
    }
    val taps = GestureDetector(scroll.context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            val inside = scroll.getChildAt(0)
            if (!covered(inside, e.x, e.y + scroll.scrollY) && drift.tap(e.x, e.y)) Sounds.play(Snd.TAP)
            return false
        }
    })
    scroll.setOnTouchListener { _, e -> taps.onTouchEvent(e); false }
}

/** Фон темы на весь экран и прокрутка поверх. */
fun Activity.page(look: Look, content: View): ScrollView {
    // кнопки громкости сразу крутят наш звук, а не звонок
    volumeControlStream = AudioManager.STREAM_MUSIC
    window.statusBarColor = look.back
    window.navigationBarColor = look.back
    var flags = 0
    if (!look.dark) flags = flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
    @Suppress("DEPRECATION")
    window.decorView.systemUiVisibility = flags
    val scroll = ScrollView(this).apply {
        isFillViewport = true
        addView(content, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }
    setContentView(
        FrameLayout(this).apply {
            setBackgroundColor(look.back)
            if (look.air != null) {
                val back = ImageView(context).apply { setImageResource(look.picture); scaleType = ImageView.ScaleType.CENTER_CROP }
                val drift = Drift(context, look.air, back)
                addView(back, MATCH_PARENT, MATCH_PARENT)
                addView(drift, MATCH_PARENT, MATCH_PARENT)
                touchBack(scroll, drift)
            }
            addView(scroll, MATCH_PARENT, MATCH_PARENT)
        },
    )
    return scroll
}

/** «1 минуту», «2 минуты», «5 минут». */
fun count(n: Long, one: String, few: String, many: String) = "$n " + when {
    n % 100 in 11..14 -> many
    n % 10 == 1L -> one
    n % 10 in 2..4 -> few
    else -> many
}
