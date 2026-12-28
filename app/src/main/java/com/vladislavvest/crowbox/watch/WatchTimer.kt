package com.vladislavvest.crowbox.watch

/** За чем ворон умеет следить. */
enum class Watched(val key: String, val ru: String, val en: String, val packages: Set<String>) {
    TIKTOK("tt", "ТикТок", "TikTok", setOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "com.zhiliaoapp.musically.go", "com.tiktok.lite.go")),
    YOUTUBE("yt", "Ютуб", "YouTube", setOf("com.google.android.youtube", "app.revanced.android.youtube", "app.rvx.android.youtube", "com.vanced.android.youtube")),
    INSTAGRAM("ig", "Инста", "Instagram", setOf("com.instagram.android", "com.instagram.lite"));

    companion object {
        fun of(pkg: String?): Watched? = pkg?.let { p -> entries.firstOrNull { p in it.packages } }
    }
}

/** Какое окно сейчас на экране: собираем из событий телефона «открылось» и «закрылось». */
data class Front(val pkg: String? = null, val cls: String? = null) {
    fun opened(p: String, c: String?) = Front(p, c)

    /** Закрылось именно то окно, что было на экране (а не прошлое того же приложения). */
    fun closed(p: String, c: String?) = if (p == pkg && c == cls) Front() else this
}

/**
 * Счётчик одного «засиделся»: время в ТикТоке, Ютубе и Инсте складывается вместе,
 * а после [BREAK_MS] перерыва начинается заново.
 */
class WatchTimer(var limitMs: Long) {
    var sessionMs = 0L; private set
    var visits = 0; private set
    private var lastSeen = 0L
    private var nextAt = limitMs
    private var promised = false

    data class Croak(val minutes: Int, val visit: Int, val promised: Boolean)

    /** [dt] — сколько прошло с прошлой проверки, [watching] — на экране одно из приложений. */
    fun tick(now: Long, dt: Long, watching: Boolean): Croak? {
        if (!watching) return null
        if (lastSeen != 0L && now - lastSeen > BREAK_MS) reset()
        lastSeen = now
        sessionMs += dt
        if (sessionMs < nextAt) return null
        nextAt = sessionMs + limitMs
        val c = Croak((sessionMs / 60_000L).toInt().coerceAtLeast(1), ++visits, promised)
        promised = false
        return c
    }

    fun snooze(ms: Long) { nextAt = sessionMs + ms }

    /** «Ладно, ухожу»: вернулся раньше перерыва — ворон прилетит уже через минуту и припомнит. */
    fun promise() { promised = true; nextAt = sessionMs + 60_000L }

    fun setLimit(ms: Long) {
        if (ms == limitMs) return
        limitMs = ms
        nextAt = sessionMs + ms
    }

    private fun reset() { sessionMs = 0; visits = 0; promised = false; nextAt = limitMs }

    companion object { const val BREAK_MS = 5 * 60_000L }
}
