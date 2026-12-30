package com.vladislavvest.netcrow

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.SoundPool
import android.os.Handler
import android.os.Looper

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
        ctx = c.applicationContext
        if (pool != null) return
        pool = SoundPool.Builder().setMaxStreams(3).setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
        ).build().also { p -> Snd.entries.flatMap { it.ids }.forEach { loaded[it] = p.load(ctx, it, 1) }; wake = p.load(ctx, R.raw.s_wake, 1) }
    }

    val silent get() = ctx.getSystemService(AudioManager::class.java).ringerMode != AudioManager.RINGER_MODE_NORMAL

    /** Почему сейчас тишина, словами для экрана выбора звуков. null = звук должен быть слышен. */
    fun why(): String? {
        val a = ctx.getSystemService(AudioManager::class.java)
        return when {
            silent -> "Телефон в беззвучном режиме, поэтому я молчу. Включи звук, и я каркну."
            !Engine.prefs.sounds -> "Звуки выключены в настройках приложения, поэтому я молчу."
            a.getStreamVolume(AudioManager.STREAM_MUSIC) == 0 -> "Громкость музыки и видео на нуле, поэтому меня не слышно. Нажми «Каркни» и сразу кнопку громкости вверх."
            else -> null
        }
    }

    private var caw = 0
    private var told = false
    private var played = -10_000L
    private var wake: Int? = null
    private val ui = Handler(Looper.getMainLooper())

    fun play(s: Snd, variant: Int = if (s == Snd.CROW) (1..s.ids.size).filter { it != caw }.random().also { caw = it } else Engine.prefs.sound(s)) {
        if (pool == null || !Engine.prefs.sounds || silent) return
        last = s to variant
        val v = LOUD[Engine.prefs.loud].second
        // нажатия и карканье каждый раз чуть разные, чтобы не надоедали
        val rate = if (s == Snd.TAP || s == Snd.CROW) .96f + (Math.random() * .08).toFloat() else 1f
        // после тишины динамик просыпается не сразу и может проглотить короткий звук: сначала будим его неслышным шорохом
        val now = Engine.now()
        val asleep = now - played > 2_500
        played = now
        if (asleep) wake?.let { pool?.play(it, 1f, 1f, 1, 0, 1f) }
        if (asleep && s != Snd.TAP) ui.postDelayed({ sound(s, variant, v, rate) }, 180) else sound(s, variant, v, rate)
    }

    private fun sound(s: Snd, variant: Int, v: Float, rate: Float) {
        val res = s.ids[variant - 1]
        var id = loaded[res]?.let { pool?.play(it, v, v, 1, 0, rate) } ?: 0
        // не сыграл основной способ, пробуем обычный проигрыватель
        if (id == 0) try {
            MediaPlayer.create(ctx, res)?.apply { setVolume(v, v); setOnCompletionListener { it.release() }; start(); id = -1 }
        } catch (_: Exception) { }
        // раз за запуск пишем в журнал, почему могло быть не слышно
        if (s == Snd.CROW && !told) {
            told = true
            val a = ctx.getSystemService(AudioManager::class.java)
            Engine.note("Карканье: ${if (id == 0) "телефон не сыграл" else if (id < 0) "сыграно запасным способом" else "сыграно"}, громкость музыки ${a.getStreamVolume(AudioManager.STREAM_MUSIC)} из ${a.getStreamMaxVolume(AudioManager.STREAM_MUSIC)}")
        }
    }
}
