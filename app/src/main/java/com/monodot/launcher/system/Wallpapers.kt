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
    BLOOM("Bloom", light = true),
    POP("Pop", light = true),
    CANDY("Candy", light = true),
    LAGOON("Lagoon"),
    SUNSET("Sunset"),
    CONFETTI("Confetti", light = true),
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
    fun paint(c: Canvas, w: Int, h: Int, accentIn: Int, t: Float, withGrain: Boolean, touch: WallTouch? = null): Grain? {
        // A colour choice reshades every colour of the design, and the small dot takes the choice's own colour.
        val tn = WallTone.of(accentIn)
        val accent = WallTone.dotOf(accentIn)
        fun tc(r: Int, g: Int, b: Int) = tn.map(Color.rgb(r, g, b), light)
        fun tca(a: Int, r: Int, g: Int, b: Int) = tn.map(Color.argb(a, r, g, b), light)
        val tWhite = tn.map(Color.WHITE, light)
        val tBlack = tn.map(Color.BLACK, light)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val bg = if (light) tc(236, 234, 229) else tc(6, 6, 6)
        val ink = if (light) tc(20, 20, 20) else tc(235, 235, 235)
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
        val tmp = FloatArray(2)
        /** How far the shape [id] is pushed by your finger right now (nothing when there's no touch). */
        fun push(id: Int, x: Float, y: Float, r: Float): WallTouch.Push = touch?.body(id, x, y, r) ?: NO_PUSH
        /** Draws a shape that you can grab, fling and tap, moved and scaled by your touch. */
        fun held(id: Int, x: Float, y: Float, r: Float, draw: () -> Unit) {
            val p = touch?.body(id, x, y, r)
            if (p == null || (p.dx == 0f && p.dy == 0f && p.scale == 1f)) { draw(); return }
            c.save()
            c.translate(p.dx, p.dy)
            if (p.scale != 1f) c.scale(p.scale, p.scale, x, y)
            draw()
            c.restore()
        }
        /** A dent in a wave line at [x] near height [base], pushed away from your finger. */
        fun dent(x: Float, base: Float): Float {
            val tc = touch ?: return 0f
            val pr = tc.pressed
            if (pr <= 0f) return 0f
            val near = kotlin.math.exp(-((base - tc.fingerY) / (h * 0.12f)).let { it * it })
            val side = kotlin.math.exp(-((x - tc.fingerX) / (w * 0.16f)).let { it * it })
            val dir = if (tc.fingerY < base) 1f else -1f
            return dir * pr * h * 0.06f * near * side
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
            val tc = touch
            for (j in 0 until rows) for (i in 0 until cols) {
                val x = i * pitch + pitch / 2f
                val y = j * pitch + pitch / 2f
                // The dots part around your finger and are pushed outward where you tap.
                if (tc != null) { tc.field(x, y, tmp); block(x + tmp[0], y + tmp[1], x / w, y / h) }
                else block(x, y, x / w, y / h)
            }
        }

        when (this) {
            BLOOM -> {
                c.drawColor(tc(250, 244, 236))
                // Big soft colours that drift through each other; each one can be dragged around.
                val blobs = listOf(
                    floatArrayOf(0.22f, 0.26f, 0.78f, 17f, 0f), floatArrayOf(0.82f, 0.5f, 0.8f, 21f, 1.3f),
                    floatArrayOf(0.35f, 0.86f, 0.7f, 19f, 2.6f), floatArrayOf(0.78f, 0.12f, 0.5f, 23f, 3.9f),
                )
                val cols = intArrayOf(tc(255, 104, 84), tc(150, 120, 255), tc(255, 196, 40), tc(60, 200, 190))
                blobs.forEachIndexed { i, b ->
                    val x = w * (b[0] + 0.07f * s(b[3], b[4])); val y = h * (b[1] + 0.04f * s(b[3] * 1.3f, b[4] + 1f))
                    held(i + 1, x, y, w * 0.26f) { softGlow(c, x, y, w * b[2], cols[i], 0.95f) }
                }
                grid { x, y, u, v -> dot(x, y, maxR * 0.32f, tWhite, 0.32f + 0.2f * v) }
                val bx = w * 0.8f; val by = h * 0.76f
                held(9, bx, by, w * 0.07f) {
                    dot(bx, by, w * 0.05f, tc(20, 20, 20))
                    dot(bx, by, w * 0.016f, tWhite)
                }
                g(0.07f, dark = true)
            }
            POP -> {
                c.drawColor(tc(245, 241, 232))
                val u = w * 0.3f
                val red = tc(238, 62, 46); val yellow = tc(255, 194, 0)
                val blue = tc(38, 92, 238); val green = tc(34, 186, 120)
                val rx = w * 0.32f + u * 0.06f * s(13f); val ry = h * 0.27f + u * 0.05f * s(11f, 1f)
                held(1, rx, ry, w * 0.22f) { dot(rx, ry, w * 0.22f, red) }
                val yx = w * 0.5f; val yy = h * 0.42f + u * 0.06f * s(12f, 2f)
                held(2, yx + w * 0.12f, yy + w * 0.25f, w * 0.24f) {
                    shape(c, Shp.HALF_RIGHT, yx, yy, yx + w * 0.25f, yy + w * 0.5f, 0f, 0f, 0f, 0f, yellow, yellow)
                }
                val px = u * 0.08f * s(14f, 3f); val py = h * 0.7f
                held(3, w * 0.42f + px, py + w * 0.07f, w * 0.28f) {
                    shape(c, Shp.PILL, w * 0.14f + px, py, w * 0.7f + px, py + w * 0.14f, 0f, 0f, 0f, 0f, blue, blue)
                }
                val gx = w * 0.8f; val gy = h * 0.82f + u * 0.05f * s(9f, 4f)
                held(4, gx, gy, w * 0.08f) { dot(gx, gy, w * 0.08f, green) }
                val kx = w * 0.72f; val ky = h * 0.17f
                held(5, kx + pitch, ky + pitch, pitch * 2.2f) {
                    for (a in 0..2) for (b in 0..2) dot(kx + a * pitch, ky + b * pitch, pitch * 0.32f, tc(20, 20, 20))
                }
                hair(c, w * 0.32f, h * 0.55f, u * 0.3f, tca(120, 0, 0, 0), w)
                g(0.09f, dark = true)
            }
            CANDY -> {
                c.drawColor(tc(252, 250, 246))
                val hsv = FloatArray(3)
                grid { x, y, u, v ->
                    hsv[0] = ((u * 140f + v * 220f + t * 18f) % 360f + 360f) % 360f
                    hsv[1] = 0.62f; hsv[2] = 1f
                    val wave = sin((u * 3f + v * 5f) * 2.2f - t * 1.3f) * 0.5f + 0.5f
                    dot(x, y, maxR * (0.35f + 0.6f * wave), tn.map(Color.HSVToColor(hsv), light), 0.95f)
                }
            }
            LAGOON -> {
                vertical(c, w, h, tc(40, 200, 205), tc(48, 96, 230))
                softGlow(c, w * 0.85f, h * 0.08f, w * 0.7f, tc(255, 250, 210), 0.55f)
                val rnd = Random(5)
                val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = w / 300f }
                // Bubbles rise and wrap around; push them, flick them, they bob back.
                for (i in 0 until 10) {
                    val r = w * (0.035f + 0.09f * rnd.nextFloat())
                    val x0 = w * (0.08f + 0.84f * rnd.nextFloat())
                    val speed = h * (0.012f + 0.02f * rnd.nextFloat())
                    val span = h + 4 * r
                    val y = ((h * rnd.nextFloat() - t * speed) % span + span) % span - 2 * r
                    val x = x0 + w * 0.02f * s(5f + i, i.toFloat())
                    held(10 + i, x, y, r) {
                        dot(x, y, r, tWhite, 0.16f)
                        ring.color = tca(170, 255, 255, 255)
                        c.drawCircle(x, y, r, ring)
                        dot(x - r * 0.38f, y - r * 0.38f, r * 0.16f, tWhite, 0.85f)
                    }
                }
                g(0.06f)
            }
            SUNSET -> {
                vertical(c, w, h, tc(255, 150, 96), tc(150, 92, 220))
                val cx = w * 0.5f; val cy = h * 0.42f + h * 0.01f * s(14f); val r = w * 0.3f
                val p = push(1, cx, cy, r)
                val sx = cx + p.dx; val sy = cy + p.dy
                // The sun, made of dots, bigger toward its middle.
                var yy = pitch / 2f
                while (yy < h) {
                    var xx = pitch / 2f
                    while (xx < w) {
                        val d = hypot(xx - sx, yy - sy)
                        if (d < r * p.scale) dot(xx, yy, maxR * (0.5f + 0.45f * (1f - d / r)), tc(255, 232, 130))
                        xx += pitch
                    }
                    yy += pitch
                }
                val hills = intArrayOf(tc(246, 120, 150), tc(196, 84, 160), tc(112, 60, 170))
                for (i in hills.indices) {
                    val base = h * (0.62f + i * 0.11f)
                    val amp = h * 0.04f
                    val path = android.graphics.Path(); path.moveTo(0f, h.toFloat())
                    var x = 0f
                    while (x <= w) {
                        val y = base + amp * sin(x / w * 5f + i * 1.7f + t * (0.15f + i * 0.08f)) + dent(x, base)
                        path.lineTo(x, y); x += w / 60f
                    }
                    path.lineTo(w.toFloat(), h.toFloat()); path.close()
                    paint.color = hills[i]; c.drawPath(path, paint)
                }
                g(0.07f)
            }
            CONFETTI -> {
                c.drawColor(tc(250, 247, 240))
                val palette = intArrayOf(
                    tc(238, 62, 46), tc(255, 190, 0), tc(38, 92, 238),
                    tc(34, 186, 120), tc(255, 120, 180), tc(255, 128, 32),
                )
                val rnd = Random(21)
                val rr = android.graphics.RectF()
                for (i in 0 until 13) {
                    val x = w * (0.1f + 0.8f * rnd.nextFloat()) + w * 0.02f * s(9f + i, i * 0.7f)
                    val y = h * (0.08f + 0.84f * rnd.nextFloat()) + h * 0.01f * s(11f + i, i * 1.1f)
                    val len = w * (0.12f + 0.1f * rnd.nextFloat())
                    val thick = w * 0.05f
                    val ang = rnd.nextFloat() * 180f + 10f * s(13f + i, i.toFloat())
                    val col = palette[i % palette.size]
                    held(30 + i, x, y, len * 0.6f) {
                        c.save(); c.rotate(ang, x, y)
                        rr.set(x - len / 2f, y - thick / 2f, x + len / 2f, y + thick / 2f)
                        paint.color = col; c.drawRoundRect(rr, thick / 2f, thick / 2f, paint)
                        c.restore()
                    }
                }
                g(0.06f, dark = true)
            }
            STACK, TOTEM -> {
                val dark = this == TOTEM
                c.drawColor(if (dark) tc(10, 10, 10) else tc(176, 176, 174))
                val solid = if (dark) tc(214, 214, 210) else tc(58, 58, 58)
                val soft = if (dark) tc(150, 150, 146) else tc(112, 112, 110)
                val u = w * 0.3f
                val cx = w * (if (dark) 0.54f else 0.47f)
                val hairA = if (dark) tca(110, 255, 255, 255) else tca(110, 0, 0, 0)
                val hairB = if (dark) tca(90, 255, 255, 255) else tca(90, 0, 0, 0)
                // Each piece floats on its own slow swing, and you can pick any of them up.
                val top = h * 0.17f + u * 0.05f * s(11f)
                val bx = u * 0.06f * s(14f, 1f)
                held(1, cx - 0.06f * u + bx, top + 0.21f * u, 0.56f * u) {
                    shape(c, Shp.RECT, cx - 0.62f * u + bx, top, cx + 0.5f * u + bx, top + 0.42f * u, 0f, top, 0f, top + 0.42f * u, transparent(solid), solid, blur = u * 0.05f)
                    hair(c, cx + bx, top - 0.1f * u, u * 0.36f, hairA, w)
                }
                val dy = h * 0.17f + 0.94f * u + u * 0.04f * s(9f, 2f)
                held(2, cx, dy, 0.52f * u) {
                    shape(c, Shp.CIRCLE, cx - 0.52f * u, dy - 0.52f * u, cx + 0.52f * u, dy + 0.52f * u, 0f, 0f, 0f, 0f, solid, solid)
                }
                val hx = cx + u * 0.07f * s(13f, 3f)
                held(3, hx + 0.3f * u, dy + 0.5f * u, 0.5f * u) {
                    shape(c, Shp.HALF_RIGHT, hx, dy - 0.1f * u, hx + 0.6f * u, dy + 1.1f * u, hx, 0f, hx + 0.6f * u, 0f, soft, transparent(soft))
                }
                val pt = h * 0.17f + 1.56f * u + u * 0.05f * s(10f, 4f)
                held(4, cx, pt + u, 0.9f * u) {
                    shape(c, Shp.PILL, cx - 0.47f * u, pt, cx + 0.47f * u, pt + 2.0f * u, 0f, pt, 0f, pt + 2.0f * u, soft, transparent(soft))
                    hair(c, cx, pt, u * 0.3f, hairB, w)
                    hair(c, cx, pt + 1.1f * u, u * 0.3f, hairB, w)
                }
                val pale = if (dark) tc(70, 70, 68) else tc(205, 205, 203)
                val px = u * 0.08f * s(8f, 5f)
                held(5, cx - 0.28f * u + px, pt + 1.09f * u, 0.34f * u) {
                    shape(c, Shp.CIRCLE, cx - 0.62f * u + px, pt + 0.75f * u, cx + 0.06f * u + px, pt + 1.43f * u, cx - 0.62f * u + px, 0f, cx + 0.06f * u + px, 0f, pale, transparent(pale))
                }
                val ax = cx + 0.62f * u; val ay = pt + 1.7f * u
                held(6, ax, ay, w * 0.045f) { dot(ax, ay, w * 0.012f * (1f + 0.25f * s(3f)), accent) }
                g(0.13f)
            }
            DRIFT -> {
                vertical(c, w, h, tc(214, 213, 209), tc(170, 170, 167))
                val u = w * 0.3f
                val dark = tc(44, 44, 44)
                val mid = tc(120, 120, 118)
                // The shapes drift past each other, each on its own path, and each can be thrown around.
                val dx = w * 0.05f * s(17f); val dyy = h * 0.02f * s(13f, 1f)
                held(1, w * 0.77f + dx, h * 0.08f + w * 0.35f + dyy, w * 0.35f) {
                    shape(c, Shp.CIRCLE, w * 0.42f + dx, h * 0.08f + dyy, w * 1.12f + dx, h * 0.08f + w * 0.7f + dyy, 0f, h * 0.08f + dyy, 0f, h * 0.08f + w * 0.7f + dyy, dark, transparent(dark))
                    hair(c, w * 0.77f + dx, h * 0.08f + w * 0.35f + dyy, u * 0.32f, tca(110, 255, 255, 255), w)
                }
                val py = h * 0.47f
                val pxo = w * 0.07f * s(12f, 2f)
                held(2, w * 0.45f + pxo, py + 0.25f * u, w * 0.3f) {
                    shape(c, Shp.PILL, w * 0.08f + pxo, py, w * 0.82f + pxo, py + 0.5f * u, w * 0.82f + pxo, 0f, w * 0.08f + pxo, 0f, mid, transparent(mid))
                    hair(c, w * 0.45f + pxo, py + 0.25f * u, u * 0.28f, tca(100, 0, 0, 0), w)
                }
                val sy = u * 0.15f * s(10f, 3f)
                held(3, w * 0.14f + 0.45f * u, h * 0.66f + 0.45f * u + sy, 0.5f * u) {
                    shape(c, Shp.RECT, w * 0.14f, h * 0.66f + sy, w * 0.14f + 0.9f * u, h * 0.66f + 0.9f * u + sy, 0f, 0f, 0f, 0f, dark, dark, blur = u * (0.12f + 0.04f * s(7f)))
                    hair(c, w * 0.14f + 0.45f * u, h * 0.66f + 0.45f * u + sy, u * 0.3f, tca(120, 255, 255, 255), w)
                }
                val qy = u * 0.1f * s(9f, 1.5f)
                held(4, w * 0.56f + 0.3f * u, h * 0.7f + 0.6f * u + qy, 0.5f * u) {
                    shape(c, Shp.HALF_RIGHT, w * 0.56f, h * 0.7f + qy, w * 0.56f + 0.6f * u, h * 0.7f + 1.2f * u + qy, 0f, 0f, 0f, 0f, accent, accent)
                }
                g(0.12f)
            }
            GLOW -> {
                c.drawColor(tc(4, 4, 4))
                // The light wanders and breathes, and follows your finger when you drag it.
                val lx = w * (0.15f + 0.06f * s(19f)); val ly = h * (0.88f + 0.03f * s(15f, 1f))
                held(1, lx, ly, w * 0.5f) { softGlow(c, lx, ly, w * (1.1f + 0.08f * s(11f, 2f)), accent, 0.55f + 0.07f * s(7f)) }
                val wx = w * (0.95f + 0.04f * s(23f, 3f)); val wy = h * 0.05f
                held(2, wx, wy, w * 0.35f) { softGlow(c, wx, wy, w * 0.7f, tWhite, 0.10f + 0.03f * s(13f)) }
                g(0.10f)
            }
            MONOLITH -> {
                vertical(c, w, h, tc(22, 22, 22), tc(2, 2, 2))
                val pw = w * 0.42f; val ph = h * 0.52f
                val l = w * 0.29f; val tp = h * 0.2f
                held(1, l + pw / 2f, tp + ph / 2f, pw * 0.62f) {
                    val rect = android.graphics.RectF(l, tp, l + pw, tp + ph)
                    val r = pw * 0.5f
                    // A sheen slides slowly down the surface.
                    val sh = ph * 0.45f * s(12f)
                    paint.shader = android.graphics.LinearGradient(l, tp + sh, l + pw, tp + ph + sh, tca(70, 255, 255, 255), tca(8, 255, 255, 255), android.graphics.Shader.TileMode.MIRROR)
                    c.drawRoundRect(rect, r, r, paint)
                    paint.shader = null
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = w / 360f
                    paint.color = tca(90, 255, 255, 255)
                    c.drawRoundRect(rect, r, r, paint)
                    paint.style = Paint.Style.FILL
                }
                val mx = l + pw * 0.5f; val my = tp + ph + h * 0.06f
                held(2, mx, my, w * 0.06f) { dot(mx, my, w * 0.018f, accent, 1f + 0.2f * s(4f) - 0.2f) }
                g(0.09f)
            }
            ARCS -> {
                c.drawColor(tc(6, 6, 6))
                val p = push(1, w * 0.85f, h * 0.85f, w * 0.55f)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = w / 260f
                val cx = w * 1.05f + p.dx; val cy = h * 1.02f + p.dy
                // The rings travel outward, the accent ring among them; drag to pull them around.
                val n = 16
                val shift = (t / 7f) % 1f
                for (k in 0 until n) {
                    val pos = k + shift
                    val rr = w * 0.12f * pos * p.scale
                    if (rr < 1f) continue
                    val fadeIn = (pos / 1.2f).coerceIn(0f, 1f)
                    val alpha = ((200 - pos * 11).coerceAtLeast(40f) * fadeIn * (1f - ((pos - n + 2) / 2f).coerceIn(0f, 1f))).toInt()
                    val isAccent = ((k - (t / 7f).toInt()) % n + n) % n == 9
                    paint.color = if (isAccent) accent else tca(alpha, 235, 235, 235)
                    if (isAccent) paint.alpha = (255 * fadeIn).toInt()
                    c.drawCircle(cx, cy, rr, paint)
                }
                paint.style = Paint.Style.FILL
                g(0.06f)
            }
            DUNE -> {
                vertical(c, w, h, tc(30, 30, 30), tc(4, 4, 4))
                val sx = w * 0.74f; val sy = h * (0.3f + 0.012f * s(16f))
                held(1, sx, sy, w * 0.09f) { dot(sx, sy, w * 0.06f, accent) }
                val layers = 6
                for (i in 0 until layers) {
                    val base = h * (0.45f + i * 0.1f)
                    val amp = h * (0.05f - i * 0.004f)
                    val path = android.graphics.Path()
                    path.moveTo(0f, h.toFloat())
                    var x = 0f
                    // Each layer rolls at its own pace, nearer ones faster, and dips under your finger.
                    val roll = t * (0.18f + i * 0.07f)
                    while (x <= w) {
                        val y = base + amp * sin(x / w * PI.toFloat() * (1.3f + i * 0.35f) + i * 1.1f + roll) + dent(x, base)
                        if (x == 0f) path.lineTo(0f, y) else path.lineTo(x, y)
                        x += w / 60f
                    }
                    path.lineTo(w.toFloat(), h.toFloat()); path.close()
                    val gr = 70 - i * 11
                    paint.color = tc(gr.coerceAtLeast(6), gr.coerceAtLeast(6), gr.coerceAtLeast(6))
                    c.drawPath(path, paint)
                }
                g(0.10f)
            }
            SPLIT -> {
                c.drawColor(tc(8, 8, 8))
                paint.color = tc(232, 230, 225)
                c.drawRect(0f, h * 0.5f, w.toFloat(), h.toFloat(), paint)
                val r = w * 0.32f
                val p = push(1, w * 0.5f, h * 0.5f, r)
                // The disc turns slowly, one full turn a minute; dragging it sideways spins it.
                val turn = (t * 6f + p.dx / r * 57f) % 360f
                val cx = w * 0.5f + p.dx; val cy = h * 0.5f + p.dy; val rr = r * p.scale
                paint.color = tc(232, 230, 225)
                c.drawArc(cx - rr, cy - rr, cx + rr, cy + rr, 180f + turn, 180f, true, paint)
                paint.color = tc(8, 8, 8)
                c.drawArc(cx - rr, cy - rr, cx + rr, cy + rr, turn, 180f, true, paint)
                dot(cx, cy, w * 0.025f, accent)
                g(0.07f)
            }
            PRISM -> {
                vertical(c, w, h, tc(60, 60, 62), tc(6, 6, 6))
                // The edge tilts back and forth; drag it up, down or sideways to bend it.
                val p = push(1, w * 0.5f, h * 0.5f, w * 0.5f)
                val ly = h * (0.62f + 0.03f * s(16f)) + p.dy + p.dx * 0.5f
                val ry = h * (0.38f - 0.03f * s(16f)) + p.dy - p.dx * 0.5f
                val path = android.graphics.Path().apply {
                    moveTo(0f, ly); lineTo(w.toFloat(), ry); lineTo(w.toFloat(), h.toFloat()); lineTo(0f, h.toFloat()); close()
                }
                paint.shader = android.graphics.LinearGradient(0f, h * 0.4f, w.toFloat(), h.toFloat(), tc(14, 14, 14), tc(0, 0, 0), android.graphics.Shader.TileMode.CLAMP)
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
                vertical(c, w, h, tc(242, 241, 237), tc(205, 203, 198))
                // Two clouds of light drift around each other; drag either one.
                val ax = w * (0.7f + 0.05f * s(18f)); val ay = h * (0.3f + 0.03f * s(14f, 1f))
                held(1, ax, ay, w * 0.28f) {
                    softGlow(c, ax, ay, w * 0.8f, tWhite, 0.9f)
                    dot(ax, ay, w * 0.03f, accent)
                }
                val bx = w * (0.25f + 0.06f * s(21f, 2f)); val by = h * (0.75f + 0.03f * s(17f, 3f))
                held(2, bx, by, w * 0.25f) { softGlow(c, bx, by, w * 0.6f, tc(150, 150, 148), 0.35f) }
                g(0.08f, dark = true)
            }
            ECLIPSE -> {
                c.drawColor(tc(2, 2, 2))
                val cx = w * 0.5f; val cy = h * 0.42f; val r = w * 0.3f
                held(1, cx, cy, r) {
                    softGlow(c, cx, cy, r * 1.9f, tWhite, 0.35f + 0.06f * s(8f))
                    paint.color = tc(2, 2, 2)
                    c.drawCircle(cx, cy, r, paint)
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = w / 300f
                    paint.color = tca(160, 255, 255, 255)
                    c.drawCircle(cx, cy, r, paint)
                    paint.style = Paint.Style.FILL
                    // The red dot circles the ring.
                    val ang = (-PI / 4).toFloat() + tau * t / 40f
                    dot(cx + r * cos(ang), cy + r * sin(ang), w * 0.014f, accent)
                }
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
                val fx = w * 0.78f; val fy = h * (0.22f + 0.01f * s(12f))
                held(1, fx, fy, pitch * 2.2f) { dot(fx, fy, pitch * 1.6f, accent) }
            }
            HALFTONE -> grid { x, y, u, v ->
                val tt = (u * 0.6f + v * 0.9f)
                val wave = (sin(tt * 9f - t * 0.7f) * 0.5f + 0.5f)
                val fade = (v * 1.1f).coerceIn(0f, 1f)
                dot(x, y, maxR * wave * fade, ink, 0.85f)
            }
            ORBIT -> {
                // Grab the centre to pull the whole orbit around.
                val p = push(1, w * 0.72f, h * 0.68f, pitch * 2.5f)
                val cx = w * 0.72f + p.dx; val cy = h * 0.68f + p.dy
                val shift = t / 4f
                grid { x, y, _, _ ->
                    val d = hypot(x - cx, y - cy) / pitch
                    val ph = ((d / 3.2f - shift) % 1f + 1f) % 1f
                    val ring = abs(ph - 0.5f) * 2f
                    val fade = (1f - d / 40f).coerceIn(0f, 1f)
                    dot(x, y, maxR * (1f - ring) * 0.8f, ink, 0.15f + 0.6f * fade)
                }
                dot(cx, cy, pitch * 0.9f * (1f + 0.15f * s(4f)) * p.scale, accent)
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
                // The half sun sinks a little and rises again; you can lift it or push it down.
                val r = w * 0.28f
                val sink = r * 0.35f * (0.5f - 0.5f * cos(tau * t / 30f))
                val p = push(1, w * 0.5f, sunY - r * 0.4f + sink, r * 0.8f)
                val cx = w * 0.5f + p.dx
                val sy = sunY + sink + p.dy
                var yy = sunY - pitch / 2f
                while (yy > sunY - r - abs(p.dy) - pitch) {
                    var xx = pitch / 2f
                    while (xx < w) {
                        val dd = hypot(xx - cx, yy - sy)
                        if (dd < r) dot(xx, yy, maxR * (0.55f + 0.4f * (1f - dd / r)), accent)
                        xx += pitch
                    }
                    yy -= pitch
                }
            }
            RIPPLE -> {
                val p = push(1, w * 0.3f, h * 0.3f, pitch * 4f)
                val cx = w * 0.3f + p.dx; val cy = h * 0.3f + p.dy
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
                val sx = w * 0.2f; val sy = h * 0.76f
                held(1, sx, sy, pitch * 1.5f) { dot(sx, sy, pitch * 0.5f, accent) }
            }
            SIGNAL -> {
                val tc = touch
                grid { x, y, u, v ->
                    val bars = 9
                    val bi = (u * bars).toInt()
                    // The bars rise and fall like a level meter, and the bar under your finger jumps up.
                    var height = 0.25f + 0.6f * (sin(bi * 1.7f + t * (0.9f + (bi % 3) * 0.35f)) * 0.5f + 0.5f)
                    if (tc != null && tc.pressed > 0f) {
                        val fb = (tc.fingerX / w * bars).toInt()
                        if (fb == bi) height += 0.5f * tc.pressed else if (abs(fb - bi) == 1) height += 0.2f * tc.pressed
                    }
                    val on = v > 1f - height * 0.55f - 0.12f
                    dot(x, y, if (on) maxR * 0.85f else maxR * 0.14f, if (on && bi == 6) accent else ink, if (on) 0.9f else 0.18f)
                }
            }
            PAPER -> {
                grid { x, y, _, _ -> dot(x, y, maxR * 0.22f, ink, 0.22f + 0.05f * (sin(x * 0.01f + y * 0.007f + t * 0.6f) - sin(x * 0.01f + y * 0.007f))) }
                val ax = w * (0.82f + 0.02f * s(20f)); val ay = h * (0.14f + 0.01f * s(15f, 1f))
                held(1, ax, ay, pitch * 1.8f) { dot(ax, ay, pitch * 1.2f, accent) }
            }
            CHALK -> {
                val p = push(1, w * 0.5f, h * 0.45f, pitch * 4f)
                val ou = p.dx / w; val ov = p.dy / h
                grid { x, y, u, v ->
                    val d = sqrt(((u - 0.5f - ou) * (u - 0.5f - ou)) + ((v - 0.45f - ov) * (v - 0.45f - ov)) * (h.toFloat() / w).let { it * it })
                    val a = (sin(d * tau * 3f - t * 1.1f) * 0.5f + 0.5f)
                    dot(x, y, maxR * (0.2f + 0.7f * a), ink, 0.75f)
                }
            }
            VOID -> {
                val breathe = 1f + 0.4f * s(6f)
                grid { x, y, _, v -> if (v > 0.9f) dot(x, y, maxR * 0.2f, ink, (v - 0.9f) * 4f * breathe) }
                val vx = w * 0.5f; val vy = h * 0.5f
                held(1, vx, vy, pitch * 2f) { dot(vx, vy, pitch * 0.35f * (1f + 0.3f * s(4f)), accent) }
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
        private val NO_PUSH = WallTouch.Push(0f, 0f, 1f)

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

/**
 * A colour version of a wallpaper. Greys are reshaded between [dark] and [light], coloured parts turn toward
 * [hue], and the small dot becomes [dot]. The choice rides inside the accent colour's alpha byte, so anything
 * that already stores a wallpaper's accent keeps its colour version too. Full alpha means the original look.
 */
class WallTone(
    val name: String, private val dark: Int, private val light: Int, val dot: Int?, private val hue: Float,
    /** For the black and white versions: true for a white background, false for black. */
    private val mono: Boolean? = null,
) {
    /** A black and white version that would only repeat the design's own shade, so it isn't offered. */
    fun sameShade(designLight: Boolean) = mono == designLight

    /** [c] as this version shows it, in a design that is [designLight] (a white background) or dark. */
    fun map(c: Int, designLight: Boolean): Int {
        if (dot == null) return c
        val a = Color.alpha(c); val r = Color.red(c); val g = Color.green(c); val b = Color.blue(c)
        if (mono != null) {
            // Everything turns grey, and a design whose background is the other shade is flipped.
            val l = (0.299f * r + 0.587f * g + 0.114f * b).toInt().coerceIn(0, 255)
            val v = if (mono != designLight) 255 - l else l
            return Color.argb(a, v, v, v)
        }
        val mx = max(r, max(g, b)); val mn = min(r, min(g, b))
        val sat = if (mx == 0) 0f else (mx - mn) / mx.toFloat()
        if (sat < 0.16f) {
            val l = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
            fun ch(d: Int, li: Int) = (d + (li - d) * l).toInt().coerceIn(0, 255)
            return Color.argb(a, ch(Color.red(dark), Color.red(light)), ch(Color.green(dark), Color.green(light)), ch(Color.blue(dark), Color.blue(light)))
        }
        val hsv = FloatArray(3)
        Color.RGBToHSV(r, g, b, hsv)
        hsv[0] = ((hue + (hsv[0] / 360f - 0.5f) * 80f) % 360f + 360f) % 360f
        return Color.HSVToColor(a, hsv)
    }

    companion object {
        val ALL = listOf(
            WallTone("Original", 0, 0, null, 0f),
            WallTone("Ocean", Color.rgb(4, 16, 38), Color.rgb(188, 214, 246), Color.rgb(60, 150, 255), 212f),
            WallTone("Forest", Color.rgb(6, 26, 16), Color.rgb(194, 228, 200), Color.rgb(70, 196, 104), 135f),
            WallTone("Ember", Color.rgb(36, 12, 6), Color.rgb(250, 212, 188), Color.rgb(255, 104, 36), 20f),
            WallTone("Rose", Color.rgb(34, 8, 22), Color.rgb(246, 198, 218), Color.rgb(255, 70, 140), 335f),
            WallTone("Violet", Color.rgb(18, 10, 42), Color.rgb(214, 202, 248), Color.rgb(146, 104, 255), 265f),
            WallTone("Gold", Color.rgb(30, 22, 6), Color.rgb(242, 226, 184), Color.rgb(240, 172, 0), 44f),
            WallTone("White", 0, 0, Color.rgb(20, 20, 20), 0f, mono = true),
            WallTone("Black", 0, 0, Color.rgb(240, 240, 240), 0f, mono = false),
        )
        /** [accent] with colour version [variant] tucked into it. */
        fun pack(accent: Int, variant: Int): Int = (accent and 0xFFFFFF) or ((255 - variant.coerceIn(0, ALL.lastIndex)) shl 24)
        fun variantOf(packed: Int): Int = (255 - Color.alpha(packed)).coerceIn(0, ALL.lastIndex)
        fun of(packed: Int): WallTone = ALL[variantOf(packed)]
        /** The small dot's colour: the version's own, or the plain accent for the original look. */
        fun dotOf(packed: Int): Int = of(packed).dot ?: (packed or (0xFF shl 24))
    }
}
