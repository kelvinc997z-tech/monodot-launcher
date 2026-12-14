package com.monodot.launcher.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val EMPTY = DotLayout(emptyList())

/**
 * Draws [text] as round dots on a 7-row grid.
 *
 * When [animate] is true, a change of text sweeps across the grid: dots that switch on grow in
 * and dots that switch off shrink away, column by column, left to right.
 * Changing [introKey] replays a sweep from a blank grid (used when the home screen reappears).
 */
@Composable
fun DotMatrixText(
    text: String,
    modifier: Modifier = Modifier,
    dotPitch: Dp = 4.dp,
    color: Color = Color.White,
    offColor: Color = Color.Transparent,
    dotRatio: Float = 0.78f,
    animate: Boolean = false,
    introKey: Any? = null,
    durationMillis: Int = 650,
) {
    val target = remember(text) { DotFont.layout(text) }
    var shown by remember { mutableStateOf(target) }
    var previous by remember { mutableStateOf<DotLayout?>(null) }
    val progress = remember { Animatable(1f) }

    LaunchedEffect(target) {
        if (target !== shown) {
            if (animate) {
                previous = shown
                shown = target
                progress.snapTo(0f)
                progress.animateTo(1f, tween(durationMillis, easing = LinearEasing))
                previous = null
            } else {
                shown = target
                previous = null
            }
        }
    }
    LaunchedEffect(introKey) {
        if (introKey != null) {
            previous = EMPTY
            progress.snapTo(0f)
            progress.animateTo(1f, tween(durationMillis, easing = LinearEasing))
            previous = null
        }
    }

    val layout = shown
    val cols = layout.columns
    Canvas(
        modifier
            .size(dotPitch * cols, dotPitch * DotFont.ROWS)
            .semantics { contentDescription = text }
    ) {
        if (cols == 0) return@Canvas
        val pitch = size.height / DotFont.ROWS
        val radius = pitch * dotRatio / 2f
        val p = progress.value
        val prev = previous
        for (c in 0 until cols) {
            for (r in 0 until DotFont.ROWS) {
                val now = layout.isOn(c, r)
                val was = prev?.isOn(c, r) ?: now
                val level = if (was == now) {
                    if (now) 1f else 0f
                } else {
                    val start = (c.toFloat() / cols) * 0.5f + r * 0.02f
                    val local = ((p - start) / 0.38f).coerceIn(0f, 1f)
                    if (now) local else 1f - local
                }
                val center = Offset(c * pitch + pitch / 2f, r * pitch + pitch / 2f)
                if (offColor.alpha > 0f) drawCircle(offColor, radius, center)
                if (level > 0f) {
                    drawCircle(
                        color = color.copy(alpha = color.alpha * level),
                        radius = radius * (0.5f + 0.5f * level),
                        center = center,
                    )
                }
            }
        }
    }
}
