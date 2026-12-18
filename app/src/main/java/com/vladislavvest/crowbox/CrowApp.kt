package com.vladislavvest.crowbox

import android.app.Application
import com.vladislavvest.crowbox.ai.ModelManager
import com.vladislavvest.crowbox.data.AppDb
import com.vladislavvest.crowbox.data.Prefs
import com.vladislavvest.crowbox.scan.Scanner
import com.vladislavvest.crowbox.update.Updater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class CrowApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val db by lazy { AppDb.create(this) }
    val prefs by lazy { Prefs(this) }
    val models by lazy { ModelManager(this, scope) }
    val scanner by lazy { Scanner(this) }
    val updater by lazy { Updater(this, scope) }

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    companion object {
        lateinit var instance: CrowApp
            private set

        /** Ссылка на «Поддержать автора». Пусто — кнопка покажет «скоро». */
        const val SUPPORT_URL = ""
        const val TELEGRAM_URL = "https://t.me/vestimo13"
    }
}
