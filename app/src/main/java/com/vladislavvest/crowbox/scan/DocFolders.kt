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
 * Документы на телефоне: ворон сам находит новые PDF, Word и Excel в «Загрузках» и «Документах».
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
    private fun roots() = listOf(Environment.DIRECTORY_DOWNLOADS, Environment.DIRECTORY_DOCUMENTS).map { Environment.getExternalStoragePublicDirectory(it) }

    /** Все документы на телефоне, новые первыми. */
    fun list(): List<File> = find(roots())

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
}
