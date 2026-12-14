package com.monodot.launcher.ui

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.monodot.launcher.data.Prefs
import com.monodot.launcher.system.StockWallpaper
import com.monodot.launcher.system.startSafely
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A small, already blurred copy of the home wallpaper, drawn behind the drawer.
 * This works on every phone, unlike the system's window blur, which many phones switch off.
 * Sources, best first: a Monodot wallpaper (drawn again here), the wallpaper picture when the phone lets
 * apps read it, and otherwise a soft blend of the wallpaper's own colours.
 */
/** Where the blur's picture comes from, so settings can say so and offer a fix. */
enum class BlurSource { NONE, MONODOT, PHONE, PICKED, PREVIEW, COLOURS, SCREEN }

object BlurState {
    /** True from the moment an app is opened until home shows again: no blur of any kind meanwhile. */
    var paused by mutableStateOf(false)

    /** Takes the phone's window blur off at once; set while the window blur is in use. */
    @Volatile var dropWindowBlur: (() -> Unit)? = null

    /** Called right before another app opens, so it never starts behind a blurred launcher window. */
    fun beforeLaunch() {
        paused = true
        runCatching { dropWindowBlur?.invoke() }
    }

    /** Menus, sheets and pick-ups showing over the home screen right now; the blur waits while any is up. */
    var overlays by mutableIntStateOf(0)

    /** True while a finger is on the home screen, and when it last lifted or landed (uptime ms). */
    @Volatile var touching = false
    @Volatile var touchedAt = 0L

    /** When the window last gained or lost focus (uptime ms): the notification shade, dialogs and so on. */
    @Volatile var focusAt = 0L
    var source by mutableStateOf(BlurSource.NONE)

    /** True while the phone's own window blur does the work, because our copy can't show the real picture. */
    var phoneBlur by mutableStateOf(false)

    /** True while the phone's own blur is on behind the drawer. */
    var usingSystemBlur by mutableStateOf(false)

    /** The app that draws the wallpaper when it's another app's live wallpaper, which no app can read. */
    fun liveWallpaperApp(context: Context): String? = runCatching {
        val info = WallpaperManager.getInstance(context).wallpaperInfo ?: return null
        if (info.packageName == context.packageName) return null
        info.loadLabel(context.packageManager).toString()
    }.getOrNull()

    /** Can the phone blur what's behind a window itself? */
    fun systemBlur(context: Context): Boolean = Build.VERSION.SDK_INT >= 31 && runCatching {
        context.getSystemService(android.view.WindowManager::class.java).isCrossWindowBlurEnabled
    }.getOrDefault(false)

    /** Whether our copy shows the real wallpaper, so it beats the phone's own blur. */
    val exact: Boolean get() = source == BlurSource.MONODOT || source == BlurSource.PHONE || source == BlurSource.PICKED

    /** The phone's wallpaper id right now, or -1. */
    fun wallpaperId(context: Context): Int = currentId(context)

    /** Copies a picture the user chose to stand in for the wallpaper in the blur. */
    fun importPicture(context: Context, uri: android.net.Uri): String? = runCatching {
        val f = java.io.File(context.filesDir, "blur-picture-${System.currentTimeMillis()}")
        context.contentResolver.openInputStream(uri)?.use { input -> f.outputStream().use { input.copyTo(it) } } ?: return null
        context.filesDir.listFiles()?.filter { it.name.startsWith("blur-picture-") && it != f }?.forEach { it.delete() }
        f.absolutePath
    }.getOrNull()
}

@Composable
fun rememberBlurredWallpaper(prefs: Prefs, strength: Float, enabled: Boolean, tintA: Int, tintB: Int): ImageBitmap? {
    val context = LocalContext.current
    var changes by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(enabled) {
        if (!enabled) return@DisposableEffect onDispose { }
        val wm = WallpaperManager.getInstance(context)
        val listener = if (Build.VERSION.SDK_INT >= 27) {
            WallpaperManager.OnColorsChangedListener { _, _ -> changes++ }.also {
                runCatching { wm.addOnColorsChangedListener(it, Handler(Looper.getMainLooper())) }
            }
        } else null
        // The wallpaper may have changed while another app was open.
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) changes++ }
        lifecycle.addObserver(obs)
        onDispose {
            if (Build.VERSION.SDK_INT >= 27 && listener != null) runCatching { wm.removeOnColorsChangedListener(listener) }
            lifecycle.removeObserver(obs)
        }
    }
    val stock = prefs.stockWallpaper
    val picked = prefs.blurPicture
    val key = (strength * 10).roundToInt()
    val state = remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(enabled, changes, stock, picked, key, tintA, tintB) {
        if (!enabled) { state.value = null; return@LaunchedEffect }
        // Let a burst of wallpaper changes settle first.
        delay(120)
        // Finish the picture even if another change comes in meanwhile, so the blur never gets stuck empty,
        // and keep showing the last picture until the new one is ready.
        withContext(Dispatchers.Default + NonCancellable) {
            // No stand-in colours or pictures: if the real wallpaper can't be read, the phone's own blur does it.
            val made = runCatching { build(context, stock, picked, strength) }.getOrNull()
            BlurState.source = made?.second ?: BlurSource.NONE
            state.value = made?.first
        }
    }
    return state.value
}

private fun currentId(context: Context): Int =
    runCatching { WallpaperManager.getInstance(context).getWallpaperId(WallpaperManager.FLAG_SYSTEM) }.getOrDefault(-1)

private fun build(context: Context, stock: String, picked: String, strength: Float): Pair<ImageBitmap, BlurSource>? {
    val (sw, sh) = StockWallpaper.screenSize(context)
    // Small on purpose: blur hides detail anyway, and a small picture blurs fast and scales up smoothly.
    val w = 108
    val h = (w * sh.toFloat() / sw).roundToInt().coerceAtLeast(1)
    var kind = BlurSource.MONODOT
    val live = if (com.monodot.launcher.system.LiveDots.isActive(context)) {
        com.monodot.launcher.system.LiveDots.base(context, context.getSharedPreferences("monodot", Context.MODE_PRIVATE), sw / 3, sh / 3).first
    } else null
    val source = live ?: ownWallpaper(context, stock, sw, sh)
        // Without access, newer Android hands out its default picture instead, so only ask once access is allowed.
        ?: (if (WallpaperAccess.granted(context)) phoneWallpaper(context) else null)?.also { kind = BlurSource.PHONE }
        ?: return null
    return shrinkAndBlur(source, w, h, strength) to kind
}

/** A picture of the home screen, made small and blurred for behind the drawer. */
fun blurScreenPicture(source: Bitmap, strength: Float): ImageBitmap {
    val w = 108
    val h = (w * source.height.toFloat() / source.width).roundToInt().coerceAtLeast(1)
    return shrinkAndBlur(source, w, h, strength)
}

private fun shrinkAndBlur(source: Bitmap, w: Int, h: Int, strength: Float): ImageBitmap {
    val small = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    // Crop the middle to the screen's shape, like the home screen shows it.
    val scale = max(w.toFloat() / source.width, h.toFloat() / source.height)
    val cw = (w / scale).roundToInt().coerceAtMost(source.width)
    val ch = (h / scale).roundToInt().coerceAtMost(source.height)
    val left = (source.width - cw) / 2
    val top = (source.height - ch) / 2
    Canvas(small).drawBitmap(source, Rect(left, top, left + cw, top + ch), Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
    if (source !== small) source.recycle()
    val radius = (2 + 7 * strength).roundToInt()
    boxBlur(small, radius)
    boxBlur(small, radius)
    boxBlur(small, radius)
    return small.asImageBitmap()
}

/** A picture the user chose for the blur, while the wallpaper is still the one it was chosen for. */
private fun pickedPicture(context: Context, picked: String): Bitmap? {
    val parts = picked.split("|")
    if (parts.size != 2) return null
    val id = currentId(context)
    if (id != -1 && parts[1].toIntOrNull() != id) return null
    val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    android.graphics.BitmapFactory.decodeFile(parts[0], opts)
    if (opts.outWidth <= 0) return null
    var sample = 1
    while (min(opts.outWidth, opts.outHeight) / (sample * 2) >= 360) sample *= 2
    return android.graphics.BitmapFactory.decodeFile(parts[0], android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
}

/** The Monodot wallpaper, if Monodot set the wallpaper that is on the home screen now. */
private fun ownWallpaper(context: Context, stock: String, sw: Int, sh: Int): Bitmap? {
    val parts = stock.split("|")
    if (parts.size != 3) return null
    val id = currentId(context)
    if (id == -1 || parts[2].toIntOrNull() != id) return null
    val wp = runCatching { StockWallpaper.valueOf(parts[0]) }.getOrNull() ?: return null
    val accent = parts[1].toIntOrNull() ?: return null
    return wp.render(sw / 3, sh / 3, accent)
}

/** The phone's own wallpaper picture. Many phones keep it private from other apps, so this often gives nothing. */
private fun phoneWallpaper(context: Context): Bitmap? = runCatching {
    val wm = WallpaperManager.getInstance(context)
    if (wm.wallpaperInfo != null) return null // a live wallpaper has no single picture
    val d = runCatching { wm.peekDrawable() }.getOrNull() ?: runCatching { wm.drawable }.getOrNull() ?: runCatching { wm.peekFastDrawable() }.getOrNull() ?: return null
    val iw = d.intrinsicWidth.takeIf { it > 0 } ?: return null
    val ih = d.intrinsicHeight.takeIf { it > 0 } ?: return null
    val k = min(1f, 360f / min(iw, ih))
    val bmp = Bitmap.createBitmap((iw * k).roundToInt().coerceAtLeast(1), (ih * k).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    d.setBounds(0, 0, bmp.width, bmp.height)
    d.draw(Canvas(bmp))
    bmp
}.getOrNull()

/**
 * Some phones hand apps their default wallpaper instead of the real one. The wallpaper's colours are always
 * the real ones, so a picture whose main colours don't match them is not the wallpaper on screen.
 */
private fun looksLikeWallpaper(context: Context, bmp: Bitmap): Boolean {
    if (Build.VERSION.SDK_INT < 27) return true
    // Without the real colours there's no way to tell, so don't risk showing someone else's picture.
    val real = runCatching { WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM) }.getOrNull() ?: return false
    val mine = runCatching { android.app.WallpaperColors.fromBitmap(bmp) }.getOrNull() ?: return false
    fun list(c: android.app.WallpaperColors) = listOfNotNull(c.primaryColor, c.secondaryColor, c.tertiaryColor).map { it.toArgb() }
    val r = list(real)
    val m = list(mine)
    fun near(a: Int, b: Int): Boolean {
        val dr = ((a shr 16) and 0xFF) - ((b shr 16) and 0xFF)
        val dg = ((a shr 8) and 0xFF) - ((b shr 8) and 0xFF)
        val db = (a and 0xFF) - (b and 0xFF)
        return dr * dr + dg * dg + db * db < 70 * 70
    }
    return m.any { near(r.first(), it) } && r.any { near(m.first(), it) }
}

/** The preview picture of another app's live wallpaper, which any app may read. */
private fun livePreview(context: Context): Bitmap? = runCatching {
    val info = WallpaperManager.getInstance(context).wallpaperInfo ?: return null
    if (info.packageName == context.packageName) return null
    val d = info.loadThumbnail(context.packageManager) ?: return null
    val iw = d.intrinsicWidth.takeIf { it > 0 } ?: 240
    val ih = d.intrinsicHeight.takeIf { it > 0 } ?: 400
    val bmp = Bitmap.createBitmap(iw, ih, Bitmap.Config.ARGB_8888)
    d.setBounds(0, 0, iw, ih)
    d.draw(Canvas(bmp))
    bmp
}.getOrNull()

/** Last resort: a frosted wash in the launcher's own colours, so the drawer still frosts over the wallpaper. */
private fun wash(a: Int, b: Int, w: Int, h: Int, strength: Float): ImageBitmap {
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val alpha = 0xFF shl 24
    paint.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), (a and 0xFFFFFF) or alpha, (b and 0xFFFFFF) or alpha, Shader.TileMode.CLAMP)
    canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
    return bmp.asImageBitmap()
}

/** A soft wash in the wallpaper's main colours, for when the picture itself can't be read. */
private fun colourBlend(context: Context, w: Int, h: Int): Bitmap? {
    if (Build.VERSION.SDK_INT < 27) return null
    val colors = runCatching { WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM) }.getOrNull() ?: return null
    val a = colors.primaryColor.toArgb()
    val b = colors.secondaryColor?.toArgb() ?: a
    val c = colors.tertiaryColor?.toArgb() ?: b
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.shader = LinearGradient(0f, 0f, w * 0.3f, h.toFloat(), a, b, Shader.TileMode.CLAMP)
    canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
    paint.shader = RadialGradient(w * 0.75f, h * 0.3f, w * 0.9f, c, c and 0x00FFFFFF, Shader.TileMode.CLAMP)
    canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
    return bmp
}

/** One pass of a box blur, across then down. Three passes look close to a Gaussian blur. */
private fun boxBlur(bmp: Bitmap, r: Int) {
    if (r < 1) return
    val w = bmp.width
    val h = bmp.height
    val src = IntArray(w * h)
    bmp.getPixels(src, 0, w, 0, 0, w, h)
    val tmp = IntArray(w * h)
    pass(src, tmp, w, h, r, horizontal = true)
    pass(tmp, src, w, h, r, horizontal = false)
    bmp.setPixels(src, 0, w, 0, 0, w, h)
}

private fun pass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
    val lines = if (horizontal) h else w
    val len = if (horizontal) w else h
    val div = 2 * r + 1
    for (line in 0 until lines) {
        fun at(i: Int): Int {
            val k = i.coerceIn(0, len - 1)
            return if (horizontal) src[line * w + k] else src[k * w + line]
        }
        var sa = 0; var sr = 0; var sg = 0; var sb = 0
        for (i in -r..r) {
            val px = at(i)
            sa += px ushr 24; sr += (px shr 16) and 0xFF; sg += (px shr 8) and 0xFF; sb += px and 0xFF
        }
        for (i in 0 until len) {
            val out = ((sa / div) shl 24) or ((sr / div) shl 16) or ((sg / div) shl 8) or (sb / div)
            if (horizontal) dst[line * w + i] = out else dst[i * w + line] = out
            val add = at(i + r + 1)
            val rem = at(i - r)
            sa += (add ushr 24) - (rem ushr 24)
            sr += ((add shr 16) and 0xFF) - ((rem shr 16) and 0xFF)
            sg += ((add shr 8) and 0xFF) - ((rem shr 8) and 0xFF)
            sb += (add and 0xFF) - (rem and 0xFF)
        }
    }
}

/** The one permission Android asks for before an app may see the wallpaper picture. */
object WallpaperAccess {
    fun granted(context: Context): Boolean {
        val sdk = Build.VERSION.SDK_INT
        fun has(p: String) = androidx.core.content.ContextCompat.checkSelfPermission(context, p) == android.content.pm.PackageManager.PERMISSION_GRANTED
        return when {
            sdk >= 30 && android.os.Environment.isExternalStorageManager() -> true
            sdk == 33 -> has(android.Manifest.permission.READ_MEDIA_IMAGES)
            sdk < 30 -> has(android.Manifest.permission.READ_EXTERNAL_STORAGE)
            else -> false
        }
    }
}

/** Returns a function that asks for wallpaper access in the simplest way this Android version allows. */
@Composable
fun rememberWallpaperAccessRequest(): () -> Unit {
    val context = LocalContext.current
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }
    return remember(context) {
        {
            when {
                Build.VERSION.SDK_INT == 33 -> ask.launch(android.Manifest.permission.READ_MEDIA_IMAGES)
                Build.VERSION.SDK_INT >= 30 -> run {
                    context.startSafely(
                        android.content.Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, android.net.Uri.parse("package:${context.packageName}"))
                    ) || context.startSafely(android.content.Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                    Unit
                }
                else -> ask.launch(android.Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        }
    }
}

/** Marks something as covering the home screen while [active], so the blur doesn't take a picture of it. */
@Composable
fun CoversHome(active: Boolean) {
    if (active) DisposableEffect(Unit) {
        BlurState.overlays++
        onDispose { BlurState.overlays-- }
    }
}

/** Keeps the last drawer blur on the phone (a tiny picture), so it's there straight away next time. */
object ScreenBlurStore {
    private fun file(context: android.content.Context) = java.io.File(context.filesDir, "drawer-blur.png")

    fun load(context: android.content.Context): ImageBitmap? = runCatching {
        val f = file(context)
        if (!f.exists()) null else android.graphics.BitmapFactory.decodeFile(f.path)?.asImageBitmap()
    }.getOrNull()

    fun save(context: android.content.Context, img: ImageBitmap) {
        runCatching {
            val tmp = java.io.File(context.filesDir, "drawer-blur.tmp")
            tmp.outputStream().use { img.asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
            tmp.renameTo(file(context))
        }
    }
}
