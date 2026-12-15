package com.monodot.launcher.system

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.wallpaper.WallpaperService
import android.view.MotionEvent
import android.view.SurfaceHolder
import java.io.File
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The moving layer of Monodot's live wallpapers: a fine dot grid over the picture that breathes
 * slowly, and sends a ring of light out from every tap.
 */
class LiveDots(private val w: Int, private val h: Int, private val ink: Int, private val accent: Int) {
    private val pitch = min(w, h) / 34f
    private val cols = ceil(w / pitch).toInt() + 1
    private val rows = ceil(h / pitch).toInt() + 1
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val ripples = ArrayList<FloatArray>()
    private val start = SystemClock.uptimeMillis()
    private var lastTap = FloatArray(3)

    fun tap(x: Float, y: Float, now: Long = SystemClock.uptimeMillis()) {
        val t = (now - start).toFloat()
        // The same touch can arrive twice (as a touch and as the launcher's tap message).
        if (t - lastTap[2] < 150f && abs(x - lastTap[0]) < pitch * 2 && abs(y - lastTap[1]) < pitch * 2) return
        lastTap = floatArrayOf(x, y, t)
        ripples += floatArrayOf(x, y, t)
        if (ripples.size > 6) ripples.removeAt(0)
    }

    /** True while a ripple is still spreading, so the caller can draw at full speed only then. */
    fun busy(now: Long): Boolean = ripples.any { (now - start) - it[2] < LIFE }

    fun draw(c: Canvas, now: Long, base: Bitmap?, baseColor: Int, breathe: Boolean = true) {
        val t = (now - start).toFloat()
        ripples.removeAll { t - it[2] > LIFE }
        val sec = t / 1000f
        // The picture drifts very slightly, so the wallpaper feels alive even when untouched.
        if (base != null) {
            val k = 1.04f + 0.012f * sin(sec * 0.22f)
            val dw = w * k; val dh = h * k
            val dx = (w - dw) / 2f + w * 0.008f * sin(sec * 0.13f)
            val dy = (h - dh) / 2f + h * 0.006f * sin(sec * 0.17f + 1f)
            c.drawBitmap(base, null, RectF(dx, dy, dx + dw, dy + dh), bmpPaint)
        } else if (Color.alpha(baseColor) > 0) {
            c.drawColor(baseColor)
        }
        val inkR = Color.red(ink); val inkG = Color.green(ink); val inkB = Color.blue(ink)
        val acR = Color.red(accent); val acG = Color.green(accent); val acB = Color.blue(accent)
        val speed = max(w, h) * 0.75f / 1000f
        val band = pitch * 2.4f
        for (r in 0 until rows) for (col in 0 until cols) {
            var x = col * pitch + pitch / 2f
            var y = r * pitch + pitch / 2f
            // A slow wave of brightness travelling across the grid.
            val wave = 0.5f + 0.5f * sin(sec * 0.8f + x * 0.006f + y * 0.004f)
            var a = if (breathe) 0.04f + 0.06f * wave * wave else 0f
            var hot = 0f
            for (rp in ripples) {
                val age = t - rp[2]
                val radius = age * speed
                val dx = x - rp[0]; val dy = y - rp[1]
                val d = hypot(dx, dy)
                val off = (d - radius) / band
                if (off < -3f || off > 3f) continue
                val fade = 1f - age / LIFE
                val e = exp(-off * off) * fade * fade
                if (e < 0.01f) continue
                hot = max(hot, e)
                if (d > 0.5f) {
                    val push = e * pitch * 0.55f
                    x += dx / d * push; y += dy / d * push
                }
            }
            a += hot * 0.9f
            if (a < 0.02f) continue
            val mix = (hot * 1.3f).coerceAtMost(1f)
            val cr = (inkR + (acR - inkR) * mix).toInt()
            val cg = (inkG + (acG - inkG) * mix).toInt()
            val cb = (inkB + (acB - inkB) * mix).toInt()
            paint.color = Color.argb((a.coerceAtMost(1f) * 255).toInt(), cr, cg, cb)
            c.drawCircle(x, y, pitch * (0.16f + 0.22f * hot), paint)
        }
    }

    companion object {
        const val LIFE = 1800f

        /** Messages the launcher sends while a finger is on the home screen. */
        const val CMD_DOWN = "monodot.down"
        const val CMD_MOVE = "monodot.move"
        const val CMD_UP = "monodot.up"

        const val PREF_BASE = "live_base"          // "stock" or "picture"
        const val PREF_STOCK = "live_stock"        // a StockWallpaper name
        const val PREF_ACCENT = "live_accent"      // ARGB
        const val PREF_PICTURE = "live_picture"    // a file in the app's storage
        const val PREF_MOTION = "live_motion"      // a Monodot design moves on its own

        /** The design to animate, or null when the live wallpaper shows a photo or motion is off. */
        fun movingDesign(sp: SharedPreferences): StockWallpaper? {
            if (sp.getString(PREF_BASE, "stock") == "picture" || !sp.getBoolean(PREF_MOTION, true)) return null
            return runCatching { StockWallpaper.valueOf(sp.getString(PREF_STOCK, StockWallpaper.FIELD.name)!!) }.getOrDefault(StockWallpaper.FIELD)
        }

        /** Keeps a copy of the photo to animate, replacing the last one. */
        fun importPicture(context: Context, uri: android.net.Uri): String? = runCatching {
            val f = File(context.filesDir, "live-picture-${System.currentTimeMillis()}")
            context.contentResolver.openInputStream(uri)?.use { input -> f.outputStream().use { input.copyTo(it) } } ?: return null
            context.filesDir.listFiles()?.filter { it.name.startsWith("live-picture-") && it != f }?.forEach { it.delete() }
            f.absolutePath
        }.getOrNull()

        /** Is Monodot's live wallpaper on the home screen now? */
        fun isActive(context: Context): Boolean =
            runCatching { WallpaperManager.getInstance(context).wallpaperInfo?.packageName == context.packageName }.getOrDefault(false)

        /** Keeps the lock screen on the picture it shows now, so the animated wallpaper goes on the home screen only. */
        fun keepLock(context: Context, sp: SharedPreferences) = runCatching {
            val wm = WallpaperManager.getInstance(context)
            if (wm.getWallpaperId(WallpaperManager.FLAG_LOCK) >= 0) return@runCatching // the lock screen already has its own
            val ours = isActive(context)
            if (wm.wallpaperInfo != null && !ours) return@runCatching // another app's animated wallpaper can't be copied
            val bmp = if (ours) {
                val (w, h) = StockWallpaper.screenSize(context)
                base(context, sp, w, h).first
            } else (wm.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
            if (bmp != null) wm.setBitmap(bmp, null, true, WallpaperManager.FLAG_LOCK)
        }

        /** Lets the lock screen show the home screen's wallpaper again, so the animated one covers both. */
        fun shareLock(context: Context) = runCatching {
            val wm = WallpaperManager.getInstance(context)
            if (wm.getWallpaperId(WallpaperManager.FLAG_LOCK) >= 0) wm.clear(WallpaperManager.FLAG_LOCK)
        }

        /** Opens the phone's own screen for setting the live wallpaper, where you confirm it. */
        fun openSetter(context: Context): Boolean {
            val direct = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
                .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, ComponentName(context, MonodotLiveWallpaper::class.java))
            return context.startSafely(direct) || context.startSafely(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
        }

        /** The still picture under the dots, drawn at [w]x[h], with its ink colour and its plain colour. */
        fun base(context: Context, sp: SharedPreferences, w: Int, h: Int): Triple<Bitmap?, Int, Int> {
            val accent = sp.getInt(PREF_ACCENT, Color.rgb(215, 25, 33))
            if (sp.getString(PREF_BASE, "stock") == "picture") {
                val path = sp.getString(PREF_PICTURE, null)
                val bmp = path?.let { decodeCover(it, w, h) }
                if (bmp != null) return Triple(bmp, Color.WHITE, Color.BLACK)
            }
            val wp = runCatching { StockWallpaper.valueOf(sp.getString(PREF_STOCK, StockWallpaper.FIELD.name)!!) }.getOrDefault(StockWallpaper.FIELD)
            val bmp = runCatching { wp.render(w, h, accent) }.getOrNull()
            val tone = WallTone.of(accent)
            val ink = tone.map(if (wp.light) Color.rgb(20, 20, 20) else Color.rgb(235, 235, 235), wp.light)
            return Triple(bmp, ink, tone.map(if (wp.light) Color.rgb(236, 234, 229) else Color.rgb(6, 6, 6), wp.light))
        }

        fun decodeCover(path: String, w: Int, h: Int): Bitmap? = runCatching {
            if (!File(path).exists()) return null
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, o)
            var s = 1
            while (o.outWidth / (s * 2) >= w && o.outHeight / (s * 2) >= h) s *= 2
            val src = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = s }) ?: return null
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val k = max(w / src.width.toFloat(), h / src.height.toFloat())
            val cw = (w / k).toInt().coerceAtMost(src.width); val ch = (h / k).toInt().coerceAtMost(src.height)
            val l = (src.width - cw) / 2; val t = (src.height - ch) / 2
            Canvas(out).drawBitmap(src, Rect(l, t, l + cw, t + ch), Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
            src.recycle()
            out
        }.getOrNull()
    }
}

/** Monodot's live wallpaper: a Monodot design whose shapes you can push and fling, or your photo with dots that answer taps. */
class MonodotLiveWallpaper : WallpaperService() {
    override fun onCreateEngine(): Engine = DotsEngine()

    inner class DotsEngine : Engine(), SharedPreferences.OnSharedPreferenceChangeListener {
        private val handler = Handler(Looper.getMainLooper())
        private val sp: SharedPreferences = getSharedPreferences("monodot", Context.MODE_PRIVATE)
        private var dots: LiveDots? = null
        private var base: Bitmap? = null
        private var plain = Color.BLACK
        private var design: StockWallpaper? = null
        private var designAccent = 0
        private var grainLayer: Bitmap? = null
        private val bornAt = SystemClock.uptimeMillis()
        private var shown = false
        private var width = 0
        private var height = 0
        private var generation = 0
        private val touch = WallTouch()
        // The same finger can reach us twice: straight from the screen and as the launcher's messages.
        // The first one to start a gesture owns it until it lifts.
        private var owner = 0 // 0 none, 1 screen, 2 launcher
        private var ownerSeen = 0L

        private fun feed(from: Int, kind: Int, x: Float, y: Float) {
            val now = SystemClock.uptimeMillis()
            if (owner != 0 && now - ownerSeen > 1500) owner = 0
            when (kind) {
                0 -> { if (owner != 0 && owner != from) return; owner = from; touch.touchDown(x, y) }
                1 -> { if (owner != from) return; touch.touchMove(x, y) }
                else -> { if (owner != from) return; owner = 0; touch.touchUp(x, y) }
            }
            ownerSeen = now
            if (shown && kind == 0) { handler.removeCallbacks(frame); handler.post(frame) }
        }

        private val frame = object : Runnable {
            override fun run() {
                drawFrame()
                if (shown) {
                    val now = SystemClock.uptimeMillis()
                    val fast = dots?.busy(now) == true || (design != null && touch.busy())
                    handler.postDelayed(this, if (fast) 16L else if (design != null) 33L else 40L)
                }
            }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            setTouchEventsEnabled(true)
            sp.registerOnSharedPreferenceChangeListener(this)
        }

        override fun onDestroy() {
            sp.unregisterOnSharedPreferenceChangeListener(this)
            handler.removeCallbacks(frame)
            super.onDestroy()
        }

        override fun onSharedPreferenceChanged(prefs: SharedPreferences?, key: String?) {
            if (key != null && key.startsWith("live_") && width > 0) rebuild(width, height)
        }

        override fun onVisibilityChanged(visible: Boolean) {
            shown = visible
            handler.removeCallbacks(frame)
            if (visible) handler.post(frame)
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, w: Int, h: Int) {
            super.onSurfaceChanged(holder, format, w, h)
            if (w != width || h != height || dots == null) rebuild(w, h)
            drawFrame()
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            shown = false
            handler.removeCallbacks(frame)
            super.onSurfaceDestroyed(holder)
        }

        override fun onTouchEvent(event: MotionEvent) {
            if (design == null) {
                // A photo keeps its dots that light up where you tap.
                if (event.actionMasked == MotionEvent.ACTION_DOWN) dots?.tap(event.x, event.y)
                return
            }
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> feed(1, 0, event.x, event.y)
                MotionEvent.ACTION_MOVE -> feed(1, 1, event.x, event.y)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> feed(1, 2, event.x, event.y)
            }
        }

        override fun onCommand(action: String?, x: Int, y: Int, z: Int, extras: android.os.Bundle?, resultRequested: Boolean): android.os.Bundle? {
            val fx = x.toFloat(); val fy = y.toFloat()
            if (design != null) when (action) {
                LiveDots.CMD_DOWN -> feed(2, 0, fx, fy)
                LiveDots.CMD_MOVE -> feed(2, 1, fx, fy)
                LiveDots.CMD_UP -> feed(2, 2, fx, fy)
            } else if (action == WallpaperManager.COMMAND_TAP || action == WallpaperManager.COMMAND_SECONDARY_TAP) {
                dots?.tap(fx, fy)
                if (shown) { handler.removeCallbacks(frame); handler.post(frame) }
            }
            return null
        }

        private fun rebuild(w: Int, h: Int) {
            width = w; height = h
            val gen = ++generation
            // Drawing the picture can take a moment, so it happens off the main thread.
            Thread {
                val accent = sp.getInt(LiveDots.PREF_ACCENT, Color.rgb(215, 25, 33))
                val moving = LiveDots.movingDesign(sp)
                // A moving design is drawn fresh every frame; only its film grain is made once.
                val (bmp, ink, plainColor) = if (moving != null) {
                    Triple(null, WallTone.of(accent).map(if (moving.light) Color.rgb(20, 20, 20) else Color.rgb(235, 235, 235), moving.light), Color.BLACK)
                } else LiveDots.base(this@MonodotLiveWallpaper, sp, w, h)
                val grain = moving?.let { wp ->
                    val probe = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
                    val spec = runCatching { wp.paint(Canvas(probe), 8, 8, accent, 0f, withGrain = false) }.getOrNull()
                    probe.recycle()
                    spec?.let { runCatching { StockWallpaper.grainLayer(w, h, it) }.getOrNull() }
                }
                handler.post {
                    if (gen != generation) { bmp?.recycle(); grain?.recycle(); return@post }
                    val old = base
                    val oldGrain = grainLayer
                    base = bmp
                    plain = plainColor
                    design = moving
                    designAccent = accent
                    grainLayer = grain
                    dots = LiveDots(w, h, ink, WallTone.dotOf(accent))
                    touch.reset(w, h)
                    owner = 0
                    old?.recycle()
                    oldGrain?.recycle()
                    drawFrame()
                }
            }.start()
        }

        private fun drawFrame() {
            val d = dots ?: return
            val holder = surfaceHolder
            val c = runCatching { holder.lockHardwareCanvas() }.getOrNull() ?: runCatching { holder.lockCanvas() }.getOrNull() ?: return
            try {
                val now = SystemClock.uptimeMillis()
                val wp = design
                if (wp != null) {
                    touch.step(width, height)
                    wp.paint(c, width, height, designAccent, ((now - bornAt) % 7_200_000L) / 1000f, withGrain = false, touch = touch)
                    grainLayer?.let { c.drawBitmap(it, 0f, 0f, null) }
                } else {
                    d.draw(c, now, base, plain)
                }
            } finally {
                runCatching { holder.unlockCanvasAndPost(c) }
            }
        }
    }
}
