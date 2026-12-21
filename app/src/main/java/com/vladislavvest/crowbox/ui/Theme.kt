package com.vladislavvest.crowbox.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.vladislavvest.crowbox.R

// Цвета из Pumpky (styles.css)
object Pal {
    val Night = Color(0xFF070910)
    val Deep = Color(0xFF0B0E17)
    val Dusk = Color(0xFF1B243B)
    val Panel = Color(0xCC111624)
    val PanelBorder = Color(0x33FFB142)
    val Orange = Color(0xFFFF9F43)
    val Amber = Color(0xFFFFB142)
    val Gold = Color(0xFFFDE68A)
    val Ember = Color(0xFFD35400)
    val Text = Color(0xFFF3F4F6)
    val Soft = Color(0xFFE2E8F0)
    val Muted = Color(0xFF94A3B8)
    val Green = Color(0xFF4ADE80)
    val Red = Color(0xFFF87171)
}

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun variable(res: Int, w: Int) =
    Font(res, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))

val Unbounded = FontFamily(variable(R.font.unbounded, 400), variable(R.font.unbounded, 600), variable(R.font.unbounded, 800))
val Comfortaa = FontFamily(variable(R.font.comfortaa, 400), variable(R.font.comfortaa, 600), variable(R.font.comfortaa, 700))

val Glow = Shadow(color = Pal.Orange.copy(alpha = 0.85f), offset = Offset.Zero, blurRadius = 22f)

private val typography = Typography(
    displaySmall = TextStyle(fontFamily = Unbounded, fontWeight = FontWeight(800), fontSize = 32.sp, color = Pal.Gold, shadow = Glow),
    headlineSmall = TextStyle(fontFamily = Unbounded, fontWeight = FontWeight(600), fontSize = 20.sp, color = Pal.Gold, shadow = Glow),
    titleLarge = TextStyle(fontFamily = Unbounded, fontWeight = FontWeight(600), fontSize = 18.sp, color = Pal.Text),
    titleMedium = TextStyle(fontFamily = Comfortaa, fontWeight = FontWeight(700), fontSize = 16.sp, color = Pal.Text),
    titleSmall = TextStyle(fontFamily = Comfortaa, fontWeight = FontWeight(700), fontSize = 14.sp, color = Pal.Text),
    bodyLarge = TextStyle(fontFamily = Comfortaa, fontWeight = FontWeight(600), fontSize = 16.sp, lineHeight = 22.sp, color = Pal.Soft),
    bodyMedium = TextStyle(fontFamily = Comfortaa, fontWeight = FontWeight(600), fontSize = 14.sp, lineHeight = 20.sp, color = Pal.Soft),
    bodySmall = TextStyle(fontFamily = Comfortaa, fontWeight = FontWeight(600), fontSize = 12.sp, lineHeight = 17.sp, color = Pal.Muted),
    labelLarge = TextStyle(fontFamily = Comfortaa, fontWeight = FontWeight(700), fontSize = 15.sp),
    labelMedium = TextStyle(fontFamily = Comfortaa, fontWeight = FontWeight(700), fontSize = 13.sp),
    labelSmall = TextStyle(fontFamily = Comfortaa, fontWeight = FontWeight(700), fontSize = 11.sp),
)

@Composable
fun CrowTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Pal.Orange,
            onPrimary = Pal.Night,
            secondary = Pal.Amber,
            onSecondary = Pal.Night,
            tertiary = Pal.Gold,
            background = Pal.Deep,
            onBackground = Pal.Text,
            surface = Pal.Deep,
            onSurface = Pal.Text,
            surfaceVariant = Pal.Dusk,
            onSurfaceVariant = Pal.Soft,
            surfaceContainer = Color(0xFF121827),
            surfaceContainerHigh = Color(0xFF161D2E),
            surfaceContainerHighest = Color(0xFF1B2337),
            outline = Pal.PanelBorder,
            error = Pal.Red,
        ),
        typography = typography,
        content = content,
    )
}
