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
    private var click = 0
    private var ready = false
    private val thunder = IntArray(3)
    private var lastThunder = -1
    private var paper = 0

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
        click = p.load(ctx, R.raw.click, 1)
        paper = p.load(ctx, R.raw.paper, 1)
        thunder[0] = p.load(ctx, R.raw.thunder1, 1)
        thunder[1] = p.load(ctx, R.raw.thunder2, 1)
        thunder[2] = p.load(ctx, R.raw.thunder3, 1)
        pool = p
    }

    private var introPlayer: android.media.MediaPlayer? = null

    /** Звук заставки: слушается настроек звука Crowbox, не громче, чем в Pumpky. */
    fun intro() {
        val prefs = CrowApp.instance.prefs
        if (!prefs.sound) return
        val v = (prefs.soundVolume * 6f).coerceIn(0.1f, 0.7f)
        stopIntro()
        introPlayer = runCatching { android.media.MediaPlayer.create(CrowApp.instance, com.vladislavvest.crowbox.R.raw.intro) }.getOrNull()?.apply { setVolume(v, v); start() }
    }

    /** Заставка кончается раньше звука: он затихает вместе с картинкой, [k] от 1 до 0. */
    fun fadeIntro(k: Float) {
        val v = (CrowApp.instance.prefs.soundVolume * 6f).coerceIn(0.1f, 0.7f) * k
        introPlayer?.let { runCatching { it.setVolume(v, v) } }
    }

    fun stopIntro() {
        introPlayer?.let { runCatching { it.release() } }
        introPlayer = null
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

    /** Тихий мягкий «клик»: перетаскивание папок. */
    fun click() {
        if (!ready || !CrowApp.instance.prefs.sound) return
        val v = (CrowApp.instance.prefs.soundVolume * 2f).coerceIn(0.03f, 0.4f)
        pool?.play(click, v, v, 1, 0, 0.95f + (Math.random() * 0.1).toFloat())
    }

    /** «Кар» на нажатие ворона: каждый раз чуть другой тон. */
    fun cawTap() {
        val prefs = CrowApp.instance.prefs
        if (!ready || !prefs.sound) return
        val v = (prefs.soundVolume * 3f).coerceIn(0.08f, 0.6f)
        pool?.play(caw, v, v, 1, 0, 0.82f + (Math.random() * 0.36).toFloat())
    }

    /** Прилетел поверх чужого приложения: громче обычного, там играет видео. */
    fun cawOver() {
        val prefs = CrowApp.instance.prefs
        if (!ready || !prefs.sound) return
        val v = (prefs.soundVolume * 6f).coerceIn(0.2f, 0.6f)
        pool?.play(caw, v, v, 1, 0, 0.9f + (Math.random() * 0.2).toFloat())
    }

    /** Тихий далёкий гром (нажали на луну): три записи по очереди в случайном порядке, без повтора подряд. */
    fun thunder() {
        val prefs = CrowApp.instance.prefs
        if (!ready || !prefs.sound) return
        val v = (prefs.soundVolume * 2.5f).coerceIn(0.05f, 0.45f)
        var i = (Math.random() * 3).toInt().coerceIn(0, 2)
        if (i == lastThunder) i = (i + 1 + (Math.random() * 2).toInt()) % 3
        lastThunder = i
        pool?.play(thunder[i], v, v, 1, 0, 0.94f + (Math.random() * 0.1).toFloat())
    }

    /** Довольное тихое «кар» (отметили «Готово»): выше и тише обычного. */
    fun cheer() {
        val prefs = CrowApp.instance.prefs
        if (!ready || !prefs.sound || !prefs.eventSounds) return
        val v = (prefs.soundVolume * 1.6f).coerceIn(0.04f, 0.3f)
        pool?.play(caw, v, v, 1, 0, 1.18f + (Math.random() * 0.1).toFloat())
    }

    /** Тихий шорох бумаги: карточку удалили. */
    fun paper() {
        val prefs = CrowApp.instance.prefs
        if (!ready || !prefs.sound) return
        val v = (prefs.soundVolume * 2.5f).coerceIn(0.05f, 0.5f)
        pool?.play(paper, v, v, 1, 0, 0.95f + (Math.random() * 0.1).toFloat())
    }

    /** «Карр» — ворон закончил разбор. */
    fun caw() {
        // идёт звонок или голосовой чат: собеседник услышал бы «кар» посреди разговора
        val am = CrowApp.instance.getSystemService(android.media.AudioManager::class.java)
        if (am != null && am.mode != android.media.AudioManager.MODE_NORMAL) return
        event(caw)
    }

    /** «Дзынь» — отметил «Готово». */
    fun ding() = event(ding)
}
