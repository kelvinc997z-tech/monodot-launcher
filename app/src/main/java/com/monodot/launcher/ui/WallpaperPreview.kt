package com.monodot.launcher.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.Canvas
import android.os.SystemClock
import android.app.WallpaperManager
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.monodot.launcher.LauncherViewModel
import com.monodot.launcher.system.StockWallpaper
import com.monodot.launcher.system.WallTone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** Small previews, kept for the session so the wallpaper page opens instantly the second time. */
object WallpaperThumbs {
    private val cache = HashMap<Pair<StockWallpaper, Int>, ImageBitmap>()
    fun get(wp: StockWallpaper, accent: Int): ImageBitmap? = synchronized(cache) { cache[wp to accent] }
    fun put(wp: StockWallpaper, accent: Int, img: ImageBitmap) = synchronized(cache) { cache[wp to accent] = img }
}

/**
 * Full-screen preview of the stock wallpapers. Swipe sideways to look at the others, flip
 * "Show home screen" to see your clock and icons on top, then set it for home, lock or both.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun WallpaperPreview(
    vm: LauncherViewModel,
    start: StockWallpaper,
    accent: Int,
    onApply: (StockWallpaper, Int, Int) -> Unit,
    onDismiss: () -> Unit,
    onApplyLive: (StockWallpaper, Int, Int) -> Unit = { _, _, _ -> },
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val prefs = vm.prefs
    val all = StockWallpaper.entries
    val pager = rememberPagerState(initialPage = all.indexOf(start).coerceAtLeast(0)) { all.size }
    var withHome by remember { mutableStateOf(true) }
    var choosing by remember { mutableStateOf(false) }
    var animated by remember { mutableStateOf(false) }
    val liveRef = remember { arrayOfNulls<com.monodot.launcher.system.WallTouch>(1) }
    // Full-size renders, made at half the screen resolution: sharp enough to judge and quick to draw.
    val big = remember { mutableStateMapOf<Pair<StockWallpaper, Int>, ImageBitmap>() }
    val (sw, sh) = remember { StockWallpaper.screenSize(context) }
    // The colour version picked for each wallpaper, kept so the grid and the next visit show it too.
    val tones = remember { mutableStateMapOf<StockWallpaper, Int>().apply { all.forEach { put(it, prefs.toneFor(it.name)) } } }
    fun packed(wp: StockWallpaper) = WallTone.pack(accent, tones[wp] ?: 0)
    val curTone = tones[all[pager.currentPage]] ?: 0

    LaunchedEffect(pager.currentPage, curTone) {
        val page = pager.currentPage
        for (i in listOf(page, page + 1, page - 1)) {
            val wp = all.getOrNull(i) ?: continue
            val key = wp to packed(wp)
            if (big[key] == null) {
                big[key] = withContext(Dispatchers.Default) { wp.render(sw / 2, sh / 2, key.second).asImageBitmap() }
            }
        }
    }

    // Some phones report no navigation bar inside a full-screen dialog, so the bar's own height is the floor.
    val density = androidx.compose.ui.platform.LocalDensity.current
    val navRes = remember {
        val id = context.resources.getIdentifier("navigation_bar_height", "dimen", "android")
        if (id > 0) context.resources.getDimensionPixelSize(id) else 0
    }
    var controlsPx by remember { androidx.compose.runtime.mutableIntStateOf(0) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        // Some phones place this full-screen preview below the status bar, so its bottom runs off the screen.
        // Measure how much is hidden and lift the buttons by that much.
        val dialogView = androidx.compose.ui.platform.LocalView.current
        var hiddenPx by remember { androidx.compose.runtime.mutableIntStateOf(0) }
        androidx.compose.runtime.DisposableEffect(dialogView) {
            val root = dialogView.rootView
            fun measure() {
                val loc = IntArray(2)
                root.getLocationOnScreen(loc)
                val screenH = screenHeightPx(context)
                val hidden = (loc[1] + root.height - screenH).coerceAtLeast(0)
                if (hidden != hiddenPx) hiddenPx = hidden
            }
            val l = android.view.ViewTreeObserver.OnGlobalLayoutListener { measure() }
            root.viewTreeObserver.addOnGlobalLayoutListener(l)
            root.post { measure() }
            onDispose { runCatching { root.viewTreeObserver.removeOnGlobalLayoutListener(l) } }
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                // Watches touches without taking them, so swiping between wallpapers still works,
                // except when you grab one of the shapes: then the finger is the shape's.
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val t = liveRef[0] ?: return@awaitEachGesture
                        val grab = t.hits(down.position.x, down.position.y)
                        t.touchDown(down.position.x, down.position.y)
                        if (grab) down.consume()
                        var last = down.position
                        var lifted = false
                        try {
                            while (true) {
                                val ev = awaitPointerEvent(PointerEventPass.Initial)
                                val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                last = ch.position
                                if (!ch.pressed) { t.touchUp(last.x, last.y); lifted = true; break }
                                t.touchMove(last.x, last.y)
                                if (grab) ch.consume()
                            }
                        } finally {
                            if (!lifted) t.touchUp(last.x, last.y)
                        }
                    }
                },
        ) {
            HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1) { page ->
                val wp = all[page]
                val pk = packed(wp)
                // While a new colour is drawn, the last one stays up instead of a blank screen.
                val img = big[wp to pk] ?: WallpaperThumbs.get(wp, pk) ?: big.entries.firstOrNull { it.key.first == wp }?.value
                if (animated && page == pager.currentPage) {
                    // The design itself moves, drawn fresh each frame, and its shapes answer your finger.
                    var tick by remember { mutableLongStateOf(0L) }
                    val start = remember { SystemClock.uptimeMillis() }
                    LaunchedEffect(Unit) { while (true) withFrameMillis { tick = it } }
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val wPx = constraints.maxWidth
                        val hPx = constraints.maxHeight
                        val touch = remember(wPx, hPx) { com.monodot.launcher.system.WallTouch().also { it.reset(wPx, hPx) } }
                        val grain = remember(wp, wPx, hPx) {
                            val probe = android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888)
                            val spec = runCatching { wp.paint(android.graphics.Canvas(probe), 8, 8, pk, 0f, withGrain = false) }.getOrNull()
                            probe.recycle()
                            spec?.let { runCatching { StockWallpaper.grainLayer(wPx, hPx, it) }.getOrNull() }
                        }
                        SideEffect { liveRef[0] = touch }
                        Canvas(Modifier.fillMaxSize()) {
                            @Suppress("UNUSED_EXPRESSION") tick
                            drawIntoCanvas {
                                val nc = it.nativeCanvas
                                val now = SystemClock.uptimeMillis()
                                touch.step(wPx, hPx)
                                wp.paint(nc, wPx, hPx, pk, (now - start) / 1000f, withGrain = false, touch = touch)
                                grain?.let { gl -> nc.drawBitmap(gl, 0f, 0f, null) }
                            }
                        }
                    }
                } else if (img != null) {
                    Image(img, wp.label, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
            }
            if (!animated) liveRef[0] = null

            AnimatedVisibility(withHome, enter = fadeIn(tween(160)), exit = fadeOut(tween(140))) {
                MockHome(vm, with(density) { controlsPx.toDp() })
            }

            // Top bar: back, name, home screen toggle.
            Row(
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(42.dp).clip(CircleShape).background(p.cardHigh.copy(alpha = 0.85f)).clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) { Text("‹", color = p.fg, fontSize = 24.sp) }
                Spacer(Modifier.size(12.dp))
                Text(all[pager.currentPage].label + if (curTone > 0) " · " + tr(WallTone.ALL[curTone].name) else "", color = p.fg, fontSize = 16.sp, modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(p.cardHigh.copy(alpha = 0.85f))
                    .padding(horizontal = 14.dp, vertical = 8.dp))
                Spacer(Modifier.weight(1f))
                Row(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(p.cardHigh.copy(alpha = 0.85f))
                        .clickable { withHome = !withHome }
                        .padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Home screen", color = p.fg, fontSize = 14.sp)
                    Spacer(Modifier.size(8.dp))
                    MiniSwitch(withHome)
                }
            }

            // Bottom: page dots and the set button, kept clear of the navigation bar and within thumb reach.
            val navPx = maxOf(WindowInsets.navigationBarsIgnoringVisibility.getBottom(density), navRes)
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .onSizeChanged { controlsPx = it.height }
                    .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = with(density) { (navPx + hiddenPx).toDp() } + 44.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (!withHome) {
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.padding(bottom = 14.dp)) {
                        all.indices.forEach { i ->
                            Box(
                                Modifier.size(if (i == pager.currentPage) 7.dp else 5.dp).clip(CircleShape)
                                    .background(if (i == pager.currentPage) p.fg else p.fg3),
                            )
                        }
                    }
                }
                // Colour versions of this wallpaper: each one reshades the background and the small dot.
                val cur = all[pager.currentPage]
                Row(
                    Modifier
                        .padding(bottom = 12.dp)
                        .clip(RoundedCornerShape(50))
                        .background(p.cardHigh.copy(alpha = 0.85f))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Black and white means the reverse of the design: a dark one gets White, a light one gets Black.
                    WallTone.ALL.forEachIndexed { i, tone ->
                        if (tone.sameShade(cur.light)) return@forEachIndexed
                        val on = curTone == i
                        val base = tone.map(if (cur.light) android.graphics.Color.rgb(236, 234, 229) else android.graphics.Color.rgb(6, 6, 6), cur.light)
                        val dotC = WallTone.dotOf(WallTone.pack(accent, i))
                        Box(
                            Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color(base))
                                .border(if (on) 2.dp else 1.dp, if (on) p.fg else p.fg3.copy(alpha = 0.6f), CircleShape)
                                .clickable { tones[cur] = i; prefs.setTone(cur.name, i) },
                            contentAlignment = Alignment.Center,
                        ) { Box(Modifier.size(10.dp).clip(CircleShape).background(Color(dotC))) }
                    }
                }
                Row(
                    Modifier
                        .padding(bottom = 12.dp)
                        .clip(RoundedCornerShape(50))
                        .background(p.cardHigh.copy(alpha = 0.85f))
                        .clickable { animated = !animated; choosing = false }
                        .padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(if (animated) "Animated: touch the shapes" else "Animated", color = p.fg, fontSize = 14.sp)
                    Spacer(Modifier.size(8.dp))
                    MiniSwitch(animated)
                }
                if (animated && choosing) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val wp = all[pager.currentPage]
                        PillButton("Home", Modifier.weight(1f), primary = false) { onApplyLive(wp, WallpaperManager.FLAG_SYSTEM, packed(wp)) }
                        PillButton("Lock", Modifier.weight(1f), primary = false) { onApplyLive(wp, WallpaperManager.FLAG_LOCK, packed(wp)) }
                        PillButton("Both", Modifier.weight(1f)) { onApplyLive(wp, WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK, packed(wp)) }
                    }
                } else if (animated) {
                    PillButton("Set animated wallpaper", Modifier.fillMaxWidth()) { choosing = true }
                } else if (choosing) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val wp = all[pager.currentPage]
                        PillButton("Home", Modifier.weight(1f), primary = false) { onApply(wp, WallpaperManager.FLAG_SYSTEM, packed(wp)) }
                        PillButton("Lock", Modifier.weight(1f), primary = false) { onApply(wp, WallpaperManager.FLAG_LOCK, packed(wp)) }
                        PillButton("Both", Modifier.weight(1f)) { onApply(wp, WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK, packed(wp)) }
                    }
                } else {
                    PillButton("Set wallpaper", Modifier.fillMaxWidth()) { choosing = true }
                }
            }
        }
    }
}

@Composable
private fun MiniSwitch(on: Boolean) {
    val p = LocalPalette.current
    Box(
        Modifier.size(34.dp, 20.dp).clip(RoundedCornerShape(50)).background(if (on) p.fg else p.fg3.copy(alpha = 0.5f)),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(Modifier.padding(3.dp).size(14.dp).clip(CircleShape).background(if (on) p.bg else p.fg))
    }
}

/** A stand-in home screen: your dimming, a dot clock and a row of your own icons. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun MockHome(vm: LauncherViewModel, bottomGap: androidx.compose.ui.unit.Dp) {
    val p = LocalPalette.current
    val prefs = vm.prefs
    val icons = remember(vm.layout.items, vm.appsByKey, vm.apps) {
        val placed = vm.layout.items.filter { it.isApp }.mapNotNull { item -> item.appKey?.let { vm.appsByKey[it] } }
        (placed + vm.apps).distinctBy { it.key }.take(4)
    }
    val now = remember { LocalTime.now() }
    val time = now.format(DateTimeFormatter.ofPattern(if (android.text.format.DateFormat.is24HourFormat(LocalContext.current)) "HH:mm" else "h:mm"))
    val date = remember(I18n.lang) { LocalDate.now().format(DateTimeFormatter.ofPattern("EEE d MMM", I18n.locale)).uppercase() }
    val dim = if (p.isDark) Color.Black.copy(alpha = prefs.wallpaperDim) else Color.White.copy(alpha = prefs.wallpaperDim)
    Box(Modifier.fillMaxSize().background(dim)) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
                // The home screen sits above the buttons, so nothing overlaps.
                .padding(top = 90.dp, bottom = bottomGap + 8.dp, start = 24.dp, end = 24.dp),
        ) {
            DotMatrixText(time, dotPitch = 7.dp, color = p.fg)
            Spacer(Modifier.height(10.dp))
            Text(date, color = p.fg2, fontSize = 14.sp, letterSpacing = 2.sp)
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                icons.forEach { app -> AppIcon(app, prefs.iconStyle, prefs.iconShape, (54 * prefs.iconScale).dp) }
            }
            Spacer(Modifier.height(18.dp))
            Box(
                Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(50)).background(p.card.copy(alpha = 0.9f)),
                contentAlignment = Alignment.CenterStart,
            ) { Text("Search", color = p.fg3, fontSize = 15.sp, modifier = Modifier.padding(start = 20.dp)) }
        }
    }
}

/** The full height of the screen in pixels, bars included. */
private fun screenHeightPx(context: android.content.Context): Int {
    val wm = context.getSystemService(android.content.Context.WINDOW_SERVICE) as android.view.WindowManager
    return if (android.os.Build.VERSION.SDK_INT >= 30) wm.maximumWindowMetrics.bounds.height()
    else {
        val m = android.util.DisplayMetrics()
        @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(m)
        m.heightPixels
    }
}
