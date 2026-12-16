package com.monodot.launcher.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import com.monodot.launcher.data.AppEntry

/**
 * An app being carried from the drawer to the home screen. The drawer starts it, the launcher
 * draws the icon under your finger, and the home screen says where it would land and places it.
 */
@Stable
class AppDragState {
    var app by mutableStateOf<AppEntry?>(null)
        private set
    /** Where the finger is, in window pixels. */
    var pos by mutableStateOf(Offset.Zero)
        private set
    /** How far above the finger the carried icon is drawn, so where it lands matches what you see. */
    var liftPx = 0f
    /** True while the home screen draws the carried app itself, so the launcher doesn't draw a second one. */
    var homeDraws by mutableStateOf(false)
    /** The middle of the carried icon as drawn: what aims at a cell, a folder or another app. */
    val aim: Offset get() = Offset(pos.x, pos.y - liftPx)

    /** Called when a drag begins (the launcher closes the drawer). */
    var onStart: () -> Unit = {}
    /** Set by the home screen: places the app at the finger's position. True when it landed as its own icon. */
    var onDrop: ((AppEntry, Offset) -> Boolean)? = null

    /** After you let go, the app glides from [settleFrom] into its new spot; null once it has landed. */
    var settling by mutableStateOf<AppEntry?>(null)
        private set
    var settleFrom = Offset.Zero
        private set
    fun settleDone() { settling = null }

    /** The folder the app is being dragged out of, or null when it comes from the drawer. */
    var fromFolder by mutableStateOf<Long?>(null)
        private set

    val active: Boolean get() = app != null

    fun start(a: AppEntry, at: Offset, folder: Long? = null) { pos = at; fromFolder = folder; app = a; onStart() }
    fun move(at: Offset) { pos = at }
    fun drop() {
        val a = app ?: return
        val at = pos
        val landed = runCatching { onDrop?.invoke(a, aim) == true }.getOrDefault(false)
        if (landed) { settleFrom = at; settling = a }
        app = null
        fromFolder = null
    }
    fun cancel() { app = null; fromFolder = null }
}

/**
 * Tap to open. Hold and the menu opens, as it always did. Move while holding and the menu closes
 * and the app is carried out of the drawer.
 * Before the hold, moving the finger lets the list scroll as usual.
 */
fun Modifier.drawerItemGestures(
    app: AppEntry,
    drag: AppDragState,
    interaction: MutableInteractionSource?,
    onTap: () -> Unit,
    onHeld: () -> Unit,
    onMenu: () -> Unit,
    onDragOut: () -> Unit = {},
    folder: Long? = null,
): Modifier {
    val coords = arrayOfNulls<LayoutCoordinates>(1)
    return this
        .onPlaced { coords[0] = it }
        .pointerInput(app.key) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val press = PressInteraction.Press(down.position)
                interaction?.tryEmit(press)
                val slop = viewConfiguration.touchSlop
                // A touch that lands while things are moving only stops them; a tap must also stay still.
                val busyAtDown = TapGuard.busy()
                var far = 0f
                fun window(p: Offset): Offset = coords[0]?.takeIf { it.isAttached }?.localToWindow(p) ?: p
                // Before the hold: a tap, a scroll (someone else's), or the hold itself (null).
                val early = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    var outcome = "cancel"
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (ch.isConsumed) break
                        val d = (ch.position - down.position).getDistance()
                        if (d > far) far = d
                        if (!ch.pressed) { if (!busyAtDown && far <= slop * TapGuard.TAP_SHARE) outcome = "tap"; break }
                        if (d > slop) break
                    }
                    outcome
                }
                if (early != null) {
                    interaction?.tryEmit(PressInteraction.Release(press))
                    if (early == "tap") onTap()
                    return@awaitEachGesture
                }
                onHeld()
                var dragging = false
                var lifted = false
                try {
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) { lifted = true; break }
                        ch.consume()
                        if (!dragging && (ch.position - down.position).getDistance() > slop * 1.5f) {
                            dragging = true
                            interaction?.tryEmit(PressInteraction.Release(press))
                            onDragOut()
                            drag.start(app, window(ch.position), folder)
                        }
                        if (dragging) drag.move(window(ch.position))
                    }
                } finally {
                    if (!dragging) interaction?.tryEmit(PressInteraction.Release(press))
                    when {
                        dragging && lifted -> drag.drop()
                        dragging -> drag.cancel()
                        lifted -> onMenu()
                    }
                }
            }
        }
}

/** Where each app icon on home sits, so an app you let go of can glide into it. */
object IconSpots {
    val map = HashMap<String, LayoutCoordinates>()
}
