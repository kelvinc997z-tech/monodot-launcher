package com.monodot.launcher.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object Mono {
    val Black = Color(0xFF000000)
    val White = Color(0xFFFFFFFF)
    val Grey1 = Color(0xFF0E0E0E)
    val Grey2 = Color(0xFF161616)
    val Grey3 = Color(0xFF242424)
    val Grey4 = Color(0xFF3A3A3A)
    val Text2 = Color(0xFFB5B5B5)
    val Text3 = Color(0xFF7A7A7A)
    /** The one accent, used only for warnings such as a low battery. */
    val Alert = Color(0xFFFF4B3E)
    val IconDisc = Color(0xFF1B1B1B)
}

private val colors = darkColorScheme(
    primary = Mono.White,
    onPrimary = Mono.Black,
    secondary = Mono.Text2,
    onSecondary = Mono.Black,
    background = Mono.Black,
    onBackground = Mono.White,
    surface = Mono.Grey1,
    onSurface = Mono.White,
    surfaceVariant = Mono.Grey2,
    onSurfaceVariant = Mono.Text2,
    outline = Mono.Grey4,
    outlineVariant = Mono.Grey3,
    surfaceContainerLowest = Mono.Black,
    surfaceContainerLow = Mono.Grey1,
    surfaceContainer = Mono.Grey2,
    surfaceContainerHigh = Mono.Grey2,
    surfaceContainerHighest = Mono.Grey3,
    surfaceBright = Mono.Grey3,
    surfaceDim = Mono.Black,
    error = Mono.Alert,
)

@Composable
fun MonodotTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, typography = Typography(), content = content)
}
