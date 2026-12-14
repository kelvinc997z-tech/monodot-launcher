package com.monodot.launcher.system

import android.os.SystemClock
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sqrt

/**
 * What your finger does to an animated Monodot wallpaper.
 *
 * Shapes are "bodies": you can grab one and drag it, fling it, or tap it, and it springs back home with a
 * wobble. Dot patterns part around your finger and get pushed by a wave where you tap.
 * Everything runs on one thread: touches and frames both arrive on the main thread.
 */
class WallTouch {
    private class Body(var x: Float, var y: Float, var r: Float) {
        var ox = 0f; var oy = 0f
        var vx = 0f; var vy = 0f
        var grabbed = false
        var ax = 0f; var ay = 0f // where on the body it was grabbed, relative to its home
        var seen = 0L
        var squash = 0f
    }

    private val bodies = HashMap<Int, Body>()
    private var frame = 0L
    private var lastStep = 0L

    // The finger, if it's down.
    private var down = false
    private var fx = 0f; private var fy = 0f
    private var fvx = 0f; private var fvy = 0f
    private var lastMove = 0L
    private var downAt = 0L
    private var downX = 0f; private var downY = 0f
    private var grabbedId: Int? = null
    private var press = 0f // 0..1, eases in while the finger is down and out after

    // Recent taps, as waves through the dots: x, y, time.
    private val waves = ArrayList<FloatArray>()
    private var size = 1000f

    /** True while anything is still moving, so the caller can draw at full speed only then. */
    fun busy(): Boolean = down || press > 0.01f || waves.isNotEmpty() ||
        bodies.values.any { it.grabbed || it.ox * it.ox + it.oy * it.oy > 0.25f || it.vx * it.vx + it.vy * it.vy > 4f }

    /** True if [x],[y] lands on a shape, so a caller can keep the touch for the wallpaper. */
    fun hits(x: Float, y: Float): Boolean = hit(x, y) != null

    private fun hit(x: Float, y: Float): Int? {
        var best: Int? = null
        var bestD = Float.MAX_VALUE
        for ((id, b) in bodies) {
            if (frame - b.seen > 2) continue
            val d = hypot(x - (b.x + b.ox), y - (b.y + b.oy))
            if (d < b.r * 1.1f && d / b.r < bestD) { bestD = d / b.r; best = id }
        }
        return best
    }

    fun touchDown(x: Float, y: Float) {
        val now = SystemClock.uptimeMillis()
        down = true
        fx = x; fy = y; fvx = 0f; fvy = 0f
        lastMove = now; downAt = now; downX = x; downY = y
        grabbedId = hit(x, y)?.also { id ->
            val b = bodies.getValue(id)
            b.grabbed = true
            b.ax = x - b.x - b.ox; b.ay = y - b.y - b.oy
            b.squash = 1f
        }
    }

    fun touchMove(x: Float, y: Float) {
        if (!down) { touchDown(x, y); return }
        val now = SystemClock.uptimeMillis()
        val dt = ((now - lastMove) / 1000f).coerceAtLeast(0.004f)
        // Smoothed so a fling's speed isn't thrown off by one jittery sample.
        fvx = fvx * 0.4f + (x - fx) / dt * 0.6f
        fvy = fvy * 0.4f + (y - fy) / dt * 0.6f
        fx = x; fy = y; lastMove = now
    }

    fun touchUp(x: Float, y: Float) {
        if (!down) return
        val now = SystemClock.uptimeMillis()
        touchMove(x, y)
        down = false
        // A finger that rested before lifting shouldn't fling.
        if (now - lastMove > 60) { fvx = 0f; fvy = 0f }
        val tap = now - downAt < 250 && hypot(x - downX, y - downY) < size * 0.03f
        val g = grabbedId?.let { bodies[it] }
        if (g != null) {
            g.grabbed = false
            if (tap) {
                // A tap knocks the shape away from your finger; it then springs back.
                var dx = g.x + g.ox - x; var dy = g.y + g.oy - y
                val l = hypot(dx, dy)
                if (l < 1f) { dx = 0f; dy = 1f } else { dx /= l; dy /= l }
                g.vx += dx * size * 1.6f; g.vy += dy * size * 1.6f
                g.squash = 1f
            } else {
                val cap = size * 6f
                g.vx = fvx.coerceIn(-cap, cap); g.vy = fvy.coerceIn(-cap, cap)
            }
        } else if (tap) {
            waves += floatArrayOf(x, y, now.toFloat())
            if (waves.size > 4) waves.removeAt(0)
            // Shapes near the tap get nudged away by it.
            for (b in bodies.values) {
                val dx = b.x + b.ox - x; val dy = b.y + b.oy - y
                val d = hypot(dx, dy).coerceAtLeast(1f)
                val k = exp(-(d / (b.r + size * 0.25f)).let { it * it }) * size * 1.2f
                b.vx += dx / d * k; b.vy += dy / d * k
            }
        }
        grabbedId = null
    }

    /** Forget everything, for a new design or screen size. */
    fun reset(w: Int, h: Int) {
        bodies.clear(); waves.clear(); down = false; grabbedId = null; press = 0f
        size = min(w, h).toFloat()
    }

    /** Moves everything forward to now. Call once per frame, before drawing. */
    fun step(w: Int, h: Int) {
        size = min(w, h).toFloat()
        frame++
        val now = SystemClock.uptimeMillis()
        val dt = if (lastStep == 0L) 0.016f else ((now - lastStep) / 1000f).coerceIn(0.001f, 0.05f)
        lastStep = now
        press = if (down && grabbedId == null) min(1f, press + dt * 7f) else (press - dt * 3f).coerceAtLeast(0f)
        waves.removeAll { now - it[2] > WAVE_LIFE }
        val it = bodies.values.iterator()
        while (it.hasNext()) {
            val b = it.next()
            if (frame - b.seen > 120) { it.remove(); continue }
            // Split the step so stiff springs stay steady at low frame rates.
            val n = 4
            val h1 = dt / n
            repeat(n) {
                if (b.grabbed) {
                    val tx = fx - b.ax - b.x; val ty = fy - b.ay - b.y
                    val k = 900f; val c = 60f
                    b.vx += (k * (tx - b.ox) - c * b.vx) * h1
                    b.vy += (k * (ty - b.oy) - c * b.vy) * h1
                } else {
                    // Underdamped, so it overshoots home once or twice: the wobble.
                    val k = 70f; val c = 5.5f
                    b.vx += (-k * b.ox - c * b.vx) * h1
                    b.vy += (-k * b.oy - c * b.vy) * h1
                }
                b.ox += b.vx * h1; b.oy += b.vy * h1
            }
            b.squash = (b.squash - dt * 3.5f).coerceAtLeast(0f)
        }
    }

    /**
     * Registers a shape whose home centre is [x],[y] with radius [r], and returns how far it is pushed
     * from home and how much bigger it should draw (it lifts a little when held, and pops when tapped).
     */
    fun body(id: Int, x: Float, y: Float, r: Float): Push {
        val b = bodies.getOrPut(id) { Body(x, y, r) }
        b.x = x; b.y = y; b.r = r; b.seen = frame
        val lift = if (b.grabbed) 0.05f else 0f
        val speed = sqrt(b.vx * b.vx + b.vy * b.vy) / size
        val scale = 1f + lift + 0.08f * b.squash * b.squash + (speed * 0.015f).coerceAtMost(0.05f)
        return Push(b.ox, b.oy, scale)
    }

    /** How far a single dot at [x],[y] is pushed: apart around the finger, and outward by tap waves. */
    fun field(x: Float, y: Float, out: FloatArray) {
        var dx = 0f; var dy = 0f
        if (press > 0f) {
            val ex = x - fx; val ey = y - fy
            val d = hypot(ex, ey)
            val r = size * 0.2f
            if (d < r * 2.5f && d > 0.5f) {
                val k = press * size * 0.07f * exp(-(d / r).let { it * it })
                dx += ex / d * k; dy += ey / d * k
            }
        }
        if (waves.isNotEmpty()) {
            val now = SystemClock.uptimeMillis().toFloat()
            for (wv in waves) {
                val age = (now - wv[2]) / WAVE_LIFE
                val ex = x - wv[0]; val ey = y - wv[1]
                val d = hypot(ex, ey)
                if (d < 0.5f) continue
                val front = age * size * 1.3f
                val k = (1f - age) * size * 0.035f * exp(-((d - front) / (size * 0.08f)).let { it * it })
                dx += ex / d * k; dy += ey / d * k
            }
        }
        out[0] = dx; out[1] = dy
    }

    /** Where the finger is while it's down and not holding a shape, with how firmly (0 to 1). */
    val fingerX: Float get() = fx
    val fingerY: Float get() = fy
    val pressed: Float get() = press

    data class Push(val dx: Float, val dy: Float, val scale: Float)

    companion object {
        private const val WAVE_LIFE = 1100f
    }
}
