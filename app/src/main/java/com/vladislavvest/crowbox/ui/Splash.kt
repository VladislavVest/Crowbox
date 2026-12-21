package com.vladislavvest.crowbox.ui

import com.vladislavvest.crowbox.tr

import android.net.Uri
import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.vladislavvest.crowbox.R
import kotlinx.coroutines.delay

/** Заставка Vestimo Studio (то же видео, что в Pumpky). */
@Composable
fun SplashScreen(onFinish: () -> Unit) {
    val finish by rememberUpdatedState(onFinish)
    LaunchedEffect(Unit) {
        delay(9_000) // на случай, если видео не запустилось
        finish()
    }
    Box(Modifier.fillMaxSize().background(Pal.Night), contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { ctx ->
                VideoView(ctx).apply {
                    setVideoURI(Uri.parse("android.resource://${ctx.packageName}/${R.raw.intro}"))
                    setOnPreparedListener { mp -> mp.setVolume(0f, 0f); start() }
                    setOnCompletionListener { finish() }
                    setOnErrorListener { _, _, _ -> finish(); true }
                }
            },
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
        )
        val shape = RoundedCornerShape(10.dp)
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(24.dp)
                .clip(shape)
                .background(Color(0xB80B0E17))
                .border(1.dp, Color(0x33FFFFFF), shape)
                .clickable { finish() }
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Text(tr("Пропустить →", "Skip →"), style = MaterialTheme.typography.labelMedium, color = Pal.Soft)
        }
    }
}
