package com.monodot.launcher.ui

import android.app.Activity
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.monodot.launcher.HomeRole
import com.monodot.launcher.LauncherViewModel
import com.monodot.launcher.Prefs
import com.monodot.launcher.StatusBar
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

@Composable
fun LauncherApp(homePresses: Flow<Unit>, vm: LauncherViewModel = viewModel()) {
    val apps by vm.apps.collectAsStateWithLifecycle()
    val loaded by vm.loaded.collectAsStateWithLifecycle()
    val prefs = vm.prefs
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    var drawerOpen by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var showSettings by remember { mutableStateOf(false) }
    var isDefaultHome by remember { mutableStateOf(true) }
    var introKey by remember { mutableIntStateOf(0) }

    // 0 = home, 1 = drawer fully open. Drives both screens, and follows the finger while dragging.
    val drawer = remember { Animatable(if (drawerOpen) 1f else 0f) }
    // Plays when the home screen comes back into view (after leaving an app, unlocking, etc.).
    val homeEnter = remember { Animatable(1f) }
    val drawerVisible by remember { derivedStateOf { drawer.value > 0.001f } }

    fun openDrawer() {
        drawerOpen = true
        scope.launch { drawer.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = 380f)) }
    }

    fun closeDrawer(animated: Boolean = true) {
        drawerOpen = false
        query = ""
        focus.clearFocus()
        keyboard?.hide()
        scope.launch {
            if (animated) drawer.animateTo(0f, spring(dampingRatio = 1f, stiffness = 520f)) else drawer.snapTo(0f)
        }
    }

    fun dragDrawer(delta: Float) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            drawer.snapTo((drawer.value + delta).coerceIn(0f, 1f))
        }
    }

    fun settleDrawer(velocityY: Float) {
        val open = when {
            velocityY < -900f -> true
            velocityY > 900f -> false
            else -> drawer.value > 0.4f
        }
        if (open) openDrawer() else closeDrawer()
    }

    var roleRequestedAt by remember { mutableLongStateOf(0L) }
    val roleRequest = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        isDefaultHome = HomeRole.isDefault(context)
        val answeredInstantly = SystemClock.elapsedRealtime() - roleRequestedAt < 600L
        if (!isDefaultHome && result.resultCode != Activity.RESULT_OK && answeredInstantly) {
            // Android declined without showing its dialog (it does this after repeated "no"s),
            // so open the default-apps settings page instead.
            runCatching { context.startActivity(HomeRole.settingsIntent()) }
        }
    }
    fun requestDefaultHome() {
        roleRequestedAt = SystemClock.elapsedRealtime()
        runCatching { roleRequest.launch(HomeRole.requestIntent(context)) }
            .onFailure { runCatching { context.startActivity(HomeRole.settingsIntent()) } }
    }

    LaunchedEffect(homePresses) {
        homePresses.collect {
            showSettings = false
            if (drawerOpen || drawer.value > 0f) closeDrawer()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        introKey++
        scope.launch {
            homeEnter.snapTo(0f)
            homeEnter.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = 240f))
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { isDefaultHome = HomeRole.isDefault(context) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        closeDrawer(animated = false)
        showSettings = false
    }
    // A launcher never closes on Back; Back only closes the drawer.
    BackHandler(enabled = true) { if (drawerOpen || drawer.value > 0f) closeDrawer() }

    val byKey = remember(apps) { apps.associateBy { it.key } }
    val pinned = prefs.pinned.mapNotNull { byKey[it] }

    fun togglePin(key: String) {
        if (prefs.isPinned(key)) {
            prefs.unpin(key)
        } else if (!prefs.pin(key)) {
            Toast.makeText(context, "Home screen is full (${Prefs.MAX_PINNED} apps)", Toast.LENGTH_SHORT).show()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(if (prefs.showWallpaper) Mono.Black.copy(alpha = 0.35f) else Mono.Black)
    ) {
        HomeScreen(
            pinned = pinned,
            loaded = loaded,
            prefs = prefs,
            isDefaultHome = isDefaultHome,
            introKey = introKey,
            onLaunch = { app, bounds -> vm.launch(app, view, bounds) },
            onAppInfo = { app, bounds -> vm.openAppInfo(app, view, bounds) },
            onUnpin = { prefs.unpin(it.key) },
            onMove = { app, delta -> prefs.move(app.key, delta) },
            onDrawerDrag = { dragDrawer(it) },
            onDrawerSettle = { settleDrawer(it) },
            onSwipeDown = { StatusBar.expandNotifications(context) },
            onOpenDrawer = { openDrawer() },
            onOpenSettings = { showSettings = true },
            onSetDefault = { requestDefaultHome() },
            modifier = Modifier.graphicsLayer {
                val p = drawer.value
                val e = homeEnter.value
                // Recede while the drawer rises; zoom gently back in when returning home.
                val s = (1f - 0.07f * p) * (0.93f + 0.07f * e)
                scaleX = s
                scaleY = s
                alpha = (1f - 0.9f * p) * (0.25f + 0.75f * e)
                translationY = -48.dp.toPx() * p
            },
        )

        if (drawerVisible || drawerOpen) {
            AppDrawer(
                apps = apps,
                query = query,
                onQueryChange = { query = it },
                iconStyle = prefs.iconStyle,
                isPinned = { prefs.isPinned(it.key) },
                onLaunch = { app, bounds -> vm.launch(app, view, bounds) },
                onTogglePin = { togglePin(it.key) },
                onAppInfo = { app, bounds -> vm.openAppInfo(app, view, bounds) },
                onUninstall = { vm.uninstall(it) },
                onDrag = { dragDrawer(it) },
                onSettle = { settleDrawer(it) },
                onClose = { closeDrawer() },
                modifier = Modifier
                    .graphicsLayer {
                        val p = drawer.value
                        alpha = (p * 1.6f).coerceIn(0f, 1f)
                        translationY = (1f - p) * size.height * 0.3f
                    }
                    .background(Mono.Black.copy(alpha = 0.94f)),
            )
        }

        if (showSettings) {
            SettingsSheet(
                prefs = prefs,
                isDefaultHome = isDefaultHome,
                onSetDefault = { showSettings = false; requestDefaultHome() },
                onDismiss = { showSettings = false },
            )
        }
    }
}
