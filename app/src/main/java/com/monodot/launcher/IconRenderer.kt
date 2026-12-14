package com.monodot.launcher

import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.math.roundToInt

/** Turns app icons into the launcher's monochrome style. Safe to call off the main thread. */
class IconRenderer(context: Context) {
    private val densityDpi = context.resources.displayMetrics.densityDpi
    private val sizePx = (64 * context.resources.displayMetrics.density).roundToInt().coerceAtLeast(48)

    fun render(info: LauncherActivityInfo): Pair<ImageBitmap?, ImageBitmap> {
        val icon: Drawable = info.getIcon(densityDpi)
        val grey = renderGrey(icon)
        val mono = if (Build.VERSION.SDK_INT >= 33 && icon is AdaptiveIconDrawable) {
            icon.monochrome?.let { renderMono(it) }
        } else {
            null
        }
        return mono to grey
    }

    /** Draws the themed-icon layer in white. The layer uses the 108dp adaptive canvas, so it is
     *  drawn slightly larger than the bitmap to make the glyph fill about 60% of the disc. */
    private fun renderMono(layer: Drawable): ImageBitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val d = layer.constantState?.newDrawable()?.mutate() ?: layer.mutate()
        d.colorFilter = PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN)
        val inset = (sizePx * 0.18f).roundToInt()
        d.setBounds(-inset, -inset, sizePx + inset, sizePx + inset)
        d.draw(Canvas(bmp))
        return bmp.asImageBitmap()
    }

    private fun renderGrey(icon: Drawable): ImageBitmap {
        val color = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val d = icon.constantState?.newDrawable()?.mutate() ?: icon.mutate()
        d.setBounds(0, 0, sizePx, sizePx)
        d.draw(Canvas(color))
        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val matrix = ColorMatrix().apply { setSaturation(0f) }
        // Pull the contrast down a little so bright icons sit calmly on black.
        val soften = ColorMatrix(
            floatArrayOf(
                0.85f, 0f, 0f, 0f, 10f,
                0f, 0.85f, 0f, 0f, 10f,
                0f, 0f, 0.85f, 0f, 10f,
                0f, 0f, 0f, 1f, 0f,
            )
        )
        matrix.postConcat(soften)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(matrix)
        }
        Canvas(out).drawBitmap(color, 0f, 0f, paint)
        color.recycle()
        return out.asImageBitmap()
    }
}
