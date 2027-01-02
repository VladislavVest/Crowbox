package com.vladislavvest.crowbox.scan

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.vladislavvest.crowbox.BuildConfig
import com.vladislavvest.crowbox.data.Prefs
import java.io.File

/**
 * Документы на телефоне: ворон сам находит новые PDF, Word и Excel в «Загрузках», «Документах»
 * и в папках, которые человек добавил сам.
 * С Android 11 чужие файлы видно только с «Доступом ко всем файлам». В версии для RuStore
 * этого разрешения нет, там документы приходят через «Поделиться».
 */
object DocFolders {
    const val MAX_MB = 50
    private const val MAX_DEPTH = 4

    val supported get() = BuildConfig.SELF_UPDATE

    fun granted(ctx: Context): Boolean = supported && if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
    else ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    /** Открыть настройку, где включается доступ (Android 11 и новее). */
    fun openAccess(ctx: Context) {
        if (Build.VERSION.SDK_INT < 30) return
        runCatching { ctx.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${ctx.packageName}"))) }
            .onFailure { runCatching { ctx.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) } }
    }

    @Suppress("DEPRECATION")
    /** Где ворон ищет всегда. */
    fun standard(): List<File> = listOf(Environment.DIRECTORY_DOWNLOADS, Environment.DIRECTORY_DOCUMENTS).map { Environment.getExternalStoragePublicDirectory(it) }

    /** Все документы в папках, где ворон ищет, новые первыми. [own] — свои папки человека. */
    fun list(own: List<String>): List<File> = find(standard() + own.map(::File))

    /** Папка [dir] уже просматривается: она сама или папка над ней есть в списке. */
    fun covered(dir: File, own: List<String>, base: List<File> = standard()): Boolean = (base + own.map(::File)).any { dir == it || dir.startsWith(it) }

    /** Список своих папок после добавления [dir]: то, что лежит внутри неё, отдельно держать незачем. */
    fun plus(own: List<String>, dir: File): List<String> = own.filter { !File(it).startsWith(dir) } + dir.path

    /** Название для списка: сама папка, а мелко под ней путь без служебного начала. */
    fun place(dir: File): String = dir.path.removePrefix(Environment.getExternalStorageDirectory().path).removePrefix("/storage/").trim('/').replace("/", " / ")

    /**
     * Где на телефоне ещё лежат документы: папка и сколько их в ней, больше всего первыми.
     * Папки, которые ворон уже смотрит, и служебные папки приложений не показываем.
     */
    fun elsewhere(own: List<String>, storage: File = Environment.getExternalStorageDirectory(), base: List<File> = standard(), now: Long = System.currentTimeMillis()): List<Pair<File, Int>> {
        val skip = (base + own.map(::File) + File(storage, "Android/data") + File(storage, "Android/obb")).toSet()
        return storage.walkTopDown().maxDepth(8).onEnter { it == storage || (it !in skip && !it.name.startsWith(".")) }
            .filter { it.isFile && wanted(it, now) }.groupingBy { it.parentFile!! }.eachCount().toList()
            .filter { it.first != storage }.sortedByDescending { it.second }.take(12)
    }

    /** Папка из системного окна выбора: «primary:Work/Договоры» или «1A2B-3C4D:Work» на карте памяти. null — такого пути нет. */
    fun fromPicker(id: String, storage: File = Environment.getExternalStorageDirectory()): File? {
        val volume = id.substringBefore(':', ""); val path = id.substringAfter(':', "")
        return when {
            path.isEmpty() || ".." in path.split('/') -> null // весь телефон разом не берём
            volume == "raw" -> File(path)
            volume == "primary" -> File(storage, path)
            volume == "home" -> File(storage, "Documents/$path")
            Regex("[0-9A-Fa-f-]{4,}").matches(volume) -> File("/storage/$volume/$path")
            else -> null
        }
    }

    fun find(roots: List<File>, now: Long = System.currentTimeMillis()): List<File> = roots.flatMap { root ->
        root.walkTopDown().maxDepth(MAX_DEPTH).onEnter { it == root || !it.name.startsWith(".") }.filter { it.isFile && wanted(it, now) }.toList()
    }.distinctBy { it.path }.sortedByDescending { it.lastModified() }

    /** Пропускаем служебные файлы Word («~$…»), пустые, огромные и те, что ещё скачиваются. */
    private fun wanted(f: File, now: Long): Boolean = DocText.Kind.ofFile(f.name) != null && !f.name.startsWith(".") && !f.name.startsWith("~$") &&
        f.length() in 1..MAX_MB * 1024L * 1024L && now - f.lastModified() !in 0..3_000

    /** Какие файлы попадают в выбранный срок: [days] = 0 — все, -1 — ни одного (только будущие). */
    fun within(files: List<File>, days: Int, now: Long = System.currentTimeMillis()): List<File> = when (days) {
        0 -> files
        -1 -> emptyList()
        else -> files.filter { now - it.lastModified() <= days * 86_400_000L }
    }

    /**
     * Человек выбрал срок: всё, что в него не попало, считаем просмотренным, чтобы не завалить его карточками.
     * [withCards] — файлы, у которых карточка уже есть: их второй раз не читаем.
     */
    fun choose(prefs: Prefs, files: List<File>, days: Int, withCards: Set<String>) {
        val take = within(files, days).map { it.path }.toSet()
        prefs.docsSeen = files.map { it.path }.filter { it !in take || it in withCards }.toSet()
    }

    /** Добавили папку: из неё берём только выбранный срок, а про остальные файлы ворон помнит всё, что помнил. */
    fun chooseMore(prefs: Prefs, files: List<File>, days: Int, withCards: Set<String>) {
        val take = within(files, days).map { it.path }.toSet()
        prefs.docsSeen = prefs.docsSeen - take + files.map { it.path }.filter { it !in take || it in withCards }
    }
}
