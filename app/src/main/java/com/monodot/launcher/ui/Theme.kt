package com.monodot.launcher.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.font.FontFamily
import com.monodot.launcher.data.DotShape
import com.monodot.launcher.data.LabelFont
import com.monodot.launcher.data.Prefs
import com.monodot.launcher.data.ThemeMode

/** The launcher's colours. Monochrome, with one accent. */
@Immutable
data class Palette(
    val isDark: Boolean,
    val bg: Color,
    val fg: Color,
    val fg2: Color,
    val fg3: Color,
    val card: Color,
    val cardHigh: Color,
    val line: Color,
    val accent: Color,
    val onAccent: Color,
) {
    /** Colour of lit-but-off dots. */
    val dotOff: Color get() = fg.copy(alpha = if (isDark) 0.13f else 0.12f)
}

fun palette(dark: Boolean, accent: Color): Palette {
    val onAccent = if (accent.luminance() > 0.6f) Color.Black else Color.White
    return if (dark) Palette(
        isDark = true,
        bg = Color(0xFF000000), fg = Color(0xFFFFFFFF), fg2 = Color(0xFFB5B5B5), fg3 = Color(0xFF666666),
        card = Color(0xFF181818), cardHigh = Color(0xFF242424), line = Color(0xFF2B2B2B),
        accent = accent, onAccent = onAccent,
    ) else Palette(
        isDark = false,
        bg = Color(0xFFF1F1F1), fg = Color(0xFF000000), fg2 = Color(0xFF4A4A4A), fg3 = Color(0xFF9B9B9B),
        card = Color(0xFFFFFFFF), cardHigh = Color(0xFFE9E9E9), line = Color(0xFFDADADA),
        accent = if (accent == Color.White) Color.Black else accent, onAccent = if (accent == Color.White) Color.White else onAccent,
    )
}

private fun Color.luminance(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue

val LocalPalette = staticCompositionLocalOf { palette(true, Color(0xFFE5322D)) }
val LocalDotShape = staticCompositionLocalOf { DotShape.CIRCLE }
val LocalLabelFont = staticCompositionLocalOf { LabelFont.SANS }

fun LabelFont.family(): FontFamily = when (this) {
    LabelFont.MONO -> FontFamily.Monospace
    else -> FontFamily.Default
}

@Composable
fun isDarkTheme(prefs: Prefs): Boolean = when (prefs.themeMode) {
    ThemeMode.DARK -> true
    ThemeMode.LIGHT -> false
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
}

@Composable
fun MonodotTheme(prefs: Prefs, content: @Composable () -> Unit) {
    val dark = isDarkTheme(prefs)
    val accent = Color(prefs.accent.argb)
    val p = remember(dark, accent) { palette(dark, accent) }
    val scheme = if (dark) darkColorScheme(
        primary = p.accent, onPrimary = p.onAccent, background = p.bg, onBackground = p.fg,
        surface = p.card, onSurface = p.fg, surfaceVariant = p.cardHigh, onSurfaceVariant = p.fg2,
        surfaceContainer = p.card, surfaceContainerHigh = p.cardHigh, outline = p.line,
        secondary = p.fg, onSecondary = p.bg,
    ) else lightColorScheme(
        primary = p.accent, onPrimary = p.onAccent, background = p.bg, onBackground = p.fg,
        surface = p.card, onSurface = p.fg, surfaceVariant = p.cardHigh, onSurfaceVariant = p.fg2,
        surfaceContainer = p.card, surfaceContainerHigh = p.cardHigh, outline = p.line,
        secondary = p.fg, onSecondary = p.bg,
    )
    CompositionLocalProvider(
        LocalPalette provides p,
        LocalDotShape provides prefs.dotShape,
        LocalLabelFont provides prefs.labelFont,
    ) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

/** Draws one dot of the current dot shape. */
fun DrawScope.drawDot(shape: DotShape, color: Color, center: Offset, radius: Float) {
    when (shape) {
        DotShape.CIRCLE -> drawCircle(color, radius, center)
        DotShape.SQUARE -> {
            val r = radius * 0.9f
            drawRect(color, Offset(center.x - r, center.y - r), Size(r * 2, r * 2))
        }
        DotShape.DIAMOND -> {
            val r = radius * 1.15f
            val path = Path().apply {
                moveTo(center.x, center.y - r); lineTo(center.x + r, center.y)
                lineTo(center.x, center.y + r); lineTo(center.x - r, center.y); close()
            }
            drawPath(path, color)
        }
    }
}
