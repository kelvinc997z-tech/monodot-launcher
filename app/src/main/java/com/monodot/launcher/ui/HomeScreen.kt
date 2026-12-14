package com.monodot.launcher.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.monodot.launcher.LauncherViewModel
import com.monodot.launcher.data.HomeItem
import com.monodot.launcher.data.HomeLayout
import com.monodot.launcher.data.Placed
import com.monodot.launcher.data.WidgetType
import com.monodot.launcher.system.startSafely
import com.monodot.launcher.ui.widgets.BuiltinWidget
import com.monodot.launcher.ui.widgets.WidgetFrame
import com.monodot.launcher.widgets.MonoWidgetView
import kotlin.math.roundToInt

/**
 * The home screen: one grid where apps (1×1) and widgets (any size) sit together,
 * packed from the top and pushed to the bottom of the screen so they're easy to reach.
 */
@Composable
fun HomeScreen(
    vm: LauncherViewModel,
    introKey: Int,
    nestedScroll: NestedScrollConnection,
    onOpenSearch: () -> Unit,
    onAddWidget: () -> Unit,
    onOpenSettings: () -> Unit,
    onDoubleTap: () -> Unit,
    onEditWidget: (HomeItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val prefs = vm.prefs
    val context = LocalContext.current
    val appsByKey = vm.appsByKey
    val enter = remember { Animatable(1f) }
    LaunchedEffect(introKey) {
        if (introKey > 0) {
            enter.snapTo(0f)
            enter.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
        }
    }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val cols = prefs.homeColumns.coerceIn(3, 6)
        val hPad = 12.dp
        val cell = (maxWidth - hPad * 2) / cols
        val visible = vm.layout.items.filter { !it.isApp || appsByKey.containsKey(it.appKey) }
        val placed = remember(visible, cols) { HomeLayout.pack(visible, cols) }
        val rows = placed.maxOfOrNull { it.row + it.h } ?: 0
        var menuAt by remember { mutableStateOf<Offset?>(null) }
        val screenH = maxHeight

        Column(
            Modifier
                .fillMaxSize()
                .nestedScroll(nestedScroll)
                .verticalScroll(rememberScrollState()),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = screenH)
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = { onDoubleTap() },
                            onLongPress = { menuAt = it },
                        )
                    }
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(bottom = 10.dp),
                verticalArrangement = Arrangement.Bottom,
            ) {
                Box(Modifier.padding(horizontal = hPad).fillMaxWidth().height(cell * rows)) {
                    placed.forEach { pl ->
                        key(pl.item.id) {
                            PlacedItem(pl, cell, rows, enter.value, vm, onOpenSearch, onEditWidget)
                        }
                    }
                }
                if (placed.isEmpty() && vm.loaded) {
                    Text(
                        "Long-press to add widgets",
                        color = LocalPalette.current.fg3, fontSize = 14.sp,
                        modifier = Modifier.align(Alignment.CenterHorizontally).padding(24.dp),
                    )
                }
            }
        }

        // Long-press on empty space.
        val at = menuAt
        if (at != null) {
            Box(Modifier.offset { IntOffset(at.x.roundToInt(), at.y.roundToInt()) }) {
                MonoMenu(true, { menuAt = null }) {
                    MenuItem("Add widget") { menuAt = null; onAddWidget() }
                    MenuItem("Wallpaper") {
                        menuAt = null
                        context.startSafely(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Wallpaper"))
                    }
                    MenuItem("Launcher settings") { menuAt = null; onOpenSettings() }
                }
            }
        }
    }
}

@Composable
private fun PlacedItem(
    pl: Placed,
    cell: Dp,
    rows: Int,
    enter: Float,
    vm: LauncherViewModel,
    onOpenSearch: () -> Unit,
    onEditWidget: (HomeItem) -> Unit,
) {
    val density = LocalDensity.current
    val target = with(density) { IntOffset((cell * pl.col).roundToPx(), (cell * pl.row).roundToPx()) }
    val offset by animateIntOffsetAsState(target, spring(0.8f, Spring.StiffnessMediumLow), label = "pos")
    // Rows nearer the bottom appear first when the home screen comes back.
    val delay = if (rows <= 1) 0f else (rows - 1 - pl.row).toFloat() / rows * 0.35f
    val local = ((enter - delay) / (1f - delay)).coerceIn(0f, 1f)
    val gap = 6.dp
    val item = pl.item
    Box(
        Modifier
            .offset { offset }
            .size(cell * pl.w, cell * pl.h)
            .graphicsLayer {
                alpha = local
                val s = 0.9f + 0.1f * local
                scaleX = s; scaleY = s
                translationY = (1f - local) * 24.dp.toPx()
            }
            .padding(gap),
        contentAlignment = Alignment.Center,
    ) {
        val prefs = vm.prefs
        if (item.isApp) {
            val app = vm.appsByKey[item.appKey] ?: return@Box
            val labels = prefs.homeLabels
            val iconSize = (cell * (if (labels) 0.56f else 0.70f) * prefs.iconScale).coerceAtMost(cell - 8.dp)
            AppTile(
                app = app, iconSize = iconSize, style = prefs.iconStyle, shape = prefs.iconShape,
                showLabel = labels, labelFont = prefs.labelFont, labelSize = prefs.labelSize,
                onOpen = { v, r -> vm.launch(app, v, r) },
            ) { close ->
                MenuItem("Remove from home") { close(); vm.removeHomeItem(item.id) }
                MenuItem("Move earlier") { close(); vm.layout.move(item.id, -1) }
                MenuItem("Move later") { close(); vm.layout.move(item.id, 1) }
                MenuItem("App info") { close(); vm.openAppInfo(app) }
                if (!app.isSystem) MenuItem("Uninstall", danger = true) { close(); vm.uninstall(app) }
            }
        } else if (item.widget == WidgetType.ANDROID) {
            AndroidWidget(item, vm, cell * pl.w - gap * 2, cell * pl.h - gap * 2) { onEditWidget(item) }
        } else {
            BuiltinWidget(
                item, pl.w, pl.h, vm,
                onLongPress = { onEditWidget(item) },
                onOpenOptions = { onEditWidget(item) },
                onOpenSearch = onOpenSearch,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** An Android app widget placed on the home screen. */
@Composable
private fun AndroidWidget(item: HomeItem, vm: LauncherViewModel, width: Dp, height: Dp, onLongPress: () -> Unit) {
    val info = remember(item.appWidgetId) { runCatching { vm.widgetManager.getAppWidgetInfo(item.appWidgetId) }.getOrNull() }
    if (info == null) {
        WidgetFrame(item, item.w, item.h, true, onClick = null, onLongPress = onLongPress, modifier = Modifier.fillMaxSize()) {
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
            (v as? MonoWidgetView)?.onLongPress = onLongPress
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

