package com.vladislavvest.crowbox.watch

import android.content.Context
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.vladislavvest.crowbox.CrowApp
import com.vladislavvest.crowbox.data.CrowSays
import com.vladislavvest.crowbox.tr
import com.vladislavvest.crowbox.ui.CrowPicture
import com.vladislavvest.crowbox.ui.CrowSkins
import com.vladislavvest.crowbox.ui.CrowTheme
import com.vladislavvest.crowbox.ui.Pal
import com.vladislavvest.crowbox.ui.Sfx
import com.vladislavvest.crowbox.ui.Text
import kotlinx.coroutines.delay

/** Ворон поверх чужого приложения: прилетел справа, сказал, улетел. Живёт, пока показан. */
class CrowOverlay(private val ctx: Context) {
    private val wm = ctx.getSystemService(WindowManager::class.java)
    private var view: ComposeView? = null
    private var owner: Owner? = null

    val shown get() = view != null

    /** Возвращает false, если телефон не дал показаться. */
    fun show(text: String, onLeave: () -> Unit, onMore: () -> Unit): Boolean {
        hide()
        val o = Owner()
        val v = ComposeView(ctx).apply {
            setViewTreeLifecycleOwner(o)
            setViewTreeSavedStateRegistryOwner(o)
            setContent {
                val dens = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(dens.density, dens.fontScale * CrowApp.instance.textScale.value)) {
                    CrowTheme { Visit(text, onLeave = { hide(); onLeave() }, onMore = { hide(); onMore() }, onGone = { hide() }) }
                }
            }
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.END
            y = (ctx.resources.displayMetrics.heightPixels * 0.16f).toInt()
        }
        return runCatching { wm.addView(v, lp) }.fold({ view = v; owner = o; o.resume(); Sfx.cawOver(); true }, { o.destroy(); false })
    }

    fun hide() {
        view?.let { runCatching { wm.removeView(it) } }
        owner?.destroy()
        view = null; owner = null
    }

    /** Compose вне экрана приложения сам не знает, жив ли он: говорим ему. */
    private class Owner : LifecycleOwner, SavedStateRegistryOwner {
        private val reg = LifecycleRegistry(this)
        private val saved = SavedStateRegistryController.create(this).apply { performRestore(null) }
        override val lifecycle: Lifecycle get() = reg
        override val savedStateRegistry get() = saved.savedStateRegistry
        init { reg.currentState = Lifecycle.State.CREATED }
        fun resume() { reg.currentState = Lifecycle.State.RESUMED }
        fun destroy() { reg.currentState = Lifecycle.State.DESTROYED }
    }
}

/** Прилёт, фраза с двумя кнопками, отлёт. */
@Composable
internal fun Visit(text: String, onLeave: () -> Unit, onMore: () -> Unit, onGone: () -> Unit) {
    val far = remember { Animatable(1f) } // 1 — за краем экрана, 0 — на месте
    val bubble = remember { Animatable(0f) }
    var flap by remember { mutableStateOf(0) }
    var flying by remember { mutableStateOf(true) }
    var leaving by remember { mutableStateOf(false) }
    LaunchedEffect(flying) { while (flying) { delay(110); flap++ } }
    LaunchedEffect(leaving) {
        if (!leaving) {
            far.animateTo(0f, tween(900, easing = FastOutSlowInEasing))
            flying = false
            bubble.animateTo(1f, tween(220))
            // держимся подольше обычного: человек смотрит видео, а не на нас
            delay((CrowSays.seconds(text) * 1000).toLong() + 5000)
            leaving = true
        } else {
            bubble.animateTo(0f, tween(180))
            flying = true
            far.animateTo(1f, tween(700, easing = LinearEasing))
            onGone()
        }
    }
    Column(horizontalAlignment = Alignment.End, modifier = Modifier.width(300.dp).padding(end = 8.dp)) {
        val shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 4.dp)
        Column(
            Modifier
                .graphicsLayer { alpha = bubble.value }
                .clip(shape)
                .background(Pal.Night.copy(alpha = 0.95f))
                .border(1.dp, Pal.Amber.copy(alpha = 0.55f), shape)
                .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 8.dp)
        ) {
            Text(text, style = MaterialTheme.typography.bodyLarge, color = Pal.Text)
            Spacer(Modifier.height(4.dp))
            // пока облачка не видно, случайно нажать кнопку нельзя
            val ready = bubble.value > 0.5f
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Answer(tr("Ладно, ухожу", "OK, leaving"), strong = true) { if (ready) onLeave() }
                Answer(tr("Ещё 5 минут", "5 more min"), strong = false) { if (ready) onMore() }
            }
        }
        Box(
            Modifier
                .padding(top = 2.dp, end = 12.dp)
                .size(92.dp)
                .graphicsLayer {
                    translationX = far.value * size.width * 1.4f
                    translationY = -far.value * size.height * 0.5f
                    // нарисован клювом вправо, а сидит лицом к экрану; улетает вправо
                    scaleX = if (leaving) 1f else -1f
                }
                .clickable(interactionSource = null, indication = null) { leaving = true }
        ) {
            CrowPicture(
                Modifier.size(92.dp),
                frame = if (!flying) CrowSkins.Frame.STAND else if (flap % 2 == 0) CrowSkins.Frame.UP else CrowSkins.Frame.DOWN,
            )
        }
    }
}

@Composable
private fun Answer(text: String, strong: Boolean, onClick: () -> Unit) {
    Text(
        text, style = MaterialTheme.typography.labelLarge, color = if (strong) Pal.Amber else Pal.Muted,
        modifier = Modifier.clickable(interactionSource = null, indication = null, onClick = onClick).padding(vertical = 10.dp),
    )
}
