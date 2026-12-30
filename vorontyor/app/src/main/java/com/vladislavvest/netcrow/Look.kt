package com.vladislavvest.netcrow

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Краски темы. picture = рисованный фон, тогда текст лежит на полупрозрачной подложке. */
class Look(val dark: Boolean, val back: Int, val picture: Int, val ink: Int, val card: Int, val quiet: Int, val glow: Int) {
    val main = 0xFFB84E08.toInt()

    companion object {
        fun of(c: Context, t: Theme): Look = when (t) {
            Theme.AUTO -> of(
                c,
                if (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES) Theme.NIGHT else Theme.DAY,
            )
            Theme.DAY -> Look(false, 0xFFF1E4CC.toInt(), 0, 0xFF33261B.toInt(), 0xFFFBF3E3.toInt(), 0xFFDFCDAB.toInt(), 0)
            Theme.NIGHT -> Look(true, 0xFF231C17.toInt(), 0, 0xFFF3E4CC.toInt(), 0xFF33291F.toInt(), 0xFF4A3B2D.toInt(), 0xFF8A5A2B.toInt())
            Theme.WINTER -> Look(false, 0xFFE9B79A.toInt(), R.drawable.bg_winter, 0xFF33261B.toInt(), 0xE6FFF4E6.toInt(), 0xF2EBCFAF.toInt(), 0)
            Theme.FOREST -> Look(true, 0xFF24362F.toInt(), R.drawable.bg_forest, 0xFFFBEBD0.toInt(), 0xD9231A12.toInt(), 0xF24D3A26.toInt(), 0xFFB9803F.toInt())
        }
    }
}

fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()

fun Context.label(look: Look, size: Float, bold: Boolean = false) = TextView(this).apply {
    textSize = size
    setTextColor(look.ink)
    gravity = Gravity.CENTER
    if (bold) typeface = Typeface.DEFAULT_BOLD
}

fun Context.rounded(color: Int, radius: Int = 22) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }

fun Context.button(look: Look, text: String, main: Boolean, press: () -> Unit) = Button(this).apply {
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

/** Фон темы на весь экран и прокрутка поверх. */
fun Activity.page(look: Look, content: View): ScrollView {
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
            if (look.picture != 0) addView(
                ImageView(context).apply { setImageResource(look.picture); scaleType = ImageView.ScaleType.CENTER_CROP },
                MATCH_PARENT, MATCH_PARENT,
            )
            if (look.picture != 0) addView(Drift(context, snow = look.picture == R.drawable.bg_winter), MATCH_PARENT, MATCH_PARENT)
            addView(scroll, MATCH_PARENT, MATCH_PARENT)
        },
    )
    return scroll
}
