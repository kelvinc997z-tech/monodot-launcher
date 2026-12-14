package com.monodot.launcher.icons

import android.content.pm.LauncherActivityInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.monodot.launcher.data.DotShape
import com.monodot.launcher.data.IconStyle
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * What we keep about each app icon:
 * - [mask]: a [MASK]x[MASK] map (0..255) of where the icon's picture (its glyph) is,
 *   taken from the themed-icon layer when the app has one, or worked out from the icon's colours.
 * - [original]: the app's own full-colour icon.
 * - [brand]: the icon's main colour, for colour dots.
 * - [fixed]: an icon-pack icon that should be shown exactly as the pack draws it.
 * - [themed]: the app (or the icon pack) supplied a proper single-colour version of the icon.
 */
class IconSource(val mask: ByteArray, val original: Bitmap, val brand: Int, val fixed: Boolean = false, val themed: Boolean = false)

data class IconConfig(
    val style: IconStyle,
    val density: Int,
    val shaded: Boolean,
    val unlit: Boolean,
    val dotShape: DotShape,
    /** Restyle apps that have no themed icon (and aren't in the icon pack); when false they keep their own icon. */
    val adaptUnsupported: Boolean = true,
)

class IconEngine(private val densityDpi: Int, private val sizePx: Int) {

    fun analyze(info: LauncherActivityInfo): IconSource = analyze(info.getIcon(densityDpi), fromPack = false)

    /** An icon-pack icon. When [adapt] is false it's kept exactly as the pack draws it. */
    fun analyzePack(icon: Drawable, adapt: Boolean): IconSource =
        if (adapt) analyze(icon, fromPack = true) else draw(icon, sizePx, 0f).let { IconSource(ByteArray(MASK * MASK), it, Color.WHITE, fixed = true) }

    fun analyze(icon: Drawable, fromPack: Boolean): IconSource {
        val hasMono = Build.VERSION.SDK_INT >= 33 && icon is AdaptiveIconDrawable && icon.monochrome != null
        val original = draw(icon, sizePx, 0f)
        val glyphLayer: Drawable? = when {
            Build.VERSION.SDK_INT >= 33 && icon is AdaptiveIconDrawable && icon.monochrome != null -> icon.monochrome
            icon is AdaptiveIconDrawable -> icon.foreground
            else -> null
        }
        var mask: ByteArray? = null
        if (glyphLayer != null) {
            // Adaptive layers use a 108dp canvas; enlarge so the glyph fills ~60% of the tile.
            val layer = draw(glyphLayer, MASK, 0.18f)
            val m = alphaMask(layer)
            layer.recycle()
            val coverage = m.count { (it.toInt() and 0xFF) > 128 } / m.size.toFloat()
            if (coverage in 0.02f..0.80f) mask = m
        }
        if (mask == null) {
            val full = draw(icon, MASK, 0f)
            mask = contrastMask(full)
            full.recycle()
        }
        return IconSource(mask, original, brandColor(original), themed = fromPack || hasMono)
    }

    /** Draws [src] into a [size] bitmap; [over] grows the drawable past the edges on each side. */
    private fun draw(src: Drawable, size: Int, over: Float): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val d = src.constantState?.newDrawable()?.mutate() ?: src.mutate()
        val inset = (size * over).roundToInt()
        d.setBounds(-inset, -inset, size + inset, size + inset)
        d.draw(Canvas(bmp))
        return bmp
    }

    private fun alphaMask(b: Bitmap): ByteArray {
        val px = IntArray(b.width * b.height)
        b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        return ByteArray(px.size) { (px[it] ushr 24).toByte() }
    }

    /**
     * For icons without a separate glyph layer: treats the most common colour around the icon's
     * edge as its background plate, and marks pixels that differ from it as the glyph.
     */
    private fun contrastMask(b: Bitmap): ByteArray {
        val w = b.width
        val px = IntArray(w * w)
        b.getPixels(px, 0, w, 0, 0, w, w)
        // Sample a ring at ~80% radius to find the plate colour.
        var rs = 0L; var gs = 0L; var bs = 0L; var n = 0; var alphaSum = 0L; var ringCount = 0
        val c = w / 2f
        for (y in 0 until w) for (x in 0 until w) {
            val dx = x - c; val dy = y - c
            val r = sqrt(dx * dx + dy * dy) / c
            if (r in 0.70f..0.80f) {
                val p = px[y * w + x]
                val a = p ushr 24
                alphaSum += a; ringCount++
                if (a > 200) { rs += (p shr 16) and 0xFF; gs += (p shr 8) and 0xFF; bs += p and 0xFF; n++ }
            }
        }
        val transparentPlate = ringCount == 0 || alphaSum / ringCount < 128
        // Full-picture icons (games, photos) have no plain plate: turn their brightness into dots instead.
        if (!transparentPlate && n > 0) {
            var varSum = 0.0
            val mr = rs.toDouble() / n; val mg = gs.toDouble() / n; val mb = bs.toDouble() / n
            for (y in 0 until w) for (x in 0 until w) {
                val dx = x - c; val dy = y - c
                val r = sqrt(dx * dx + dy * dy) / c
                if (r in 0.70f..0.80f) {
                    val p = px[y * w + x]
                    if ((p ushr 24) > 200) {
                        val vr = ((p shr 16) and 0xFF) - mr; val vg = ((p shr 8) and 0xFF) - mg; val vb = (p and 0xFF) - mb
                        varSum += vr * vr + vg * vg + vb * vb
                    }
                }
            }
            if (sqrt(varSum / n) > 55.0) return luminanceMask(px, w)
        }
        val br = if (n > 0) (rs / n).toInt() else 0
        val bg = if (n > 0) (gs / n).toInt() else 0
        val bb = if (n > 0) (bs / n).toInt() else 0
        val out = ByteArray(px.size)
        var maxD = 1f
        val d = FloatArray(px.size)
        for (i in px.indices) {
            val p = px[i]
            val a = (p ushr 24) / 255f
            d[i] = if (transparentPlate) {
                a * 255f
            } else {
                val dr = ((p shr 16) and 0xFF) - br
                val dg = ((p shr 8) and 0xFF) - bg
                val db = (p and 0xFF) - bb
                a * sqrt((dr * dr + dg * dg + db * db).toFloat())
            }
            if (d[i] > maxD) maxD = d[i]
        }
        for (i in px.indices) {
            val v = (d[i] / maxD).coerceIn(0f, 1f)
            // Push mid-tones apart so the glyph reads clearly.
            val s = ((v - 0.18f) / 0.5f).coerceIn(0f, 1f)
            out[i] = (s * 255).roundToInt().toByte()
        }
        // Keep the glyph inside the tile's circle so plate corners never show up.
        for (y in 0 until w) for (x in 0 until w) {
            val dx = x - c; val dy = y - c
            if (sqrt(dx * dx + dy * dy) > c * 0.86f) out[y * w + x] = 0
        }
        return out
    }

    /** Brightness-based mask, stretched so the picture's darkest parts are off and brightest are on. */
    private fun luminanceMask(px: IntArray, w: Int): ByteArray {
        val lum = FloatArray(px.size) { i ->
            val p = px[i]
            val a = (p ushr 24) / 255f
            a * (0.299f * ((p shr 16) and 0xFF) + 0.587f * ((p shr 8) and 0xFF) + 0.114f * (p and 0xFF))
        }
        val sorted = lum.sortedArray()
        val lo = sorted[(sorted.size * 0.08).toInt()]
        val hi = sorted[(sorted.size * 0.95).toInt()].coerceAtLeast(lo + 1f)
        val c = w / 2f
        return ByteArray(px.size) { i ->
            val x = i % w; val y = i / w
            val dx = x - c; val dy = y - c
            if (sqrt(dx * dx + dy * dy) > c * 0.9f) 0.toByte()
            else (((lum[i] - lo) / (hi - lo)).coerceIn(0f, 1f) * 255).roundToInt().toByte()
        }
    }

    private fun brandColor(b: Bitmap): Int {
        val small = Bitmap.createScaledBitmap(b, 24, 24, true)
        val px = IntArray(24 * 24)
        small.getPixels(px, 0, 24, 0, 0, 24, 24)
        small.recycle()
        var rs = 0f; var gs = 0f; var bs = 0f; var ws = 0f
        val hsv = FloatArray(3)
        for (p in px) {
            if ((p ushr 24) < 200) continue
            Color.colorToHSV(p, hsv)
            val wgt = hsv[1] * hsv[2]
            if (wgt < 0.2f) continue
            rs += ((p shr 16) and 0xFF) * wgt; gs += ((p shr 8) and 0xFF) * wgt; bs += (p and 0xFF) * wgt; ws += wgt
        }
        if (ws <= 0f) return Color.WHITE
        val col = Color.rgb((rs / ws).toInt(), (gs / ws).toInt(), (bs / ws).toInt())
        Color.colorToHSV(col, hsv)
        hsv[2] = max(hsv[2], 0.85f)
        return Color.HSVToColor(hsv)
    }

    /** Renders an icon in [cfg]'s style. Returns the picture and whether it should be theme-tinted. */
    fun render(src: IconSource, cfg: IconConfig): Pair<ImageBitmap, Boolean> = if (keepsOriginal(src, cfg)) src.original.asImageBitmap() to false else when (cfg.style) {
        IconStyle.ORIGINAL -> src.original.asImageBitmap() to false
        IconStyle.GREYSCALE -> src.original.asImageBitmap() to false
        IconStyle.GLYPH -> renderGlyph(src) to true
        IconStyle.DOTS -> renderDots(src, cfg, Color.WHITE) to true
        IconStyle.COLOR_DOTS -> renderDots(src, cfg, src.brand) to false
    }

    fun keepsOriginal(src: IconSource, cfg: IconConfig): Boolean =
        src.fixed || (!cfg.adaptUnsupported && !src.themed)

    private fun renderGlyph(src: IconSource): ImageBitmap {
        val alpha = Bitmap.createBitmap(MASK, MASK, Bitmap.Config.ARGB_8888)
        val px = IntArray(MASK * MASK) { ((src.mask[it].toInt() and 0xFF) shl 24) or 0xFFFFFF }
        alpha.setPixels(px, 0, MASK, 0, 0, MASK, MASK)
        val out = Bitmap.createScaledBitmap(alpha, sizePx, sizePx, true)
        if (out !== alpha) alpha.recycle()
        return out.asImageBitmap()
    }

    private fun renderDots(src: IconSource, cfg: IconConfig, color: Int): ImageBitmap {
        val n = cfg.density.coerceIn(8, 48)
        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        val dim = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; alpha = 34 }
        val pitch = sizePx / n.toFloat()
        val path = Path()
        for (gy in 0 until n) for (gx in 0 until n) {
            // Average the mask over this cell.
            val x0 = gx * MASK / n; val x1 = max(x0 + 1, (gx + 1) * MASK / n)
            val y0 = gy * MASK / n; val y1 = max(y0 + 1, (gy + 1) * MASK / n)
            var sum = 0; var cnt = 0
            for (y in y0 until y1) for (x in x0 until x1) { sum += src.mask[y * MASK + x].toInt() and 0xFF; cnt++ }
            val v = sum / (cnt * 255f)
            val cx = gx * pitch + pitch / 2f
            val cy = gy * pitch + pitch / 2f
            val full = pitch * 0.42f
            val radius = when {
                cfg.shaded -> if (v < 0.12f) 0f else full * min(1f, 0.45f + v * 0.75f)
                else -> if (v >= 0.4f) full else 0f
            }
            if (radius > 0f) {
                drawDot(canvas, cfg.dotShape, cx, cy, radius, paint, path)
            } else if (cfg.unlit) {
                val dx = cx - sizePx / 2f; val dy = cy - sizePx / 2f
                if (sqrt(dx * dx + dy * dy) < sizePx * 0.46f) drawDot(canvas, cfg.dotShape, cx, cy, full * 0.7f, dim, path)
            }
        }
        return out.asImageBitmap()
    }

    private fun drawDot(c: Canvas, shape: DotShape, x: Float, y: Float, r: Float, p: Paint, path: Path) {
        when (shape) {
            DotShape.CIRCLE -> c.drawCircle(x, y, r, p)
            DotShape.SQUARE -> c.drawRect(x - r * 0.9f, y - r * 0.9f, x + r * 0.9f, y + r * 0.9f, p)
            DotShape.DIAMOND -> {
                path.reset()
                path.moveTo(x, y - r * 1.15f); path.lineTo(x + r * 1.15f, y)
                path.lineTo(x, y + r * 1.15f); path.lineTo(x - r * 1.15f, y); path.close()
                c.drawPath(path, p)
            }
        }
    }

    companion object {
        const val MASK = 192
    }
}
