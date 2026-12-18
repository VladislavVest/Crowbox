package com.vladislavvest.crowbox

import android.app.Application
import com.vladislavvest.crowbox.ai.AiRefiner
import com.vladislavvest.crowbox.ai.ModelManager
import com.vladislavvest.crowbox.data.AppDb
import com.vladislavvest.crowbox.data.Cat
import com.vladislavvest.crowbox.data.Category
import com.vladislavvest.crowbox.data.Prefs
import com.vladislavvest.crowbox.scan.Scanner
import com.vladislavvest.crowbox.ui.Sfx
import com.vladislavvest.crowbox.update.Updater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import java.io.File

class CrowApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val db by lazy { AppDb.create(this) }
    val prefs by lazy { Prefs(this) }
    val models by lazy { ModelManager(this, scope) }
    val scanner by lazy { Scanner(this) }
    val updater by lazy { Updater(this, scope) }
    val refiner by lazy { AiRefiner(this) }

    /** Все категории (встроенные + свои), всегда свежие. */
    val categories: StateFlow<List<Cat>> by lazy {
        db.cards().categories().stateIn(scope, SharingStarted.Eagerly, Category.entries.map(Cat::from))
    }

    fun catOf(key: String?): Cat = categories.value.firstOrNull { it.key == key } ?: Cat.OTHER

    val wallpaperFile: File get() = File(filesDir, "wallpaper.img")
    val wallpaper = MutableStateFlow(0L)

    override fun onCreate() {
        super.onCreate()
        instance = this
        wallpaper.value = if (wallpaperFile.exists()) prefs.wallpaperStamp else 0L
        Sfx.init(this)
        // Прошлый запуск ИИ уронил приложение (не хватило памяти) — выключаем ИИ, будут правила
        if (prefs.aiLoading) {
            prefs.aiLoading = false
            prefs.aiCrashed = true
            prefs.useAi = false
        }
    }

    companion object {
        lateinit var instance: CrowApp
            private set

        /** Ссылка на «Поддержать автора». Пусто — кнопка покажет «скоро». */
        const val SUPPORT_URL = "https://boosty.to/vestimo/donate"
        const val TELEGRAM_URL = "https://t.me/vestimo13"
    }
}
