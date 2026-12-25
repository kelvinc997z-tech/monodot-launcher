package com.monodot.launcher.ui

import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.boundsInWindow
import android.app.WallpaperManager
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.runtime.derivedStateOf
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlin.math.roundToInt
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import com.monodot.launcher.data.DrawerLayout
import com.monodot.launcher.data.BarIcons
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.LocalOverscrollConfiguration
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.monodot.launcher.LauncherViewModel
import com.monodot.launcher.MainActivity
import com.monodot.launcher.data.HomeItem
import com.monodot.launcher.data.SwipeAction
import com.monodot.launcher.data.TapAction
import com.monodot.launcher.data.WidgetType
import com.monodot.launcher.system.HomeRole
import com.monodot.launcher.system.LockService
import kotlinx.coroutines.withContext
import androidx.compose.ui.graphics.asAndroidBitmap
import com.monodot.launcher.system.StatusBar
import com.monodot.launcher.system.StatusIcons
import com.monodot.launcher.system.startSafely
import com.monodot.launcher.ui.widgets.WidgetOptionsDialog
import com.monodot.launcher.ui.widgets.WidgetPicker
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlin.math.ceil

fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

private data class PendingWidget(val id: Int, val info: AppWidgetProviderInfo)

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun LauncherApp(vm: LauncherViewModel, homePresses: Flow<Boolean>) {
    val p = LocalPalette.current
    val prefs = vm.prefs
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val view = LocalView.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    val drawer = remember { Animatable(0f) }
    var settingsOpen by remember { mutableStateOf(false) }
    var settingsTab by remember { mutableStateOf<SettingsTab?>(null) }
    var moving by remember { mutableStateOf<Long?>(null) }
    var pickerOpen by remember { mutableStateOf(false) }
    var homeKey by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<HomeItem?>(null) }
    var introKey by remember { mutableIntStateOf(0) }
    var searchFocusKey by remember { mutableIntStateOf(0) }
    var isDefault by remember { mutableStateOf(HomeRole.isDefault(context)) }
    var guideOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(!prefs.setupDone) }
    var heightPx by remember { mutableStateOf(2000f) }

    // ---- drawer motion ----
    // velocity is in drawer-fractions per second, so a fling carries straight on into the settle.
    fun openDrawer(focus: Boolean = false, velocity: Float = 0f) {
        moving = null
        if (focus) searchFocusKey++
        scope.launch { drawer.animateTo(1f, spring(dampingRatio = 0.92f, stiffness = 1100f, visibilityThreshold = 0.002f), initialVelocity = velocity) }
    }
    fun closeDrawer(velocity: Float = 0f) {
        scope.launch {
            // Stops as soon as the drawer is out of sight, so the home screen takes touches straight away.
            drawer.animateTo(0f, spring(dampingRatio = 1f, stiffness = 1500f, visibilityThreshold = 0.01f), initialVelocity = velocity)
            drawer.snapTo(0f)
        }
    }
    // An app carried from the drawer: the drawer steps aside so you can drop it on the home screen.
    val appDrag = remember { AppDragState() }
    appDrag.onStart = { closeDrawer() }
    fun dragDrawer(deltaFraction: Float) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            drawer.snapTo((drawer.value + deltaFraction).coerceIn(0f, 1f))
        }
    }
    fun settleDrawer(velocityY: Float) {
        val v = (-velocityY / heightPx).coerceIn(-8f, 8f)
        when {
            velocityY < -700f -> openDrawer(velocity = v)
            velocityY > 700f -> closeDrawer(velocity = v)
            drawer.value > 0.4f -> openDrawer(velocity = v.coerceAtLeast(0f))
            else -> closeDrawer(velocity = v.coerceAtMost(0f))
        }
    }

    // Letting go after pulling the open drawer down: close unless it was clearly pushed back up.
    fun closeOrReopen(velocityY: Float) {
        val v = (-velocityY / heightPx).coerceIn(-8f, 8f)
        when {
            velocityY < -400f -> openDrawer(velocity = v)
            velocityY > 150f || drawer.value < 0.88f -> closeDrawer(velocity = v.coerceAtMost(0f))
            else -> openDrawer(velocity = v.coerceAtLeast(0f))
        }
    }

    fun runSwipe(action: SwipeAction) {
        when (action) {
            SwipeAction.DRAWER -> if (!prefs.homeOnly) openDrawer()
            SwipeAction.SEARCH -> openDrawer(focus = true)
            SwipeAction.NOTIFICATIONS -> StatusBar.expandNotifications(context)
            SwipeAction.QUICK_SETTINGS -> StatusBar.expandQuickSettings(context)
            SwipeAction.NONE -> Unit
        }
    }

    val swipeThreshold = with(density) { 56.dp.toPx() }
    val homeCoords = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
    val wallpaperManager = remember(context) { WallpaperManager.getInstance(context) }
    val pullTrigger = with(density) { 28.dp.toPx() }
    val homeScroll = remember {
        object : NestedScrollConnection {
            var draggingDrawer = false
            var down = 0f
            var up = 0f
            var fired = false
            // Called on every new touch, so nothing left over from an interrupted swipe slows the next one.
            fun reset() { draggingDrawer = false; down = 0f; up = 0f; fired = false }
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                val dy = available.y
                if (fired) return available
                // With Home screen only there is no drawer, so swiping up for it does nothing.
                val upOpensDrawer = (prefs.swipeUp == SwipeAction.DRAWER && !prefs.homeOnly) || prefs.swipeUp == SwipeAction.SEARCH
                // A swipe that is more sideways than up or down opens nothing.
                if (!draggingDrawer && HomeTouch.sideways) return available
                if (dy < 0f && upOpensDrawer) {
                    draggingDrawer = true
                    dragDrawer(-dy / heightPx)
                    return available
                }
                if (dy > 0f && draggingDrawer) {
                    dragDrawer(-dy / heightPx)
                    return available
                }
                if (dy > 0f) down += dy else if (dy < 0f) up -= dy
                // Pulling down acts while the finger is still moving, so the shade opens at once.
                if (down > pullTrigger && prefs.swipeDown != SwipeAction.NONE) {
                    fired = true
                    runSwipe(prefs.swipeDown)
                }
                return available
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                val wasDragging = draggingDrawer
                val wasFired = fired
                val d = down; val u = up
                reset()
                if (wasFired) return available
                if (wasDragging) {
                    if ((prefs.swipeUp == SwipeAction.SEARCH || prefs.homeOnly) && (available.y < -900f || drawer.value > 0.4f)) searchFocusKey++
                    settleDrawer(available.y)
                    return available
                }
                if (HomeTouch.sideways) return Velocity.Zero
                if (d > swipeThreshold || available.y > 1500f) runSwipe(prefs.swipeDown)
                else if (u > swipeThreshold || available.y < -1500f) runSwipe(prefs.swipeUp)
                return Velocity.Zero
            }
        }
    }

    val drawerGrid = rememberLazyGridState()
    val drawerList = rememberLazyListState()
    val drawerScroll = remember {
        object : NestedScrollConnection {
            var dragging = false
            fun listAtTop() = if (prefs.drawerLayout == DrawerLayout.GRID) !drawerGrid.canScrollBackward else !drawerList.canScrollBackward
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // Already at the top of the list: a pull down moves the drawer straight away,
                // before the list or its stretch effect can take any of it.
                if (source == NestedScrollSource.UserInput && available.y > 0f && (dragging || listAtTop())) {
                    dragging = true
                    dragDrawer(-available.y / heightPx)
                    return Offset(0f, available.y)
                }
                if (dragging && source == NestedScrollSource.UserInput && available.y < 0f && drawer.value < 1f) {
                    dragDrawer(-available.y / heightPx)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f) {
                    dragging = true
                    dragDrawer(-available.y / heightPx)
                    return available
                }
                return Offset.Zero
            }
            override suspend fun onPreFling(available: Velocity): Velocity {
                if (dragging) {
                    dragging = false
                    closeOrReopen(available.y)
                    return available
                }
                return Velocity.Zero
            }
        }
    }

    // ---- default home app ----
    var roleAskedAt by remember { mutableLongStateOf(0L) }
    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        isDefault = HomeRole.isDefault(context)
        // Some phones close the dialog straight away; fall back to the settings page.
        if (!isDefault && SystemClock.uptimeMillis() - roleAskedAt < 600) context.startSafely(HomeRole.settingsIntent())
    }
    fun requestDefault() {
        roleAskedAt = SystemClock.uptimeMillis()
        runCatching { roleLauncher.launch(HomeRole.requestIntent(context)) }
            .onFailure { context.startSafely(HomeRole.settingsIntent()) }
    }

    // ---- Android widgets ----
    var pending by remember { mutableStateOf<PendingWidget?>(null) }
    fun finishAddWidget(id: Int, info: AppWidgetProviderInfo) {
        val cellDp = context.resources.configuration.screenWidthDp.toFloat() / prefs.homeColumns
        val dens = context.resources.displayMetrics.density
        var w = ceil(info.minWidth / dens / cellDp).toInt()
        var h = ceil(info.minHeight / dens / cellDp).toInt()
        if (Build.VERSION.SDK_INT >= 31) {
            if (info.targetCellWidth > 0) w = info.targetCellWidth
            if (info.targetCellHeight > 0) h = info.targetCellHeight
        }
        if (!vm.layout.addWidget(WidgetType.ANDROID, w.coerceIn(1, prefs.homeColumns), h.coerceIn(1, 4), appWidgetId = id, cols = prefs.homeColumns)) {
            runCatching { vm.widgetHost.deleteAppWidgetId(id) }
            android.widget.Toast.makeText(context, tr("No room for this widget on the home page"), android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    fun configureOrAdd(id: Int, info: AppWidgetProviderInfo) {
        val act = activity as? MainActivity
        if (info.configure != null && act != null) {
            act.onWidgetConfigured = { code ->
                if (code == Activity.RESULT_OK) finishAddWidget(id, info) else runCatching { vm.widgetHost.deleteAppWidgetId(id) }
            }
            runCatching {
                vm.widgetHost.startAppWidgetConfigureActivityForResult(act, id, 0, MainActivity.REQUEST_CONFIGURE, null)
            }.onFailure {
                act.onWidgetConfigured = null
                finishAddWidget(id, info)
            }
        } else {
            finishAddWidget(id, info)
        }
    }
    val bindLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val pw = pending
        pending = null
        if (pw != null) {
            if (res.resultCode == Activity.RESULT_OK) configureOrAdd(pw.id, pw.info)
            else runCatching { vm.widgetHost.deleteAppWidgetId(pw.id) }
        }
    }
    fun addAndroidWidget(info: AppWidgetProviderInfo) {
        val id = vm.widgetHost.allocateAppWidgetId()
        val bound = runCatching { vm.widgetManager.bindAppWidgetIdIfAllowed(id, info.profile, info.provider, null) }.getOrDefault(false)
        if (bound) configureOrAdd(id, info)
        else {
            pending = PendingWidget(id, info)
            val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile)
            runCatching { bindLauncher.launch(intent) }.onFailure {
                pending = null
                runCatching { vm.widgetHost.deleteAppWidgetId(id) }
            }
        }
    }

    // ---- lifecycle ----
    val iconsToHide = run {
        val types = vm.layout.items.mapNotNull { it.widget }.toSet()
        buildSet {
            if (WidgetType.DIGITAL_CLOCK in types || WidgetType.ANALOG_CLOCK in types) add("clock")
            if (WidgetType.BATTERY in types) add("battery")
        }
    }
    // Icons hide only while the home screen itself shows: never over the drawer, settings or a picker.
    var homeShowing by remember { mutableStateOf(true) }
    fun applyStatusIcons() {
        if (prefs.hideMatchingStatusIcons && iconsToHide.isNotEmpty() && homeShowing) StatusIcons.hide(context, prefs, iconsToHide)
        else StatusIcons.restore(context, prefs)
    }
    LaunchedEffect(iconsToHide, prefs.hideMatchingStatusIcons) {
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) applyStatusIcons()
    }
    // Android's status bar can leave a gap where a cleared notification was while the clock is hidden.
    // Showing and hiding the icons again makes it lay the row out afresh, the same as a trip to the drawer does.
    // A quick blink of the clock leaves the row half moved, so the clock stays up for a proper moment,
    // the same way it does while the drawer is open, which always lays the row out right.
    val iconView = androidx.compose.ui.platform.LocalView.current
    LaunchedEffect(prefs.refreshMode) {
        com.monodot.launcher.system.RefreshRate.mode = prefs.refreshMode
        (context as? android.app.Activity)?.let { a ->
            com.monodot.launcher.system.RefreshRate.apply(a)
            com.monodot.launcher.system.RefreshRate.touched(a)
        }
    }
    // A fast fling in the drawer keeps going after the finger lifts, so the high rate stays on until it stops.
    val drawerScrolling = drawerGrid.isScrollInProgress || drawerList.isScrollInProgress
    LaunchedEffect(drawerScrolling) {
        val a = context as? android.app.Activity ?: return@LaunchedEffect
        var n = 0
        while (drawerScrolling) {
            // A touch while the list moves only stops it; it doesn't open the app under the finger.
            TapGuard.hold()
            if (n++ % 5 == 0) com.monodot.launcher.system.RefreshRate.touched(a)
            kotlinx.coroutines.delay(100)
        }
    }
    var focusBack by remember { mutableIntStateOf(0) }
    var focusLost by remember { mutableIntStateOf(0) }
    // True while the clock is back on for a redraw and waits to be hidden again.
    var clockBack by remember { androidx.compose.runtime.mutableStateOf(false) }
    val latestIcons by androidx.compose.runtime.rememberUpdatedState(iconsToHide)
    DisposableEffect(iconView) {
        val l = android.view.ViewTreeObserver.OnWindowFocusChangeListener { has ->
            if (has && clockBack && homeShowing && prefs.hideMatchingStatusIcons && latestIcons.isNotEmpty()) {
                // Hide again the moment the shade hands the screen back, without waiting for the next frame.
                clockBack = false
                val hide = latestIcons
                StatusIcons.post { StatusIcons.hide(context, prefs, hide) }
            }
            if (has) focusBack++ else focusLost++
        }
        iconView.viewTreeObserver.addOnWindowFocusChangeListener(l)
        onDispose { runCatching { iconView.viewTreeObserver.removeOnWindowFocusChangeListener(l) } }
    }
    fun gapFixApplies() = homeShowing && prefs.hideMatchingStatusIcons && iconsToHide.isNotEmpty() &&
        lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
    suspend fun showClockForRedraw() {
        clockBack = true
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            // Only the clock comes back, so the battery and anything else stays hidden the whole time.
            if ("clock" in iconsToHide && iconsToHide.size > 1) StatusIcons.hide(context, prefs, iconsToHide - "clock")
            else StatusIcons.restore(context, prefs)
        }
    }
    suspend fun hideAfterRedraw() {
        clockBack = false
        if (gapFixApplies()) kotlinx.coroutines.withContext(StatusIcons.worker) { applyStatusIcons() }
    }
    val notifGone = com.monodot.launcher.system.NotifWatch.removed.intValue
    LaunchedEffect(notifGone) {
        if (notifGone == 0 || !gapFixApplies()) return@LaunchedEffect
        if (!iconView.hasWindowFocus()) {
            // Cleared from the shade: the row only lays itself out right if the icons are showing as the
            // shade closes, so they come back behind it now and hide the moment it hands the screen back.
            // A trip to the shade that clears nothing leaves them hidden the whole time.
            clockBack = true
            kotlinx.coroutines.withContext(StatusIcons.worker) { StatusIcons.restore(context, prefs) }
            return@LaunchedEffect
        }
        showClockForRedraw()
        kotlinx.coroutines.delay(450)
        if (iconView.hasWindowFocus()) hideAfterRedraw()
    }
    // The notification shade works the same way as the drawer: every icon comes back the moment it opens,
    // and they hide again as it closes, which is what lays the row out right after the drawer.
    LaunchedEffect(focusLost) {
        if (focusLost == 0 || !gapFixApplies()) return@LaunchedEffect
        // The row only lays itself out right if the icons are showing as the shade closes (2.9.8 kept them
        // hidden and left the gap), so they come back now and hide the moment the shade hands the screen back.
        clockBack = true
        kotlinx.coroutines.withContext(StatusIcons.worker) { StatusIcons.restore(context, prefs) }
    }
    LaunchedEffect(focusBack) {
        if (focusBack == 0 || !clockBack) return@LaunchedEffect
        hideAfterRedraw()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        LaunchCover.clear()
        // With the drawer still open, accessibility stays off until it closes.
        // When it's only turned on as needed, it stays off on home too, so the next app opens straight away.
        if (com.monodot.launcher.system.AccessPause.onDemand(context, prefs)) {
            scope.launch(kotlinx.coroutines.Dispatchers.IO) { com.monodot.launcher.system.AccessPause.pause(context, prefs) }
        } else if (drawer.value <= 0.005f) com.monodot.launcher.system.AccessPause.resume(context, prefs)
        BlurState.paused = false
        isDefault = HomeRole.isDefault(context)
        applyStatusIcons()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        StatusIcons.restore(context, prefs)
        // Apps opened from recents or a notification skip launch(), so accessibility goes off here too.
        com.monodot.launcher.system.AccessPause.pause(context, prefs)
        BlurState.beforeLaunch()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        runCatching { vm.widgetHost.startListening() }
        introKey++
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        LaunchCover.clear()
        runCatching { vm.widgetHost.stopListening() }
        scope.launch { drawer.snapTo(0f) }
        editing = null
        moving = null
        pickerOpen = false
    }

    LaunchedEffect(Unit) { com.monodot.launcher.DrawerRequests.flow.collect { openDrawer() } }
    LaunchedEffect(homePresses) {
        homePresses.collect { wasAway ->
            // Back to the home page: at once when coming back from an app, with a glide when already home.
            homeKey = if (wasAway) -(kotlin.math.abs(homeKey) + 1) else kotlin.math.abs(homeKey) + 1
            editing = null
            moving = null
            pickerOpen = false
            settingsOpen = false
            if (drawer.value > 0f) closeDrawer()
        }
    }

    BackHandler(enabled = true) {
        when {
            editing != null -> editing = null
            moving != null -> moving = null
            pickerOpen -> pickerOpen = false
            settingsOpen && settingsTab != null -> settingsTab = if (settingsTab == SettingsTab.HIDDEN) SettingsTab.DRAWER else null
            settingsOpen -> settingsOpen = false
            drawer.value > 0f -> closeDrawer()
        }
    }

    val showOnboarding = guideOpen

    // The blur follows the real wallpaper once Android allows it, so ask once, by itself, the first time it's needed.
    val askWallpaperAccess = rememberWallpaperAccessRequest()
    var accessPrompt by remember { mutableStateOf(false) }
    var screenPrompt by remember { mutableStateOf(false) }

    // ---- status bar ----
    val drawerShown by remember { derivedStateOf { drawer.value > 0.005f } }
    LaunchedEffect(drawerShown, prefs.menuBlur) {
        if (drawerShown && prefs.menuBlur && prefs.showWallpaper && !prefs.blurAccessAsked && !WallpaperAccess.granted(context) && BlurState.liveWallpaperApp(context) == null) {
            kotlinx.coroutines.delay(450)
            if (!BlurState.exact) { prefs.blurAccessAsked = true; accessPrompt = true }
        }
        if (drawerShown && prefs.menuBlur && prefs.showWallpaper && !prefs.blurScreenAsked && Build.VERSION.SDK_INT >= 30 && !LockService.isEnabled && !com.monodot.launcher.system.AccessPause.paused && BlurState.liveWallpaperApp(context) != null) {
            kotlinx.coroutines.delay(450)
            if (!BlurState.exact) { prefs.blurScreenAsked = true; screenPrompt = true }
        }
    }
    // Build the drawer once, shortly after start, and keep it, so opening it never has to lay out every icon first.
    var drawerReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(400); drawerReady = true }
    remember { com.monodot.launcher.system.AccessPause.sync(prefs) }
    // Touching an app icon on home switches accessibility off straight away, ahead of the tap.
    // If no app opens, it comes back on shortly after.
    var pressTick by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) {
        com.monodot.launcher.system.AccessPause.pressHook = { pressTick++ }
        onDispose { com.monodot.launcher.system.AccessPause.pressHook = null }
    }
    LaunchedEffect(pressTick) {
        if (pressTick == 0) return@LaunchedEffect
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.monodot.launcher.system.AccessPause.pause(context, prefs) }
        kotlinx.coroutines.delay(1500)
        if (!com.monodot.launcher.system.AccessPause.onDemand(context, prefs) &&
            lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && !drawerShown && !BlurState.paused && !LaunchCover.showing) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.monodot.launcher.system.AccessPause.resume(context, prefs) }
        }
    }
    // Accessibility goes off the moment the drawer opens, so an app opened from it starts with no wait.
    LaunchedEffect(drawerShown) {
        if (drawerShown) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.monodot.launcher.system.AccessPause.pause(context, prefs) }
        } else {
            // Back on only once the drawer has closed onto home, not while an app is opening from it.
            kotlinx.coroutines.delay(350)
            if (!com.monodot.launcher.system.AccessPause.onDemand(context, prefs) &&
                lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && !BlurState.paused) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.monodot.launcher.system.AccessPause.resume(context, prefs) }
            }
        }
    }
    // Icons come back as soon as the drawer starts to open, and hide again early on its way down,
    // not only once it has fully closed.
    // While the drawer slides, a touch is part of the swipe, never a tap on an app.
    val drawerMoving = drawer.isRunning
    LaunchedEffect(drawerMoving) {
        while (drawerMoving) {
            TapGuard.hold()
            kotlinx.coroutines.delay(100)
        }
    }
    val drawerForIcons by remember {
        derivedStateOf { if (drawer.isRunning && drawer.targetValue == 0f) drawer.value > 0.4f else drawer.value > 0.005f }
    }
    LaunchedEffect(drawerForIcons, settingsOpen, pickerOpen) {
        val home = !drawerForIcons && !settingsOpen && !pickerOpen
        if (home == homeShowing) return@LaunchedEffect
        homeShowing = home
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            kotlinx.coroutines.withContext(StatusIcons.worker) { applyStatusIcons() }
        }
    }
    val hideBar = prefs.hideStatusBarOnHome && !drawerShown && !settingsOpen && !pickerOpen && !showOnboarding
    // Your pick for the status bar's colour on home and in the drawer; Monodot's own settings keep the theme's.
    val darkIcons = when {
        settingsOpen || pickerOpen || showOnboarding -> !p.isDark
        else -> prefs.barIcons == BarIcons.BLACK
    }
    LaunchedEffect(hideBar, darkIcons) {
        val window = activity?.window ?: return@LaunchedEffect
        val c = WindowCompat.getInsetsController(window, view)
        c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (hideBar) c.hide(WindowInsetsCompat.Type.statusBars()) else c.show(WindowInsetsCompat.Type.statusBars())
        c.isAppearanceLightStatusBars = darkIcons
        c.isAppearanceLightNavigationBars = darkIcons
    }

    // ---- screen ----
    BoxWithConstraints(Modifier.fillMaxSize()) {
        heightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val scrim = when {
            !prefs.showWallpaper -> p.bg
            p.isDark -> Color.Black.copy(alpha = prefs.wallpaperDim)
            else -> Color.White.copy(alpha = prefs.wallpaperDim)
        }
        // Blur is its own setting: it shows at any transparency, with the drawer tint kept light over it.
        val blurOn = prefs.menuBlur
        val blurPx = with(density) { (8 + 34 * prefs.blurStrength).dp.toPx() }
        // A blurred copy of the wallpaper fades in over the real one as the drawer opens.
        val blurredWall = rememberBlurredWallpaper(
            prefs, prefs.blurStrength, enabled = blurOn && prefs.showWallpaper && drawerReady,
            tintA = p.bg.toArgb(), tintB = (if (p.isDark) p.card else p.cardHigh).toArgb(),
        )
        // When our copy can't show the real picture (say, another app's live wallpaper), the phone's own blur
        // blurs whatever is behind the window instead, where the phone allows it.
        var systemBlur by remember { mutableStateOf(BlurState.systemBlur(context)) }
        if (Build.VERSION.SDK_INT >= 31) {
            DisposableEffect(Unit) {
                val wm = context.getSystemService(android.view.WindowManager::class.java)
                val l = java.util.function.Consumer<Boolean> { systemBlur = it }
                runCatching { wm.addCrossWindowBlurEnabledListener(context.mainExecutor, l) }
                onDispose { runCatching { wm.removeCrossWindowBlurEnabledListener(l) } }
            }
        }
        // Ask for the phone's blur whenever Monodot can't read the wallpaper itself, even if the phone says it's off:
        // some phones still blur, and the ones that don't simply show the wallpaper as it is.
        // Where Monodot can't read the wallpaper, it blurs a picture of its own home screen instead, taken while
        // the home screen sits still, so the drawer opens onto a blur that's already made.
        val wantScreen = blurOn && prefs.showWallpaper && !BlurState.exact && Build.VERSION.SDK_INT >= 30 &&
            (LockService.canCapture || com.monodot.launcher.system.AccessPause.paused)
        // The last blur is kept on the phone, so the drawer is blurred straight away after Monodot restarts.
        var screenBlur by remember { mutableStateOf(ScreenBlurStore.load(context)) }
        val atHome by remember { derivedStateOf { drawer.value < 0.001f } }
        val resumed = remember { mutableIntStateOf(0) }
        val life = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
        DisposableEffect(life) {
            val obs = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) resumed.intValue++ }
            life.addObserver(obs)
            onDispose { life.removeObserver(obs) }
        }
        // Only a calm home screen is worth a picture: nothing open on top, no finger down, no app opening.
        val homeCalm = !settingsOpen && !pickerOpen && editing == null && moving == null && pending == null &&
            !showOnboarding && !accessPrompt && !screenPrompt && BlurState.overlays == 0
        DisposableEffect(view) {
            val l = android.view.ViewTreeObserver.OnWindowFocusChangeListener { BlurState.focusAt = android.os.SystemClock.uptimeMillis() }
            view.viewTreeObserver.addOnWindowFocusChangeListener(l)
            onDispose { runCatching { view.viewTreeObserver.removeOnWindowFocusChangeListener(l) } }
        }
        fun calmNow(): Boolean {
            val now = android.os.SystemClock.uptimeMillis()
            return drawer.value < 0.001f && view.hasWindowFocus() && !BlurState.touching &&
                now - BlurState.touchedAt > 450 && now - BlurState.focusAt > 450 &&
                life.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
        }
        // Material You also reads its colours from this picture.
        val wantColours = prefs.materialYou && Build.VERSION.SDK_INT >= 30 &&
            (LockService.canCapture || com.monodot.launcher.system.AccessPause.paused)
        // What the picture was taken for. Closing the drawer or the notification shade changes nothing on home,
        // so the picture from before still fits and accessibility isn't switched on again for a new one.
        val shotKey = listOf(resumed.intValue, prefs.blurStrength, vm.layout.items.size, wantScreen, wantColours)
        var shotFor by remember { mutableStateOf<List<Any>?>(null) }
        LaunchedEffect(wantScreen, wantColours, atHome, resumed.intValue, prefs.blurStrength, homeCalm) {
            if (!(wantScreen || wantColours) || !atHome || !homeCalm) return@LaunchedEffect
            // Turned on only as needed: switch it on just for one picture each time you come home, then off again.
            val oneShot = com.monodot.launcher.system.AccessPause.onDemand(context, prefs)
            if (oneShot && screenBlur != null && shotFor == shotKey) return@LaunchedEffect
            kotlinx.coroutines.delay(450)
            var fresh = false
            while (true) {
                if (oneShot && calmNow()) {
                    val ready = withContext(kotlinx.coroutines.Dispatchers.IO) { com.monodot.launcher.system.AccessPause.bringBack(context, prefs) }
                    if (!ready) break
                    kotlinx.coroutines.delay(120)
                    // A finger went down meanwhile: off again at once so the swipe isn't held up.
                    if (!calmNow()) {
                        withContext(kotlinx.coroutines.Dispatchers.IO) { com.monodot.launcher.system.AccessPause.pause(context, prefs) }
                        kotlinx.coroutines.delay(400)
                        continue
                    }
                }
                if (calmNow()) {
                    val shot = kotlinx.coroutines.suspendCancellableCoroutine<android.graphics.Bitmap?> { c ->
                        LockService.capture { b -> if (c.isActive) c.resumeWith(Result.success(b)) else b?.recycle() }
                    }
                    // Keep it only if the home screen stayed calm while it was taken.
                    if (shot != null && calmNow()) {
                        val strength = prefs.blurStrength
                        val made = withContext(kotlinx.coroutines.Dispatchers.Default) {
                            runCatching { blurScreenPicture(shot, strength) }.getOrNull().also { shot.recycle() }
                        }
                        if (made != null) {
                            if (wantColours) runCatching { YouColors.offer(context, made.asAndroidBitmap()) }
                            screenBlur = made
                            if (!fresh) withContext(kotlinx.coroutines.Dispatchers.IO) { ScreenBlurStore.save(context, made) }
                            fresh = true
                            shotFor = shotKey
                        }
                    } else shot?.recycle()
                }
                if (oneShot) {
                    // Off again straight after, unless an app is already opening (that pauses it anyway).
                    withContext(kotlinx.coroutines.Dispatchers.IO) { com.monodot.launcher.system.AccessPause.pause(context, prefs) }
                    if (fresh) break
                }
                // Until there's a fresh picture, try again soon; after that, refresh now and then.
                kotlinx.coroutines.delay(if (fresh) 3000 else 400)
            }
        }
        val haveScreen = wantScreen && screenBlur != null
        SideEffect { if (haveScreen) BlurState.source = BlurSource.SCREEN }
        val useSystemBlur = blurOn && !BlurState.paused && prefs.showWallpaper && !BlurState.exact && !haveScreen && Build.VERSION.SDK_INT >= 31
        SideEffect { BlurState.usingSystemBlur = useSystemBlur }
        LaunchedEffect(useSystemBlur, blurPx) {
            val window = activity?.window ?: return@LaunchedEffect
            if (Build.VERSION.SDK_INT < 31) return@LaunchedEffect
            val clear = {
                runCatching { window.setBackgroundBlurRadius(0) }
                runCatching {
                    if (window.attributes.flags and android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND != 0) {
                        window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                    }
                }
            }
            if (!useSystemBlur) { BlurState.dropWindowBlur = null; clear(); return@LaunchedEffect }
            BlurState.dropWindowBlur = { if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) clear() else window.decorView.post { clear() } }
            var last = -1
            var lastBehind = -1
            snapshotFlow { drawer.value }.collect { d ->
                val f = d.coerceIn(0f, 1f)
                val r = (blurPx * f).roundToInt()
                if (r != last) { last = r; runCatching { window.setBackgroundBlurRadius(r) } }
                // The older blur-behind request too, in a few steps so the window isn't laid out every frame.
                val step = (f * 4).roundToInt()
                if (step != lastBehind) {
                    lastBehind = step
                    runCatching {
                        if (step == 0) window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                        else {
                            val a = window.attributes
                            a.flags = a.flags or android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND
                            a.blurBehindRadius = (blurPx * step / 4f).roundToInt()
                            window.attributes = a
                        }
                    }
                }
            }
        }
        val shownBlur = if (haveScreen) screenBlur else blurredWall
        if (blurOn && !BlurState.paused && prefs.showWallpaper && shownBlur != null && !useSystemBlur) {
            Image(
                shownBlur, null,
                Modifier.fillMaxSize().graphicsLayer { alpha = drawer.value },
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.Low,
            )
        }
        Box(Modifier.fillMaxSize().background(scrim))
        // No stretch effect on home: a leftover stretch would soak up the start of the next swipe.
        CompositionLocalProvider(LocalOverscrollConfiguration provides null) {
        val homeInk = when (prefs.homeText) {
            com.monodot.launcher.data.BarIcons.WHITE -> androidx.compose.ui.graphics.Color.White
            com.monodot.launcher.data.BarIcons.BLACK -> androidx.compose.ui.graphics.Color(0xFF111111)
        }
        androidx.compose.runtime.CompositionLocalProvider(LocalLabelColor provides homeInk) {
        HomeScreen(
            appDrag = appDrag,
            homeKey = homeKey,
            vm = vm,
            introKey = introKey,
            nestedScroll = homeScroll,
            movingId = moving,
            onMovingChange = { moving = it },
            onOpenSearch = { openDrawer(focus = true) },
            onAddWidget = { pickerOpen = true },
            onOpenSettings = { settingsTab = null; settingsOpen = true },
            onOpenWallpapers = { settingsTab = SettingsTab.WALLPAPER; settingsOpen = true },
            onDoubleTap = {
                when (prefs.doubleTap) {
                    TapAction.LOCK -> {
                        if (LockService.isConnected || !com.monodot.launcher.system.AccessPause.paused) LockService.lock(context)
                        else scope.launch {
                            // Accessibility is resting: switch it on for the lock, which turns the screen off.
                            val ready = withContext(kotlinx.coroutines.Dispatchers.IO) { com.monodot.launcher.system.AccessPause.bringBack(context, prefs) }
                            if (ready) LockService.lock(context)
                            else android.widget.Toast.makeText(context, tr("Couldn't lock just now, try again"), android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                    TapAction.SETTINGS -> { settingsTab = null; settingsOpen = true }
                    TapAction.DRAWER -> openDrawer(focus = prefs.homeOnly)
                    TapAction.NONE -> Unit
                }
            },
            onEditWidget = { editing = it },
            modifier = Modifier
                .onPlaced { homeCoords[0] = it }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        homeScroll.reset()
                        BlurState.touching = true
                        BlurState.touchedAt = android.os.SystemClock.uptimeMillis()
                        // Tell the wallpaper where your finger is, so Monodot's wallpapers can answer it.
                        fun send(cmd: String, pos: androidx.compose.ui.geometry.Offset) {
                            val c = homeCoords[0]
                            val token = view.windowToken
                            if (c != null && c.isAttached && token != null) {
                                val at = c.localToWindow(pos)
                                runCatching { wallpaperManager.sendWallpaperCommand(token, cmd, at.x.toInt(), at.y.toInt(), 0, null) }
                            }
                        }
                        send(WallpaperManager.COMMAND_TAP, down.position)
                        send(com.monodot.launcher.system.LiveDots.CMD_DOWN, down.position)
                        var lifted = false
                        var lastPos = down.position
                        try {
                            var last = 0L
                            while (true) {
                                val ev = awaitPointerEvent(PointerEventPass.Initial)
                                val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                lastPos = ch.position
                                if (!ch.pressed) { send(com.monodot.launcher.system.LiveDots.CMD_UP, ch.position); lifted = true; break }
                                val now = android.os.SystemClock.uptimeMillis()
                                if (now - last >= 12) { last = now; send(com.monodot.launcher.system.LiveDots.CMD_MOVE, ch.position) }
                            }
                        } finally {
                            if (!lifted) send(com.monodot.launcher.system.LiveDots.CMD_UP, lastPos)
                            BlurState.touching = false
                            BlurState.touchedAt = android.os.SystemClock.uptimeMillis()
                        }
                    }
                }
                .graphicsLayer {
                    val cover = drawer.value
                    // Blur grows with the drawer, on the GPU, without rebuilding the screen.
                    renderEffect = if (blurOn && cover > 0.02f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) BlurEffect(blurPx * cover, blurPx * cover, TileMode.Decal) else null
                    // With blur, the home screen stays faintly behind the drawer as frosted glass.
                    // Without it, it fades out fully so only the wallpaper shows through.
                    alpha = 1f - cover * (if (blurOn) 0.8f else 1f)
                    val s = 1f - 0.06f * cover
                    scaleX = s; scaleY = s
                },
        )
        }
        }

        if (drawerReady || drawerShown) {
            val drawerInk = when (prefs.drawerText) {
                com.monodot.launcher.data.BarIcons.WHITE -> androidx.compose.ui.graphics.Color.White
                com.monodot.launcher.data.BarIcons.BLACK -> androidx.compose.ui.graphics.Color(0xFF111111)
            }
            androidx.compose.runtime.CompositionLocalProvider(LocalLabelColor provides drawerInk) {
            AppDrawer(
                vm = vm,
                open = drawerShown,
                focusKey = searchFocusKey,
                nestedScroll = drawerScroll,
                onHeaderDrag = { dragDrawer(-it / heightPx) },
                onHeaderDragStop = { closeOrReopen(it) },
                gridState = drawerGrid,
                listState = drawerList,
                onFixBlur = { askWallpaperAccess() },
                appDrag = appDrag,
                // The drawer closes once the app is fully over it (ON_STOP), so home never flashes in between.
                onLaunched = { if (!LaunchCover.showing) scope.launch { kotlinx.coroutines.delay(250); drawer.snapTo(0f) } },
                modifier = Modifier
                    // While closed it stays built but parked off screen, so it costs nothing and takes no touches.
                    .offset { IntOffset(0, if (drawerShown) 0 else 1_000_000) }
                    .graphicsLayer {
                        val d = drawer.value
                        translationY = (1f - d) * heightPx * 0.4f
                        alpha = (d * 1.8f).coerceAtMost(1f)
                    },
            )
            }
        }

        // The app you're carrying from the drawer, under your finger.
        // It lifts from under your finger as you pull it out, and after you let go it glides into its new spot.
        (if (appDrag.homeDraws && appDrag.fromFolder != null) appDrag.settling else (appDrag.app ?: appDrag.settling))?.let { carried ->
            val iconDp = (56 * prefs.iconScale).dp
            val half = with(androidx.compose.ui.platform.LocalDensity.current) { iconDp.toPx() / 2f }
            val lift = remember(carried) { androidx.compose.animation.core.Animatable(0f) }
            val settle = remember(carried) { androidx.compose.animation.core.Animatable(0f) }
            LaunchedEffect(carried) { lift.animateTo(1f, androidx.compose.animation.core.spring(0.7f, androidx.compose.animation.core.Spring.StiffnessMediumLow)) }
            val landing = appDrag.settling == carried && appDrag.app == null
            LaunchedEffect(carried, landing) {
                if (!landing) return@LaunchedEffect
                // Give the new icon a moment to take its place, then glide into it.
                repeat(2) { androidx.compose.runtime.withFrameNanos { } }
                settle.animateTo(1f, androidx.compose.animation.core.tween(320, easing = androidx.compose.animation.core.FastOutSlowInEasing))
                appDrag.settleDone()
            }
            Box(
                Modifier.graphicsLayer {
                    val l = lift.value
                    val k = settle.value
                    val from = if (appDrag.app != null) appDrag.pos else appDrag.settleFrom
                    val held = from
                    val spot = if (landing) IconSpots.map[carried.key]?.takeIf { it.isAttached }?.boundsInWindow() else null
                    val heldScale = 1f + 0.12f * l
                    val center = if (spot != null) androidx.compose.ui.geometry.lerp(held, spot.center, k) else held
                    val endScale = spot?.let { it.width / (half * 2f) } ?: heldScale
                    val sc = heldScale + (endScale - heldScale) * k
                    translationX = center.x - half
                    translationY = center.y - half
                    scaleX = sc; scaleY = sc
                    alpha = if (landing && spot == null) 0.95f * (1f - k) else 0.95f + 0.05f * k
                },
            ) { AppIcon(carried, prefs.iconStyle, prefs.iconShape, iconDp) }
        }

        if (screenPrompt) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { screenPrompt = false },
                containerColor = p.card,
                title = { Text("Blur your wallpaper", color = p.fg) },
                text = { Text("Your phone keeps this wallpaper hidden from launchers. Turn on Monodot in Accessibility and the drawer blurs your home screen instead, on its own from then on. It's the same switch as double tap to lock.", color = p.fg2) },
                confirmButton = { PillButton("Turn on") { screenPrompt = false; context.startSafely(android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)) } },
                dismissButton = { PillButton("Not now", primary = false) { screenPrompt = false } },
            )
        }
        if (accessPrompt) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { accessPrompt = false },
                containerColor = p.card,
                title = { Text("Blur your own wallpaper", color = p.fg) },
                text = {
                    Text(
                        "Android only shows the wallpaper picture to apps you allow. Switch Monodot on in the next screen, and the blur will follow every wallpaper you set.",
                        color = p.fg2,
                    )
                },
                confirmButton = { PillButton("Allow") { accessPrompt = false; askWallpaperAccess() } },
                dismissButton = { PillButton("Not now", primary = false) { accessPrompt = false } },
            )
        }

        AnimatedVisibility(
            settingsOpen,
            enter = slideInVertically(tween(220, easing = FastOutSlowInEasing)) { it / 12 } + fadeIn(tween(160)),
            exit = slideOutVertically(tween(160)) { it / 12 } + fadeOut(tween(140)),
        ) {
            SettingsScreen(
                vm = vm,
                tab = settingsTab,
                onTabChange = { settingsTab = it },
                onClose = { settingsOpen = false },
                onAddWidget = { pickerOpen = true },
                onRequestDefault = { requestDefault() },
                onOpenGuide = { settingsOpen = false; guideOpen = true },
            )
        }

        AnimatedVisibility(
            pickerOpen,
            enter = slideInVertically(tween(240, easing = FastOutSlowInEasing)) { it / 8 } + fadeIn(tween(160)),
            exit = slideOutVertically(tween(160)) { it / 8 } + fadeOut(tween(140)),
        ) {
            WidgetPicker(
                vm = vm,
                onPickBuiltin = { type ->
                    val (w, h) = type.sizes.first()
                    if (!vm.layout.addWidget(type, w, h, cols = prefs.homeColumns)) {
                        android.widget.Toast.makeText(context, tr("No room for this widget on the home page"), android.widget.Toast.LENGTH_SHORT).show()
                        return@WidgetPicker
                    }
                    pickerOpen = false
                    settingsOpen = false
                    val added = vm.layout.items.lastOrNull()
                    if ((type == WidgetType.WEATHER && prefs.weatherCity.isBlank()) || type == WidgetType.PIXEL) editing = added
                    else moving = added?.id
                },
                onPickAndroid = { info ->
                    pickerOpen = false
                    settingsOpen = false
                    addAndroidWidget(info)
                },
                onClose = { pickerOpen = false },
            )
        }

        LaunchCoverLayer()

        AnimatedVisibility(
            showOnboarding && vm.loaded,
            enter = fadeIn(tween(300)),
            exit = fadeOut(tween(420)) + androidx.compose.animation.scaleOut(tween(420, easing = FastOutSlowInEasing), targetScale = 1.06f),
        ) {
            SetupGuide(
                vm = vm,
                isDefault = isDefault,
                onSetDefault = { requestDefault() },
                onFinish = {
                    prefs.setupDone = true
                    prefs.onboardingDone = true
                    guideOpen = false
                    introKey++
                },
            )
        }

        editing?.let { item ->
            if (item.isFolder) FolderOptionsDialog(item, vm, onMove = { moving = item.id; editing = null }) { editing = null }
            else WidgetOptionsDialog(item, vm, onMove = { moving = item.id; editing = null }) { editing = null }
        }

        vm.changingIcon?.let { app -> ChangeIconDialog(vm, app) { vm.changingIcon = null } }
    vm.renamingApp?.let { app -> RenameDialog(vm, app) { vm.renamingApp = null } }
    vm.sizingHomeApp?.let { app ->
        TextSizeDialog(app, prefs.labelFont, prefs.homeSizeFor(app.key), "Use home size", { prefs.setHomeSize(app.key, it) }) { vm.sizingHomeApp = null }
    }
    }
}

