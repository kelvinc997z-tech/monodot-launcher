package com.monodot.launcher.system

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.DisplayMetrics
import android.view.WindowManager
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Monodot's own wallpapers, drawn as dot patterns at the phone's screen size. */
enum class StockWallpaper(val label: String, val light: Boolean = false) {
    STACK("Stack", light = true),
    TOTEM("Totem"),
    DRIFT("Drift", light = true),
    GLOW("Glow"),
    MONOLITH("Monolith"),
    ARCS("Arcs"),
    DUNE("Dune"),
    SPLIT("Split"),
    PRISM("Prism"),
    MIST("Mist", light = true),
    ECLIPSE("Eclipse"),
    FIELD("Field"),
    HALFTONE("Halftone"),
    ORBIT("Orbit"),
    HORIZON("Horizon"),
    RIPPLE("Ripple"),
    SCATTER("Scatter"),
    SIGNAL("Signal"),
    PAPER("Paper", light = true),
    CHALK("Chalk", light = true),
    VOID("Void");

    /** Draws this wallpaper at [w]x[h] pixels with [accent] (ARGB) as the highlight colour. */
    fun render(w: Int, h: Int, accent: Int): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        paint(Canvas(bmp), w, h, accent, 0f, withGrain = true)
        return bmp
    }

    /**
     * Draws this wallpaper onto [c] as it looks [t] seconds into its motion. At 0 it is the still picture.
     * Without [withGrain] the film grain is left out (it is costly to make every frame) and its strength
     * is returned instead, so a caller can lay a ready-made grain layer on top.
     */
    fun paint(c: Canvas, w: Int, h: Int, accent: Int, t: Float, withGrain: Boolean): Grain? {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val bg = if (light) Color.rgb(236, 234, 229) else Color.rgb(6, 6, 6)
        val ink = if (light) Color.rgb(20, 20, 20) else Color.rgb(235, 235, 235)
        c.drawColor(bg)
        // Pitch scales with the screen so the pattern looks the same on any phone.
        val pitch = min(w, h) / 34f
        val maxR = pitch * 0.42f
        var grainOut: Grain? = null
        val tau = (2 * PI).toFloat()

        /** A slow swing that is exactly 0 at the start, so the still picture is the first frame. */
        fun s(period: Float, phase: Float = 0f) = sin(tau * t / period + phase) - sin(phase)
        fun g(amount: Float, dark: Boolean = false) {
            if (withGrain) grain(c, w, h, amount, dark) else grainOut = Grain(amount, dark)
        }
        fun dot(x: Float, y: Float, r: Float, color: Int, a: Float = 1f) {
            if (r <= 0.3f || a <= 0.01f) return
            paint.color = color
            paint.alpha = (a.coerceIn(0f, 1f) * 255).toInt()
            c.drawCircle(x, y, r, paint)
        }
        fun grid(block: (x: Float, y: Float, u: Float, v: Float) -> Unit) {
            val cols = (w / pitch).toInt() + 2
            val rows = (h / pitch).toInt() + 2
            for (j in 0 until rows) for (i in 0 until cols) {
                val x = i * pitch + pitch / 2f
                val y = j * pitch + pitch / 2f
                block(x, y, x / w, y / h)
            }
        }

        when (this) {
            STACK, TOTEM -> {
                val dark = this == TOTEM
                c.drawColor(if (dark) Color.rgb(10, 10, 10) else Color.rgb(176, 176, 174))
                val solid = if (dark) Color.rgb(214, 214, 210) else Color.rgb(58, 58, 58)
                val soft = if (dark) Color.rgb(150, 150, 146) else Color.rgb(112, 112, 110)
                val u = w * 0.3f
                val cx = w * (if (dark) 0.54f else 0.47f)
                // Each piece floats on its own slow swing, so the stack gently rearranges itself.
                val top = h * 0.17f + u * 0.05f * s(11f)
                val bx = u * 0.06f * s(14f, 1f)
                shape(c, Shp.RECT, cx - 0.62f * u + bx, top, cx + 0.5f * u + bx, top + 0.42f * u, 0f, top, 0f, top + 0.42f * u, transparent(solid), solid, blur = u * 0.05f)
                val dy = h * 0.17f + 0.94f * u + u * 0.04f * s(9f, 2f)
                shape(c, Shp.CIRCLE, cx - 0.52f * u, dy - 0.52f * u, cx + 0.52f * u, dy + 0.52f * u, 0f, 0f, 0f, 0f, solid, solid)
                val hx = cx + u * 0.07f * s(13f, 3f)
                shape(c, Shp.HALF_RIGHT, hx, dy - 0.1f * u, hx + 0.6f * u, dy + 1.1f * u, hx, 0f, hx + 0.6f * u, 0f, soft, transparent(soft))
                val pt = h * 0.17f + 1.56f * u + u * 0.05f * s(10f, 4f)
                shape(c, Shp.PILL, cx - 0.47f * u, pt, cx + 0.47f * u, pt + 2.0f * u, 0f, pt, 0f, pt + 2.0f * u, soft, transparent(soft))
                val pale = if (dark) Color.rgb(70, 70, 68) else Color.rgb(205, 205, 203)
                val px = u * 0.08f * s(8f, 5f)
                shape(c, Shp.CIRCLE, cx - 0.62f * u + px, pt + 0.75f * u, cx + 0.06f * u + px, pt + 1.43f * u, cx - 0.62f * u + px, 0f, cx + 0.06f * u + px, 0f, pale, transparent(pale))
                hair(c, cx + bx, top - 0.1f * u, u * 0.36f, if (dark) Color.argb(110, 255, 255, 255) else Color.argb(110, 0, 0, 0), w)
                hair(c, cx, pt, u * 0.3f, if (dark) Color.argb(90, 255, 255, 255) else Color.argb(90, 0, 0, 0), w)
                hair(c, cx, pt + 1.1f * u, u * 0.3f, if (dark) Color.argb(90, 255, 255, 255) else Color.argb(90, 0, 0, 0), w)
                dot(cx + 0.62f * u, pt + 1.7f * u, w * 0.012f * (1f + 0.25f * s(3f)), accent)
                g(0.13f)
            }
            DRIFT -> {
                vertical(c, w, h, Color.rgb(214, 213, 209), Color.rgb(170, 170, 167))
                val u = w * 0.3f
                val dark = Color.rgb(44, 44, 44)
                val mid = Color.rgb(120, 120, 118)
                // The shapes drift past each other, each on its own path.
                val dx = w * 0.05f * s(17f); val dyy = h * 0.02f * s(13f, 1f)
                shape(c, Shp.CIRCLE, w * 0.42f + dx, h * 0.08f + dyy, w * 1.12f + dx, h * 0.08f + w * 0.7f + dyy, 0f, h * 0.08f + dyy, 0f, h * 0.08f + w * 0.7f + dyy, dark, transparent(dark))
                val py = h * 0.47f
                val pxo = w * 0.07f * s(12f, 2f)
                shape(c, Shp.PILL, w * 0.08f + pxo, py, w * 0.82f + pxo, py + 0.5f * u, w * 0.82f + pxo, 0f, w * 0.08f + pxo, 0f, mid, transparent(mid))
                val sy = u * 0.15f * s(10f, 3f)
                shape(c, Shp.RECT, w * 0.14f, h * 0.66f + sy, w * 0.14f + 0.9f * u, h * 0.66f + 0.9f * u + sy, 0f, 0f, 0f, 0f, dark, dark, blur = u * (0.12f + 0.04f * s(7f)))
                val qy = u * 0.1f * s(9f, 1.5f)
                shape(c, Shp.HALF_RIGHT, w * 0.56f, h * 0.7f + qy, w * 0.56f + 0.6f * u, h * 0.7f + 1.2f * u + qy, 0f, 0f, 0f, 0f, accent, accent)
                hair(c, w * 0.77f + dx, h * 0.08f + w * 0.35f + dyy, u * 0.32f, Color.argb(110, 255, 255, 255), w)
                hair(c, w * 0.45f + pxo, py + 0.25f * u, u * 0.28f, Color.argb(100, 0, 0, 0), w)
                hair(c, w * 0.14f + 0.45f * u, h * 0.66f + 0.45f * u + sy, u * 0.3f, Color.argb(120, 255, 255, 255), w)
                g(0.12f)
            }
            GLOW -> {
                c.drawColor(Color.rgb(4, 4, 4))
                // The light wanders and breathes.
                softGlow(c, w * (0.15f + 0.06f * s(19f)), h * (0.88f + 0.03f * s(15f, 1f)), w * (1.1f + 0.08f * s(11f, 2f)), accent, 0.55f + 0.07f * s(7f))
                softGlow(c, w * (0.95f + 0.04f * s(23f, 3f)), h * 0.05f, w * 0.7f, Color.WHITE, 0.10f + 0.03f * s(13f))
                g(0.10f)
            }
            MONOLITH -> {
                vertical(c, w, h, Color.rgb(22, 22, 22), Color.rgb(2, 2, 2))
                val pw = w * 0.42f; val ph = h * 0.52f
                val l = w * 0.29f; val tp = h * 0.2f
                val rect = android.graphics.RectF(l, tp, l + pw, tp + ph)
                val r = pw * 0.5f
                // A sheen slides slowly down the surface.
                val sh = ph * 0.45f * s(12f)
                paint.shader = android.graphics.LinearGradient(l, tp + sh, l + pw, tp + ph + sh, Color.argb(70, 255, 255, 255), Color.argb(8, 255, 255, 255), android.graphics.Shader.TileMode.MIRROR)
                c.drawRoundRect(rect, r, r, paint)
                paint.shader = null
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = w / 360f
                paint.color = Color.argb(90, 255, 255, 255)
                c.drawRoundRect(rect, r, r, paint)
                paint.style = Paint.Style.FILL
                dot(l + pw * 0.5f, tp + ph + h * 0.06f, w * 0.018f, accent, 1f + 0.2f * s(4f) - 0.2f)
                g(0.09f)
            }
            ARCS -> {
                c.drawColor(Color.rgb(6, 6, 6))
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = w / 260f
                val cx = w * 1.05f; val cy = h * 1.02f
                // The rings travel outward, the accent ring among them.
                val n = 16
                val shift = (t / 7f) % 1f
                for (k in 0 until n) {
                    val pos = k + shift
                    val rr = w * 0.12f * pos
                    if (rr < 1f) continue
                    val fadeIn = (pos / 1.2f).coerceIn(0f, 1f)
                    val alpha = ((200 - pos * 11).coerceAtLeast(40f) * fadeIn * (1f - ((pos - n + 2) / 2f).coerceIn(0f, 1f))).toInt()
                    val isAccent = ((k - (t / 7f).toInt()) % n + n) % n == 9
                    paint.color = if (isAccent) accent else Color.argb(alpha, 235, 235, 235)
                    if (isAccent) paint.alpha = (255 * fadeIn).toInt()
                    c.drawCircle(cx, cy, rr, paint)
                }
                paint.style = Paint.Style.FILL
                g(0.06f)
            }
            DUNE -> {
                vertical(c, w, h, Color.rgb(30, 30, 30), Color.rgb(4, 4, 4))
                val layers = 6
                for (i in 0 until layers) {
                    val base = h * (0.45f + i * 0.1f)
                    val amp = h * (0.05f - i * 0.004f)
                    val path = android.graphics.Path()
                    path.moveTo(0f, h.toFloat())
                    var x = 0f
                    // Each layer rolls at its own pace, nearer ones faster.
                    val roll = t * (0.18f + i * 0.07f)
                    while (x <= w) {
                        val y = base + amp * sin(x / w * PI.toFloat() * (1.3f + i * 0.35f) + i * 1.1f + roll)
                        if (x == 0f) path.lineTo(0f, y) else path.lineTo(x, y)
                        x += w / 60f
                    }
                    path.lineTo(w.toFloat(), h.toFloat()); path.close()
                    val gr = 70 - i * 11
                    paint.color = Color.rgb(gr.coerceAtLeast(6), gr.coerceAtLeast(6), gr.coerceAtLeast(6))
                    c.drawPath(path, paint)
                }
                dot(w * 0.74f, h * (0.3f + 0.012f * s(16f)), w * 0.06f, accent)
                g(0.10f)
            }
            SPLIT -> {
                c.drawColor(Color.rgb(8, 8, 8))
                paint.color = Color.rgb(232, 230, 225)
                c.drawRect(0f, h * 0.5f, w.toFloat(), h.toFloat(), paint)
                val r = w * 0.32f
                // The disc turns slowly, one full turn a minute.
                val turn = (t * 6f) % 360f
                paint.color = Color.rgb(232, 230, 225)
                c.drawArc(w * 0.5f - r, h * 0.5f - r, w * 0.5f + r, h * 0.5f + r, 180f + turn, 180f, true, paint)
                paint.color = Color.rgb(8, 8, 8)
                c.drawArc(w * 0.5f - r, h * 0.5f - r, w * 0.5f + r, h * 0.5f + r, turn, 180f, true, paint)
                dot(w * 0.5f, h * 0.5f, w * 0.025f, accent)
                g(0.07f)
            }
            PRISM -> {
                vertical(c, w, h, Color.rgb(60, 60, 62), Color.rgb(6, 6, 6))
                // The edge tilts back and forth.
                val ly = h * (0.62f + 0.03f * s(16f))
                val ry = h * (0.38f - 0.03f * s(16f))
                val path = android.graphics.Path().apply {
                    moveTo(0f, ly); lineTo(w.toFloat(), ry); lineTo(w.toFloat(), h.toFloat()); lineTo(0f, h.toFloat()); close()
                }
                paint.shader = android.graphics.LinearGradient(0f, h * 0.4f, w.toFloat(), h.toFloat(), Color.rgb(14, 14, 14), Color.rgb(0, 0, 0), android.graphics.Shader.TileMode.CLAMP)
                c.drawPath(path, paint)
                paint.shader = null
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = w / 400f
                paint.color = accent
                c.drawLine(0f, ly, w.toFloat(), ry, paint)
                paint.style = Paint.Style.FILL
                g(0.09f)
            }
            MIST -> {
                vertical(c, w, h, Color.rgb(242, 241, 237), Color.rgb(205, 203, 198))
                // Two clouds of light drift around each other.
                val ax = w * (0.7f + 0.05f * s(18f)); val ay = h * (0.3f + 0.03f * s(14f, 1f))
                softGlow(c, ax, ay, w * 0.8f, Color.WHITE, 0.9f)
                softGlow(c, w * (0.25f + 0.06f * s(21f, 2f)), h * (0.75f + 0.03f * s(17f, 3f)), w * 0.6f, Color.rgb(150, 150, 148), 0.35f)
                dot(ax, ay, w * 0.03f, accent)
                g(0.08f, dark = true)
            }
            ECLIPSE -> {
                c.drawColor(Color.rgb(2, 2, 2))
                val cx = w * 0.5f; val cy = h * 0.42f; val r = w * 0.3f
                softGlow(c, cx, cy, r * 1.9f, Color.WHITE, 0.35f + 0.06f * s(8f))
                paint.color = Color.rgb(2, 2, 2)
                c.drawCircle(cx, cy, r, paint)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = w / 300f
                paint.color = Color.argb(160, 255, 255, 255)
                c.drawCircle(cx, cy, r, paint)
                paint.style = Paint.Style.FILL
                // The red dot circles the ring.
                val ang = (-PI / 4).toFloat() + tau * t / 40f
                dot(cx + r * cos(ang), cy + r * sin(ang), w * 0.014f, accent)
                g(0.08f)
            }
            FIELD -> {
                // The light across the field wanders.
                val lx = 0.15f + 0.08f * s(20f); val ly = 0.85f + 0.04f * s(16f, 1f)
                grid { x, y, u, v ->
                    val d = hypot(u - lx, (v - ly) * h / w)
                    val a = (1f - d / 1.1f).coerceIn(0f, 1f)
                    dot(x, y, maxR * 0.28f, ink, 0.10f + 0.55f * a * a)
                }
                dot(w * 0.78f, h * (0.22f + 0.01f * s(12f)), pitch * 1.6f, accent)
            }
            HALFTONE -> grid { x, y, u, v ->
                val tt = (u * 0.6f + v * 0.9f)
                val wave = (sin(tt * 9f - t * 0.7f) * 0.5f + 0.5f)
                val fade = (v * 1.1f).coerceIn(0f, 1f)
                dot(x, y, maxR * wave * fade, ink, 0.85f)
            }
            ORBIT -> {
                val cx = w * 0.72f; val cy = h * 0.68f
                val shift = t / 4f
                grid { x, y, _, _ ->
                    val d = hypot(x - cx, y - cy) / pitch
                    val ph = ((d / 3.2f - shift) % 1f + 1f) % 1f
                    val ring = abs(ph - 0.5f) * 2f
                    val fade = (1f - d / 40f).coerceIn(0f, 1f)
                    dot(x, y, maxR * (1f - ring) * 0.8f, ink, 0.15f + 0.6f * fade)
                }
                dot(cx, cy, pitch * 0.9f * (1f + 0.15f * s(4f)), accent)
            }
            HORIZON -> {
                val sunY = h * 0.58f
                grid { x, y, _, v ->
                    if (y > sunY) {
                        val k = ((y - sunY) / (h - sunY)).coerceIn(0f, 1f)
                        // Light shimmers toward you across the ground.
                        val shimmer = 1f + 0.18f * (sin(y / pitch * 0.9f - t * 1.6f) - sin(y / pitch * 0.9f))
                        dot(x, y, maxR * (0.15f + 0.85f * k), ink, (0.25f + 0.6f * k) * shimmer)
                    } else {
                        dot(x, y, maxR * 0.12f, ink, 0.12f * v)
                    }
                }
                // The half sun sinks a little and rises again.
                val cx = w * 0.5f; val r = w * 0.28f
                val sink = r * 0.35f * (0.5f - 0.5f * cos(tau * t / 30f))
                var yy = sunY - pitch / 2f
                while (yy > sunY - r) {
                    var xx = pitch / 2f
                    while (xx < w) {
                        val dd = hypot(xx - cx, yy - sunY - sink)
                        if (dd < r) dot(xx, yy, maxR * (0.55f + 0.4f * (1f - dd / r)), accent)
                        xx += pitch
                    }
                    yy -= pitch
                }
            }
            RIPPLE -> {
                val cx = w * 0.3f; val cy = h * 0.3f
                grid { x, y, _, _ ->
                    val d = hypot(x - cx, y - cy) / (pitch * 2.4f)
                    val sv = (cos(d - t * 1.4f) * 0.5f + 0.5f)
                    val fade = 1f / (1f + d * 0.05f)
                    dot(x, y, maxR * sv * fade, ink, 0.8f)
                }
            }
            SCATTER -> {
                val rnd = Random(7)
                val twinkle = Random(11)
                grid { x, y, _, v ->
                    val n = rnd.nextFloat()
                    val ph = twinkle.nextFloat() * tau
                    val k = n * n * n
                    // Stars twinkle, each on its own beat.
                    val tw = 1f + 0.5f * (sin(t * (0.8f + n) + ph) - sin(ph))
                    dot(x, y, maxR * (0.12f + 0.88f * k), ink, (0.2f + 0.7f * k * (0.4f + 0.6f * v)) * tw.coerceAtLeast(0.2f))
                }
                dot(w * 0.2f, h * 0.76f, pitch * 0.5f, accent)
            }
            SIGNAL -> {
                grid { x, y, u, v ->
                    val bars = 9
                    val bi = (u * bars).toInt()
                    // The bars rise and fall like a level meter.
                    val height = 0.25f + 0.6f * (sin(bi * 1.7f + t * (0.9f + (bi % 3) * 0.35f)) * 0.5f + 0.5f)
                    val on = v > 1f - height * 0.55f - 0.12f
                    dot(x, y, if (on) maxR * 0.85f else maxR * 0.14f, if (on && bi == 6) accent else ink, if (on) 0.9f else 0.18f)
                }
            }
            PAPER -> {
                grid { x, y, _, _ -> dot(x, y, maxR * 0.22f, ink, 0.22f + 0.05f * (sin(x * 0.01f + y * 0.007f + t * 0.6f) - sin(x * 0.01f + y * 0.007f))) }
                dot(w * (0.82f + 0.02f * s(20f)), h * (0.14f + 0.01f * s(15f, 1f)), pitch * 1.2f, accent)
            }
            CHALK -> grid { x, y, u, v ->
                val d = sqrt(((u - 0.5f) * (u - 0.5f)) + ((v - 0.45f) * (v - 0.45f)) * (h.toFloat() / w).let { it * it })
                val a = (sin(d * tau * 3f - t * 1.1f) * 0.5f + 0.5f)
                dot(x, y, maxR * (0.2f + 0.7f * a), ink, 0.75f)
            }
            VOID -> {
                val breathe = 1f + 0.4f * s(6f)
                grid { x, y, _, v -> if (v > 0.9f) dot(x, y, maxR * 0.2f, ink, (v - 0.9f) * 4f * breathe) }
                dot(w * 0.5f, h * 0.5f, pitch * 0.35f * (1f + 0.3f * s(4f)), accent)
            }
        }
        return grainOut
    }

    /** Film grain settings for one wallpaper. */
    data class Grain(val amount: Float, val dark: Boolean)

    /** True for designs that move in their animated version (all of them). */
    val animates: Boolean get() = true

    private enum class Shp { RECT, CIRCLE, PILL, HALF_RIGHT }

    companion object {
        private fun transparent(color: Int) = Color.argb(0, Color.red(color), Color.green(color), Color.blue(color))

        /** Fills a shape with a straight fade from (gx0,gy0) in [c0] to (gx1,gy1) in [c1]; no fade when both points match. */
        private fun shape(
            c: Canvas, kind: Shp, l: Float, t: Float, r: Float, b: Float,
            gx0: Float, gy0: Float, gx1: Float, gy1: Float, c0: Int, c1: Int, blur: Float = 0f,
        ) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            if (gx0 == gx1 && gy0 == gy1) p.color = c0
            else p.shader = android.graphics.LinearGradient(gx0, gy0, gx1, gy1, c0, c1, android.graphics.Shader.TileMode.CLAMP)
            if (blur > 0f) p.maskFilter = android.graphics.BlurMaskFilter(blur, android.graphics.BlurMaskFilter.Blur.NORMAL)
            val rect = android.graphics.RectF(l, t, r, b)
            when (kind) {
                Shp.RECT -> c.drawRect(rect, p)
                Shp.CIRCLE -> c.drawOval(rect, p)
                Shp.PILL -> { val rr = min(r - l, b - t) / 2f; c.drawRoundRect(rect, rr, rr, p) }
                // The right half of a disc whose flat edge sits at [l].
                Shp.HALF_RIGHT -> c.drawArc(android.graphics.RectF(l - (r - l), t, r, b), -90f, 180f, true, p)
            }
        }

        /** A thin crosshair. */
        private fun hair(c: Canvas, x: Float, y: Float, len: Float, color: Int, w: Int) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.color = color
            p.strokeWidth = (w / 540f).coerceAtLeast(1f)
            c.drawLine(x - len / 2f, y, x + len / 2f, y, p)
            c.drawLine(x, y - len / 2f, x, y + len / 2f, p)
        }

        /** A soft round light, like a blurred lamp. */
        private fun softGlow(c: Canvas, x: Float, y: Float, radius: Float, color: Int, strength: Float) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val a = (strength.coerceIn(0f, 1f) * 255).toInt()
            val inner = Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
            val mid = Color.argb(a / 3, Color.red(color), Color.green(color), Color.blue(color))
            val outer = Color.argb(0, Color.red(color), Color.green(color), Color.blue(color))
            p.shader = android.graphics.RadialGradient(x, y, radius, intArrayOf(inner, mid, outer), floatArrayOf(0f, 0.45f, 1f), android.graphics.Shader.TileMode.CLAMP)
            c.drawCircle(x, y, radius, p)
        }

        private fun vertical(c: Canvas, w: Int, h: Int, top: Int, bottom: Int) {
            val p = Paint()
            p.shader = android.graphics.LinearGradient(0f, 0f, 0f, h.toFloat(), top, bottom, android.graphics.Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        }

        /** Fine film grain over the whole picture. */
        private fun grain(c: Canvas, w: Int, h: Int, amount: Float, dark: Boolean = false) {
            val size = 256
            val tile = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val rnd = Random(42)
            val px = IntArray(size * size) {
                val v = rnd.nextFloat()
                val a = (abs(v - 0.5f) * 2f * amount * 255).toInt().coerceIn(0, 255)
                if (dark) Color.argb(a, 0, 0, 0) else if (v > 0.5f) Color.argb(a, 255, 255, 255) else Color.argb(a, 0, 0, 0)
            }
            tile.setPixels(px, 0, size, 0, 0, size, size)
            val p = Paint()
            p.shader = android.graphics.BitmapShader(tile, android.graphics.Shader.TileMode.REPEAT, android.graphics.Shader.TileMode.REPEAT)
            c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
            tile.recycle()
        }

        /** A see-through layer of film grain at [w]x[h], laid over animated frames. */
        fun grainLayer(w: Int, h: Int, g: Grain): Bitmap {
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            grain(Canvas(bmp), w, h, g.amount, g.dark)
            return bmp
        }

        /** The phone's full screen size in pixels. */
        @Suppress("DEPRECATION")
        fun screenSize(context: Context): Pair<Int, Int> {
            val dm = DisplayMetrics()
            (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(dm)
            val w = min(dm.widthPixels, dm.heightPixels)
            val h = max(dm.widthPixels, dm.heightPixels)
            return w to h
        }

        /** Sets [wp] as the wallpaper. [which] is WallpaperManager.FLAG_SYSTEM, FLAG_LOCK or both. */
        fun apply(context: Context, wp: StockWallpaper, accent: Int, which: Int): Boolean = runCatching {
            val (w, h) = screenSize(context)
            val bmp = wp.render(w, h, accent)
            WallpaperManager.getInstance(context).setBitmap(bmp, null, true, which)
            bmp.recycle()
            true
        }.getOrDefault(false)
    }
}
