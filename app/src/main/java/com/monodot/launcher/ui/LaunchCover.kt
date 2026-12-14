package com.monodot.launcher.ui

import android.graphics.Rect
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.delay

/**
 * While Android lets go of accessibility before an app opens, the launcher plays its own opening:
 * a panel grows from the icon to fill the screen, and the app then fades in over it. This hides
 * the short wait, the blur switching off, and the drawer closing.
 */
object LaunchCover {
    /** Where the panel grows from, in screen pixels. Null grows from the middle. */
    var from by mutableStateOf<Rect?>(null)
        private set
    var showing by mutableStateOf(false)
        private set
    /** Counts each new opening, so the animation restarts. */
    var key by mutableStateOf(0)
        private set

    fun start(bounds: Rect?) { from = bounds; key++; showing = true }
    fun clear() { showing = false }
}

@Composable
fun LaunchCoverLayer() {
    if (!LaunchCover.showing) return
    val p = LocalPalette.current
    val grow = remember(LaunchCover.key) { Animatable(0f) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(LaunchCover.key) {
        grow.animateTo(1f, tween(170, easing = FastOutSlowInEasing))
        // If the app never shows (it failed to open), don't leave the screen covered.
        delay(4000)
        LaunchCover.clear()
    }
    Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionOnScreen() }) {
        Canvas(Modifier.fillMaxSize()) {
            val t = grow.value
            val r = LaunchCover.from
            val sl = if (r != null) r.left - origin.x else size.width * 0.4f
            val st = if (r != null) r.top - origin.y else size.height * 0.45f
            val sr = if (r != null) r.right - origin.x else size.width * 0.6f
            val sb = if (r != null) r.bottom - origin.y else size.height * 0.55f
            val l = lerp(sl, 0f, t); val top = lerp(st, 0f, t)
            val rr = lerp(sr, size.width, t); val b = lerp(sb, size.height, t)
            val corner = lerp((sr - sl) / 2f, 28f, t)
            drawRoundRect(
                p.bg.copy(alpha = lerp(0.5f, 1f, t).coerceIn(0f, 1f)),
                topLeft = Offset(l, top),
                size = Size(rr - l, b - top),
                cornerRadius = CornerRadius(corner, corner),
            )
        }
    }
}
