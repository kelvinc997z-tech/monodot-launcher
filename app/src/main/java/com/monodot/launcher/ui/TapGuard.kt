package com.monodot.launcher.ui

import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

/**
 * Keeps brushes and swipes from opening apps. A tap only counts when the finger barely moved,
 * and not when it landed while the drawer was moving or a list was still scrolling or flinging
 * (that touch is meant to stop the motion, not to open whatever is under it).
 */
object TapGuard {
    @Volatile private var quietUntil = 0L

    /** Something on screen is moving; taps that start in the next [ms] are ignored. */
    fun hold(ms: Long = 180) {
        val until = SystemClock.uptimeMillis() + ms
        if (until > quietUntil) quietUntil = until
    }

    fun busy() = SystemClock.uptimeMillis() < quietUntil

    /** How far a finger may move, as a share of the system's touch slop, and still be a tap. */
    const val TAP_SHARE = 0.5f
}

/** What one finger did on an item, read when its click fires. */
class TapTrack {
    internal var start = Offset.Zero
    internal var far = 0f
    internal var limit = Float.MAX_VALUE
    internal var busyAtDown = false

    /** True when the last touch was a clean, still tap. */
    fun allows(): Boolean = !busyAtDown && far <= limit
}

/** Watches each touch on this item without taking it, so [TapTrack.allows] can judge the click. */
fun Modifier.trackTap(t: TapTrack): Modifier = this.pointerInput(t) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        t.start = down.position
        t.far = 0f
        t.limit = viewConfiguration.touchSlop * TapGuard.TAP_SHARE
        t.busyAtDown = TapGuard.busy()
        while (true) {
            val ev = awaitPointerEvent(PointerEventPass.Initial)
            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
            val d = (ch.position - t.start).getDistance()
            if (d > t.far) t.far = d
            if (!ch.pressed) break
        }
    }
}

/** A plain click that ignores brushes, swipes and touches that only stop a moving list. */
fun Modifier.guardedClick(onClick: () -> Unit): Modifier = composed {
    val t = androidx.compose.runtime.remember { TapTrack() }
    this.trackTap(t).clickable { if (t.allows()) onClick() }
}
