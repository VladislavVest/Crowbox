package com.vladislavvest.crowbox.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.vladislavvest.crowbox.CrowApp
import com.vladislavvest.crowbox.R

/** Тихий «пузырик» на нажатия. Выключается в меню. */
object Sfx {
    private var pool: SoundPool? = null
    private var pop = 0
    private var ready = false

    fun init(ctx: Context) {
        val p = SoundPool.Builder()
            .setMaxStreams(3)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            ).build()
        p.setOnLoadCompleteListener { _, _, status -> ready = status == 0 }
        pop = p.load(ctx, R.raw.pop, 1)
        pool = p
    }

    fun pop() {
        if (!ready || !CrowApp.instance.prefs.sound) return
        val rate = 0.92f + (Math.random() * 0.16).toFloat() // чуть разный каждый раз
        pool?.play(pop, 0.35f, 0.35f, 1, 0, rate)
    }
}
