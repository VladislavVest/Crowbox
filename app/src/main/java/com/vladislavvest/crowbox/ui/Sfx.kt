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
    private var caw = 0
    private var ding = 0
    private var ready = false

    fun init(ctx: Context) {
        val p = SoundPool.Builder()
            .setMaxStreams(3)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            ).build()
        p.setOnLoadCompleteListener { _, _, status -> ready = status == 0 }
        pop = p.load(ctx, R.raw.pop, 1)
        caw = p.load(ctx, R.raw.caw, 1)
        ding = p.load(ctx, R.raw.ding, 1)
        pool = p
    }

    fun pop() {
        if (!ready || !CrowApp.instance.prefs.sound) return
        val rate = 0.96f + (Math.random() * 0.08).toFloat() // чуть разный каждый раз
        val v = CrowApp.instance.prefs.soundVolume.coerceIn(0f, 1f)
        if (v <= 0.01f) return
        pool?.play(pop, v, v, 1, 0, rate)
    }

    private fun event(id: Int) {
        val prefs = CrowApp.instance.prefs
        if (!ready || !prefs.sound || !prefs.eventSounds) return
        // события чуть громче щелчков, но всё равно тихо
        val v = (prefs.soundVolume * 3f).coerceIn(0.08f, 0.6f)
        pool?.play(id, v, v, 1, 0, 1f)
    }

    /** «Карр» — ворон закончил разбор. */
    fun caw() = event(caw)

    /** «Дзынь» — отметил «Готово». */
    fun ding() = event(ding)
}
