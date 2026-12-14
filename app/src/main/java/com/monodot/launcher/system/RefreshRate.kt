package com.monodot.launcher.system

import android.app.Activity
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Display
import kotlin.math.abs

/**
 * Asks the screen for a refresh rate while Monodot is in front.
 * Adaptive: the phone's highest rate while you touch, scroll or swipe, then 60 Hz once nothing moves.
 * Standard: 60 Hz all the time.
 * The phone's own refresh rate setting still sets the top limit.
 */
object RefreshRate {
    @Volatile var mode = "adaptive"
    private const val IDLE_MS = 2000L
    private val handler = Handler(Looper.getMainLooper())
    private var fast = false

    fun apply(activity: Activity) {
        handler.removeCallbacksAndMessages(null)
        fast = false
        set(activity, 60f)
    }

    /** Called on every touch. */
    fun touched(activity: Activity) {
        if (mode != "adaptive") return
        if (!fast) {
            fast = true
            set(activity, Float.MAX_VALUE)
        }
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ fast = false; set(activity, 60f) }, IDLE_MS)
    }

    private fun set(activity: Activity, hz: Float) {
        runCatching {
            val window = activity.window ?: return
            @Suppress("DEPRECATION")
            val display: Display = (if (Build.VERSION.SDK_INT >= 30) activity.display else activity.windowManager.defaultDisplay) ?: return
            val current = display.mode
            val same = display.supportedModes.filter {
                it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight
            }
            val pick = if (hz == Float.MAX_VALUE) same.maxByOrNull { it.refreshRate }
            else same.minByOrNull { abs(it.refreshRate - hz) }
            val id = pick?.modeId ?: 0
            val lp = window.attributes
            val rate = pick?.refreshRate ?: 0f
            if (lp.preferredDisplayModeId == id && lp.preferredRefreshRate == rate) return
            lp.preferredDisplayModeId = id
            lp.preferredRefreshRate = rate
            window.attributes = lp
        }
    }
}
