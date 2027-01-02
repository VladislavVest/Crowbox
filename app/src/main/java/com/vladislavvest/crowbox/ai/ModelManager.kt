package com.vladislavvest.crowbox.ai

import com.vladislavvest.crowbox.tr

import android.app.ActivityManager
import android.app.DownloadManager
import android.content.Context
import android.net.ConnectivityManager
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
        /** [waiting]: телефон ждёт сеть и сам продолжит. */
        data class Downloading(val percent: Int, val doneMb: Long, val totalMb: Long, val waiting: Wait? = null) : State
        data object Ready : State
        data class Failed(val message: String) : State
    }

    /** Чего ждёт скачивание. */
    enum class Wait { WIFI, NETWORK }

    /** Какую модель использовать. */
    enum class Kind(private val titleRu: String, private val titleEn: String, private val aboutRu: String, private val aboutEn: String, val fileName: String, val url: String, val approxMb: Long, val needRamGb: Double) {
        LIGHT(
            "Лёгкий ИИ (Qwen3 0.6B)", "Light AI (Qwen3 0.6B)",
            "около 350 МБ, нужно ~1 ГБ памяти. Быстрый, подходит слабым телефонам, но по-русски пишет попроще", "about 350 MB, needs ~1 GB of memory. Fast, fits slow phones, but writes more simply",
            "qwen3_0.6b_nothink_q4_block32_ekv1280.litertlm",
            "https://huggingface.co/litert-community/Qwen3-0.6B-int4/resolve/main/qwen3_0.6b_nothink_q4_block32_ekv1280.litertlm",
            347,
            2.0,
        ),
        MEDIUM(
            "Средний ИИ (Qwen3.5 0.8B)", "Medium AI (Qwen3.5 0.8B)",
            "около 970 МБ, нужно ~1,5–2 ГБ памяти. Заметно умнее лёгкого и лучше пишет по-русски, думает подольше", "about 970 MB, needs ~1.5–2 GB of memory. Noticeably smarter than the light one, thinks a bit longer",
            "Qwen3.5-0.8B_int8.litertlm",
            "https://huggingface.co/litert-community/Qwen3.5-0.8B/resolve/main/Qwen3.5-0.8B_int8.litertlm",
            965,
            3.4,
        ),
        SMART(
            "Умный ИИ (Gemma 4 E2B)", "Smart AI (Gemma 4 E2B)",
            "около 2,6 ГБ, нужно ~2 ГБ памяти. Лучше понимает русский, но нужен мощный телефон", "about 2.6 GB, needs ~2 GB of memory. Understands best, but needs a powerful phone",
            "gemma-4-E2B-it.litertlm",
            "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm",
            2590,
            6.0,
        );

        val title: String get() = tr(titleRu, titleEn)
        val about: String get() = tr(aboutRu, aboutEn)
    }

    var kind: Kind
        get() = ctx.getSharedPreferences("crowbox", Context.MODE_PRIVATE).getString("modelKind", null)
            ?.let { k -> Kind.entries.firstOrNull { it.name == k } }
            ?: oldDefault.takeIf { isDownloaded(it) || complete(downloadFileOf(it), it) || (CrowApp.instance.prefs.modelDownloadId >= 0 && CrowApp.instance.prefs.modelDownloadKind.isEmpty()) } ?: recommended
        set(v) {
            // пока одна модель качается, другую не выбрать: скачанный файл приняли бы за испорченный
            if (_state.value is State.Downloading) return
            ctx.getSharedPreferences("crowbox", Context.MODE_PRIVATE).edit().putString("modelKind", v.name).apply()
            refresh()
        }

    /** Что стояло по умолчанию до 0.2.4: если человек её скачал, а сам не выбирал, она и остаётся. */
    private val oldDefault: Kind get() = if (ramGb < 6.0) Kind.LIGHT else Kind.SMART

    private val _state = MutableStateFlow<State>(State.Missing)
    val state: StateFlow<State> = _state
    private var watcher: Job? = null

    /** Своя модель из файла («Для продвинутых»). */
    val customFile: File get() = File(ctx.filesDir, "models/custom.litertlm")
    val customActive: Boolean get() = CrowApp.instance.prefs.customModel && customFile.exists() && customFile.length() > 1_000_000

    val modelFile: File
        get() = if (customActive) customFile else fileOf(kind)

    /** Как назвать модель, которая сейчас работает. */
    val activeTitle: String
        get() = if (customActive) tr("своя модель «", "custom model «") + CrowApp.instance.prefs.customModelName + "»" else kind.title

    /** Копирование своей модели: текст прогресса или null. */
    val customCopy = MutableStateFlow<String?>(null)

    /** Поставить свою модель из выбранного файла. Потом сразу проверяем, запускается ли она. */
    fun installCustom(uri: Uri, name: String, onDone: (String?) -> Unit) {
        if (!name.endsWith(".litertlm", ignoreCase = true)) {
            onDone(tr("Нужен файл модели с окончанием .litertlm (формат LiteRT-LM)", "You need a model file ending in .litertlm (LiteRT-LM format)")); return
        }
        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val err = runCatching {
                customFile.parentFile?.mkdirs()
                val tmp = File(customFile.parentFile, "custom.part")
                ctx.contentResolver.openInputStream(uri)!!.use { i ->
                    tmp.outputStream().use { o ->
                        val buf = ByteArray(1 shl 20)
                        var total = 0L
                        while (true) {
                            val n = i.read(buf); if (n < 0) break
                            o.write(buf, 0, n); total += n
                            customCopy.value = tr("Копирую модель: ${total / MB} МБ…", "Copying the model: ${total / MB} MB…")
                        }
                    }
                }
                if (tmp.length() < 1_000_000) { tmp.delete(); error(tr("файл слишком маленький для модели", "the file is too small for a model")) }
                customFile.delete(); tmp.renameTo(customFile)
                CrowApp.instance.prefs.customModelName = name
                CrowApp.instance.prefs.customModel = true
            }.exceptionOrNull()?.let { tr("Не получилось скопировать: ", "Couldn't copy: ") + (it.message ?: it.javaClass.simpleName) }
            customCopy.value = null
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { refresh(); onDone(err) }
        }
    }

    fun removeCustom() {
        CrowApp.instance.prefs.customModel = false
        customFile.delete()
        refresh()
    }

    /**
     * Модель хранится во внутренней памяти приложения: её не стирает чистка кеша и «Очистка» Xiaomi.
     * Скачивается во внешнюю папку (так умеет DownloadManager) и после скачивания переносится сюда.
     */
    fun fileOf(k: Kind) = File(ctx.filesDir, "models/${k.fileName}")

    /** Куда качает DownloadManager (и где лежали модели до 0.1.14). */
    private fun downloadFileOf(k: Kind) = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "models/${k.fileName}")

    private fun complete(f: File, k: Kind) = f.exists() && f.length() > k.approxMb * MB * 9 / 10

    fun isDownloaded(k: Kind): Boolean = complete(fileOf(k), k)

    /** Переносим скачанный файл во внутреннюю память. */
    private suspend fun moveInside(k: Kind): Boolean = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val from = downloadFileOf(k)
        val to = fileOf(k)
        if (from == to || !complete(from, k)) return@withContext isDownloaded(k)
        runCatching {
            to.parentFile?.mkdirs()
            val tmp = File(to.parentFile, to.name + ".part")
            if (!from.renameTo(to)) {
                from.inputStream().use { i -> tmp.outputStream().use { o -> i.copyTo(o, 1 shl 20) } }
                tmp.renameTo(to)
                from.delete()
            }
        }
        isDownloaded(k)
    }

    /** Какую модель советовать новичку: слабому телефону лёгкую, остальным среднюю. */
    val recommended: Kind get() = if (ramGb < Kind.MEDIUM.needRamGb) Kind.LIGHT else Kind.MEDIUM

    val isReady: Boolean get() = customActive || isDownloaded(kind)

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
        // модель из старой версии лежит во внешней папке — переносим внутрь
        if (!isReady && prefs.modelDownloadId < 0 && complete(downloadFileOf(kind), kind)) {
            _state.value = State.Downloading(100, kind.approxMb, kind.approxMb)
            scope.launch { _state.value = if (moveInside(kind)) State.Ready else State.Missing }
            return
        }
        when {
            isReady -> _state.value = State.Ready
            prefs.modelDownloadId >= 0 -> watch(prefs.modelDownloadId)
            else -> _state.value = State.Missing
        }
    }

    /** Интернет сейчас мобильный или лимитный: о большом скачивании лучше спросить. */
    val meteredNow: Boolean
        get() = online && ctx.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered

    private val online: Boolean get() = ctx.getSystemService(ConnectivityManager::class.java).activeNetwork != null
    private var mobileAllowed = false

    /** Ждали Wi‑Fi, но человек передумал: качаем по мобильному. */
    fun downloadOverMobile() {
        val k = Kind.entries.firstOrNull { it.name == CrowApp.instance.prefs.modelDownloadKind } ?: kind
        cancelOrDelete()
        download(k, overMobile = true)
    }

    /** [k] — какую модель качать. [overMobile] — человек разрешил мобильный интернет, иначе ждём Wi‑Fi. */
    fun download(k: Kind = kind, overMobile: Boolean = false) {
        if (_state.value is State.Downloading) return
        if (k != kind) kind = k
        if (isReady) return
        val dm = ctx.getSystemService(DownloadManager::class.java)
        mobileAllowed = overMobile
        val dest = downloadFileOf(k)
        dest.parentFile?.mkdirs()
        dest.delete()
        val req = DownloadManager.Request(Uri.parse(k.url))
            .setTitle("Crowbox: ${k.title}")
            .setDescription(tr("Скачивается один раз, около ${k.approxMb} МБ", "Downloads once, about ${k.approxMb} MB"))
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            .setDestinationUri(Uri.fromFile(dest))
            .setAllowedOverMetered(overMobile)
        val id = dm.enqueue(req)
        CrowApp.instance.prefs.modelDownloadKind = k.name
        CrowApp.instance.prefs.modelDownloadId = id
        CrowApp.instance.prefs.aiAfterDownload = true
        _state.value = State.Downloading(0, 0, k.approxMb)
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
        downloadFileOf(kind).delete()
        _state.value = State.Missing
    }

    private fun watch(id: Long) {
        watcher?.cancel()
        val kind = Kind.entries.firstOrNull { it.name == CrowApp.instance.prefs.modelDownloadKind } ?: kind
        watcher = scope.launch {
            val dm = ctx.getSystemService(DownloadManager::class.java)
            while (true) {
                val cursor = dm.query(DownloadManager.Query().setFilterById(id))
                if (cursor == null || !cursor.moveToFirst()) {
                    cursor?.close()
                    CrowApp.instance.prefs.modelDownloadId = -1
                    _state.value = if (moveInside(kind)) State.Ready else State.Missing
                    return@launch
                }
                val status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                val done = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                var total = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                val reason = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
                cursor.close()
                if (total <= 0) total = kind.approxMb * MB
                when (status) {
                    DownloadManager.STATUS_SUCCESSFUL -> {
                        CrowApp.instance.prefs.modelDownloadId = -1
                        _state.value = State.Downloading(100, kind.approxMb, kind.approxMb)
                        _state.value = if (moveInside(kind)) State.Ready else State.Failed(tr("Файл модели повреждён, попробуй ещё раз", "The model file is damaged, try again"))
                        return@launch
                    }
                    DownloadManager.STATUS_FAILED -> {
                        CrowApp.instance.prefs.modelDownloadId = -1
                        dm.remove(id)
                        _state.value = State.Failed(tr("Скачивание оборвалось (код $reason). Проверь интернет и место на телефоне", "Download interrupted (code $reason). Check the internet and free space on the phone"))
                        return@launch
                    }
                    else -> _state.value = State.Downloading(
                        percent = ((done * 100) / total).toInt().coerceIn(0, 100),
                        doneMb = done / MB,
                        totalMb = total / MB,
                        waiting = when {
                            status == DownloadManager.STATUS_RUNNING -> null
                            !online -> Wait.NETWORK
                            meteredNow && !mobileAllowed -> Wait.WIFI
                            else -> null
                        },
                    )
                }
                delay(700)
            }
        }
    }

    companion object {
        private const val MB = 1024L * 1024L
    }
}
