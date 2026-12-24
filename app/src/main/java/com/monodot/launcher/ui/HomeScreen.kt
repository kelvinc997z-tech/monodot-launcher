package com.monodot.launcher.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.layout.windowInsetsPadding
import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.clickable
import com.monodot.launcher.ui.widgets.Sprites
import com.monodot.launcher.ui.widgets.DotSprite
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import androidx.activity.compose.BackHandler
import androidx.compose.ui.layout.layout
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import android.os.SystemClock
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.monodot.launcher.LauncherViewModel
import com.monodot.launcher.data.HomeItem
import com.monodot.launcher.data.Placed
import com.monodot.launcher.data.LandscapePlan
import com.monodot.launcher.data.WidgetType
import com.monodot.launcher.system.startSafely
import com.monodot.launcher.ui.widgets.BuiltinWidget
import com.monodot.launcher.ui.widgets.WidgetFrame
import com.monodot.launcher.ui.widgets.widgetShape
import com.monodot.launcher.widgets.MonoWidgetView
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.util.VelocityTracker
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/** Swallows touches on an item while another item is being moved; a tap ends moving. */
private fun Modifier.blockTouches(enabled: Boolean, onTap: () -> Unit): Modifier =
    if (!enabled) this else this.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            down.consume()
            while (true) {
                val ev = awaitPointerEvent(PointerEventPass.Initial)
                ev.changes.forEach { it.consume() }
                if (ev.changes.none { it.pressed }) break
            }
            onTap()
        }
    }

/**
 * Hold an item for a moment to pick it up and drag it straight away. Keep holding still and its menu opens;
 * moving after that closes the menu and carries on the drag. Taps and swipes pass through untouched.
 */
private fun Modifier.holdToMove(
    enabled: Boolean,
    onPickUp: () -> Unit,
    onDrag: (Offset) -> Unit,
    onMenu: () -> Unit,
    onMenuClose: () -> Unit,
    onRelease: (moved: Boolean) -> Unit,
): Modifier = if (!enabled) this else this.pointerInput(Unit) {
    val pickUpMs = (viewConfiguration.longPressTimeoutMillis * 3 / 5).coerceIn(220L, 320L)
    val menuMs = 520L
    val slop = viewConfiguration.touchSlop
    // Once picked up, a little shake of the finger doesn't count as a move; with the menu open, even less so,
    // so there's time to lift the finger and tap an item in the menu.
    val holdSlop = slop * 2f
    val menuSlop = 32.dp.toPx()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val id = down.id
        var anchor = down.position
        // Stage one: watch, without taking the touch away from the tap underneath.
        val gaveUp = withTimeoutOrNull(pickUpMs) {
            while (true) {
                val ev = awaitPointerEvent(PointerEventPass.Initial)
                val c = ev.changes.firstOrNull { it.id == id } ?: break
                if (!c.pressed || c.isConsumed) break
                anchor = c.position
                if ((c.position - down.position).getDistance() > slop) break
            }
        }
        if (gaveUp != null) return@awaitEachGesture

        // Stage two: the item is in your hand.
        onPickUp()
        var moved = false
        var menuOpen = false
        var released = false
        val deadline = SystemClock.uptimeMillis() + menuMs
        try {
            while (true) {
                val ev = if (!moved && !menuOpen) {
                    val left = deadline - SystemClock.uptimeMillis()
                    if (left <= 0L) null else withTimeoutOrNull(left) { awaitPointerEvent(PointerEventPass.Initial) }
                } else awaitPointerEvent(PointerEventPass.Initial)
                if (ev == null) { menuOpen = true; onMenu(); continue }
                val c = ev.changes.firstOrNull { it.id == id }
                if (c == null || !c.pressed) { ev.changes.forEach { it.consume() }; break }
                val pos = c.position
                val prev = c.previousPosition
                ev.changes.forEach { it.consume() }
                if (!moved) {
                    if ((pos - anchor).getDistance() > (if (menuOpen) menuSlop else holdSlop)) {
                        moved = true
                        if (menuOpen) { menuOpen = false; onMenuClose() }
                        onDrag(pos - anchor)
                    }
                } else onDrag(pos - prev)
            }
            released = true
            onRelease(moved)
        } finally {
            if (!released) onRelease(moved)
        }
    }
}

/** How far the current touch on home has gone, so a sideways swipe never counts as a swipe up or down. */
object HomeTouch {
    var startX = 0f
    var startY = 0f
    var dx = 0f
    var dy = 0f
    /** More sideways than up or down. */
    val sideways: Boolean get() = kotlin.math.abs(dx) > kotlin.math.abs(dy)
}

/**
 * The home screen: a free grid where apps (1×1) and widgets (any size) sit wherever you put them.
 * Hold an item for its menu; "Move" lets you drag it and resize it from the corner.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    vm: LauncherViewModel,
    introKey: Int,
    nestedScroll: NestedScrollConnection,
    movingId: Long?,
    onMovingChange: (Long?) -> Unit,
    onOpenSearch: () -> Unit,
    onAddWidget: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenWallpapers: () -> Unit,
    onDoubleTap: () -> Unit,
    onEditWidget: (HomeItem) -> Unit,
    modifier: Modifier = Modifier,
    appDrag: AppDragState? = null,
    homeKey: Int = 0,
) {
    val prefs = vm.prefs
    val p = LocalPalette.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val appsByKey = vm.appsByKey
    val enter = remember { Animatable(1f) }
    LaunchedEffect(introKey) {
        if (introKey > 0) {
            enter.snapTo(0f)
            enter.animateTo(1f, tween(300, easing = FastOutSlowInEasing))
        }
    }
    val topInset = WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding()
    // Sideways, pages can't be rearranged: the pinch that shows them all works upright only.
    val turnedNow by rememberUpdatedState(androidx.compose.ui.platform.LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE)
    val bottomInset = WindowInsets.navigationBarsIgnoringVisibility.asPaddingValues().calculateBottomPadding()

    // Where the finger is on the home screen, watched without taking the touch, for the trash at the top.
    val finger = remember { mutableStateOf(Offset(0f, Float.MAX_VALUE)) }
    // Pinching home in shows every page, to pick the home page or add one.
    var overviewOpen by remember { mutableStateOf(false) }
    val movingIdNow by rememberUpdatedState(movingId)
    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    // A pinch counts only when two fingers land together, start well apart and both move toward
                    // each other, so a one-finger swipe (or a thumb resting on the screen while you swipe) never opens it.
                    val downAt = HashMap<PointerId, Pair<Long, Offset>>()
                    var pinchFrom = 0f
                    var pinchOk = false
                    val minGap = 90.dp.toPx()
                    val minMove = 22.dp.toPx()
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        ev.changes.forEach { ch ->
                            if (ch.pressed && !ch.previousPressed) downAt[ch.id] = ch.uptimeMillis to ch.position
                            if (!ch.pressed) downAt.remove(ch.id)
                        }
                        val down = ev.changes.filter { it.pressed }
                        if (down.size == 2 && movingIdNow == null && !overviewOpen) {
                            val a = down[0]; val b = down[1]
                            val d = (a.position - b.position).getDistance()
                            if (pinchFrom <= 0f) {
                                val sa = downAt[a.id]; val sb = downAt[b.id]
                                pinchFrom = d
                                pinchOk = sa != null && sb != null && kotlin.math.abs(sa.first - sb.first) < 220L && d > minGap * 1.4f
                            } else if (pinchOk && d < pinchFrom * 0.6f && pinchFrom - d > minGap) {
                                val sa = downAt[a.id]!!.second; val sb = downAt[b.id]!!.second
                                val ab = (sb - sa) / (sb - sa).getDistance().coerceAtLeast(1f)
                                val inA = (a.position - sa).x * ab.x + (a.position - sa).y * ab.y
                                val inB = -((b.position - sb).x * ab.x + (b.position - sb).y * ab.y)
                                if (inA > minMove && inB > minMove && !turnedNow) {
                                    pinchFrom = 0f; pinchOk = false
                                    overviewOpen = true
                                    down.forEach { it.consume() }
                                    continue
                                }
                            }
                        } else if (down.size != 2) { pinchFrom = 0f; pinchOk = false }
                        val c = down.firstOrNull() ?: continue
                        if (!c.previousPressed) { HomeTouch.startX = c.position.x; HomeTouch.startY = c.position.y }
                        HomeTouch.dx = c.position.x - HomeTouch.startX
                        HomeTouch.dy = c.position.y - HomeTouch.startY
                        finger.value = c.position
                    }
                }
            },
    ) {
        val maxWidth = this.maxWidth
        // The screen's full height. The keyboard in the app drawer makes the window shorter for a moment, and
        // home must not follow it, or everything jumps up under the status bar. So home keeps the tallest height
        // it has seen at this width.
        val tallest = remember(maxWidth) { arrayOf(0.dp) }
        if (this.maxHeight > tallest[0]) tallest[0] = this.maxHeight
        val maxHeight = tallest[0]
        // The upright grid: what is saved, and what every change to home is worked out on.
        val dataCols = prefs.homeColumns.coerceIn(3, 6)
        // Home is split into pages you swipe sideways, in both modes. One of them is the home page.
        val paged = true
        // The room between the status bar and the navigation bar.
        val roomH = maxHeight - topInset - bottomInset - (if (prefs.homeOnly) 18.dp else 12.dp)
        // Turned sideways, home gets a wider grid of its own, with icons and widgets at their upright size.
        // It is worked out from the upright layout and never saved, so turning back finds everything in place.
        // Read from the space home actually has, so the grid never mixes the old and new shape mid-turn.
        val sideways = this.maxWidth > this.maxHeight
        val uprightCell = ((maxWidth - 12.dp * 2) / dataCols).coerceAtLeast(1.dp)
        val measuredRows = floor((roomH / uprightCell)).toInt().coerceAtLeast(1)
        val dataRows = if (!sideways) measuredRows else remember(maxWidth, maxHeight, dataCols) {
            prefs.sp.getInt(UPRIGHT_ROWS_KEY + dataCols, 0).takeIf { it > 0 } ?: run {
                // Never seen upright yet (a tablet kept sideways): guess the upright grid from the screen turned round.
                val upW = maxHeight + topInset + bottomInset
                val upRoom = maxWidth - topInset - bottomInset - (if (prefs.homeOnly) 18.dp else 12.dp)
                floor(upRoom / ((upW - 12.dp * 2) / dataCols)).toInt().coerceAtLeast(1)
            }
        }
        if (!sideways) SideEffect {
            if (prefs.sp.getInt(UPRIGHT_ROWS_KEY + dataCols, 0) != measuredRows) prefs.sp.edit().putInt(UPRIGHT_ROWS_KEY + dataCols, measuredRows).apply()
        }
        // Sideways, the navigation bar or a camera cutout can sit at a side.
        val ld = androidx.compose.ui.platform.LocalLayoutDirection.current
        val navSides = WindowInsets.navigationBarsIgnoringVisibility.asPaddingValues().let { it.calculateLeftPadding(ld) + it.calculateRightPadding(ld) }
        // The upright cell size: the screen's short side shared by the upright columns.
        val sideCell = run {
            val c = ((maxHeight - 12.dp * 2) / dataCols).coerceAtLeast(1.dp)
            // At least two rows always fit.
            (if (roomH / c < 2f) roomH / 2 else c).coerceAtLeast(1.dp)
        }
        val sideW = (maxWidth - navSides - 12.dp * 2).coerceAtLeast(1.dp)
        val cols = if (sideways) floor(sideW / sideCell).toInt().coerceIn(dataCols, 12) else dataCols
        val fullCell = if (sideways) minOf(sideCell, sideW / cols) else uprightCell
        val fitRows = if (sideways) floor(roomH / fullCell).toInt().coerceAtLeast(1) else dataRows
        // Never zero, even in the one empty frame some phones draw while turning.
        val pageWpx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)

        val items = vm.layout.items
        val uprightPlaced = remember(items, dataCols, appsByKey) {
            items.filter { it.isPlaced && (!it.isApp || appsByKey.containsKey(it.appKey)) }
                .map { Placed(it, it.col.coerceIn(0, dataCols - 1), it.row, it.w.coerceIn(1, dataCols - it.col.coerceIn(0, dataCols - 1)), it.h) }
        }
        val sidePlan = if (!sideways) null else remember(uprightPlaced, dataRows, cols, fitRows, prefs.homePages, prefs.homePage) {
            LandscapePlan.of(uprightPlaced, dataRows, maxOf(prefs.homePages, prefs.homePage + 1), cols, fitRows)
        }
        val placed = sidePlan?.placed ?: uprightPlaced
        // The home page, counted in the pages shown: sideways, an upright page can take more than one.
        val homePage = sidePlan?.pageStart?.getOrNull(prefs.homePage) ?: prefs.homePage
        // The upright page behind a page on screen, for anything that adds to home.
        fun uprightPage(shown: Int): Int = sidePlan?.pageOwner?.getOrNull(shown) ?: shown
        // Only what actually shows on home counts towards its height.
        val usedRows = placed.maxOfOrNull { it.row + it.h } ?: 0
        val firstUsed = placed.minOfOrNull { it.row } ?: 0
        // Without pages, home sits on the navigation bar: the last row you use ends right above it, and the empty
        // space goes to the top. Icons and widgets always keep their full size.
        // A row that holds only a search bar is shorter, so a search bar at the bottom lifts everything above it,
        // up to just under the status bar. If that is still not enough room, the bottom goes a little lower and
        // then the search bar row gets a little shorter. Icons and widgets never shrink: a move that would need
        // more room than the screen has is not allowed.
        val compactRows = remember(placed, paged) { if (paged) emptySet() else searchOnlyRows(placed.map { Triple(it.row, it.h, it.item.widget == WidgetType.SEARCH) }) }
        val roomMax = roomH + if (paged) 0.dp else 10.dp
        val searchCount = (firstUsed until usedRows).count { it in compactRows }
        val fullCount = (usedRows - firstUsed) - searchCount
        val searchRow = if (searchCount == 0) SEARCH_ROW
            else ((roomMax - fullCell * fullCount) / (fullCell * searchCount)).coerceIn(SEARCH_MIN, SEARCH_ROW)
        fun rowsCells(from: Int, to: Int): Float {
            var sum = 0f
            for (r in from until to) sum += if (r in compactRows) searchRow else 1f
            return sum
        }
        val spanCells = rowsCells(firstUsed, usedRows)
        // Only a layout saved by an older version that truly can't fit is drawn a little smaller, so nothing is cut off.
        val cell = if (!paged && spanCells > 0f) minOf(fullCell, roomMax / spanCells) else fullCell
        val homeRows = fitRows
        val contentH = cell * spanCells
        // Room left over when home is shorter than the screen is shared out as a little more space between the
        // rows, so the first row starts just under the status bar and the last ends just above the navigation bar.
        // Icons and widgets keep their size; only the space between them grows, and never by much.
        val spanRows = usedRows - firstUsed
        // With pages every page has the same grid, so its rows are spread to fill the whole page, top to bottom.
        val spread = when {
            paged -> if (fitRows < 2) 0.dp else ((roomH - fullCell * fitRows) / (fitRows - 1)).coerceAtLeast(0.dp)
            spanRows < 2 || contentH >= roomH -> 0.dp
            else -> minOf((roomH - contentH) / (spanRows - 1), cell * 0.12f)
        }
        val gridY = when {
            paged || usedRows == 0 -> 0.dp
            // Fits: the last row ends right above the navigation bar.
            contentH <= roomH -> roomH - cell * rowsCells(0, usedRows) - spread * (usedRows - 1)
            // Taller: the first row stays just under the status bar and the bottom uses the margin.
            else -> -(cell * rowsCells(0, firstUsed))
        }
        // How many full rows fit, counting the margin at the bottom, for checking a move before it happens.
        val capNow by rememberUpdatedState(roomMax / fullCell)
        val gridYAnim by animateDpAsState(gridY, spring(0.85f, Spring.StiffnessMediumLow), label = "homeY")
        val hPad = ((maxWidth - navSides - cell * cols) / 2).coerceAtLeast(0.dp)
        val cellPx = with(density) { cell.toPx() }
        val hPadPx = with(density) { hPad.toPx() }
        val spreadPx = with(density) { spread.toPx() }
        // Always worked out on the upright grid, also while sideways, so turning the phone never moves anything.
        LaunchedEffect(items, dataCols, dataRows, paged, prefs.homePage, prefs.pageOrder, appsByKey, movingId == null) {
            vm.layout.pageRows = if (paged) dataRows else 0
            vm.layout.homePage = prefs.homePage
            // The app drawer home used to be one page anchored to the bottom. Once, lift it so it fits on its page.
            if (!prefs.homeOnly && !prefs.sp.getBoolean("drawer_paged_3025", false)) {
                prefs.sp.edit().putBoolean("drawer_paged_3025", true).apply()
                vm.layout.liftInto(dataRows)
            }
            vm.layout.ensurePlaced(dataCols, dataRows)
            // A to Z: the pages other than home keep every app and folder in order, also ones just added or put back.
            if (paged && prefs.pageOrder != com.monodot.launcher.data.PageOrder.FREE && appsByKey.isNotEmpty() && movingId == null) {
                // After a drop, let the app settle first, then everything glides into order.
                delay(380)
                val label: (HomeItem) -> String = { it.appKey?.let { k -> appsByKey[k]?.label } ?: it.folderName }
                val byName = compareBy(String.CASE_INSENSITIVE_ORDER, label)
                val order = if (prefs.pageOrder == com.monodot.launcher.data.PageOrder.NEWEST) {
                    // Newest installed first. A folder counts as new as the newest app inside it.
                    compareByDescending<HomeItem> { h ->
                        h.appKey?.let { k -> appsByKey[k]?.installedAt } ?: (h.apps.orEmpty().maxOfOrNull { k -> appsByKey[k]?.installedAt ?: 0L } ?: 0L)
                    }.then(byName)
                } else byName
                vm.layout.sortAppPages(dataCols, order)
            }
        }
        // One spare row under the last one, so something can be dropped below it.
        val gridRows = if (paged) fitRows else max(homeRows, usedRows + 1)
        fun rowTopPx(r: Int): Float = rowsCells(0, r) * cellPx + r * spreadPx
        fun rowHPx(r: Int): Float = (if (r in compactRows) searchRow else 1f) * cellPx + spreadPx
        fun rowAt(y: Float): Int {
            if (y < 0f) return 0
            var t = 0f
            var r = 0
            while (r < 500) { val h = rowHPx(r); if (y < t + h) return r; t += h; r++ }
            return r
        }
        val placedNow by rememberUpdatedState(placed)
        /** Whether home still fits on the screen at full size with item [id] at [row] and [h] rows tall (null: a new 1x1 app). */
        /** Widgets may go on any page now, like apps. */
        @Suppress("UNUSED_PARAMETER")
        fun pageAllows(m: Placed, row: Int): Boolean = true
        fun fitsWith(id: Long?, row: Int, h: Int, search: Boolean): Boolean {
            if (paged) return true
            val rest = placedNow.filter { it.item.id != id }.map { Triple(it.row, it.h, it.item.widget == WidgetType.SEARCH) }
            val now = rowsNeeded(placedNow.map { Triple(it.row, it.h, it.item.widget == WidgetType.SEARCH) })
            val after = rowsNeeded(rest + Triple(row, h, search))
            return after <= capNow + 0.001f || after <= now + 0.001f
        }
        val gridRowsNow by rememberUpdatedState(gridRows)

        // ---- pages (Home screen only) ----
        // Page n holds rows n*fitRows until (n+1)*fitRows. One grid holds every page side by side, so a drag can cross pages.
        val scroll = remember { Animatable(homePage * pageWpx) }
        // Turning the phone round changes the page width and the pages, so home goes back to its home page.
        LaunchedEffect(sideways) { scroll.snapTo(homePage * pageWpx) }
        // The page position when the item in your hand was picked up; it stays under your finger while pages slide.
        var scroll0 by remember { mutableFloatStateOf(0f) }
        val usedPages = if (sidePlan != null) maxOf(1, sidePlan.pages, homePage + 1)
            else if (paged) maxOf(1, (usedRows + fitRows - 1) / fitRows, prefs.homePages, homePage + 1) else 1
        val pageCount = usedPages + if (paged && (movingId != null || appDrag?.active == true)) 1 else 0
        val pageCountNow by rememberUpdatedState(pageCount)
        LaunchedEffect(paged, usedPages, movingId == null) {
            if (!paged) { scroll.snapTo(0f); scroll0 = 0f }
            else if (movingId == null && scroll.value > (usedPages - 1) * pageWpx + 1f) scroll.animateTo((usedPages - 1) * pageWpx)
        }
        fun basePx(col: Int, row: Int): Offset = if (paged) {
            val pg = row / fitRows
            Offset(pg * pageWpx + col * cellPx, (row - pg * fitRows) * (cellPx + spreadPx))
        } else Offset(col * cellPx, rowTopPx(row))
        fun cellOffset(c: Int, r: Int): IntOffset {
            val b = basePx(c, r)
            return IntOffset((b.x - (if (paged) scroll.value else 0f)).roundToInt(), b.y.roundToInt())
        }
        val restPage = remember { intArrayOf(-1) }
        if (restPage[0] < 0 && pageWpx > 0f) restPage[0] = (scroll.value / pageWpx).roundToInt()
        fun settlePage(v: Float) {
            val cur = scroll.value / pageWpx
            val from = restPage[0]
            val base = floor(cur)
            val frac = cur - base
            // A page turns on a real flick that has moved a little, or a drag past half the page; anything less springs back.
            val t = when {
                v < -1400f && frac > 0.10f -> base + 1f
                v > 1400f && frac < 0.90f -> base
                else -> kotlin.math.round(cur)
            }.toInt().coerceIn(0, max(pageCountNow - 1, 0))
            // A light tick when the page really changes, so you feel it land.
            if (t != from) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            restPage[0] = t
            scope.launch { scroll.animateTo(t * pageWpx, spring(1f, Spring.StiffnessLow), initialVelocity = -v * 0.5f) }
        }

        // ---- an app carried in from the drawer ----
        val gridCoords = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
        fun cellUnder(at: Offset): Pair<Int, Int>? {
            val g = gridCoords[0]?.takeIf { it.isAttached } ?: return null
            val local = g.windowToLocal(at)
            if (paged) {
                val cx = local.x + scroll.value
                val pg = floor((cx + hPadPx) / pageWpx).toInt().coerceIn(0, max(pageCountNow - 1, 0))
                val c = floor((cx - pg * pageWpx) / cellPx).toInt().coerceIn(0, cols - 1)
                val r = floor(local.y / (cellPx + spreadPx)).toInt().coerceIn(0, fitRows - 1)
                return c to pg * fitRows + r
            }
            val c = floor(local.x / cellPx).toInt().coerceIn(0, cols - 1)
            val r = rowAt(local.y).coerceIn(0, max(gridRowsNow - 1, 0))
            return c to r
        }
        // Whether a point sits near the middle of the cell under it, which is how a carried app makes a folder.
        fun centeredUnder(at: Offset): Boolean {
            val g = gridCoords[0]?.takeIf { it.isAttached } ?: return false
            val local = g.windowToLocal(at)
            if (!paged) return true
            val cx = local.x + scroll.value
            val pg = floor((cx + hPadPx) / pageWpx).toInt().coerceIn(0, max(pageCountNow - 1, 0))
            val fx = (cx - pg * pageWpx) / cellPx
            val fy = local.y / (cellPx + spreadPx)
            return kotlin.math.abs(fx - floor(fx) - 0.5f) < 0.32f && kotlin.math.abs(fy - floor(fy) - 0.5f) < 0.36f
        }
        // Always the latest grid: the page size and row spacing settle after the first frame (the insets arrive
        // late), and a carried app must aim at the grid as it is drawn now, not as it was first measured.
        val cellUnderNow = rememberUpdatedState<(Offset) -> Pair<Int, Int>?> { cellUnder(it) }
        val centeredUnderNow = rememberUpdatedState<(Offset) -> Boolean> { centeredUnder(it) }
        // Kept across moves (not keyed on the item), so a hold can pick an item up mid-touch without losing the gesture.
        val drag = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
        // An item that was just dropped and is still gliding into its new cell.
        var settlingId by remember { mutableStateOf<Long?>(null) }
        val carried = appDrag?.app
        // A carried app is held like an app moved on home: the finger on its icon, its name under it.
        fun carryGrab() = Offset(cellPx / 2f, cellPx * 0.38f)
        if (appDrag != null) {
            SideEffect { appDrag.liftPx = if (appDrag.fromFolder != null) -(cellPx * 0.12f) else 0f }
            DisposableEffect(appDrag) { appDrag.homeDraws = true; onDispose { appDrag.homeDraws = false } }
        }
        val carryCell by remember(appDrag, cols, cellPx, paged, spreadPx, fitRows, pageWpx, hPadPx) {
            derivedStateOf {
                val d = appDrag
                // Sideways nothing is placed by hand, so there is no landing spot to show.
                if (d?.app == null || sideways) null else cellUnderNow.value(d.aim)?.let { (c, r) ->
                    val occ = vm.layout.occupantAt(c, r, cols)
                    // With pages, an app or folder under it makes way, so it lands right there.
                    if (paged && occ != null && occ.w == 1 && occ.h == 1 && (occ.isFolder || occ.isApp)) c to r
                    else if (occ != null && (occ.isFolder || (occ.isApp && occ.appKey != d.app?.key))) occ.col to occ.row
                    else {
                        val except = vm.layout.items.firstOrNull { it.appKey == d.app?.key }?.id ?: -1L
                        if (paged) vm.layout.nearestFree(c, r, cols, (r / fitRows + 1) * fitRows, except, (r / fitRows) * fitRows)
                        else vm.layout.nearestFree(c, r, cols, gridRowsNow, except)
                    }
                }
            }
        }
        // Whether an item on home is being dragged with the finger.
        var dragging by remember { mutableStateOf(false) }
        var reflow by remember { mutableStateOf<Map<Long, Pair<Int, Int>>>(emptyMap()) }
        // While dragging, home shrinks a little toward the bottom. The item in hand gets this nudge so it stays
        // under the finger while everything around it shrinks.
        // The page shrinks only once the item really moves, not while it's just held (so a menu can open in place).
        var handMoved by remember { mutableStateOf(false) }
        LaunchedEffect(dragging) { if (!dragging) handMoved = false }
        val dragZoom by animateFloatAsState(
            if ((dragging && movingId != null && handMoved) || (appDrag?.active == true && appDrag.fromFolder != null)) 1f else 0f,
            spring(0.86f, Spring.StiffnessMediumLow), label = "dragZoom",
        )
        var zoomAnchor by remember { mutableStateOf(Offset.Zero) }
        LaunchedEffect(handMoved) { if (handMoved && finger.value.y < 1e6f) zoomAnchor = finger.value }
        val heightPx = with(density) { maxHeight.toPx() }
        fun zoomFix(): Offset {
            val z = dragZoom
            if (z <= 0f) return Offset.Zero
            val k = 1f - 0.1f * z
            val o = Offset(pageWpx * 0.5f, heightPx * 0.96f)
            return (zoomAnchor - o) * ((1f - k) / k)
        }
        var mergeReady by remember { mutableStateOf(false) }
        // The trash at the top. It only counts when the finger itself is on the bar, not just near the top of
        // the screen, and only after the finger has rested there a moment, so a drag along the top row is safe.
        val trashBottomPx = with(density) { (topInset + 70.dp).toPx() }
        val trashSidePx = pageWpx * 0.15f
        // Dragging an app on a page other than home, the bar at the top splits: the left half takes it to home.
        val onHomePage by remember(pageWpx) { derivedStateOf { (scroll.value / pageWpx).roundToInt() == homePage } }
        // New widgets go on the page you're looking at.
        val pageInView by remember(pageWpx) { derivedStateOf { (scroll.value / pageWpx).roundToInt() } }
        LaunchedEffect(pageInView, paged, sidePlan) { vm.layout.currentPage = if (paged) uprightPage(pageInView) else -1 }
        val movingIsWidget = placed.firstOrNull { it.item.id == movingId }?.item?.widget != null
        // On the home page the left half sends it back to the other pages, and the right half hides the app.
        // An app carried out of a folder gets the same bar on other pages: To home on the left, Remove on the right.
        val split = (dragging && movingId != null && !movingIsWidget && paged) ||
            (paged && !onHomePage && appDrag?.active == true && appDrag.fromFolder != null)
        val splitNow by rememberUpdatedState(split)
        fun inTrash(pos: Offset) = pos.y < trashBottomPx &&
            (if (splitNow) pos.x >= pageWpx * 0.5f && pos.x < pageWpx * 0.94f else pos.x > trashSidePx && pos.x < pageWpx - trashSidePx)
        fun inHomeZone(pos: Offset) = splitNow && pos.y < trashBottomPx && pos.x > pageWpx * 0.06f && pos.x < pageWpx * 0.5f
        var trashArmed by remember { mutableStateOf(false) }
        var homeHot by remember { mutableStateOf(false) }
        // Right after a jump to home, the finger is still up in the bar: the trash waits until it has left.
        var trashWait by remember { mutableStateOf(false) }
        val folderCarry = appDrag?.active == true && appDrag.fromFolder != null
        // A carried app held still over the middle of another app or a folder for a moment makes a folder.
        var carryMergeReady by remember { mutableStateOf(false) }
        val carryCentered by remember(appDrag, cols, cellPx, paged, spreadPx, fitRows, pageWpx, hPadPx) { derivedStateOf { appDrag?.let { it.app != null && !sideways && centeredUnderNow.value(it.aim) } ?: false } }
        // Carried apps behave like an app moved on home: the ones in the way slide aside after a short pause,
        // and held still on the middle of another app or folder it offers a folder instead.
        var carryShifting by remember { mutableStateOf(false) }
        LaunchedEffect(carryCell, carryCentered, appDrag?.active) {
            carryMergeReady = false
            val d = appDrag
            if (d == null || d.active != true || d.app == null || !paged) {
                if (carryShifting) { reflow = emptyMap(); carryShifting = false }
                return@LaunchedEffect
            }
            val (c, r) = carryCell ?: return@LaunchedEffect
            val occ = vm.layout.occupantAt(c, r, cols)
            val canFold = occ != null && occ.id != d.fromFolder && (occ.isFolder || (occ.isApp && occ.appKey != d.app?.key))
            if (carryCentered && canFold) {
                reflow = emptyMap()
                delay(380)
                carryMergeReady = true
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                return@LaunchedEffect
            }
            delay(if (canFold) 340L else 110L)
            reflow = if (occ != null && occ.w == 1 && occ.h == 1) vm.layout.insertPlan(c, r, cols) ?: emptyMap() else emptyMap()
            carryShifting = true
        }
        LaunchedEffect(dragging, folderCarry) {
            trashArmed = false
            if (!(dragging || folderCarry)) return@LaunchedEffect
            var since = 0L
            while (true) {
                delay(40)
                val pos = if (folderCarry) appDrag?.aim ?: continue else finger.value
                if (trashWait) {
                    if (pos.y > trashBottomPx + with(density) { 40.dp.toPx() }) trashWait = false
                    since = 0L; trashArmed = false
                    continue
                }
                if (inTrash(pos)) {
                    val now = SystemClock.uptimeMillis()
                    if (since == 0L) since = now
                    if (now - since >= 350L) trashArmed = true
                } else { since = 0L; trashArmed = false }
            }
        }
        LaunchedEffect(dragging, folderCarry) {
            homeHot = false
            if (!(dragging || folderCarry)) { trashWait = false; return@LaunchedEffect }
            var since = 0L
            while (true) {
                delay(40)
                val pos = if (folderCarry) appDrag?.aim ?: continue else finger.value
                if (inHomeZone(pos)) {
                    homeHot = true
                    val now = SystemClock.uptimeMillis()
                    if (since == 0L) since = now
                    if (!onHomePage && now - since >= 420L) {
                        // Held over Home: jump to the home page with the app still in hand.
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        trashWait = true
                        homeHot = false
                        since = 0L
                        scroll.animateTo(homePage * pageWpx, tween(620, easing = FastOutSlowInEasing))
                    }
                } else { since = 0L; homeHot = false }
            }
        }
        // The last item taken off home, for a moment, so it can be brought back.
        var undoItem by remember { mutableStateOf<HomeItem?>(null) }
        var undoUnhide by remember { mutableStateOf<String?>(null) }
        // Set when the app came out of a folder, so Undo puts it back in that folder.
        var undoFolder by remember { mutableStateOf<Long?>(null) }
        LaunchedEffect(undoItem) { if (undoItem != null) { delay(4500); undoItem = null; undoUnhide = null; undoFolder = null } }
        fun takeOff(id: Long, hide: Boolean = false) {
            val item = vm.layout.items.firstOrNull { it.id == id }
            val key = item?.appKey
            val newlyHidden = if (key != null && (prefs.homeOnly || hide) && key !in prefs.hiddenApps) key else null
            if (hide) vm.hideFromHome(id) else vm.takeOffHome(id)
            // An Android widget can't come back once it's gone, so only Monodot's own items get an undo.
            if (item != null && item.appWidgetId == -1) { undoItem = item; undoUnhide = newlyHidden; undoFolder = null }
        }
        if (appDrag != null) DisposableEffect(appDrag, cols, cellPx, paged, spreadPx, fitRows, pageWpx, hPadPx) {
            appDrag.onDrop = { app, at ->
                var landed = false
                val folder = appDrag.fromFolder
                val (c, r) = cellUnderNow.value(at) ?: (0 to max(gridRowsNow - 1, 0))
                val occ = vm.layout.occupantAt(c, r, cols)
                when {
                    // Let go over the trash: out of the folder, and not onto home.
                    // With home screen only on, an app has nowhere else to live, so it goes to Hidden apps.
                    folder != null && trashArmed && inTrash(at) -> {
                        vm.layout.removeFromFolder(folder, app.key)
                        val newlyHidden = if (prefs.homeOnly && app.key !in prefs.hiddenApps) app.key else null
                        if (prefs.homeOnly) prefs.hiddenApps = prefs.hiddenApps + app.key
                        undoItem = HomeItem(id = -1L, appKey = app.key)
                        undoUnhide = newlyHidden
                        undoFolder = folder
                    }
                    // Let go over To home: out of the folder and onto the home page, like the menu's Move to home.
                    folder != null && homeHot && inHomeZone(at) -> {
                        if (!vm.layout.takeOutToPage(folder, app.key, dataCols, prefs.homePage))
                            android.widget.Toast.makeText(context, tr("No room on the home page"), android.widget.Toast.LENGTH_SHORT).show()
                    }
                    // Sideways, home only shows the upright layout, so a dropped app goes where it would go upright:
                    // out of a folder onto the page on screen, from the drawer onto the first free spot.
                    sideways -> {
                        if (folder != null) {
                            if (!vm.layout.takeOutToPage(folder, app.key, dataCols, uprightPage((scroll.value / pageWpx).roundToInt())))
                                android.widget.Toast.makeText(context, tr("No room on the home page"), android.widget.Toast.LENGTH_SHORT).show()
                        } else if (vm.layout.items.none { it.appKey == app.key || it.apps?.contains(app.key) == true }) {
                            vm.layout.addMissing(listOf(app.key))
                            vm.layout.ensurePlaced(dataCols, dataRows)
                        }
                    }
                    // Let go back on its own folder: nothing changes.
                    folder != null && occ?.id == folder -> {}
                    // With pages it works like moving an app: held on the middle of an app or folder it joins it,
                    // anywhere else it takes that cell and the apps there make way.
                    paged -> {
                        val target = occ
                        val merge = carryMergeReady && target != null && (target.isFolder || (target.isApp && target.appKey != app.key))
                        if (folder != null) vm.layout.removeFromFolder(folder, app.key)
                        if (merge) vm.layout.mergeInto(app.key, vm.layout.items.firstOrNull { it.id == target!!.id } ?: target!!)
                        else {
                            vm.layout.placeApp(app.key, c, r, cols, (r / fitRows + 1) * fitRows, (r / fitRows) * fitRows)
                            val me = vm.layout.items.firstOrNull { it.appKey == app.key && it.isPlaced }
                            val under = vm.layout.occupantAt(c, r, cols, me?.id ?: -1L)
                            if (me != null && under != null && under.w == 1 && under.h == 1 && (under.isApp || under.isFolder)) {
                                vm.layout.reflowPlan(me.id, c, r, cols)?.let { vm.layout.placeAll(it + (me.id to (c to r))) }
                            }
                            // It settles from under your finger into its cell, the same way a moved app does.
                            val now = vm.layout.items.firstOrNull { it.appKey == app.key && it.isPlaced }
                            val g = gridCoords[0]?.takeIf { it.isAttached }
                            if (now != null && g != null) {
                                val from = g.windowToLocal(appDrag.pos) - carryGrab()
                                scroll0 = scroll.value
                                val b = basePx(now.col, now.row)
                                settlingId = now.id
                                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                    drag.snapTo(from - Offset(b.x - scroll0, b.y) - zoomFix())
                                    drag.animateTo(Offset.Zero, spring(0.8f, Spring.StiffnessMediumLow))
                                    if (settlingId == now.id) settlingId = null
                                }
                            } else landed = true
                        }
                    }
                    else -> {
                        val target = vm.layout.occupantAt(c, r, cols)
                        val merge = target != null && (target.isFolder || (target.isApp && target.appKey != app.key))
                        // Without pages, the app goes on the nearest free cell that still lets home fit at full size.
                        val spot = if (merge || paged) null else run {
                            val except = vm.layout.items.firstOrNull { it.appKey == app.key }?.id
                            var best: Pair<Int, Int>? = null
                            var bestD = Int.MAX_VALUE
                            for (rr in 0 until gridRowsNow) for (cc in 0 until cols) {
                                if (vm.layout.occupantAt(cc, rr, cols, except ?: -1L) != null) continue
                                val d = (cc - c) * (cc - c) + (rr - r) * (rr - r)
                                if (d < bestD && fitsWith(except, rr, 1, false)) { bestD = d; best = cc to rr }
                            }
                            best
                        }
                        if (merge || paged || spot != null) {
                            if (folder != null) vm.layout.removeFromFolder(folder, app.key)
                            if (merge) vm.layout.mergeInto(app.key, target!!)
                            else if (paged) vm.layout.placeApp(app.key, c, r, cols, (r / fitRows + 1) * fitRows, (r / fitRows) * fitRows)
                            else vm.layout.placeApp(app.key, spot!!.first, spot.second, cols, gridRowsNow)
                        }
                    }
                }
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                landed
            }
            onDispose { appDrag.onDrop = null }
        }
        var openFolder by remember { mutableStateOf<Long?>(null) }
        var optionsOpen by remember { mutableStateOf(false) }
        var wallpaperChoice by remember { mutableStateOf(false) }
        val options = remember { Animatable(0f) }
        // On the normal home a sideways swipe only slides the home a little, then it springs back.
        val nudge = remember { Animatable(0f) }
        LaunchedEffect(optionsOpen) {
            if (!optionsOpen) wallpaperChoice = false
            options.animateTo(if (optionsOpen) 1f else 0f, spring(0.9f, 700f))
        }
        LaunchedEffect(movingId) { if (movingId != null) optionsOpen = false }
        // The home button or the home gesture, pressed while home is showing: back to the home page.
        LaunchedEffect(homeKey) {
            if (homeKey == 0) return@LaunchedEffect
            optionsOpen = false
            overviewOpen = false
            if (paged && movingId == null) {
                if (homeKey < 0) scroll.snapTo(homePage * pageWpx)
                else scroll.animateTo(homePage * pageWpx, spring(0.9f, Spring.StiffnessMediumLow))
            }
        }
        CoversHome(optionsOpen || movingId != null)

        // ---- moving state ----
        val moving = placed.firstOrNull { it.item.id == movingId }
        val grow = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
        var resizing by remember { mutableStateOf(false) }
        // An item let go over the trash shrinks away before it leaves home.
        val vanish = remember { Animatable(1f) }
        var vanishingId by remember { mutableStateOf<Long?>(null) }
        // Items that show up after home has settled (put back, dropped from the drawer, a new folder) pop in.
        var homeSettled by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { delay(700); homeSettled = true }
        LaunchedEffect(movingId, moving == null) { if (movingId != null && moving == null) onMovingChange(null) }
        val exitMove by rememberUpdatedState { onMovingChange(null) }
        // A widget added from the list lands on the first page: show that page, wherever home was.
        LaunchedEffect(movingId) {
            val m = placedNow.firstOrNull { it.item.id == movingId } ?: return@LaunchedEffect
            if (!paged) return@LaunchedEffect
            val target = (m.row / fitRows) * pageWpx
            if (kotlin.math.abs(scroll.value - target) > 1f) { scroll.snapTo(target); scroll0 = target }
        }

        fun beginMove(id: Long, lift: Boolean) {
            // Sideways is only a view of the upright home, so things are moved upright.
            if (sideways) {
                if (!lift) android.widget.Toast.makeText(context, tr("Turn your phone upright to move things"), android.widget.Toast.LENGTH_SHORT).show()
                return
            }
            scope.launch(start = CoroutineStart.UNDISPATCHED) { scroll.stop(); drag.snapTo(Offset.Zero); grow.snapTo(Offset.Zero) }
            scroll0 = scroll.value
            settlingId = null
            resizing = false
            dragging = lift
            onMovingChange(id)
        }

        fun targetCell(m: Placed): Pair<Int, Int> {
            if (paged) {
                val b = basePx(m.col, m.row)
                val fix = zoomFix()
                val cx = b.x - scroll0 + drag.value.x + fix.x + scroll.value
                val cy = b.y + drag.value.y + fix.y
                val pg = floor((cx + m.w * cellPx / 2f + hPadPx) / pageWpx).toInt().coerceIn(0, max(pageCountNow - 1, 0))
                val c = ((cx - pg * pageWpx) / cellPx).roundToInt().coerceIn(0, cols - m.w)
                val r = (cy / (cellPx + spreadPx)).roundToInt().coerceIn(0, max(fitRows - m.h, 0))
                return c to pg * fitRows + r
            }
            val c = ((m.col * cellPx + drag.value.x) / cellPx).roundToInt().coerceIn(0, cols - m.w)
            val top = rowTopPx(m.row) + drag.value.y
            var r = rowAt(top + cellPx * 0.5f)
            // Pulled past the last row: it goes in a new row at the bottom.
            val others = placedNow.filter { it.item.id != m.item.id }.maxOfOrNull { it.row + it.h } ?: 0
            if (top + m.h * cellPx > rowTopPx(others) + cellPx * 0.2f) r = max(r, others)
            return c to r.coerceIn(0, max(gridRowsNow - m.h, 0))
        }
        // Whether the item being dragged sits squarely on its target cell, which is how a folder is made.
        fun aimedAtCenter(m: Placed): Boolean {
            if (!paged || m.w != 1 || m.h != 1) return true
            val b = basePx(m.col, m.row)
            val fix = zoomFix()
            val cx = b.x - scroll0 + drag.value.x + fix.x + scroll.value
            val cy = b.y + drag.value.y + fix.y
            val (tc, tr) = targetCell(m)
            val t = basePx(tc, tr)
            return kotlin.math.abs(cx - t.x) < cellPx * 0.32f && kotlin.math.abs(cy - t.y) < (cellPx + spreadPx) * 0.32f
        }
        fun targetSize(m: Placed): Pair<Int, Int> {
            val w = ((m.w * cellPx + grow.value.x) / cellPx).roundToInt().coerceIn(1, cols - m.col)
            val maxH = if (paged) (fitRows - m.row % fitRows).coerceIn(1, 6) else 6
            val h = ((m.h * cellPx + grow.value.y) / cellPx).roundToInt().coerceIn(1, maxH)
            return w to h
        }
        // The finger is over the trash at the top: anywhere above the bottom of the bar, with some room.
        val overTrash = movingId != null && dragging && trashArmed
        LaunchedEffect(overTrash) { if (overTrash) haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
        // An app carried out of a folder gets the same trash.
        val folderOverTrash = folderCarry && trashArmed
        LaunchedEffect(folderOverTrash) { if (folderOverTrash) haptics.performHapticFeedback(HapticFeedbackType.LongPress) }

        // Drop the item being dragged on the nearest free cell, then glide it the last few pixels.
        fun dropAt(id: Long, thenExit: Boolean) {
            // Sideways nothing is moved by hand (see beginMove), so nothing is ever written from the wide grid.
            if (sideways) return
            // On the home page, let go over the left half of the bar: back to the other pages, where it came from.
            if (dragging && onHomePage && inHomeZone(finger.value) && !prefs.homeOnly) {
                // App drawer mode: the left half just takes it off home; it stays in the drawer.
                dragging = false
                settlingId = id
                vanishingId = id
                onMovingChange(null)
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                scope.launch {
                    vanish.snapTo(1f)
                    vanish.animateTo(0f, tween(180, easing = FastOutLinearInEasing))
                    takeOff(id)
                    drag.snapTo(Offset.Zero)
                    if (settlingId == id) settlingId = null
                    vanishingId = null
                    vanish.snapTo(1f)
                }
                return
            }
            if (dragging && onHomePage && inHomeZone(finger.value)) {
                val cur = placedNow.firstOrNull { it.item.id == id }
                dragging = false
                val back = cur?.item?.opt("back", "")?.split(",")?.mapNotNull { it.toIntOrNull() }
                    ?.takeIf { it.size == 2 && prefs.pageOrder == com.monodot.launcher.data.PageOrder.FREE }?.let { it[0] to it[1] }
                settlingId = id
                vanishingId = id
                onMovingChange(null)
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                scope.launch {
                    vanish.snapTo(1f)
                    vanish.animateTo(0f, tween(180, easing = FastOutLinearInEasing))
                    vm.layout.moveOffHome(id, cols, back)
                    drag.snapTo(Offset.Zero)
                    if (settlingId == id) settlingId = null
                    vanishingId = null
                    vanish.snapTo(1f)
                }
                return
            }
            // Let go over Home in the bar: it goes on the home page, in the free spot nearest the top.
            if (dragging && inHomeZone(finger.value)) {
                val cur = placedNow.firstOrNull { it.item.id == id }
                dragging = false
                val hp = prefs.homePage
                val spot = vm.layout.nearestFree(0, hp * fitRows, cols, (hp + 1) * fitRows, id, hp * fitRows)
                if (cur != null && spot != null && vm.layout.moveTo(id, spot.first, spot.second, cols)) {
                    // Remember where it came from, so it can go back there later.
                    if (cur.row / fitRows != hp) vm.layout.setOption(id, "back", "${cur.col},${cur.row}")
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onMovingChange(null)
                    scope.launch {
                        drag.snapTo(Offset.Zero)
                        scroll.animateTo(hp * pageWpx, tween(380, easing = FastOutSlowInEasing))
                    }
                } else {
                    android.widget.Toast.makeText(context, tr("No room on the home page"), android.widget.Toast.LENGTH_SHORT).show()
                    scope.launch { drag.animateTo(Offset.Zero, spring(0.8f, Spring.StiffnessMediumLow)) }
                }
                return
            }
            // Let go on another app or a folder: make a folder, or add to it.
            run {
                val cur = placedNow.firstOrNull { it.item.id == id } ?: return@run
                val key = cur.item.appKey ?: return@run
                if (!dragging) return@run
                // A folder only when it was held still over the middle of an app; otherwise the apps make way.
                if (paged && !(mergeReady && aimedAtCenter(cur))) return@run
                val (tc, tr) = targetCell(cur)
                val occ = vm.layout.occupantAt(tc, tr, cols, id) ?: return@run
                if (!occ.isApp && !occ.isFolder) return@run
                dragging = false
                onMovingChange(null)
                scope.launch(start = CoroutineStart.UNDISPATCHED) { drag.snapTo(Offset.Zero) }
                vm.layout.mergeInto(key, occ)
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                return
            }
            if (dragging && trashArmed && inTrash(finger.value)) {
                // Let go over the trash: it shrinks away where it is, then leaves the home screen.
                dragging = false
                settlingId = id
                vanishingId = id
                onMovingChange(null)
                val hide = onHomePage && placedNow.firstOrNull { it.item.id == id }?.item?.isApp == true
                scope.launch {
                    vanish.snapTo(1f)
                    vanish.animateTo(0f, tween(180, easing = FastOutLinearInEasing))
                    takeOff(id, hide)
                    drag.snapTo(Offset.Zero)
                    if (settlingId == id) settlingId = null
                    vanishingId = null
                    vanish.snapTo(1f)
                }
                return
            }
            dragging = false
            val cur = placedNow.firstOrNull { it.item.id == id }
            if (thenExit) { settlingId = id; onMovingChange(null) }
            scope.launch {
                if (cur != null) {
                    val (tc, tr) = targetCell(cur)
                    if (paged) {
                        // Keep it where it is on screen while its cell and the page position change under it.
                        val plan = if (pageAllows(cur, tr) && cur.w == 1 && cur.h == 1 && !vm.layout.canPlace(cur.item.id, tc, tr, 1, 1, cols))
                            vm.layout.reflowPlan(cur.item.id, tc, tr, cols) else null
                        val moved = pageAllows(cur, tr) && if (plan != null) {
                            vm.layout.placeAll(plan + (cur.item.id to (tc to tr))); true
                        } else vm.layout.moveTo(cur.item.id, tc, tr, cols)
                        reflow = emptyMap()
                        val shift = if (moved) basePx(cur.col, cur.row) - basePx(tc, tr) else Offset.Zero
                        drag.snapTo(drag.value + shift + Offset(scroll.value - scroll0, 0f))
                        scroll0 = scroll.value

                    } else if (fitsWith(cur.item.id, tr, cur.h, cur.item.widget == WidgetType.SEARCH) && vm.layout.moveTo(cur.item.id, tc, tr, cols)) {
                        drag.snapTo(drag.value - Offset((tc - cur.col) * cellPx, rowTopPx(tr) - rowTopPx(cur.row)))
                    }
                }
                drag.animateTo(Offset.Zero, spring(0.8f, Spring.StiffnessMediumLow))
                if (settlingId == id) settlingId = null
            }
        }

        // Where a drop would land. These change only when the target cell changes, not on every pixel of the drag.
        val movingNow by rememberUpdatedState(moving)
        val dropCell by remember(movingId, cols, cellPx) { derivedStateOf { movingNow?.let { targetCell(it) } } }
        val dropSize by remember(movingId, cols, cellPx) { derivedStateOf { movingNow?.let { targetSize(it) } } }
        val dropCentered by remember(movingId, cols, cellPx) { derivedStateOf { movingNow?.let { aimedAtCenter(it) } ?: false } }
        // Apps make way for the one being dragged: after a short pause over a cell, the ones in the way slide one
        // cell along. Held still over the middle of an app a little longer, it becomes a folder instead.
        LaunchedEffect(dropCell, dropCentered, dragging, movingId) {
            mergeReady = false
            val m = movingNow
            val cellNow = dropCell
            if (!dragging || m == null || cellNow == null || !paged || m.w != 1 || m.h != 1) { reflow = emptyMap(); return@LaunchedEffect }
            val (tc, tr) = cellNow
            val occ = vm.layout.occupantAt(tc, tr, cols, m.item.id)
            val canFold = m.item.isApp && occ != null && (occ.isApp || occ.isFolder)
            if (dropCentered && canFold) {
                // Hovering on an app: keep things where they are, and offer a folder after a moment.
                reflow = emptyMap()
                delay(380)
                mergeReady = true
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                return@LaunchedEffect
            }
            // Wait a little before making way, so passing over an app on the way to its middle doesn't push it aside.
            delay(if (canFold) 340L else 110L)
            reflow = if (pageAllows(m, tr)) vm.layout.reflowPlan(m.item.id, tc, tr, cols) ?: emptyMap() else emptyMap()
        }

        // While a widget is being made bigger, the apps under it slide out of the way to show where they'll go.
        LaunchedEffect(dropSize, resizing, movingId) {
            val m = movingNow
            if (!resizing || !paged || m == null) { if (!dragging) reflow = emptyMap(); return@LaunchedEffect }
            val (tw, th) = dropSize ?: return@LaunchedEffect
            delay(90)
            reflow = vm.layout.resizePushPlan(m.item.id, tw, th, cols) ?: emptyMap()
        }

        Column(
            Modifier
                .fillMaxSize()
                // Holding empty space shrinks home up toward the top, making room for the dock of options below.
                // Dragging an item shrinks it a little and lowers it, so the bar at the top has room of its own.
                .graphicsLayer {
                    val o = options.value
                    val z = dragZoom
                    val k = 1f - 0.2f * o - 0.1f * z
                    scaleX = k; scaleY = k
                    transformOrigin = if (o > 0f) TransformOrigin(0.5f, 0.04f) else TransformOrigin(0.5f, 0.96f)
                    translationX = nudge.value
                    if (o > 0f) {
                        shape = RoundedCornerShape((34 * o).dp)
                        clip = true
                    }
                }
                .nestedScroll(nestedScroll)
                .verticalScroll(rememberScrollState()),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    // Exactly one screen tall. The grid keeps a spare row below the last one for drops, and if
                    // that row made home taller than the screen, a swipe up would first scroll home up under the
                    // status bar before opening the drawer, and it would stay there until the next pull down.
                    .height(maxHeight)
                    .pointerInput(movingId != null) {
                        if (movingId != null) detectTapGestures(onTap = { exitMove() })
                        else detectTapGestures(
                            onDoubleTap = { onDoubleTap() },
                            onLongPress = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                optionsOpen = true
                            },
                        )
                    }
                    .pointerInput(paged, movingId != null) {
                        if (movingId != null) return@pointerInput
                        if (!paged) {
                            val cap = size.width * 0.22f
                            detectHorizontalDragGestures(
                                onDragStart = { scope.launch { nudge.stop() } },
                                onDragEnd = { scope.launch { nudge.animateTo(0f, spring(0.55f, Spring.StiffnessMediumLow)) } },
                                onDragCancel = { scope.launch { nudge.animateTo(0f, spring(0.55f, Spring.StiffnessMediumLow)) } },
                            ) { change, dx ->
                                change.consume()
                                // It gets harder to pull the further it goes.
                                val left = 1f - (kotlin.math.abs(nudge.value) / cap).coerceIn(0f, 1f)
                                val v = (nudge.value + dx * 0.45f * left).coerceIn(-cap, cap)
                                scope.launch(start = CoroutineStart.UNDISPATCHED) { nudge.snapTo(v) }
                            }
                            return@pointerInput
                        }
                        val tracker = VelocityTracker()
                        detectHorizontalDragGestures(
                            onDragStart = { tracker.resetTracking(); scope.launch { scroll.stop() } },
                            onDragEnd = { settlePage(tracker.calculateVelocity().x) },
                            onDragCancel = { settlePage(0f) },
                        ) { change, dx ->
                            change.consume()
                            tracker.addPosition(change.uptimeMillis, change.position)
                            val maxS = max(pageCountNow - 1, 0) * pageWpx
                            val next = scroll.value - dx
                            // Past the first or last page it gives a little, then springs back.
                            val v = if (next < 0f || next > maxS) scroll.value - dx * 0.3f else next
                            scope.launch(start = CoroutineStart.UNDISPATCHED) { scroll.snapTo(v) }
                        }
                    }
                    .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
                    .windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility)
                    .padding(top = if (paged) 6.dp else 2.dp, bottom = 10.dp),
                // The first row sits right under the status bar, and the grid reaches down to the navigation bar.
                verticalArrangement = Arrangement.Top,
            ) {
                Box(
                    Modifier.offset { IntOffset(0, gridYAnim.roundToPx()) }.wrapContentHeight(Alignment.Top, unbounded = true).padding(horizontal = hPad).fillMaxWidth().height(cell * rowsCells(0, gridRows) + spread * gridRows)
                        .onPlaced { gridCoords[0] = it },
                ) {
                    // Faint dots at the grid corners while moving, so the cells are easy to see.
                    if (moving != null) {
                        Canvas(Modifier.matchParentSize()) {
                            val r = 1.6.dp.toPx()
                            for (rr in 0..gridRows) for (cc in 0..cols) {
                                drawCircle(p.fg3, r, Offset(cc * cellPx, rowTopPx(rr)))
                            }
                        }
                    }
                    placed.forEach { pl ->
                        key(pl.item.id) {
                            val isMoving = pl.item.id == movingId
                            // Where it shows while it makes way for the app being dragged; it glides there.
                            val (vc, vr) = reflow[pl.item.id] ?: (pl.col to pl.row)
                            val shown = if (isMoving && resizing) {
                                val (tw, th) = dropSize ?: (pl.w to pl.h); pl.copy(w = tw, h = th)
                            } else pl
                            // A round widget stays round: it keeps its square and sits in the middle of its rows.
                            val round = shown.h > 1 && widgetShape(shown.item, shown.w, shown.h) == CircleShape
                            PlacedItem(
                                pl = shown,
                                cell = cell,
                                rows = gridRows,
                                enter = { enter.value },
                                translate = if (isMoving || pl.item.id == settlingId) ({ drag.value + zoomFix() }) else ({ Offset.Zero }),
                                height = when {
                                    pl.row in compactRows && shown.h == 1 -> cell * searchRow
                                    round -> cell * shown.h
                                    else -> cell * shown.h + spread * (shown.h - 1)
                                },
                                origin = when {
                                    !paged -> ({ IntOffset((pl.col * cellPx).roundToInt(), (rowTopPx(pl.row) + if (round) spreadPx * (shown.h - 1) / 2f else 0f).roundToInt()) })
                                    isMoving || pl.item.id == settlingId -> ({
                                        val b = basePx(pl.col, pl.row)
                                        IntOffset((b.x - scroll0).roundToInt(), (b.y + if (round) spreadPx * (shown.h - 1) / 2f else 0f).roundToInt())
                                    })
                                    else -> ({ cellOffset(vc, vr) + IntOffset(0, if (round) (spreadPx * (shown.h - 1) / 2f).roundToInt() else 0) })
                                },
                                lifted = isMoving && (dragging || resizing),
                                rest = if (paged) basePx(vc, vr) else Offset(pl.col * cellPx, rowTopPx(pl.row)),
                                glide = !isMoving && pl.item.id != settlingId,
                                doomed = (isMoving && overTrash) || pl.item.id == vanishingId,
                                fade = if (pl.item.id == vanishingId) ({ vanish.value }) else ({ 1f }),
                                pop = homeSettled && appDrag?.settling?.key != pl.item.appKey && pl.item.id != settlingId,
                                hidden = { pl.item.appKey != null && appDrag?.settling?.key == pl.item.appKey },
                                locked = movingId != null && !isMoving,
                                onUnlockTap = { exitMove() },
                                vm = vm,
                                onOpenSearch = onOpenSearch,
                                onEditWidget = onEditWidget,
                                onMove = { beginMove(pl.item.id, lift = false) },
                                onHoldStart = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    beginMove(pl.item.id, lift = true)
                                },
                                onHoldDrag = { d -> handMoved = true; scope.launch(start = CoroutineStart.UNDISPATCHED) { drag.snapTo(drag.value + d) } },
                                onHoldMenu = { haptics.performHapticFeedback(HapticFeedbackType.LongPress) },
                                onOpenFolder = { openFolder = it },
                                homePageShown = homePage,
                                onHoldEnd = { moved, menuShown ->
                                    // Widgets stay picked up after you let go, so you can resize them or move them again.
                                    // Apps settle straight away, and an open menu takes over from the move.
                                    val stay = !pl.item.isApp && !menuShown
                                    when {
                                        moved -> dropAt(pl.item.id, thenExit = !stay)
                                        stay -> dragging = false
                                        else -> { dragging = false; exitMove() }
                                    }
                                },
                            )
                        }
                    }

                    // A carried app (from the drawer or out of a folder) looks just like an app moved on home:
                    // a landing spot that slides from cell to cell, and the app with its name in a frame under your finger.
                    if (carried != null) {
                        val shape = RoundedCornerShape(24.dp)
                        carryCell?.let { (tc, tr) ->
                            val ghostAt by animateOffsetAsState(basePx(tc, tr), spring(0.85f, Spring.StiffnessMedium), label = "carryGhost")
                            val ghostOffset: Density.() -> IntOffset = { IntOffset((ghostAt.x - (if (paged) scroll.value else 0f)).roundToInt(), ghostAt.y.roundToInt()) }
                            if (carryMergeReady) Box(
                                Modifier
                                    .offset(ghostOffset)
                                    .size(cell)
                                    .padding(1.dp)
                                    .clip(shape)
                                    .background(p.fg.copy(alpha = 0.22f))
                                    .border(2.5.dp, p.fg, shape),
                            ) else Box(
                                Modifier
                                    .offset(ghostOffset)
                                    .size(cell)
                                    .padding(3.dp)
                                    .clip(shape)
                                    .background(p.fg.copy(alpha = 0.10f))
                                    .border(1.5.dp, p.fg2, shape),
                            )
                        }
                        if (appDrag?.fromFolder != null) {
                        val held: () -> IntOffset = {
                            val g = gridCoords[0]?.takeIf { it.isAttached }
                            val l = if (g != null && appDrag != null) g.windowToLocal(appDrag.pos) - carryGrab() else Offset(-10000f, -10000f)
                            IntOffset(l.x.roundToInt(), l.y.roundToInt())
                        }
                        val carriedItem = remember(carried.key) { HomeItem(id = Long.MIN_VALUE + 7, appKey = carried.key, col = 0, row = 0) }
                        PlacedItem(
                            pl = Placed(carriedItem, 0, 0, 1, 1),
                            cell = cell,
                            rows = gridRows,
                            enter = { 1f },
                            translate = { Offset.Zero },
                            height = cell,
                            origin = held,
                            lifted = true,
                            locked = false,
                            onUnlockTap = {},
                            vm = vm,
                            onOpenSearch = {},
                            onEditWidget = {},
                            onMove = {},
                            onHoldStart = {},
                            onHoldDrag = {},
                            onHoldMenu = {},
                            onHoldEnd = { _, _ -> },
                        )
                        Box(
                            Modifier
                                .offset { held() }
                                .size(cell)
                                .padding(2.dp)
                                .border(2.dp, p.accent, shape),
                        )
                        }
                    }

                    if (moving != null) {
                        val m = moving
                        val shape = RoundedCornerShape(24.dp)
                        // Where the item will land.
                        if (dragging || resizing) {
                            val (tc, tr) = if (dragging) (dropCell ?: (m.col to m.row)) else m.col to m.row
                            val (tw, th) = if (resizing) (dropSize ?: (m.w to m.h)) else m.w to m.h
                            // The landing spot slides from cell to cell instead of jumping.
                            val ghostAt by animateOffsetAsState(basePx(tc, tr), spring(0.85f, Spring.StiffnessMedium), label = "ghost")
                            val ghostW by animateDpAsState(cell * tw, spring(0.85f, Spring.StiffnessMedium), label = "ghostW")
                            val ghostH by animateDpAsState(cell * th + spread * (th - 1), spring(0.85f, Spring.StiffnessMedium), label = "ghostH")
                            val ghostOffset: Density.() -> IntOffset = { IntOffset((ghostAt.x - (if (paged) scroll.value else 0f)).roundToInt(), ghostAt.y.roundToInt()) }
                            val ok = (vm.layout.canPlace(m.item.id, tc, tr, tw, th, cols) || reflow.isNotEmpty() ||
                                (resizing && paged && vm.layout.resizePushPlan(m.item.id, tw, th, cols) != null)) && pageAllows(m, tr) &&
                                fitsWith(m.item.id, tr, th, m.item.widget == WidgetType.SEARCH)
                            val merge = dragging && m.item.isApp && mergeReady &&
                                vm.layout.occupantAt(tc, tr, cols, m.item.id)?.let { it.isApp || it.isFolder } == true
                            if (merge) Box(
                                Modifier
                                    .offset(ghostOffset)
                                    .size(cell)
                                    .padding(1.dp)
                                    .clip(shape)
                                    .background(p.fg.copy(alpha = 0.22f))
                                    .border(2.5.dp, p.fg, shape),
                            ) else Box(
                                Modifier
                                    .offset(ghostOffset)
                                    .size(ghostW, ghostH)
                                    .padding(3.dp)
                                    .clip(shape)
                                    .background(if (ok) p.fg.copy(alpha = 0.10f) else p.accent.copy(alpha = 0.18f))
                                    .border(1.5.dp, if (ok) p.fg2 else p.accent, shape),
                            )
                        }
                        // The frame you drag.
                        Box(
                            Modifier
                                .offset {
                                    val b = basePx(m.col, m.row)
                                    val fix = zoomFix()
                                    IntOffset((b.x - (if (paged) scroll0 else 0f) + drag.value.x + fix.x).roundToInt(), (b.y + drag.value.y + fix.y).roundToInt())
                                }
                                // Size follows the finger in the layout pass only, with no rebuild.
                                .layout { measurable, _ ->
                                    val g = grow.value
                                    val w = max(m.w * cellPx + g.x, cellPx * 0.6f).roundToInt()
                                    val h = max(m.h * cellPx + g.y, cellPx * 0.6f).roundToInt()
                                    val placeable = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(w, h))
                                    layout(w, h) { placeable.place(0, 0) }
                                }
                                .padding(2.dp)
                                .border(2.dp, p.accent, shape)
                                .pointerInput(m.item.id) {
                                    detectDragGestures(
                                        onDragStart = { dragging = true; handMoved = true; haptics.performHapticFeedback(HapticFeedbackType.LongPress) },
                                        onDragEnd = { dropAt(m.item.id, thenExit = false) },
                                        onDragCancel = {
                                            dragging = false
                                            scope.launch { drag.animateTo(Offset.Zero) }
                                        },
                                    ) { change, amount ->
                                        change.consume()
                                        scope.launch(start = CoroutineStart.UNDISPATCHED) { drag.snapTo(drag.value + amount) }
                                    }
                                },
                        ) {
                            if (!m.item.isApp) {
                                Box(
                                    Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(4.dp)
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(p.accent)
                                        .pointerInput(m.item.id) {
                                            detectDragGestures(
                                                onDragStart = { resizing = true; haptics.performHapticFeedback(HapticFeedbackType.LongPress) },
                                                onDragEnd = {
                                                    val cur = placedNow.firstOrNull { it.item.id == m.item.id } ?: m
                                                    val (tw, th) = targetSize(cur)
                                                    resizing = false
                                                    scope.launch {
                                                        val done = if (paged) vm.layout.resizePushing(cur.item.id, tw, th, cols)
                                                            else fitsWith(cur.item.id, cur.row, th, cur.item.widget == WidgetType.SEARCH) && vm.layout.tryResize(cur.item.id, tw, th, cols)
                                                        if (done) {
                                                            grow.snapTo(grow.value - Offset((tw - cur.w) * cellPx, (th - cur.h) * cellPx))
                                                        }
                                                        grow.animateTo(Offset.Zero, spring(0.8f, Spring.StiffnessMediumLow))
                                                    }
                                                },
                                                onDragCancel = {
                                                    resizing = false
                                                    scope.launch { grow.animateTo(Offset.Zero) }
                                                },
                                            ) { change, amount ->
                                                change.consume()
                                                scope.launch(start = CoroutineStart.UNDISPATCHED) { grow.snapTo(grow.value + amount) }
                                            }
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Canvas(Modifier.size(12.dp)) {
                                        val r = 1.5.dp.toPx()
                                        val s = size.width
                                        // Three dots along the corner, like a grip.
                                        drawCircle(p.onAccent, r, Offset(s, s))
                                        drawCircle(p.onAccent, r, Offset(s * 0.5f, s))
                                        drawCircle(p.onAccent, r, Offset(s, s * 0.5f))
                                        drawCircle(p.onAccent, r, Offset(0f, s))
                                        drawCircle(p.onAccent, r, Offset(s, 0f))
                                    }
                                }
                            }
                        }
                    }
                }
                if (placed.isEmpty() && vm.loaded) {
                    Text(
                        "Long-press to add widgets",
                        color = p.fg3, fontSize = 14.sp,
                        modifier = Modifier.align(Alignment.CenterHorizontally).padding(24.dp),
                    )
                }
            }
        }

        // Hold an item near the left or right edge to turn the page. The edge is wide, the page turns after a
        // short wait, and it keeps turning while you stay there. Past the last page a new empty one is waiting.
        val carrying = appDrag?.active == true
        var edgeDir by remember { mutableIntStateOf(0) }
        val edgeGlow = remember { Animatable(0f) }
        LaunchedEffect(edgeDir) { edgeGlow.animateTo(if (edgeDir != 0) 1f else 0f, tween(160)) }
        LaunchedEffect(paged, dragging, carrying) {
            edgeDir = 0
            if (!paged || !(dragging || carrying)) return@LaunchedEffect
            val edge = pageWpx * 0.10f
            var since = 0L
            var turned = false
            // An app picked up right by the edge doesn't turn the page until the finger has left the edge once.
            var armed = false
            var peeked = false
            try {
                while (true) {
                    delay(40)
                    // A widget stays on its page, so it doesn't turn pages to the right of the first one.
                    val m = movingNow
                    val widgetStuck = false
                    val x = if (carrying) appDrag?.pos?.x ?: continue else finger.value.x
                    var dir = when { x < edge -> -1; x > pageWpx - edge -> 1; else -> 0 }
                    if (dir == 0) armed = true
                    if (!armed) dir = 0
                    val cur = (scroll.value / pageWpx).roundToInt()
                    if (widgetStuck) dir = 0
                    if ((cur + dir) !in 0 until max(pageCountNow, 1)) dir = 0
                    edgeDir = dir
                    if (dir == 0) {
                        // Left the edge before the page turned: the peek slides back.
                        if (peeked) { peeked = false; scroll.animateTo(cur * pageWpx, spring(1f, Spring.StiffnessMediumLow)) }
                        since = 0L; turned = false; continue
                    }
                    val now = SystemClock.uptimeMillis()
                    if (since == 0L) since = now
                    // The first turn waits a little; staying at the edge turns again a little slower.
                    val wait = if (turned) 950L else 520L
                    val k = ((now - since).toFloat() / wait).coerceIn(0f, 1f)
                    if (k < 1f) {
                        // While it waits, the next page peeks in a little, so you can see it coming.
                        peeked = true
                        scroll.snapTo(cur * pageWpx + dir * pageWpx * 0.12f * FastOutSlowInEasing.transform(k))
                    } else {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        peeked = false
                        scroll.animateTo((cur + dir) * pageWpx, tween(560, easing = FastOutSlowInEasing))
                        restPage[0] = cur + dir
                        turned = true
                        since = SystemClock.uptimeMillis()
                    }
                }
            } finally {
                edgeDir = 0
                if (peeked) scope.launch { scroll.animateTo((scroll.value / pageWpx).roundToInt() * pageWpx, spring(1f, Spring.StiffnessMediumLow)) }
            }
        }
        // A soft bar at the edge while it is about to turn the page.
        if (paged && (dragging || carrying)) {
            val ink = LocalLabelColor.current ?: p.fg
            listOf(-1, 1).forEach { side ->
                Box(
                    Modifier
                        .align(if (side < 0) Alignment.CenterStart else Alignment.CenterEnd)
                        .padding(horizontal = 4.dp)
                        .fillMaxHeight(0.5f)
                        .width(5.dp)
                        .graphicsLayer { alpha = if (edgeDir == side) edgeGlow.value * 0.55f else 0f }
                        .clip(RoundedCornerShape(3.dp))
                        .background(ink),
                )
            }
        }

        // Just after something was taken off home: a way to bring it back.
        AnimatedVisibility(
            undoItem != null,
            enter = fadeIn(), exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Row(
                Modifier
                    .windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility)
                    .padding(bottom = 16.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(p.cardHigh)
                    .padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Removed from home", color = p.fg, fontSize = 14.sp)
                Spacer(Modifier.width(12.dp))
                PillButton("Undo") {
                    val item = undoItem
                    if (item != null) {
                        undoUnhide?.let { k -> prefs.hiddenApps = prefs.hiddenApps - k }
                        val back = undoFolder?.let { f -> vm.layout.items.firstOrNull { it.id == f } }
                        if (undoFolder != null) {
                            if (back != null && item.appKey != null) vm.layout.mergeInto(item.appKey, back)
                            else vm.fillHome()
                        } else vm.layout.putBack(item, cols)
                    }
                    undoItem = null; undoUnhide = null; undoFolder = null
                }
            }
        }

        // Page dots above the navigation bar.
        if (paged && pageCount > 1 && prefs.pageDots) {
            val ink = LocalLabelColor.current ?: p.fg
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility)
                    .padding(bottom = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                repeat(pageCount) { i ->
                    Box(
                        Modifier
                            .size(6.dp)
                            .graphicsLayer { alpha = 1f - (kotlin.math.abs(scroll.value / pageWpx - i)).coerceIn(0f, 1f) * 0.7f }
                            .clip(CircleShape)
                            .background(ink),
                    )
                }
            }
        }

        // An open folder, over the home screen.
        openFolder?.let { fid ->
            FolderPanel(fid, vm, cols, gridRows, appDrag, onClose = { openFolder = null })
        }

        // A bar at the top while moving.
        AnimatedVisibility(movingId != null || folderCarry, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopCenter)) {
            // While you drag, the bar becomes the trash: let go over it to take the item off the home screen.
            val trashShown = dragging || folderCarry
            val hot = overTrash || folderOverTrash
            val bg by animateColorAsState(if (hot) p.accent else p.cardHigh, label = "trash")
            val hotK by animateFloatAsState(if (hot) 1.08f else 1f, spring(0.5f, Spring.StiffnessMedium), label = "trashK")
            if (split) {
                // On a page other than home: the left half takes the app to the home page, the right half removes it.
                val homeBg by animateColorAsState(if (homeHot) p.accent else p.cardHigh, label = "toHome")
                val homeK by animateFloatAsState(if (homeHot) 1.06f else 1f, spring(0.5f, Spring.StiffnessMedium), label = "toHomeK")
                Row(
                    Modifier
                        .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
                        .padding(top = 12.dp)
                        .fillMaxWidth(0.88f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        Modifier
                            .weight(1f)
                            .graphicsLayer { scaleX = homeK; scaleY = homeK }
                            .clip(RoundedCornerShape(26.dp))
                            .background(homeBg)
                            .heightIn(min = 52.dp)
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        val drawerRemove = onHomePage && !prefs.homeOnly
                        if (!onHomePage || drawerRemove) {
                            DotSprite(if (drawerRemove) TRASH_DOTS else Sprites.HOME, if (homeHot) p.onAccent else p.fg, Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(
                            when { homeHot -> "Let go"; drawerRemove -> "Remove"; onHomePage -> "Back to its page"; else -> "To home" },
                            color = if (homeHot) p.onAccent else p.fg, fontSize = 14.sp, maxLines = 1, textAlign = TextAlign.Center,
                        )
                    }
                    Row(
                        Modifier
                            .weight(1f)
                            .graphicsLayer { scaleX = hotK; scaleY = hotK }
                            .clip(RoundedCornerShape(26.dp))
                            .background(bg)
                            .heightIn(min = 52.dp)
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        val ink = if (hot) p.onAccent else p.fg
                        // An app shows Hide app here, the same as the Hide app in its hold menu.
                        val hides = if (folderCarry) prefs.homeOnly else moving?.item?.isApp == true && (onHomePage || prefs.homeOnly)
                        if (!hides) {
                            DotSprite(TRASH_DOTS, ink, Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(
                            when { hot -> "Let go"; hides -> "Hide app"; else -> "Remove" },
                            color = ink, fontSize = 14.sp, maxLines = 1, textAlign = TextAlign.Center,
                        )
                    }
                }
            } else
            Row(
                Modifier
                    .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
                    .padding(top = 12.dp, start = 16.dp, end = 16.dp)
                    .graphicsLayer { scaleX = hotK; scaleY = hotK }
                    .clip(RoundedCornerShape(26.dp))
                    .background(bg)
                    .padding(start = 18.dp, end = if (trashShown) 18.dp else 6.dp, top = 6.dp, bottom = 6.dp)
                    .heightIn(min = 40.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
              if (trashShown) {
                val ink = if (hot) p.onAccent else p.fg
                Canvas(Modifier.size(16.dp, 18.dp)) {
                    val s = 1.6.dp.toPx()
                    val w = size.width; val h = size.height
                    // A small bin: lid, handle and body.
                    drawLine(ink, Offset(0f, h * 0.2f), Offset(w, h * 0.2f), s, StrokeCap.Round)
                    drawLine(ink, Offset(w * 0.35f, h * 0.05f), Offset(w * 0.65f, h * 0.05f), s, StrokeCap.Round)
                    drawRoundRect(ink, Offset(w * 0.12f, h * 0.32f), Size(w * 0.76f, h * 0.66f), CornerRadius(s * 1.5f), style = Stroke(s))
                    drawLine(ink, Offset(w * 0.4f, h * 0.48f), Offset(w * 0.4f, h * 0.82f), s, StrokeCap.Round)
                    drawLine(ink, Offset(w * 0.6f, h * 0.48f), Offset(w * 0.6f, h * 0.82f), s, StrokeCap.Round)
                }
                Spacer(Modifier.width(10.dp))
                Text(if (hot) "Let go to remove" else "Drag here to remove", color = ink, fontSize = 14.sp)
              } else {
                Text(
                    if (moving?.item?.isApp == true) "Drag to move" else "Drag to move, corner to resize",
                    color = p.fg, fontSize = 14.sp,
                )
                Spacer(Modifier.width(12.dp))
                PillButton("Done") { exitMove() }
              }
            }
        }

        // Long-press on empty space: a row of options at the bottom, like most launchers.
        if (optionsOpen || options.value > 0f) {
            BackHandler(optionsOpen) { optionsOpen = false }
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = options.value }
                    .background(Color.Black.copy(alpha = 0.35f))
                    .pointerInput(Unit) { detectTapGestures { optionsOpen = false } },
            )
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .graphicsLayer {
                        val o = options.value
                        alpha = o
                        translationY = (1f - o) * 60.dp.toPx()
                    }
                    .windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility)
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AnimatedVisibility(wallpaperChoice, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                    Column(
                        Modifier
                            .padding(bottom = 12.dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(24.dp))
                            .background(p.cardHigh)
                            .padding(6.dp),
                    ) {
                        OptionRow("Monodot", "Wallpapers made for this launcher, with preview") {
                            optionsOpen = false; onOpenWallpapers()
                        }
                        OptionRow("Phone wallpapers", "Your photos and the wallpapers on your phone") {
                            optionsOpen = false
                            context.startSafely(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Wallpaper"))
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OptionTile(Sprites.PICTURE, "Wallpapers", wallpaperChoice, Modifier.weight(1f)) { wallpaperChoice = !wallpaperChoice }
                    OptionTile(Sprites.WIDGETS, "Widgets", false, Modifier.weight(1f)) { optionsOpen = false; onAddWidget() }
                    OptionTile(Sprites.GEAR, "Settings", false, Modifier.weight(1f)) { optionsOpen = false; onOpenSettings() }
                }
            }
        }

        // After a pinch: every page, small, to pick the home page or add a page.
        if (overviewOpen && paged) {
            val count = usedPages
            PageOverview(
                vm = vm,
                placed = placed,
                cols = cols,
                rows = fitRows,
                pageCount = count,
                homePage = homePage,
                startPage = (scroll.value / pageWpx).roundToInt(),
                aspect = (maxWidth / roomH).coerceIn(0.3f, 1.2f),
                onOpenPage = { k ->
                    overviewOpen = false
                    if (k != null) scope.launch { scroll.snapTo(k * pageWpx) }
                },
                onSetHome = { k ->
                    // The home page, with what is on it, moves to this place among the pages.
                    vm.layout.movePage(homePage, k, count)
                    prefs.homePages = maxOf(prefs.homePages, count)
                    prefs.homePage = k
                    vm.layout.homePage = k
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                },
                onAddPage = {
                    prefs.homePages = count + 1
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                },
                onRemovePage = { k ->
                    vm.layout.removePage(k)
                    if (k < homePage) { prefs.homePage = homePage - 1; vm.layout.homePage = homePage - 1 }
                    prefs.homePages = (count - 1).coerceAtLeast(1)
                },
            )
        }
    }
}

@Composable
private fun OptionTile(sprite: List<String>, label: String, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalPalette.current
    Column(
        modifier
            .height(96.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(if (active) p.fg else p.cardHigh)
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        DotSprite(sprite, if (active) p.bg else p.fg, Modifier.size(28.dp))
        Spacer(Modifier.height(10.dp))
        Text(label, color = if (active) p.bg else p.fg, fontSize = 15.sp)
    }
}

@Composable
private fun OptionRow(title: String, subtitle: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(title, color = p.fg, fontSize = 15.sp)
        Text(subtitle, color = p.fg3, fontSize = 12.sp)
    }
}

/** A small bin in dots, for the remove half of the bar. */
private val TRASH_DOTS = listOf(
    "...###...", "#########", ".........", ".#######.", ".#.#.#.#.", ".#.#.#.#.", ".#.#.#.#.", ".#.#.#.#.", "..#####..",
)

/** How tall a row that holds only a search bar is, against a normal row. */
private const val SEARCH_ROW = 0.6f
/** The shortest a search-bar-only row may get, as a part of a full row. */
private const val SEARCH_MIN = 0.48f

/** Rows that hold nothing but 1-row-tall search bars. Each entry is (row, rows tall, is a search bar). */
private fun searchOnlyRows(list: List<Triple<Int, Int, Boolean>>): Set<Int> {
    val ok = HashMap<Int, Boolean>()
    for ((row, h, search) in list) for (r in row until row + h) ok[r] = (ok[r] ?: true) && search && h == 1
    return ok.filterValues { it }.keys
}

/** The height home needs, in full rows, with search-bar-only rows as short as they may get. */
private fun rowsNeeded(list: List<Triple<Int, Int, Boolean>>): Float {
    if (list.isEmpty()) return 0f
    val compact = searchOnlyRows(list)
    val first = list.minOf { it.first }
    val last = list.maxOf { it.first + it.second }
    var sum = 0f
    for (r in first until last) sum += if (r in compact) SEARCH_MIN else 1f
    return sum
}

@Composable
private fun PlacedItem(
    pl: Placed,
    cell: Dp,
    rows: Int,
    height: Dp? = null,
    enter: () -> Float,
    translate: () -> Offset,
    origin: (() -> IntOffset)? = null,
    lifted: Boolean,
    rest: Offset = Offset.Zero,
    glide: Boolean = false,
    doomed: Boolean = false,
    fade: () -> Float = { 1f },
    hidden: () -> Boolean = { false },
    pop: Boolean = false,
    locked: Boolean,
    onUnlockTap: () -> Unit,
    vm: LauncherViewModel,
    onOpenSearch: () -> Unit,
    onEditWidget: (HomeItem) -> Unit,
    onMove: () -> Unit,
    onHoldStart: () -> Unit,
    onHoldDrag: (Offset) -> Unit,
    onHoldMenu: () -> Unit,
    onHoldEnd: (moved: Boolean, menuShown: Boolean) -> Unit,
    onOpenFolder: (Long) -> Unit = {},
    homePageShown: Int = -1,
) {
    val density = LocalDensity.current
    val offset = with(density) { IntOffset((cell * pl.col).roundToPx(), (cell * pl.row).roundToPx()) }
    // Rows nearer the bottom appear first when the home screen comes back.
    val delay = if (rows <= 1) 0f else (rows - 1 - pl.row % rows).coerceIn(0, rows - 1).toFloat() / rows * 0.25f
    val gap = 6.dp
    val item = pl.item
    var menu by remember { mutableStateOf(false) }
    CoversHome(menu)
    // The gesture outlives recompositions, so it always reads the newest callbacks through these.
    val holdStart by rememberUpdatedState(onHoldStart)
    val holdDrag by rememberUpdatedState(onHoldDrag)
    val holdMenu by rememberUpdatedState(onHoldMenu)
    val holdEnd by rememberUpdatedState(onHoldEnd)
    // When its cell changes and it isn't the one being dragged, it glides from where it was.
    val restAnim by animateOffsetAsState(rest, if (glide) spring(0.82f, Spring.StiffnessMediumLow) else snap(), label = "rest")
    val liftK by animateFloatAsState(if (lifted) 1f else 0f, spring(0.55f, Spring.StiffnessMedium), label = "lift")
    val doomK by animateFloatAsState(if (doomed) 1f else 0f, tween(180, easing = FastOutSlowInEasing), label = "doom")
    val popIn = remember { Animatable(if (pop) 0f else 1f) }
    LaunchedEffect(Unit) { if (popIn.value < 1f) popIn.animateTo(1f, spring(0.62f, Spring.StiffnessMediumLow)) }
    Box(
        Modifier
            .offset { origin?.invoke() ?: offset }
            .size(cell * pl.w, height ?: (cell * pl.h))
            // Read before the item moves with the finger, so drag distances are measured on the screen, not on the item.
            // Stays on while another item is picked up, so holding this one switches to it straight away.
            .holdToMove(
                enabled = true,
                onPickUp = { holdStart() },
                onDrag = { holdDrag(it) },
                onMenu = { menu = true; holdMenu() },
                onMenuClose = { menu = false },
                onRelease = { holdEnd(it, menu) },
            )
            // Animated values are read only here, at draw time, so the screen never rebuilds per frame.
            .graphicsLayer {
                val local = ((enter() - delay) / (1f - delay)).coerceIn(0f, 1f)
                val t = translate()
                val g = if (glide) restAnim - rest else Offset.Zero
                val f = fade()
                val pi = popIn.value
                alpha = if (hidden()) 0f else (local * f * (1f - 0.3f * doomK) * pi.coerceIn(0f, 1f)).coerceIn(0f, 1f)
                val s = (0.9f + 0.1f * local) * (1f + 0.06f * liftK) * (1f - 0.12f * doomK) * (0.4f + 0.6f * f) * (0.7f + 0.3f * pi)
                scaleX = s; scaleY = s
                translationX = t.x + g.x
                translationY = t.y + g.y + (1f - local) * 24.dp.toPx()
                shadowElevation = 12.dp.toPx() * liftK.coerceIn(0f, 1f)
            }
            .blockTouches(locked, onUnlockTap)
            .padding(gap),
        contentAlignment = Alignment.Center,
    ) {
        val prefs = vm.prefs
        // In Home screen only, pages other than the home page follow the App drawer name settings.
        val later = prefs.homeOnly && pl.row / rows.coerceAtLeast(1) != (if (homePageShown >= 0) homePageShown else prefs.homePage)
        val ink = if (later) {
            if (prefs.drawerText == com.monodot.launcher.data.BarIcons.WHITE) androidx.compose.ui.graphics.Color.White else androidx.compose.ui.graphics.Color(0xFF111111)
        } else LocalLabelColor.current
        androidx.compose.runtime.CompositionLocalProvider(LocalLabelColor provides ink) {
        if (item.isApp) {
            val app = vm.appsByKey[item.appKey] ?: return@CompositionLocalProvider
            val labels = if (later) prefs.pagedLabels else prefs.homeLabels
            val homeSize = prefs.homeSizeFor(app.key)
            val homeCols = prefs.homeColumns.coerceIn(3, 6)
            val roomBelow = vm.layout.occupantAt(pl.col, pl.row + 1, homeCols, item.id).let { it == null || it.isApp }
            val iconSize = (cell * (if (labels) 0.56f else 0.70f) * prefs.iconScale).coerceAtMost(cell - 8.dp)
            AppTile(
                app = app, iconSize = iconSize, style = prefs.iconStyle, shape = prefs.iconShape,
                showLabel = labels, labelFont = prefs.labelFont, labelSize = homeSize,
                onOpen = { v, r -> vm.launch(app, v, r) },
                // Up to three lines, like the drawer; every tile keeps room for two so icons line up, and a third spills into the gap.
                labelLines = 3,
                labelHeight = homeSize.let { sz ->
                    if (prefs.labelFont == com.monodot.launcher.data.LabelFont.DOTS) ((sz / 9f).coerceIn(1.1f, 2.4f) * 16f).dp else (sz * 2.35f).dp
                },
                // A long name may spill into the space below, unless a widget or folder sits right there: then it fits its own cell.
                modifier = if (roomBelow) Modifier.wrapContentSize(Alignment.TopCenter, unbounded = true) else Modifier,
                // Beside a widget below, the name may still use the space between the two, keeping a small margin.
                labelSpill = if (roomBelow) 0.dp else gap * 2 - 2.dp,
                longPress = false,
                spotKey = app.key,
                menuOpen = menu,
                onMenuDismiss = { menu = false },
            ) { close ->
                MenuItem("Move") { close(); onMove() }
                MenuItem("Rename") { close(); vm.renamingApp = app }
                MenuItem("Text size") { close(); vm.sizingHomeApp = app }
                MenuItem("Change icon") { close(); vm.changingIcon = app }
                MenuItem("App info") { close(); vm.openAppInfo(app) }
                MenuItem(if (prefs.homeOnly) "Hide app" else "Remove from home") { close(); vm.takeOffHome(item.id) }
                if (!app.isSystem) MenuItem("Uninstall", danger = true) { close(); vm.uninstall(app) }
            }
        } else if (item.isFolder) {
            FolderTile(item, pl.w, pl.h, cell, vm, labels = if (later) prefs.pagedLabels else prefs.homeLabels, onOpen = { onOpenFolder(item.id) })
            Box(Modifier.align(Alignment.TopStart)) {
                MonoMenu(menu, { menu = false }) {
                    MenuItem("Move") { menu = false; onMove() }
                    MenuItem("Edit") { menu = false; onEditWidget(item) }
                    MenuItem("Remove", danger = true) { menu = false; vm.removeHomeItem(item.id) }
                }
            }
        } else {
            if (item.widget == WidgetType.ANDROID) {
                AndroidWidget(item, vm, cell * pl.w - gap * 2, cell * pl.h - gap * 2)
            } else {
                BuiltinWidget(
                    item, pl.w, pl.h, vm,
                    onLongPress = null,
                    onOpenOptions = { onEditWidget(item) },
                    onOpenSearch = onOpenSearch,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Box(Modifier.align(Alignment.TopStart)) {
                MonoMenu(menu, { menu = false }) {
                    MenuItem("Move") { menu = false; onMove() }
                    MenuItem("Edit") { menu = false; onEditWidget(item) }
                    MenuItem("Remove", danger = true) { menu = false; vm.removeHomeItem(item.id) }
                }
            }
        }
        }
    }
}

/** An Android app widget placed on the home screen. */
@Composable
private fun AndroidWidget(item: HomeItem, vm: LauncherViewModel, width: Dp, height: Dp) {
    val info = remember(item.appWidgetId) { runCatching { vm.widgetManager.getAppWidgetInfo(item.appWidgetId) }.getOrNull() }
    if (info == null) {
        WidgetFrame(item, item.w, item.h, true, onClick = null, onLongPress = null, modifier = Modifier.fillMaxSize()) {
            Text("Widget unavailable", color = LocalPalette.current.fg3, fontSize = 12.sp)
        }
        return
    }
    AndroidView(
        factory = { ctx ->
            (vm.widgetHost.createView(ctx, item.appWidgetId, info) as View).apply {
                (this as? MonoWidgetView)?.setPadding(0, 0, 0, 0)
            }
        },
        update = { v ->
            (v as? MonoWidgetView)?.onLongPress = null
            @Suppress("DEPRECATION")
            runCatching {
                (v as? MonoWidgetView)?.updateAppWidgetSize(
                    Bundle(), width.value.toInt(), height.value.toInt(), width.value.toInt(), height.value.toInt()
                )
            }
        },
        modifier = Modifier.fillMaxSize(),
    )
}

/** How many rows home has upright, per column count, so sideways can show the same grid. */
private const val UPRIGHT_ROWS_KEY = "upright_rows_"
