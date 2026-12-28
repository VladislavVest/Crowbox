package com.vladislavvest.crowbox.ui

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.grid.LazyGridItemInfo
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerInputScope
import com.vladislavvest.crowbox.CrowApp
import com.vladislavvest.crowbox.data.Cat
import kotlinx.coroutines.launch

/**
 * Перестановка папок прямо на главном: зажал плитку, потащил, соседние уступили место.
 * У края экрана список сам едет. Отпустил: порядок сохранён.
 */
class FolderMover(private val grid: LazyGridState) {
    private var cats by mutableStateOf(emptyList<Cat>())
    /** Порядок, пока база его ещё не вернула. */
    private var order by mutableStateOf<List<String>?>(null)
    private var inks = emptyMap<String, Int>()
    var held by mutableStateOf<String?>(null)
        private set
    /** Где сейчас верхний левый угол зажатой плитки (в координатах списка). */
    private var spot by mutableStateOf(Offset.Zero)
    private var moved = 0f
    private var grab = 0f

    val shown: List<Cat>
        get() = order?.let { o -> cats.sortedBy { c -> o.indexOf(c.key).let { if (it < 0) Int.MAX_VALUE else it } } } ?: cats

    /** Пока тащим, плитки не меняют цвет: иначе всё мелькает. */
    fun inkOf(key: String): Int? = if (held != null) inks[key] else null

    private fun item(key: String): LazyGridItemInfo? = grid.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }

    fun shift(): Offset {
        val at = held?.let(::item)?.offset ?: return Offset.Zero
        return Offset(spot.x - at.x, spot.y - at.y)
    }

    internal fun update(now: List<Cat>) {
        cats = now
        if (held == null && order != null && now.map { it.key }.let { k -> k == order || k.toSet() != order!!.toSet() }) order = null
    }

    /** Плитка, над которой сейчас середина зажатой, отдаёт ей своё место. */
    private fun settle() {
        val key = held ?: return
        val me = item(key) ?: return
        val x = spot.x + me.size.width / 2
        val y = spot.y + me.size.height / 2
        val to = grid.layoutInfo.visibleItemsInfo.firstOrNull {
            it.key != key && x >= it.offset.x && x < it.offset.x + it.size.width && y >= it.offset.y && y < it.offset.y + it.size.height
        } ?: return
        val now = shown.map { it.key }
        val i = now.indexOf(key)
        val j = now.indexOf(to.key as? String ?: return)
        if (i < 0 || j < 0) return
        // список не должен прыгать вслед за первой видимой плиткой
        grid.requestScrollToItem(grid.firstVisibleItemIndex, grid.firstVisibleItemScrollOffset)
        order = now.toMutableList().also { it.add(j, it.removeAt(i)) }
        Sfx.click()
    }

    /** Насколько пора прокрутить: палец у верхнего или нижнего края экрана. */
    private fun edge(): Float {
        val tile = held?.let(::item)?.size?.height ?: return 0f
        val zone = tile * 0.4f
        val finger = spot.y + grab
        val top = zone - finger
        val bottom = finger - (grid.layoutInfo.viewportSize.height - zone)
        return when {
            bottom > 0 -> (bottom / zone).coerceAtMost(1f) * tile * 0.045f
            top > 0 -> -(top / zone).coerceAtMost(1f) * tile * 0.045f
            else -> 0f
        }
    }

    internal suspend fun autoScroll() {
        while (held != null) {
            withFrameNanos { }
            val step = if (moved > SLOP) edge() else 0f
            if (step != 0f && grid.scrollBy(step) != 0f) settle()
        }
    }

    suspend fun detect(scope: PointerInputScope, key: String, onMenu: () -> Unit) = scope.detectDragGesturesAfterLongPress(
        onDragStart = { touch ->
            val at = item(key)?.offset ?: return@detectDragGesturesAfterLongPress
            inks = shown.withIndex().associate { (i, c) -> c.key to i }
            spot = Offset(at.x.toFloat(), at.y.toFloat())
            moved = 0f
            grab = touch.y
            held = key
            Sfx.click()
        },
        onDrag = { change, by ->
            change.consume()
            if (held == key) {
                spot += by * GRIP  // плитка увеличена, её сдвиг приходит уменьшенным
                moved += by.getDistance()
                if (moved > SLOP) settle()
            }
        },
        onDragEnd = { if (held == key) { held = null; if (moved <= SLOP) onMenu() else save() } },
        onDragCancel = { if (held == key) { held = null; save() } },
    )

    private fun save() {
        val keys = order ?: return
        val app = CrowApp.instance
        if (keys == cats.map { it.key }) { order = null; return }
        app.scope.launch { app.db.cards().saveOrder(keys) }
        com.vladislavvest.crowbox.data.CrowDeeds.say("order")
    }

    companion object { const val GRIP = 1.04f; private const val SLOP = 14f }
}

@Composable
fun rememberFolderMover(grid: LazyGridState, cats: List<Cat>): FolderMover {
    val mover = remember(grid) { FolderMover(grid).also { it.update(cats) } }
    LaunchedEffect(cats, mover.held) { mover.update(cats) }
    LaunchedEffect(mover.held) { mover.autoScroll() }
    return mover
}
