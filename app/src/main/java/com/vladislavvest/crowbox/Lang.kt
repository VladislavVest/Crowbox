package com.vladislavvest.crowbox

import androidx.compose.runtime.mutableStateOf
import java.util.Locale

/**
 * Язык интерфейса: русский или английский. По умолчанию — как в телефоне
 * (русский для ru/uk/be/kk, иначе английский). Выбор в настройках.
 */
object L {
    private val state = mutableStateOf("ru")

    /** То же для кода вне экранов (список папок). */
    val flow = kotlinx.coroutines.flow.MutableStateFlow("ru")

    /** Сейчас английский? Чтение внутри Compose подписывает экран на смену языка. */
    val en: Boolean get() = state.value == "en"
    val code: String get() = state.value
    val locale: Locale get() = if (en) Locale.ENGLISH else Locale("ru")

    fun systemDefault(): String =
        if (Locale.getDefault().language in setOf("ru", "uk", "be", "kk")) "ru" else "en"

    /** pref: "system", "ru" или "en". */
    fun apply(pref: String) {
        state.value = when (pref) { "ru", "en" -> pref; else -> systemDefault() }
        flow.value = state.value
    }
}

/** Строка на языке интерфейса. */
fun tr(ru: String, en: String): String = if (L.en) en else ru
