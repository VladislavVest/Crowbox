package com.vladislavvest.crowbox.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import com.vladislavvest.crowbox.R
import kotlin.math.min

/**
 * Свои плоские значки вместо смайликов: на разных телефонах смайлики разные и выбиваются из стиля.
 * В строках по-прежнему пишем смайлик, на экране вместо него встаёт значок из icons.webp цветом самого текста
 * (маска, 10 в ряд по 144 точки, собирает tools/art/icons_flat.js, порядок тот же).
 * Смайлики, которым нет значка, остаются как есть.
 */
private object Icons {
    const val CELL = 144
    const val COLS = 10
    private val ORDER = listOf(
        "🎬", "📚", "🎧", "🎮", "🍜", "🛍", "🪹", "🪺", "💎", "🏰", "🪶", "🔮", "🪙", "🔑", "💍", "👑", "🎃",
        "💼", "💳", "💡", "✨", "😂", "📦", "🧠", "📸", "🎨", "🌐", "🔔", "🔒", "🔄", "🧡", "❓", "💬", "🔍", "🧹", "🔁", "🎲", "📊",
        "🗑", "⏰", "✏", "🗂", "📂", "📤", "⚠", "🔓", "🔗", "🖼", "📞", "🩺", "🔳", "🔬", "📌", "📅", "👍", "⭐", "⏳", "🛡", "🛠", "🗺", "🔋", "📝", "📖", "🏆", "🌍", "❄", "✋", "⚡", "⚙", "⏹", "⏱", "📄", "✈", "✓", "↩", "⬇", "▶", "✕", "↕", "☰", "＋", "›", "▼", "▲", "🎓", "💪", "🌲",
    )
    val AT: Map<String, Int> = ORDER.withIndex().associate { (i, s) -> s to i } + listOf("🗝" to "🔑", "🔎" to "🔍", "📷" to "📸", "📁" to "🗂", "🧽" to "🧹", "✗" to "✕", "▾" to "▼").associate { (a, b) -> a to ORDER.indexOf(b) }

    /** Цветные картинки старого стиля: icons_old.webp, 8 в ряд по 112 точек. Чего там нет, берём из плоских. */
    const val OLD_CELL = 112
    const val OLD_COLS = 8
    private val OLD_ORDER = listOf(
        "🎬", "📚", "🎧", "🎮", "🍜", "🛍", "💼", "💳", "💡", "✨", "😂", "📦",
        "🧠", "📸", "🎨", "🌐", "🔔", "🔒", "🔄", "🧡", "❓", "💬", "🔍", "🧹", "🔁", "🎲", "📊",
        "🪹", "🪺", "💎", "🏰", "🪶", "🔮", "🪙", "🔑", "💍", "👑", "🎃",
    )
    /** Номер плоского значка → номер цветной картинки. */
    val OLD: Map<Int, Int> = OLD_ORDER.withIndex().associate { (i, s) -> ORDER.indexOf(s) to i }

    /** Куски строки: обычный текст или номер картинки. */
    fun split(text: String): List<Any> {
        val out = mutableListOf<Any>()
        val plain = StringBuilder()
        var i = 0
        while (i < text.length) {
            val n = Character.charCount(text.codePointAt(i))
            val icon = AT[text.substring(i, i + n)]
            if (icon == null) plain.append(text, i, i + n) else {
                if (plain.isNotEmpty()) { out += plain.toString(); plain.clear() }
                out += icon
            }
            i += n
            // за смайликом бывает невидимый знак «рисуй цветным»
            if (icon != null && i < text.length && text[i] == '\uFE0F') i++
        }
        if (plain.isNotEmpty()) out += plain.toString()
        return out
    }

    val NAME = AT.entries.groupBy({ it.value }, { it.key }).mapValues { it.value.first() }
    val INLINE = AT.values.distinct().associate { n ->
        "i$n" to InlineTextContent(Placeholder(1.2.em, 1.2.em, PlaceholderVerticalAlign.TextCenter)) { Picture(n, Modifier.fillMaxSize(), LocalContentColor.current) }
    }
}

@Composable
private fun Picture(n: Int, modifier: Modifier, color: Color) {
    val was = if (Pal.old) Icons.OLD[n] else null
    val sheet = ImageBitmap.imageResource(if (was != null) R.drawable.icons_old else R.drawable.icons)
    val at = was ?: n
    val cell = if (was != null) Icons.OLD_CELL else Icons.CELL
    val cols = if (was != null) Icons.OLD_COLS else Icons.COLS
    Canvas(modifier) {
        val d = min(size.width, size.height)
        drawImage(
            sheet, IntOffset(at % cols * cell, at / cols * cell), IntSize(cell, cell),
            IntOffset(((size.width - d) / 2).toInt(), ((size.height - d) / 2).toInt()), IntSize(d.toInt(), d.toInt()),
            colorFilter = if (was != null) null else ColorFilter.tint(color), filterQuality = FilterQuality.High,
        )
    }
}

/** Есть ли картинка для смайлика. */
fun hasIcon(emoji: String): Boolean = Icons.AT.containsKey(emoji.removeSuffix("\uFE0F"))

/** Картинка отдельно от текста. */
@Composable
fun Ico(emoji: String, size: Dp, modifier: Modifier = Modifier, color: Color = Pal.Text) {
    val n = Icons.AT[emoji.removeSuffix("\uFE0F")] ?: return
    Picture(n, modifier.size(size), color)
}

/** Обычный текст, но смайлики в нём — наши картинки. Порядок параметров как у material3.Text. */
@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    style: TextStyle = LocalTextStyle.current,
) {
    val parts = remember(text) { Icons.split(text) }
    if (parts.none { it is Int }) {
        androidx.compose.material3.Text(text, modifier = modifier, color = color, fontSize = fontSize, fontStyle = fontStyle, fontWeight = fontWeight, fontFamily = fontFamily, letterSpacing = letterSpacing, textDecoration = textDecoration, textAlign = textAlign, lineHeight = lineHeight, overflow = overflow, softWrap = softWrap, maxLines = maxLines, minLines = minLines, style = style)
        return
    }
    val line: AnnotatedString = remember(parts) { buildAnnotatedString { parts.forEach { if (it is Int) appendInlineContent("i$it", Icons.NAME.getValue(it)) else append(it as String) } } }
    // значок красится в цвет текста, а он может прийти и отдельно, и из стиля
    val ink = color.takeOrElse { style.color.takeOrElse { LocalContentColor.current } }
    CompositionLocalProvider(LocalContentColor provides ink) {
        androidx.compose.material3.Text(line, modifier = modifier, color = color, fontSize = fontSize, fontStyle = fontStyle, fontWeight = fontWeight, fontFamily = fontFamily, letterSpacing = letterSpacing, textDecoration = textDecoration, textAlign = textAlign, lineHeight = lineHeight, overflow = overflow, softWrap = softWrap, maxLines = maxLines, minLines = minLines, inlineContent = Icons.INLINE, style = style)
    }
}
