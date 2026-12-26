package com.vladislavvest.crowbox.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vladislavvest.crowbox.R

// Плоский лес: пять ровных цветов, как на старой спичечной этикетке. Без свечения, теней и переливов.
object Pal {
    val Night = Color(0xFF0D2422)      // фон, хвоя в темноте
    val Deep = Color(0xFF14332F)       // окна
    val Dusk = Color(0xFF1F4843)       // вторичные кнопки, дорожки
    val Panel = Color(0xFF14332F)
    val PanelBorder = Color(0xFF2B5A55) // линейки между строками
    val Sky = Color(0xFF2B5A55)
    val Orange = Color(0xFFE2A53F)     // охра: выделение
    val Amber = Color(0xFFE2A53F)
    val Gold = Color(0xFFF0E6CB)       // светлая бумага
    val Ember = Color(0xFFB5432E)      // кирпич: главная кнопка
    val Teal = Color(0xFF3B736C)
    val Paper = Color(0xFFE9DCB9)
    val Text = Color(0xFFF0E6CB)
    val Soft = Color(0xFFE3DCC4)
    val Muted = Color(0xFFB0C0B2)
    val Green = Color(0xFFA9C47F)
    val Red = Color(0xFFF08A6C)
}

/** Углы у всего одинаковые, едва скруглённые: печатная карточка, а не «таблетка». */
val Corner = RoundedCornerShape(3.dp)

private val Head = FontFamily(Font(R.font.fira_xcond_bold, FontWeight.Bold), Font(R.font.fira_xcond_extrabold, FontWeight.ExtraBold))
private val Body = FontFamily(Font(R.font.fira_medium, FontWeight.Medium), Font(R.font.fira_semibold, FontWeight.SemiBold))

private fun head(size: Int, line: Int, w: FontWeight = FontWeight.Bold) =
    TextStyle(fontFamily = Head, fontWeight = w, fontSize = size.sp, lineHeight = line.sp, color = Pal.Text)
private fun body(size: Float, line: Int, w: FontWeight = FontWeight.Medium, color: Color = Color.Unspecified) =
    TextStyle(fontFamily = Body, fontWeight = w, fontSize = size.sp, lineHeight = line.sp, color = color)

private val typography = Typography(
    displaySmall = head(50, 52, FontWeight.ExtraBold),
    headlineSmall = head(23, 27),
    titleLarge = head(32, 36, FontWeight.ExtraBold),
    titleMedium = head(21, 25),
    titleSmall = head(20, 23),
    bodyLarge = body(16f, 24, color = Pal.Soft),
    bodyMedium = body(15f, 22, color = Pal.Soft),
    bodySmall = body(13.5f, 20, color = Pal.Muted),
    labelLarge = head(21, 25),
    labelMedium = body(15f, 21, FontWeight.SemiBold),
    labelSmall = body(13.5f, 19, FontWeight.SemiBold),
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
            surfaceContainer = Pal.Deep,
            surfaceContainerHigh = Pal.Deep,
            surfaceContainerHighest = Pal.Dusk,
            outline = Pal.PanelBorder,
            error = Pal.Red,
        ),
        typography = typography,
        shapes = Shapes(extraSmall = Corner, small = Corner, medium = Corner, large = Corner, extraLarge = RoundedCornerShape(6.dp)),
        content = content,
    )
}
