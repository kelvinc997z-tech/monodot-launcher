package com.monodot.launcher.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.core.graphics.ColorUtils
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Material You colours made by Monodot itself, from the wallpaper on your home screen.
 * Some phones keep their own system colours even when the wallpaper changes, so Monodot
 * doesn't rely on them: it reads the main colour of the home screen and builds its tones from it.
 */
object YouColors {
    private const val KEY = "you_seed"

    /** The wallpaper's main colour as ARGB, or null when Monodot hasn't seen the home screen yet. */
    var seed by mutableStateOf<Int?>(null)
        private set

    /** The colour saved last time, read without touching [seed]. */
    fun stored(context: Context): Int? {
        val sp = context.getSharedPreferences("monodot", Context.MODE_PRIVATE)
        return if (sp.contains(KEY)) sp.getInt(KEY, 0) else null
    }

    /** Takes in a new picture of the home screen; changes the colours only when the main colour really moved. */
    fun offer(context: Context, picture: Bitmap) {
        val next = seedFrom(picture)
        val now = seed ?: stored(context)
        if (now != null && close(now, next)) { if (seed == null) seed = now; return }
        seed = next
        context.getSharedPreferences("monodot", Context.MODE_PRIVATE).edit().putInt(KEY, next).apply()
    }

    /** The wallpaper colours Android reports, for when Monodot has no picture of the home screen. */
    fun fromSystem(context: Context): Int? {
        if (android.os.Build.VERSION.SDK_INT < 27) return null
        return runCatching {
            android.app.WallpaperManager.getInstance(context)
                .getWallpaperColors(android.app.WallpaperManager.FLAG_SYSTEM)?.primaryColor?.toArgb()
        }.getOrNull()
    }

    private fun close(a: Int, b: Int): Boolean {
        val ha = FloatArray(3); val hb = FloatArray(3)
        ColorUtils.colorToHSL(a, ha); ColorUtils.colorToHSL(b, hb)
        val greyA = ha[1] < 0.12f; val greyB = hb[1] < 0.12f
        if (greyA || greyB) return greyA == greyB
        var d = abs(ha[0] - hb[0]); if (d > 180f) d = 360f - d
        return d < 14f && abs(ha[1] - hb[1]) < 0.2f
    }

    /** The colour the eye picks out first: the hue with the most colourful area, or grey for a plain picture. */
    fun seedFrom(bmp: Bitmap): Int {
        val w = bmp.width; val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        val bins = FloatArray(36)
        val sat = FloatArray(36)
        val hsv = FloatArray(3)
        var total = 0f
        for (p in px) {
            android.graphics.Color.colorToHSV(p, hsv)
            val chroma = hsv[1] * hsv[2]
            if (chroma < 0.1f || hsv[2] < 0.18f) continue
            val b = (hsv[0] / 10f).toInt().coerceIn(0, 35)
            bins[b] += chroma
            sat[b] += hsv[1] * chroma
            total += chroma
        }
        // Too little colour on screen: a grey theme.
        if (total < px.size * 0.03f) return android.graphics.Color.rgb(128, 128, 128)
        var best = 0; var bestScore = -1f
        for (i in 0 until 36) {
            val s = bins[(i + 35) % 36] * 0.5f + bins[i] + bins[(i + 1) % 36] * 0.5f
            if (s > bestScore) { bestScore = s; best = i }
        }
        // Average the hue across the winning bins, on the colour wheel.
        var x = 0f; var y = 0f; var wsum = 0f; var ssum = 0f
        for (k in -1..1) {
            val i = (best + k + 36) % 36
            val a = Math.toRadians(i * 10.0 + 5.0)
            x += (cos(a) * bins[i]).toFloat(); y += (sin(a) * bins[i]).toFloat()
            wsum += bins[i]; ssum += sat[i]
        }
        val hue = ((Math.toDegrees(atan2(y.toDouble(), x.toDouble())) + 360.0) % 360.0).toFloat()
        val s = if (wsum > 0f) (ssum / wsum).coerceIn(0.2f, 1f) else 0.5f
        return ColorUtils.HSLToColor(floatArrayOf(hue, s, 0.5f))
    }

    /** A colour of the seed's hue at a given perceived lightness (0 black to 100 white). */
    private fun tone(hue: Float, s: Float, lightness: Float): Color {
        var lo = 0f; var hi = 1f
        val lab = DoubleArray(3)
        repeat(18) {
            val mid = (lo + hi) / 2f
            ColorUtils.colorToLAB(ColorUtils.HSLToColor(floatArrayOf(hue, s, mid)), lab)
            if (lab[0] < lightness) lo = mid else hi = mid
        }
        return Color(ColorUtils.HSLToColor(floatArrayOf(hue, s, (lo + hi) / 2f)))
    }

    /** Monodot's palette in the wallpaper's colours: soft tinted surfaces, near black or white text, accent tones for icons. */
    fun palette(seedColor: Int, dark: Boolean): Palette {
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(seedColor, hsl)
        val hue = hsl[0]
        val grey = hsl[1] < 0.12f
        val a1 = if (grey) 0.04f else hsl[1].coerceIn(0.45f, 0.85f)
        val a2 = if (grey) 0.03f else a1 * 0.4f
        val n1 = if (grey) 0.02f else 0.07f
        val n2 = if (grey) 0.03f else 0.13f
        return if (dark) Palette(
            isDark = true,
            bg = tone(hue, n1, 6f), fg = tone(hue, n1, 95f), fg2 = tone(hue, n2, 80f), fg3 = tone(hue, n2, 60f),
            card = tone(hue, n2, 17f), cardHigh = tone(hue, n2, 26f), line = tone(hue, n2, 28f),
            accent = tone(hue, a1, 80f), onAccent = tone(hue, a1, 20f), icon = tone(hue, a1, 90f),
        ) else Palette(
            isDark = false,
            bg = tone(hue, n1, 95f), fg = tone(hue, n1, 10f), fg2 = tone(hue, n2, 30f), fg3 = tone(hue, n2, 50f),
            card = tone(hue, a2, 90f), cardHigh = tone(hue, n2, 90f), line = tone(hue, n2, 80f),
            accent = tone(hue, a1, 40f), onAccent = tone(hue, a1, 100f), icon = tone(hue, a1, 30f),
        )
    }
}
