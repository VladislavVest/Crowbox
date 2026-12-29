package com.vladislavvest.crowbox.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vladislavvest.crowbox.R

/** Тема оформления: цвета экранов и лес в шапке. Рисунок один на всех, без свечения, теней и переливов. */
enum class Look(
    val key: String, private val ru: String, private val en: String,
    val night: Long,   // фон, хвоя в темноте
    val deep: Long,    // окна и панели
    val dusk: Long,    // вторичные кнопки, дорожки
    val sky: Long,     // небо и линейки между строками
    val far: Long, val near: Long, val foot: Long, val cloud: Long, // ёлки и облака
    val orange: Long,  // выделение
    val ember: Long,   // главная кнопка
    val teal: Long,
    val paper: Long,
    val text: Long, val soft: Long, val muted: Long,
    val moon: Long, val moonDark: Long,
) {
    FOREST("forest", "Лес", "Forest", 0xFF0D2422, 0xFF14332F, 0xFF1F4843, 0xFF2B5A55, 0xFF1F4A45, 0xFF153733, 0xFF112B28, 0xFF25524D,
        0xFFE2A53F, 0xFFB5432E, 0xFF3B736C, 0xFFE9DCB9, 0xFFF0E6CB, 0xFFE3DCC4, 0xFFB0C0B2, 0xFFE9DCB9, 0xFF477A72),
    NIGHT("night", "Синяя ночь", "Blue night", 0xFF0B1529, 0xFF13213D, 0xFF213558, 0xFF29406B, 0xFF1D3157, 0xFF132342, 0xFF101D37, 0xFF243A62,
        0xFFEBC35C, 0xFF3F68B5, 0xFF35568F, 0xFFDCE3EE, 0xFFEEF1F6, 0xFFD6DDEA, 0xFFA5B4CE, 0xFFF4ECCB, 0xFF40598A),
    WINTER("winter", "Зима", "Winter", 0xFF182B38, 0xFF21394A, 0xFF33526A, 0xFF7FA6B9, 0xFF55809A, 0xFF2C4F63, 0xFF1F3645, 0xFF9ABBCA,
        0xFFF0C46A, 0xFFB93A3A, 0xFF43718A, 0xFFEAF1F3, 0xFFF4F7F7, 0xFFDDE8EC, 0xFFADC3CD, 0xFFFBF6E6, 0xFF93B4C3),
    PUMPKIN("pumpkin", "Хэллоуин", "Halloween", 0xFF1A1020, 0xFF281932, 0xFF40294E, 0xFF55325F, 0xFF3D2449, 0xFF291735, 0xFF22152B, 0xFF4A2B55,
        0xFFF0953A, 0xFFC4511F, 0xFF6A4580, 0xFFF0DDB8, 0xFFF6E8CF, 0xFFE6D5C6, 0xFFBBA6BE, 0xFFF3A94E, 0xFF744A6E),
    /** Вид до 0.2.4: ночной лес на весь экран, свечение, цветные значки. Стоит изначально, новый включают в «Вид и звук». */
    OLD("old", "Старый стиль", "Old style", 0xFF070910, 0xFF0B0E17, 0xFF1B243B, 0xFF1B243B, 0xFF0B0E17, 0xFF0B0E17, 0xFF070910, 0xFF1B243B,
        0xFFFF9F43, 0xFFD35400, 0xFF2A3A5E, 0xFFFDE68A, 0xFFF3F4F6, 0xFFE2E8F0, 0xFF94A3B8, 0xFFFDE68A, 0xFF1B243B);

    val title get() = com.vladislavvest.crowbox.tr(ru, en)

    companion object {
        /** Темы нового оформления, из них выбирают в «Вид и звук». */
        val themes get() = entries.filter { it != OLD }

        fun of(key: String) = entries.firstOrNull { it.key == key } ?: FOREST
    }
}

/** Цвета выбранной темы. Сменили [look] — все экраны сразу перекрасились. */
object Pal {
    var look by mutableStateOf(Look.OLD)

    /** Старый стиль: свои шрифты, фон, кнопки и плитки, остальное общее. */
    val old get() = look == Look.OLD

    val Night get() = Color(look.night)
    val Deep get() = Color(look.deep)
    val Dusk get() = Color(look.dusk)
    val Panel get() = if (old) Color(0xCC111624) else Deep
    /** Линейки между строками: у зимы небо слишком светлое, берём цвет кнопок. */
    val PanelBorder get() = when (look) { Look.OLD -> Color(0x33FFB142); Look.WINTER -> Color(look.teal); else -> Color(look.sky) }
    val Sky get() = Color(look.sky)
    val Orange get() = Color(look.orange)
    val Amber get() = if (old) Color(0xFFFFB142) else Orange
    val Gold get() = if (old) Color(0xFFFDE68A) else Text
    val Ember get() = Color(look.ember)
    val Teal get() = Color(look.teal)
    val Paper get() = Color(look.paper)
    val Text get() = Color(look.text)
    val Soft get() = Color(look.soft)
    val Muted get() = Color(look.muted)
    val Green get() = if (old) Color(0xFF4ADE80) else Color(0xFFA9C47F)
    val Red get() = if (old) Color(0xFFF87171) else Color(0xFFF08A6C)
    /** Облачко ворона: бумага, буквы и кант. */
    val Say get() = if (old) Color(0xF2070910) else Paper
    val SayText get() = if (old) Soft else Night
    val SayEdge get() = if (old) Color(0xFF93683A) else Night
}

/** Углы у всего одинаковые, едва скруглённые: печатная карточка, а не «таблетка». */
val Corner get() = if (Pal.old) Round else Sharp
private val Sharp = RoundedCornerShape(3.dp)
private val Round = RoundedCornerShape(14.dp)

private val Head = FontFamily(Font(R.font.fira_xcond_bold, FontWeight.Bold), Font(R.font.fira_xcond_extrabold, FontWeight.ExtraBold))
private val Body = FontFamily(Font(R.font.fira_medium, FontWeight.Medium), Font(R.font.fira_semibold, FontWeight.SemiBold))

private fun head(size: Int, line: Int, w: FontWeight = FontWeight.Bold) =
    TextStyle(fontFamily = Head, fontWeight = w, fontSize = size.sp, lineHeight = line.sp, color = Pal.Text)
private fun body(size: Float, line: Int, w: FontWeight = FontWeight.Medium, color: Color = Color.Unspecified) =
    TextStyle(fontFamily = Body, fontWeight = w, fontSize = size.sp, lineHeight = line.sp, color = color)

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun variable(res: Int, w: Int) = Font(res, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
private val Unbounded = FontFamily(variable(R.font.unbounded, 600), variable(R.font.unbounded, 800))
private val Comfortaa = FontFamily(variable(R.font.comfortaa, 600), variable(R.font.comfortaa, 700))

// высота строки нужна у каждого стиля: экраны считают от неё
private fun unbounded(size: Int, w: Int, line: Int, color: Color, glow: Boolean = true) =
    TextStyle(fontFamily = Unbounded, fontWeight = FontWeight(w), fontSize = size.sp, lineHeight = line.sp, color = color, shadow = if (glow) Shadow(Pal.Orange.copy(alpha = 0.85f), Offset.Zero, 22f) else null)
private fun comfortaa(size: Int, w: Int, line: Int, color: Color = Color.Unspecified) =
    TextStyle(fontFamily = Comfortaa, fontWeight = FontWeight(w), fontSize = size.sp, lineHeight = line.sp, color = color)

private fun oldTypography() = Typography(
    displaySmall = unbounded(32, 800, 40, Pal.Gold),
    headlineSmall = unbounded(20, 600, 26, Pal.Gold),
    titleLarge = unbounded(18, 600, 24, Pal.Text, glow = false),
    titleMedium = comfortaa(16, 700, 21, color = Pal.Text),
    titleSmall = comfortaa(14, 700, 18, color = Pal.Text),
    bodyLarge = comfortaa(16, 600, 22, Pal.Soft),
    bodyMedium = comfortaa(14, 600, 20, Pal.Soft),
    bodySmall = comfortaa(12, 600, 17, Pal.Muted),
    labelLarge = comfortaa(15, 700, 20),
    labelMedium = comfortaa(13, 700, 17),
    labelSmall = comfortaa(11, 700, 15),
)

private fun typography() = if (Pal.old) oldTypography() else Typography(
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
            surfaceContainer = if (Pal.old) Color(0xFF121827) else Pal.Deep,
            surfaceContainerHigh = if (Pal.old) Color(0xFF161D2E) else Pal.Deep,
            surfaceContainerHighest = if (Pal.old) Color(0xFF1B2337) else Pal.Dusk,
            outline = Pal.PanelBorder,
            error = Pal.Red,
        ),
        typography = typography(),
        shapes = if (Pal.old) Shapes() else Shapes(extraSmall = Corner, small = Corner, medium = Corner, large = Corner, extraLarge = RoundedCornerShape(6.dp)),
        content = content,
    )
}
