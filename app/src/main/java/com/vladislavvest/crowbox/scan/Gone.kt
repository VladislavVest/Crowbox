package com.vladislavvest.crowbox.scan

import android.os.Environment
import android.provider.MediaStore
import com.vladislavvest.crowbox.CrowApp
import com.vladislavvest.crowbox.data.Card
import com.vladislavvest.crowbox.notify.CardReminder
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Карточки, у которых скрин удалён с телефона, ворон убирает сам. Остаются карточки с напоминанием, те, что человек
 * правил или подписал, и всё, что пришло через «Поделиться», ссылкой или документом: у них своя копия или картинки не было.
 */
object Gone {
    /** [asked] — сначала спрашиваем: это первый раз или картинок пропало подозрительно много (сняли карту памяти, телефон пересобрал галерею). */
    class Found(val cards: List<Card>, val asked: Boolean)

    val state = MutableStateFlow<Found?>(null)

    fun pick(cards: List<Card>, alive: Set<Long>, keep: Set<String>, reminded: (Long) -> Boolean): List<Card> = cards.filter {
        it.mediaId != 0L && it.mediaId !in alive && it.file.isBlank() && !it.folderByHand && it.why.isBlank() && it.id.toString() !in keep && !reminded(it.id)
    }

    /** Когда пропало больше половины скринов сразу, это скорее не человек удалял. */
    fun suspicious(gone: Int, withShot: Int): Boolean = gone >= 10 && gone * 2 > withShot

    /** Проверить и убрать. Без полного доступа к фото ничего не трогаем: не видно ещё не значит, что удалено. */
    suspend fun clean(app: CrowApp) {
        if (ScreenshotSource.access(app) != Access.FULL || Environment.getExternalStorageState() != Environment.MEDIA_MOUNTED) return
        val alive = HashSet<Long>()
        val ok = runCatching {
            app.contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.Images.Media._ID), null, null, null)!!.use { c ->
                while (c.moveToNext()) alive += c.getLong(0)
            }
        }.isSuccess
        if (!ok || alive.isEmpty()) return
        val all = app.db.cards().allOnce()
        val gone = pick(all, alive, app.prefs.keepGone) { CardReminder.at(it) > 0L }
        if (gone.isEmpty()) { state.value = null; return }
        // кто-то мог удалять скрины нарочно и хранить одни карточки, поэтому в первый раз решает человек
        val asked = !app.prefs.goneAllowed || suspicious(gone.size, all.count { it.mediaId != 0L })
        if (!asked) gone.forEach { app.db.cards().delete(it) }
        state.value = Found(gone, asked)
    }

    /** «Вернуть» или «Оставить»: эти карточки больше не убираем. */
    suspend fun keep(app: CrowApp) {
        val f = state.value ?: return
        state.value = null
        app.prefs.keepGone += f.cards.map { it.id.toString() }
        if (!f.asked) f.cards.forEach { app.db.cards().restore(it) }
    }

    /** Человек подтвердил, что скринов правда нет. */
    suspend fun remove(app: CrowApp) {
        val f = state.value ?: return
        app.prefs.goneAllowed = true
        f.cards.forEach { app.db.cards().delete(it) }
        state.value = Found(f.cards, false)
    }
}
