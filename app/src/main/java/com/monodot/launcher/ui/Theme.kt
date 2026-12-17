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
    /** Colour of dot and simple icons. Plain foreground, or a wallpaper tone with Material You. */
    val icon: Color = fg,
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

/**
 * Material You: the same layout of colours, but taken from the tones Android picks from the
 * wallpaper. Surfaces get a soft tint, text stays near black or white, and icons use the accent tones.
 */
@androidx.annotation.RequiresApi(31)
fun dynamicPalette(context: android.content.Context, dark: Boolean): Palette {
    fun c(id: Int) = Color(context.getColor(id))
    return if (dark) {
        val accent = c(android.R.color.system_accent1_200)
        Palette(
            isDark = true,
            bg = c(android.R.color.system_neutral1_900), fg = c(android.R.color.system_neutral1_50), fg2 = c(android.R.color.system_neutral2_200),
            fg3 = c(android.R.color.system_neutral2_400), card = c(android.R.color.system_neutral2_800), cardHigh = c(android.R.color.system_neutral2_700),
            line = c(android.R.color.system_neutral2_700), accent = accent, onAccent = c(android.R.color.system_accent1_800),
            icon = c(android.R.color.system_accent1_100),
        )
    } else {
        val accent = c(android.R.color.system_accent1_600)
        Palette(
            isDark = false,
            bg = c(android.R.color.system_neutral1_50), fg = c(android.R.color.system_neutral1_900), fg2 = c(android.R.color.system_neutral2_700),
            fg3 = c(android.R.color.system_neutral2_500), card = c(android.R.color.system_accent2_100), cardHigh = c(android.R.color.system_neutral2_100),
            line = c(android.R.color.system_neutral2_200), accent = accent, onAccent = c(android.R.color.system_accent1_0),
            icon = c(android.R.color.system_accent1_700),
        )
    }
}

private fun Color.luminance(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue

/**
 * The launcher's colours in light or dark, for a widget that has its own setting.
 * Keeps Material You tones when that is on, and the same accent otherwise.
 */
fun Palette.withMode(dark: Boolean, prefs: Prefs): Palette {
    if (dark == isDark) return this
    val seed = if (prefs.materialYou && android.os.Build.VERSION.SDK_INT >= 31) YouColors.seed else null
    return if (seed != null) YouColors.palette(seed, dark) else palette(dark, Color(prefs.accent.argb))
}

val LocalPalette = staticCompositionLocalOf { palette(true, Color(0xFFE5322D)) }
val LocalDotShape = staticCompositionLocalOf { DotShape.CIRCLE }
val LocalLabelFont = staticCompositionLocalOf { LabelFont.SANS }

@Composable
fun LabelFont.family(): FontFamily = when (this) {
    LabelFont.MONO -> FontFamily.Monospace
    else -> LocalAppFont.current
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
    val context = androidx.compose.ui.platform.LocalContext.current
    // The configuration changes when the wallpaper colours do, so this picks up a new wallpaper.
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    val you = prefs.materialYou && android.os.Build.VERSION.SDK_INT >= 31
    // Android rebuilds the screen when the phone's language changes, so "System" switches straight away.
    val lang = I18n.pick(prefs.language, config.locales[0]?.language)
    if (I18n.lang != lang) I18n.lang = lang
    // Monodot's own reading of the wallpaper comes first, then the colours Android reports for it,
    // and only then the phone's system colours, which some phones don't change with the wallpaper.
    val fallback = remember(you, config) { if (you) YouColors.stored(context) ?: YouColors.fromSystem(context) else null }
    val seed = if (you) YouColors.seed ?: fallback else null
    val p = remember(dark, accent, you, config, seed) {
        when {
            !you -> palette(dark, accent)
            seed != null -> YouColors.palette(seed, dark)
            else -> runCatching { dynamicPalette(context, dark) }.getOrElse { palette(dark, accent) }
        }
    }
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
    val rev = Fonts.revision.intValue
    val appFont = remember(prefs.appFont, rev) { Fonts.family(context, prefs.appFont, Fonts.APP) }
    val type = remember(appFont) {
        val b = androidx.compose.material3.Typography()
        fun androidx.compose.ui.text.TextStyle.f() = copy(fontFamily = appFont)
        androidx.compose.material3.Typography(
            displayLarge = b.displayLarge.f(), displayMedium = b.displayMedium.f(), displaySmall = b.displaySmall.f(),
            headlineLarge = b.headlineLarge.f(), headlineMedium = b.headlineMedium.f(), headlineSmall = b.headlineSmall.f(),
            titleLarge = b.titleLarge.f(), titleMedium = b.titleMedium.f(), titleSmall = b.titleSmall.f(),
            bodyLarge = b.bodyLarge.f(), bodyMedium = b.bodyMedium.f(), bodySmall = b.bodySmall.f(),
            labelLarge = b.labelLarge.f(), labelMedium = b.labelMedium.f(), labelSmall = b.labelSmall.f(),
        )
    }
    val widgetFont = remember(prefs.widgetFont, appFont, rev) { Fonts.widgetFamily(context, prefs.widgetFont, appFont) }
    CompositionLocalProvider(
        LocalPalette provides p,
        LocalDotShape provides prefs.dotShape,
        LocalLabelFont provides prefs.labelFont,
        LocalAppFont provides appFont,
        LocalWidgetFont provides widgetFont,
        LocalWidgetDots provides (prefs.widgetFont == "dots"),
    ) {
        MaterialTheme(colorScheme = scheme, typography = type, content = content)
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
