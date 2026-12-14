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
    fun decode(path: String, cols: Int, rows: Int): DotFrames? = runCatching {
        val work = Bitmap.createBitmap(max(1, cols * 6), max(1, rows * 6), Bitmap.Config.ARGB_8888)
        val canvas = ACanvas(work)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val frames = ArrayList<IntArray>()
        val delays = ArrayList<Int>()

        fun cropScale(srcW: Int, srcH: Int): FloatArray {
            // Scale so the picture covers the grid, then centre it.
            val s = max(work.width / srcW.toFloat(), work.height / srcH.toFloat())
            return floatArrayOf(s, (work.width - srcW * s) / 2f, (work.height - srcH * s) / 2f)
        }

        if (isGif(path)) {
            val movie = android.graphics.Movie.decodeFile(path) ?: return@runCatching null
            val mw = max(1, movie.width()); val mh = max(1, movie.height())
            val duration = movie.duration()
            val (s, dx, dy) = cropScale(mw, mh).let { Triple(it[0], it[1], it[2]) }
            val step = 70
            val total = if (duration <= 0) 1 else min(120, max(1, duration / step))
            for (i in 0 until total) {
                work.eraseColor(0)
                canvas.save(); canvas.translate(dx, dy); canvas.scale(s, s)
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
            val (s, dx, dy) = cropScale(bmp.width, bmp.height).let { Triple(it[0], it[1], it[2]) }
            canvas.save(); canvas.translate(dx, dy); canvas.scale(s, s)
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
fun PixelWidget(path: String?, w: Int, h: Int, density: Int, mono: Boolean, play: Boolean) {
    val p = LocalPalette.current
    val shape = LocalDotShape.current
    val cols = (w * density).coerceAtLeast(4)
    val rows = (h * density).coerceAtLeast(4)
    val frames by produceState<DotFrames?>(null, path, cols, rows) {
        value = if (path == null) null else withContext(Dispatchers.Default) { PixelArt.decode(path, cols, rows) }
    }
    var index by remember { mutableIntStateOf(0) }
    val f = frames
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
    BoxWithConstraints(Modifier.fillMaxSize().padding(6.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val pitch = min(size.width / cols, size.height / rows)
            val ox = (size.width - pitch * cols) / 2f
            val oy = (size.height - pitch * rows) / 2f
            val radius = pitch * 0.42f
            if (f == null) {
                // No picture yet: a faint grid with a dotted frame, so the widget is easy to find.
                for (r in 0 until rows) for (c in 0 until cols) {
                    val edge = r == 0 || c == 0 || r == rows - 1 || c == cols - 1
                    drawDot(shape, if (edge) p.fg3 else p.dotOff, Offset(ox + c * pitch + pitch / 2, oy + r * pitch + pitch / 2), radius * 0.8f)
                }
                return@Canvas
            }
            val frame = f.frames[index.coerceIn(0, f.frames.size - 1)]
            for (r in 0 until rows) for (c in 0 until cols) {
                val argb = frame[r * cols + c]
                val a = (argb ushr 24) / 255f
                if (a < 0.12f) continue
                val center = Offset(ox + c * pitch + pitch / 2, oy + r * pitch + pitch / 2)
                if (mono) {
                    val lum = (0.2126f * ((argb shr 16) and 0xFF) + 0.7152f * ((argb shr 8) and 0xFF) + 0.0722f * (argb and 0xFF)) / 255f
                    val level = if (p.isDark) lum else 1f - lum
                    if (level < 0.08f) continue
                    drawDot(shape, p.fg.copy(alpha = a), center, radius * (0.35f + 0.65f * level))
                } else {
                    drawDot(shape, Color(argb), center, radius)
                }
            }
        }
    }
}
