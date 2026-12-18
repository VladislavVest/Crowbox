package com.vladislavvest.crowbox.ai

import android.app.ActivityManager
import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import com.vladislavvest.crowbox.CrowApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File

/** Скачивание и хранение модели ИИ (один раз, потом всё работает без интернета). */
class ModelManager(private val ctx: Context, private val scope: CoroutineScope) {

    sealed interface State {
        data object Missing : State
        data class Downloading(val percent: Int, val doneMb: Long, val totalMb: Long) : State
        data object Ready : State
        data class Failed(val message: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Missing)
    val state: StateFlow<State> = _state
    private var watcher: Job? = null

    val modelFile: File
        get() = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "models/$FILE_NAME")

    val isReady: Boolean get() = modelFile.exists() && modelFile.length() > MIN_SIZE

    /** Сколько оперативной памяти в телефоне, ГБ. */
    val ramGb: Double
        get() {
            val am = ctx.getSystemService(ActivityManager::class.java)
            val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
            return mi.totalMem / 1024.0 / 1024.0 / 1024.0
        }

    init {
        refresh()
    }

    fun refresh() {
        val prefs = CrowApp.instance.prefs
        when {
            isReady -> _state.value = State.Ready
            prefs.modelDownloadId >= 0 -> watch(prefs.modelDownloadId)
            else -> _state.value = State.Missing
        }
    }

    fun download() {
        if (isReady) return
        val dm = ctx.getSystemService(DownloadManager::class.java)
        modelFile.parentFile?.mkdirs()
        modelFile.delete()
        val req = DownloadManager.Request(Uri.parse(URL))
            .setTitle("Crowbox: ИИ для разбора скринов")
            .setDescription("Скачивается один раз, около 2,6 ГБ")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            .setDestinationUri(Uri.fromFile(modelFile))
            .setAllowedOverMetered(true)
        val id = dm.enqueue(req)
        CrowApp.instance.prefs.modelDownloadId = id
        watch(id)
    }

    fun cancelOrDelete() {
        val prefs = CrowApp.instance.prefs
        if (prefs.modelDownloadId >= 0) {
            ctx.getSystemService(DownloadManager::class.java).remove(prefs.modelDownloadId)
            prefs.modelDownloadId = -1
        }
        watcher?.cancel()
        modelFile.delete()
        _state.value = State.Missing
    }

    private fun watch(id: Long) {
        watcher?.cancel()
        watcher = scope.launch {
            val dm = ctx.getSystemService(DownloadManager::class.java)
            while (true) {
                val cursor = dm.query(DownloadManager.Query().setFilterById(id))
                if (cursor == null || !cursor.moveToFirst()) {
                    cursor?.close()
                    CrowApp.instance.prefs.modelDownloadId = -1
                    _state.value = if (isReady) State.Ready else State.Missing
                    return@launch
                }
                val status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                val done = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                var total = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                val reason = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
                cursor.close()
                if (total <= 0) total = APPROX_SIZE
                when (status) {
                    DownloadManager.STATUS_SUCCESSFUL -> {
                        CrowApp.instance.prefs.modelDownloadId = -1
                        _state.value = if (isReady) State.Ready else State.Failed("Файл модели повреждён, попробуй ещё раз")
                        return@launch
                    }
                    DownloadManager.STATUS_FAILED -> {
                        CrowApp.instance.prefs.modelDownloadId = -1
                        dm.remove(id)
                        _state.value = State.Failed("Скачивание оборвалось (код $reason). Проверь интернет и место на телефоне")
                        return@launch
                    }
                    else -> _state.value = State.Downloading(
                        percent = ((done * 100) / total).toInt().coerceIn(0, 100),
                        doneMb = done / MB,
                        totalMb = total / MB,
                    )
                }
                delay(700)
            }
        }
    }

    companion object {
        const val FILE_NAME = "gemma-4-E2B-it.litertlm"
        const val URL = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm"
        private const val MB = 1024L * 1024L
        private const val APPROX_SIZE = 2_590L * MB
        private const val MIN_SIZE = 1_000L * MB
    }
}
