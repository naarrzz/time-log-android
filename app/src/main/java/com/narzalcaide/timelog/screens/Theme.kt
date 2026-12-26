package com.narzalcaide.timelog.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.narzalcaide.timelog.R

/** The page's colors (:root in index.html), so nothing changes when one gives way to the other. */
@Immutable
internal data class Look(
    val bg: Color, val surface: Color, val ink: Color, val soft: Color, val line: Color, val fill: Color,
    /** The one accent: Stop, the open tab, links. [spark]: the same orange for marks, brighter than text can be. */
    val accent: Color, val spark: Color, val btn: Color, val btnInk: Color, val pick: Color, val edge: Color, val warn: Color,
    val toast: Color, val toastInk: Color, val toastLine: Color, val dark: Boolean,
) {
    val sheen = if (dark) Color(0x12FFFFFF) else Color(0x47FFFFFF)
    val glassEdge = if (dark) Color(0x24FFFFFF) else Color(0x8CFFFFFF)
    val glassTop = if (dark) Color(0x38FFFFFF) else Color(0xCCFFFFFF)
    /** How much stronger colors get behind glass. Cream turns yellow when pushed further. */
    val vivid = if (dark) 2f else 1.2f

    /** An activity's color for a bar or a mark. */
    fun mark(c: Cat?): Color = if (c == null) Color.Transparent else if (dark) c.mark else c.c
    fun tint(c: Color, k: Float = .14f): Color = lerp(surface, c, k)
}

internal object Looks {
    val light = Look(
        bg = Color(0xFFF7F5EB), surface = Color.White, ink = Color(0xFF16201D), soft = Color(0xFF55605A), line = Color(0xFFDCDBD0), fill = Color(0x21606C58),
        accent = Color(0xFFAB3B0B), spark = Color(0xFFE8622C), btn = Color(0xFF16201D), btnInk = Color(0xFFF7F5EB), pick = Color.White, edge = Color(0x14283228),
        warn = Color(0xFFAB0011), toast = Color(0xFF232C29), toastInk = Color(0xFFF7F5EB), toastLine = Color(0xFF46524D), dark = false,
    )
    val dark = Look(
        bg = Color(0xFF0F1413), surface = Color(0xFF1A2220), ink = Color(0xFFF7F5EB), soft = Color(0xFFA3AEA8), line = Color(0xFF303A36), fill = Color(0x21BECDC3),
        accent = Color(0xFFFF9A62), spark = Color(0xFFFF8A4C), btn = Color(0xFFF7F5EB), btnInk = Color(0xFF16201D), pick = Color(0xFF46524D), edge = Color(0x24C8D7CD),
        warn = Color(0xFFFF7A72), toast = Color(0xFF2F3935), toastInk = Color(0xFFF7F5EB), toastLine = Color(0xFF46524D), dark = true,
    )
    val dim = Look(
        bg = Color(0xFF1E2624), surface = Color(0xFF2A3431), ink = Color(0xFFF3F1E8), soft = Color(0xFFB3BDB7), line = Color(0xFF404B47), fill = Color(0x26BECDC3),
        accent = Color(0xFFFFBD96), spark = Color(0xFFFF8A4C), btn = Color(0xFFF3F1E8), btnInk = Color(0xFF16201D), pick = Color(0xFF55625D), edge = Color(0x1FC8D7CD),
        warn = Color(0xFFFFA49E), toast = Color(0xFF3B4743), toastInk = Color(0xFFF7F5EB), toastLine = Color(0xFF55625D), dark = true,
    )

    fun of(theme: String, night: Boolean) = when (theme) { "light" -> light; "dim" -> dim; "dark" -> dark; else -> if (night) dark else light }
}

internal val LocalLook = staticCompositionLocalOf { Looks.light }

@Composable
internal fun TimeLogTheme(theme: String, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalLook provides Looks.of(theme, isSystemInDarkTheme()), content = content)

// MARK: type

/** Inter (res/font/inter.ttf holds every weight). [big]: its cut for titles. */
@OptIn(ExperimentalTextApi::class)
private fun inter(big: Boolean) = FontFamily(listOf(400, 500, 600, 700).map {
    Font(R.font.inter, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it), FontVariation.Setting("opsz", if (big) 32f else 14f)))
})
private val Small = inter(false)
private val Big = inter(true)

/**
 * A text style at one of the page's sizes. Inter's letters are a little bigger than the iPhone's, so they're drawn at 97% (98.5% for
 * titles), the same as look.css does. [line]: the line's height next to the size.
 */
internal fun type(size: Float, weight: Int = 400, color: Color = Color.Unspecified, big: Boolean = false, spacing: Float = 0f, line: Float = 1.3f, digits: Boolean = false, align: TextAlign = TextAlign.Unspecified, breaks: LineBreak = LineBreak.Paragraph) = TextStyle(
    color = color, fontSize = (size * if (big) .985f else .97f).sp, fontWeight = FontWeight(weight), fontFamily = if (big) Big else Small, letterSpacing = spacing.em,
    fontFeatureSettings = if (digits) "tnum" else null, lineHeight = (size * line).sp, textAlign = align, lineBreak = breaks,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None), platformStyle = PlatformTextStyle(includeFontPadding = false),
)

@Composable
internal fun T(
    text: String, size: Float, weight: Int = 400, color: Color = LocalLook.current.ink, modifier: Modifier = Modifier, big: Boolean = false, spacing: Float = 0f, line: Float = 1.3f,
    digits: Boolean = false, align: TextAlign = TextAlign.Unspecified, lines: Int = Int.MAX_VALUE, wrap: Boolean = true, heading: Boolean = false,
) = BasicText(text, modifier, type(size, weight, color, big, spacing, line, digits, align, if (heading) LineBreak.Heading else LineBreak.Paragraph), overflow = TextOverflow.Ellipsis, softWrap = wrap, maxLines = lines)

@Composable
internal fun T(text: AnnotatedString, size: Float, weight: Int = 400, color: Color = LocalLook.current.ink, modifier: Modifier = Modifier, line: Float = 1.3f, digits: Boolean = false, lines: Int = Int.MAX_VALUE) =
    BasicText(text, modifier, type(size, weight, color, line = line, digits = digits), overflow = TextOverflow.Ellipsis, maxLines = lines)

/** A heading over a card. */
@Composable
internal fun Heading(text: String, modifier: Modifier = Modifier, size: Float = 18f) = T(text, size, 700, modifier = modifier, big = true, spacing = .004f, heading = true)

private val COUNT = Regex("(?<=\\d) (?=(h|m|x|mins?|hours?|days?|oras)\\b)")

/** Keeps the last two words together, so none is left alone on the last line, and a number with what it counts. */
internal fun String.tied(): String {
    val s = replace(COUNT, "\u00a0")
    val at = s.lastIndexOf(' ')
    return if (at <= 0 || s.length - at > 14 || s.count { it == ' ' } < 3) s else s.replaceRange(at, at + 1, "\u00a0")
}

// MARK: motion

/** The app's springs, so everything moves the same way and keeps its speed when it's interrupted. */
internal object Motion {
    /** Things that travel: a sheet, a row. No bounce. */
    fun <T> move(threshold: T? = null) = spring(Spring.DampingRatioNoBouncy, 380f, threshold)
    /** What a finger let go of. */
    fun <T> drop(threshold: T? = null) = spring(.8f, 380f, threshold)
    /** What's under the finger: a press, the tab bar's pill. */
    fun <T> snap(threshold: T? = null) = spring(.7f, 560f, threshold)
    fun <T> fade() = spring<T>(Spring.DampingRatioNoBouncy, 700f)
    fun <T> gone() = spring<T>(Spring.DampingRatioNoBouncy, 2200f)
}
