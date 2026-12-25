package com.monodot.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.monodot.launcher.LauncherViewModel
import com.monodot.launcher.data.HomeItem
import com.monodot.launcher.data.WidgetShape
import com.monodot.launcher.ui.widgets.WidgetFrame

/** The grid of small icons a folder shows, for its size. */
private fun folderGrid(w: Int, h: Int): Pair<Int, Int> = when {
    w == 1 && h == 1 -> 2 to 2
    h == 1 -> 4 to 1
    w == 1 -> 2 to 2
    else -> 3 to 3
}

/** A folder on the home screen: its apps as small icons on a widget-style shape. Big folders open an app with one tap. */
@Composable
fun FolderTile(item: HomeItem, w: Int, h: Int, cell: Dp, vm: LauncherViewModel, labels: Boolean = vm.prefs.homeLabels, onOpen: () -> Unit) {
    val prefs = vm.prefs
    val p = LocalPalette.current
    val view = LocalView.current
    val apps = item.apps.orEmpty().mapNotNull { vm.appsByKey[it] }
    val single = w == 1 && h == 1
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val frame = if (single) {
                // Never below zero, even in the one tiny frame some phones draw while the screen changes shape.
                (cell * (if (labels) 0.56f else 0.70f) * prefs.iconScale).coerceAtMost(cell - 8.dp).coerceAtLeast(0.dp)
            } else null
            val fw = frame ?: maxWidth
            val fh = frame ?: maxHeight
            WidgetFrame(item, w, h, true, onClick = onOpen, onLongPress = null, modifier = Modifier.size(fw, fh)) {
                val (gc, gr) = folderGrid(w, h)
                val slots = gc * gr
                val pad = (if (single) fw * 0.16f else 12.dp).coerceIn(0.dp, minOf(fw, fh) / 2)
                val icon = min((fw - pad * 2) / gc, (fh - pad * 2) / gr) * (if (single) 0.9f else 0.78f)
                Column(
                    Modifier.padding(pad),
                    verticalArrangement = Arrangement.SpaceEvenly,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    for (r in 0 until gr) {
                        Row(horizontalArrangement = Arrangement.SpaceEvenly) {
                            for (c in 0 until gc) {
                                val i = r * gc + c
                                Box(Modifier.size((fw - pad * 2) / gc, (fh - pad * 2) / gr), contentAlignment = Alignment.Center) {
                                    val more = apps.size - (slots - 1)
                                    when {
                                        i == slots - 1 && more > 1 ->
                                            Text("+$more", color = p.fg2, fontSize = (icon.value * 0.36f).sp, fontWeight = FontWeight.Medium)
                                        i < apps.size -> {
                                            val app = apps[i]
                                            AppIcon(
                                                app, prefs.iconStyle, prefs.iconShape, icon,
                                                if (single) Modifier else Modifier.guardedClick { vm.launch(app, view, null) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (labels) {
            Spacer(Modifier.height(4.dp))
            AppLabel(item.folderName, prefs.labelFont, prefs.labelSize, Modifier.fillMaxWidth().height((prefs.labelSize + 6).dp))
        }
    }
}

/** An open folder: its name (tap to rename) and its apps. Hold an app to move it back to home. */
@Composable
fun FolderPanel(folderId: Long, vm: LauncherViewModel, cols: Int, rows: Int, appDrag: AppDragState? = null, onClose: () -> Unit) {
    val p = LocalPalette.current
    val prefs = vm.prefs
    val item = vm.layout.items.firstOrNull { it.id == folderId && it.isFolder }
    if (item == null) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    val apps = item.apps.orEmpty().mapNotNull { vm.appsByKey[it] }
    // While an app is carried out, the folder fades away but stays built, so the drag keeps going; it closes once you let go.
    val carrying = appDrag != null && appDrag.active && appDrag.fromFolder == folderId
    val wasCarrying = remember { booleanArrayOf(false) }
    LaunchedEffect(carrying) {
        if (carrying) wasCarrying[0] = true else if (wasCarrying[0]) onClose()
    }
    CoversHome(!carrying)
    BackHandler { onClose() }
    // The open folder sits on a card, so its names follow the theme, whatever colour home names use.
    androidx.compose.runtime.CompositionLocalProvider(LocalLabelColor provides null) {
    val grow = remember { Animatable(0f) }
    LaunchedEffect(Unit) { grow.animateTo(1f, spring(0.75f, Spring.StiffnessMediumLow)) }
    // When an app is pulled out, the folder fades and shrinks away behind it instead of vanishing at once.
    val away = remember { Animatable(0f) }
    LaunchedEffect(carrying) { if (carrying) away.animateTo(1f, tween(240, easing = FastOutSlowInEasing)) }
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = (grow.value.coerceIn(0f, 1f) * (1f - away.value)).coerceIn(0f, 1f) }
            .background(Color.Black.copy(alpha = 0.45f))
            .pointerInput(Unit) { detectTapGestures { onClose() } },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .fillMaxWidth(0.9f)
                .heightIn(max = 560.dp)
                .graphicsLayer { val k = (0.9f + 0.1f * grow.value) * (1f - 0.08f * away.value); scaleX = k; scaleY = k }
                .clip(RoundedCornerShape(32.dp))
                .background(p.card)
                .pointerInput(Unit) { detectTapGestures { } }
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 20.dp),
        ) {
            var name by remember(folderId) { mutableStateOf(item.opt("name", "")) }
            BasicTextField(
                value = name,
                onValueChange = { name = it; vm.layout.setOption(folderId, "name", it) },
                singleLine = true,
                textStyle = TextStyle(color = p.fg, fontSize = 22.sp, fontWeight = FontWeight.SemiBold),
                cursorBrush = SolidColor(p.accent),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                decorationBox = { inner ->
                    Box {
                        if (name.isEmpty()) Text("Folder", color = p.fg3, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                        inner()
                    }
                },
            )
            Text("Tap the name to rename it", color = p.fg3, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
            Spacer(Modifier.height(14.dp))
            apps.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { app ->
                        AppTile(
                            app = app, iconSize = (52 * prefs.iconScale).dp, style = prefs.iconStyle, shape = prefs.iconShape,
                            showLabel = true, labelFont = prefs.labelFont, labelSize = prefs.labelSize,
                            onOpen = { v, r -> vm.launch(app, v, r); onClose() },
                            labelLines = 2,
                            modifier = Modifier.weight(1f).padding(bottom = 10.dp),
                            dragOut = appDrag,
                            dragFolder = folderId,
                        ) { close ->
                            val paged = vm.layout.pageRows > 0
                            MenuItem("Remove from folder") {
                                close()
                                // With pages it goes next to the folder; otherwise it just leaves the folder and stays in the drawer.
                                if (paged) vm.layout.takeOutToPage(folderId, app.key, cols, item.row / vm.layout.pageRows, item.col to item.row)
                                else vm.layout.removeFromFolder(folderId, app.key)
                            }
                            MenuItem("Move to home") {
                                close()
                                if (paged) {
                                    if (!vm.layout.takeOutToPage(folderId, app.key, cols, vm.layout.homePage))
                                        android.widget.Toast.makeText(vm.getApplication<android.app.Application>(), tr("No room on the home page"), android.widget.Toast.LENGTH_SHORT).show()
                                } else vm.layout.takeOut(folderId, app.key, cols, rows)
                            }
                            MenuItem("App info") { close(); vm.openAppInfo(app) }
                            if (!app.isSystem) MenuItem("Uninstall", danger = true) { close(); vm.uninstall(app) }
                        }
                    }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
    }
}

/** Settings for a folder: name, size and shape, like a widget. */
@Composable
fun FolderOptionsDialog(item: HomeItem, vm: LauncherViewModel, onMove: () -> Unit, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val live = vm.layout.items.firstOrNull { it.id == item.id && it.isFolder } ?: run { onDismiss(); return }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .padding(20.dp)
                .fillMaxWidth()
                .heightIn(max = 620.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(p.card)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
        ) {
            Text("Folder", color = p.fg, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            var name by remember(live.id) { mutableStateOf(live.opt("name", "")) }
            OutlinedTextField(
                value = name, onValueChange = { name = it; vm.layout.setOption(live.id, "name", it) }, singleLine = true,
                label = { Text("Name") }, placeholder = { Text("Folder") }, modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = p.fg, unfocusedBorderColor = p.line, focusedTextColor = p.fg,
                    unfocusedTextColor = p.fg, focusedLabelColor = p.fg2, unfocusedLabelColor = p.fg3, cursorColor = p.accent,
                ),
            )
            val sizes = (listOf(1 to 1, 2 to 1, 2 to 2, 4 to 2) + (live.w to live.h)).distinct()
            ChoiceRow("Size", sizes.map { it to "${it.first}×${it.second}" }, live.w to live.h) { (w, h) ->
                vm.layout.resize(live.id, w, h, vm.prefs.homeColumns.coerceIn(3, 6))
            }
            ChoiceRow("Shape", WidgetShape.entries.map { it to it.label }, live.shape) { vm.layout.setOption(live.id, "shape", it.name) }
            Text("Big folders open an app with one tap. Tap the space around the apps to see them all.", color = p.fg3, fontSize = 12.sp)
            Spacer(Modifier.height(16.dp))
            PillButton("Move or resize on home", Modifier.fillMaxWidth(), primary = false) { onMove() }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Remove", Modifier.weight(1f), primary = false) { vm.removeHomeItem(live.id); onDismiss() }
                PillButton("Done", Modifier.weight(1f)) { onDismiss() }
            }
        }
    }
}
