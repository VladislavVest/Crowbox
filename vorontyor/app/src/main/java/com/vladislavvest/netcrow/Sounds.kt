package com.vladislavvest.netcrow

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool

/** На каждое событие, кроме карканья, три варианта на выбор, номер хранится в настройках. */
enum class Snd(val title: String, val ids: List<Int>) {
    TAP("Нажатие кнопки", listOf(R.raw.s_tap_1, R.raw.s_tap_2, R.raw.s_tap_3)),
    START("Начал проверку", listOf(R.raw.s_start_1, R.raw.s_start_2, R.raw.s_start_3)),
    STEP("Шаг пройден", listOf(R.raw.s_step_1, R.raw.s_step_2, R.raw.s_step_3)),
    FIXED("Починил", listOf(R.raw.s_fixed_1, R.raw.s_fixed_2, R.raw.s_fixed_3)),
    FAIL("Сам не смог", listOf(R.raw.s_fail_1, R.raw.s_fail_2, R.raw.s_fail_3)),
    ASK("Вопрос человеку", listOf(R.raw.s_ask_1, R.raw.s_ask_2, R.raw.s_ask_3)),
    /** Тут выбирать нечего: каждый раз каркает по-другому. */
    CROW("Нажали на ворона", listOf(R.raw.s_crow_1, R.raw.s_crow_2, R.raw.s_crow_3, R.raw.s_crow_4, R.raw.s_crow_5, R.raw.s_crow_6, R.raw.s_crow_7, R.raw.s_crow_8)),
}

/** Тихие короткие звуки. В беззвучном режиме телефона молчат. */
@SuppressLint("StaticFieldLeak") // хранит только applicationContext
object Sounds {
    val LOUD = listOf("Тише" to .35f, "Обычно" to .6f, "Громче" to 1f)
    private lateinit var ctx: Context
    private var pool: SoundPool? = null
    private val loaded = HashMap<Int, Int>()
    /** Что прозвучало последним, для тестов. */
    var last: Pair<Snd, Int>? = null

    fun init(c: Context) {
        if (pool != null) return
        ctx = c.applicationContext
        pool = SoundPool.Builder().setMaxStreams(3).setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
        ).build().also { p -> Snd.entries.flatMap { it.ids }.forEach { loaded[it] = p.load(ctx, it, 1) } }
    }

    val silent get() = ctx.getSystemService(AudioManager::class.java).ringerMode != AudioManager.RINGER_MODE_NORMAL

    private var caw = 0

    fun play(s: Snd, variant: Int = if (s == Snd.CROW) (1..s.ids.size).filter { it != caw }.random().also { caw = it } else Engine.prefs.sound(s)) {
        if (pool == null || !Engine.prefs.sounds || silent) return
        last = s to variant
        val v = LOUD[Engine.prefs.loud].second
        // нажатия и карканье каждый раз чуть разные, чтобы не надоедали
        val rate = if (s == Snd.TAP || s == Snd.CROW) .96f + (Math.random() * .08).toFloat() else 1f
        loaded[s.ids[variant - 1]]?.let { pool?.play(it, v, v, 1, 0, rate) }
    }
}
