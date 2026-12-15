package com.monodot.launcher.ui.widgets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as ACanvas
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.monodot.launcher.ui.LocalDotShape
import com.monodot.launcher.ui.LocalPalette
import com.monodot.launcher.ui.drawDot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A picture or GIF turned into a grid of coloured dots, one IntArray (ARGB per dot) per frame. */
class DotFrames(val cols: Int, val rows: Int, val frames: List<IntArray>, val delays: IntArray)

object PixelArt {
    /**
     * Which part of the picture shows: the point at the middle of the frame, as a share of the picture's
     * width and height, and how far it is zoomed in past just covering the frame.
     */
    data class Crop(val cx: Float, val cy: Float, val zoom: Float) {
        fun save(): String = String.format(java.util.Locale.US, "%.4f,%.4f,%.3f", cx, cy, zoom)
        companion object {
            fun parse(s: String): Crop? {
                val v = s.split(',').mapNotNull { it.trim().toFloatOrNull() }
                return if (v.size == 3) Crop(v[0], v[1], v[2].coerceIn(1f, 8f)) else null
            }
        }
    }

    /** Scale and offset that show [crop] of a srcW x srcH picture in a frame of frameW x frameH, kept inside the picture. */
    fun cropTransform(frameW: Float, frameH: Float, srcW: Float, srcH: Float, crop: Crop): FloatArray {
        val s = max(frameW / srcW, frameH / srcH) * crop.zoom
        val hx = frameW / (2f * srcW * s)
        val hy = frameH / (2f * srcH * s)
        val cx = if (hx >= 0.5f) 0.5f else crop.cx.coerceIn(hx, 1f - hx)
        val cy = if (hy >= 0.5f) 0.5f else crop.cy.coerceIn(hy, 1f - hy)
        return floatArrayOf(s, frameW / 2f - cx * srcW * s, frameH / 2f - cy * srcH * s)
    }

    /** Dots for a picture already in memory, for the live preview while cropping. */
    fun dotsFrom(bmp: Bitmap, cols: Int, rows: Int, crop: Crop): IntArray {
        val work = Bitmap.createBitmap(max(1, cols * 4), max(1, rows * 4), Bitmap.Config.ARGB_8888)
        val canvas = ACanvas(work)
        val t = cropTransform(work.width.toFloat(), work.height.toFloat(), bmp.width.toFloat(), bmp.height.toFloat(), crop)
        canvas.translate(t[1], t[2]); canvas.scale(t[0], t[0])
        canvas.drawBitmap(bmp, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        val out = average(work, cols, rows)
        work.recycle()
        return out
    }

    private fun dir(context: Context) = File(context.filesDir, "pixel").apply { mkdirs() }

    /** Copies the chosen picture into the launcher's own storage, so it keeps working if the original moves. */
    suspend fun import(context: Context, uri: Uri, widgetId: Long): String? = withContext(Dispatchers.IO) {
        runCatching {
            val f = File(dir(context), "w$widgetId-${System.currentTimeMillis()}")
            context.contentResolver.openInputStream(uri)?.use { input -> f.outputStream().use { input.copyTo(it) } } ?: return@runCatching null
            f.absolutePath
        }.getOrNull()
    }

    fun delete(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching { File(path).takeIf { it.parentFile?.name == "pixel" }?.delete() }
    }

    private fun isGif(path: String): Boolean = runCatching {
        File(path).inputStream().use { val b = ByteArray(4); it.read(b) == 4 && String(b, Charsets.US_ASCII) == "GIF8" }
    }.getOrDefault(false)

    /** Size of the working image: big enough to average from, small enough to be quick. */
    private const val WORK = 256

    /**
     * Decodes [path] into dots, cropped to fill a cols x rows grid. GIFs are sampled every
     * ~70 ms (up to 120 frames); other pictures give one frame.
     */
    @Suppress("DEPRECATION")
    fun decode(path: String, cols: Int, rows: Int, stretch: Boolean = false, crop: Crop? = null): DotFrames? = runCatching {
        val work = Bitmap.createBitmap(max(1, cols * 6), max(1, rows * 6), Bitmap.Config.ARGB_8888)
        val canvas = ACanvas(work)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val frames = ArrayList<IntArray>()
        val delays = ArrayList<Int>()

        // Scale x, scale y, then the offset. Stretch fits the whole picture to the grid;
        // crop scales it evenly to cover the grid and centres it.
        fun cropScale(srcW: Int, srcH: Int): FloatArray {
            if (crop != null) {
                val t = cropTransform(work.width.toFloat(), work.height.toFloat(), srcW.toFloat(), srcH.toFloat(), crop)
                return floatArrayOf(t[0], t[0], t[1], t[2])
            }
            if (stretch) return floatArrayOf(work.width / srcW.toFloat(), work.height / srcH.toFloat(), 0f, 0f)
            val s = max(work.width / srcW.toFloat(), work.height / srcH.toFloat())
            return floatArrayOf(s, s, (work.width - srcW * s) / 2f, (work.height - srcH * s) / 2f)
        }

        if (isGif(path)) {
            val movie = android.graphics.Movie.decodeFile(path) ?: return@runCatching null
            val mw = max(1, movie.width()); val mh = max(1, movie.height())
            val duration = movie.duration()
            val (s, dx, dy) = cropScale(mw, mh).let { Triple(it[0], it[2], it[3]) }; val sy = cropScale(mw, mh)[1]
            val step = 70
            val total = if (duration <= 0) 1 else min(120, max(1, duration / step))
            for (i in 0 until total) {
                work.eraseColor(0)
                canvas.save(); canvas.translate(dx, dy); canvas.scale(s, sy)
                movie.setTime(if (duration <= 0) 0 else i * step % duration)
                movie.draw(canvas, 0f, 0f, paint)
                canvas.restore()
                frames += average(work, cols, rows)
                delays += step
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= WORK && bounds.outHeight / (sample * 2) >= WORK) sample *= 2
            val bmp = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return@runCatching null
            val (s, dx, dy) = cropScale(bmp.width, bmp.height).let { Triple(it[0], it[2], it[3]) }; val sy = cropScale(bmp.width, bmp.height)[1]
            canvas.save(); canvas.translate(dx, dy); canvas.scale(s, sy)
            canvas.drawBitmap(bmp, 0f, 0f, paint)
            canvas.restore()
            bmp.recycle()
            frames += average(work, cols, rows)
            delays += 1000
        }
        work.recycle()
        DotFrames(cols, rows, frames, delays.toIntArray())
    }.getOrNull()

    /** Averages each block of the working image into one dot colour, weighting by alpha. */
    private fun average(src: Bitmap, cols: Int, rows: Int): IntArray {
        val w = src.width; val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val out = IntArray(cols * rows)
        for (r in 0 until rows) for (c in 0 until cols) {
            val x0 = c * w / cols; val x1 = max(x0 + 1, (c + 1) * w / cols)
            val y0 = r * h / rows; val y1 = max(y0 + 1, (r + 1) * h / rows)
            var a = 0L; var rr = 0L; var gg = 0L; var bb = 0L; var n = 0
            for (y in y0 until y1) for (x in x0 until x1) {
                val p = px[y * w + x]
                val pa = p ushr 24
                a += pa; rr += ((p shr 16) and 0xFF) * pa; gg += ((p shr 8) and 0xFF) * pa; bb += (p and 0xFF) * pa; n++
            }
            out[r * cols + c] = if (a == 0L) 0 else {
                val alpha = (a / n).toInt()
                (alpha shl 24) or ((rr / a).toInt() shl 16) or ((gg / a).toInt() shl 8) or (bb / a).toInt()
            }
        }
        return out
    }
}

/**
 * The dot picture widget. [path] is the stored picture (null shows a placeholder).
 * [density] is dots per home cell; [mono] draws it in the launcher's colour, with dot size
 * following brightness, instead of the picture's own colours.
 */
@Composable
fun PixelWidget(path: String?, w: Int, h: Int, density: Int, mono: Boolean, play: Boolean, focus: Boolean = false, stretch: Boolean = true, bright: Float = 1f, crop: PixelArt.Crop? = null) {
    // Fill the whole frame: the grid follows the widget's real width and height, so the picture
    // reaches the edges with only a thin rim instead of a thick border on one side.
    BoxWithConstraints(Modifier.fillMaxSize().padding(2.dp)) {
        val shortPx = min(constraints.maxWidth, constraints.maxHeight).toFloat().coerceAtLeast(1f)
        val step = shortPx / (min(w, h) * density).coerceAtLeast(4)
        val cols = (constraints.maxWidth / step).toInt().coerceAtLeast(4)
        val rows = (constraints.maxHeight / step).toInt().coerceAtLeast(4)
        PixelGrid(path, cols, rows, mono, play, focus, stretch, frame = LocalFrameShape.current, bright = bright, crop = crop)
    }
}

@Composable
private fun PixelGrid(path: String?, cols: Int, rows: Int, mono: Boolean, play: Boolean, focus: Boolean, stretch: Boolean, frame: androidx.compose.ui.graphics.Shape?, bright: Float = 1f, crop: PixelArt.Crop? = null) {
    val p = LocalPalette.current
    val shape = LocalDotShape.current
    val frames by produceState<DotFrames?>(null, path, cols, rows, stretch, crop) {
        value = if (path == null) null else withContext(Dispatchers.Default) { PixelArt.decode(path, cols, rows, stretch, crop) }
    }
    var index by remember { mutableIntStateOf(0) }
    val f = frames
    // With "bring out the subject", each frame becomes a level per dot that favours the main shape.
    val focused by produceState<List<FloatArray>?>(null, f, mono, focus) {
        value = if (f != null && mono && focus) withContext(Dispatchers.Default) { f.frames.map { Subject.levels(it, f.cols, f.rows) } } else null
    }
    LaunchedEffect(f, play) {
        index = 0
        if (f == null || f.frames.size < 2 || !play) return@LaunchedEffect
        var next = 0L
        while (true) {
            withFrameMillis { now ->
                if (next == 0L) next = now + f.delays[0]
                if (now >= next) {
                    index = (index + 1) % f.frames.size
                    next = now + f.delays[index]
                }
            }
        }
    }
    run {
        Canvas(Modifier.fillMaxSize()) {
            // Draw at the size the frames were made for. While a new dot size is still being worked out,
            // the old frames stay on screen at their own size instead of being read with the new one.
            val cols = f?.cols ?: cols
            val rows = f?.rows ?: rows
            val pitch = min(size.width / cols, size.height / rows)
            val ox = (size.width - pitch * cols) / 2f
            val oy = (size.height - pitch * rows) / 2f
            val radius = pitch * 0.42f
            // Only whole dots inside the frame's curve, so the corners follow its shape instead of cutting dots in half.
            val pad = 2.dp.toPx()
            val outline = frame?.createOutline(androidx.compose.ui.geometry.Size(size.width + pad * 2, size.height + pad * 2), layoutDirection, this)
            fun inside(c: Offset): Boolean = fitsIn(outline, c.x + pad, c.y + pad, radius + pad * 0.5f)
            if (f == null) {
                // No picture yet: a faint grid with a dotted frame, so the widget is easy to find.
                for (r in 0 until rows) for (c in 0 until cols) {
                    val edge = r == 0 || c == 0 || r == rows - 1 || c == cols - 1
                    val at = Offset(ox + c * pitch + pitch / 2, oy + r * pitch + pitch / 2)
                    if (inside(at)) drawDot(shape, if (edge) p.fg3 else p.dotOff, at, radius * 0.8f)
                }
                return@Canvas
            }
            val at = index.coerceIn(0, f.frames.size - 1)
            val frame = f.frames[at]
            val levels = focused?.takeIf { it.size == f.frames.size }?.getOrNull(at)?.takeIf { it.size == cols * rows }
            for (r in 0 until rows) for (c in 0 until cols) {
                val argb = frame[r * cols + c]
                if (levels != null) {
                    val level = levels[r * cols + c]
                    if (level < 0.06f) continue
                    val center = Offset(ox + c * pitch + pitch / 2, oy + r * pitch + pitch / 2)
                    if (!inside(center)) continue
                    drawDot(shape, p.fg, center, radius * (0.3f + 0.7f * level))
                    continue
                }
                val a = (argb ushr 24) / 255f
                if (a < 0.12f) continue
                val center = Offset(ox + c * pitch + pitch / 2, oy + r * pitch + pitch / 2)
                if (!inside(center)) continue
                if (mono) {
                    val lum = (0.2126f * ((argb shr 16) and 0xFF) + 0.7152f * ((argb shr 8) and 0xFF) + 0.0722f * (argb and 0xFF)) / 255f
                    val level = ((if (p.isDark) lum else 1f - lum) * bright).coerceAtMost(1f)
                    if (level < 0.08f) continue
                    drawDot(shape, p.fg.copy(alpha = a), center, radius * (0.35f + 0.65f * level))
                } else {
                    drawDot(shape, if (bright == 1f) Color(argb) else brighten(argb, bright), center, radius)
                }
            }
        }
    }
}


/** Scales a colour's light by [k], keeping its hue: above 1 brighter, below 1 darker. */
private fun brighten(argb: Int, k: Float): Color {
    fun ch(v: Int) = (v * k).coerceIn(0f, 255f) / 255f
    return Color(ch((argb shr 16) and 0xFF), ch((argb shr 8) and 0xFF), ch(argb and 0xFF), ((argb ushr 24) and 0xFF) / 255f)
}

/** True when a dot of [r] centred at x, y sits wholly inside [outline] (none means no frame to follow). */
private fun fitsIn(outline: androidx.compose.ui.graphics.Outline?, x: Float, y: Float, r: Float): Boolean = when (outline) {
    null -> true
    is androidx.compose.ui.graphics.Outline.Rectangle -> outline.rect.let { x - r >= it.left && x + r <= it.right && y - r >= it.top && y + r <= it.bottom }
    is androidx.compose.ui.graphics.Outline.Rounded -> {
        val rr = outline.roundRect
        val cr = min(rr.topLeftCornerRadius.x, min(rr.width, rr.height) / 2f)
        val inRect = x - r >= rr.left && x + r <= rr.right && y - r >= rr.top && y + r <= rr.bottom
        if (!inRect) false else {
            // How far into the nearest corner's circle the dot reaches.
            val cx = x.coerceIn(rr.left + cr, rr.right - cr)
            val cy = y.coerceIn(rr.top + cr, rr.bottom - cr)
            val dx = x - cx; val dy = y - cy
            val room = (cr - r).coerceAtLeast(0f)
            dx * dx + dy * dy <= room * room
        }
    }
    is androidx.compose.ui.graphics.Outline.Generic -> outline.path.getBounds().let { x - r >= it.left && x + r <= it.right && y - r >= it.top && y + r <= it.bottom }
}

/**
 * Picks out the main subject of a frame for mono drawing: the background colour is read from the
 * edges, dots that differ from it count as the subject, the subject's shading is stretched to full
 * contrast, and its outline is drawn bright. Returns a 0..1 level per dot.
 */
object Subject {
    fun levels(argb: IntArray, cols: Int, rows: Int): FloatArray {
        val n = cols * rows
        val r = FloatArray(n); val g = FloatArray(n); val b = FloatArray(n); val lum = FloatArray(n); val a = FloatArray(n)
        for (i in 0 until n) {
            val p = argb[i]
            a[i] = (p ushr 24) / 255f
            r[i] = ((p shr 16) and 0xFF) / 255f; g[i] = ((p shr 8) and 0xFF) / 255f; b[i] = (p and 0xFF) / 255f
            lum[i] = 0.2126f * r[i] + 0.7152f * g[i] + 0.0722f * b[i]
        }
        // Background: the average colour around the border.
        var br = 0f; var bg = 0f; var bb = 0f; var bn = 0
        for (y in 0 until rows) for (x in 0 until cols) {
            if (x != 0 && y != 0 && x != cols - 1 && y != rows - 1) continue
            val i = y * cols + x
            br += r[i]; bg += g[i]; bb += b[i]; bn++
        }
        if (bn > 0) { br /= bn; bg /= bn; bb /= bn }
        // How far each dot is from the background colour, softened over its neighbours.
        val raw = FloatArray(n)
        for (i in 0 until n) {
            val d = kotlin.math.sqrt((r[i] - br) * (r[i] - br) + (g[i] - bg) * (g[i] - bg) + (b[i] - bb) * (b[i] - bb))
            raw[i] = if (a[i] < 0.12f) 0f else ((d - 0.10f) / 0.18f).coerceIn(0f, 1f)
        }
        val mask = FloatArray(n)
        for (y in 0 until rows) for (x in 0 until cols) {
            var s = 0f; var k = 0
            for (dy in -1..1) for (dx in -1..1) {
                val xx = x + dx; val yy = y + dy
                if (xx in 0 until cols && yy in 0 until rows) { s += raw[yy * cols + xx]; k++ }
            }
            mask[y * cols + x] = (s / k * 1.4f).coerceIn(0f, 1f)
        }
        // If almost everything differs from the edges (a full-frame photo), fall back to shading and outline only.
        val cover = mask.average().toFloat()
        if (cover > 0.85f || cover < 0.02f) for (i in 0 until n) mask[i] = if (a[i] < 0.12f) 0f else 1f
        // Stretch the subject's shading to full contrast.
        val inside = lum.indices.filter { mask[it] > 0.5f }.map { lum[it] }.sorted()
        val lo = if (inside.isEmpty()) 0f else inside[(inside.size * 0.05f).toInt().coerceIn(0, inside.size - 1)]
        val hi = if (inside.isEmpty()) 1f else inside[(inside.size * 0.95f).toInt().coerceIn(0, inside.size - 1)]
        val span = (hi - lo).coerceAtLeast(0.08f)
        // Outline: how sharply brightness or subject changes around each dot.
        val edge = FloatArray(n)
        var maxEdge = 0.0001f
        for (y in 0 until rows) for (x in 0 until cols) {
            fun l(xx: Int, yy: Int) = lum[yy.coerceIn(0, rows - 1) * cols + xx.coerceIn(0, cols - 1)] + mask[yy.coerceIn(0, rows - 1) * cols + xx.coerceIn(0, cols - 1)] * 0.6f
            val gx = l(x + 1, y - 1) + 2 * l(x + 1, y) + l(x + 1, y + 1) - l(x - 1, y - 1) - 2 * l(x - 1, y) - l(x - 1, y + 1)
            val gy = l(x - 1, y + 1) + 2 * l(x, y + 1) + l(x + 1, y + 1) - l(x - 1, y - 1) - 2 * l(x, y - 1) - l(x + 1, y - 1)
            val e = kotlin.math.sqrt(gx * gx + gy * gy)
            edge[y * cols + x] = e
            if (e > maxEdge) maxEdge = e
        }
        val out = FloatArray(n)
        for (i in 0 until n) {
            val shade = ((lum[i] - lo) / span).coerceIn(0f, 1f)
            val e = (edge[i] / maxEdge * 1.6f).coerceIn(0f, 1f)
            val body = mask[i] * (0.28f + 0.55f * shade)
            out[i] = maxOf(body, e * maxOf(mask[i], 0.5f)).coerceIn(0f, 1f)
        }
        return out
    }
}
