package com.monodot.launcher.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.LocalOverscrollConfiguration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import com.monodot.launcher.LauncherViewModel
import com.monodot.launcher.data.AppEntry
import com.monodot.launcher.data.DrawerLayout
import com.monodot.launcher.ui.widgets.DotSprite
import com.monodot.launcher.ui.widgets.Sprites

/** Orders apps by how well they match [query]. */
fun filterApps(apps: List<AppEntry>, query: String): List<AppEntry> {
    val q = LauncherViewModel.normalize(query.trim())
    if (q.isEmpty()) return apps
    return apps.mapNotNull { a ->
        val label = LauncherViewModel.normalize(a.label)
        val rank = when {
            label.startsWith(q) -> 0
            label.split(' ', '-', '.').any { it.startsWith(q) } -> 1
            a.searchKey.contains(q) -> 2
            a.packageName.lowercase().contains(q) -> 3
            else -> return@mapNotNull null
        }
        rank to a
    }.sortedBy { it.first }.map { it.second }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun AppDrawer(
    vm: LauncherViewModel,
    open: Boolean,
    focusKey: Int,
    nestedScroll: NestedScrollConnection,
    onHeaderDrag: (Float) -> Unit,
    onHeaderDragStop: (Float) -> Unit,
    onLaunched: () -> Unit,
    gridState: LazyGridState,
    listState: LazyListState,
    modifier: Modifier = Modifier,
    onFixBlur: () -> Unit = {},
    appDrag: AppDragState? = null,
) {
    val p = LocalPalette.current
    val prefs = vm.prefs
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val view = LocalView.current
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    var renaming by remember { mutableStateOf<AppEntry?>(null) }
    var sizing by remember { mutableStateOf<AppEntry?>(null) }

    // Carrying an app out of search drops the keyboard straight away, so it doesn't cover the home screen.
    LaunchedEffect(appDrag?.active == true) {
        if (appDrag?.active != true) return@LaunchedEffect
        focusManager.clearFocus(force = true)
        keyboard?.hide()
        runCatching {
            (view.context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
                .hideSoftInputFromWindow(view.windowToken, 0)
        }
    }
    // While an app is being carried out, the drawer keeps its place so the app under your finger stays put.
    LaunchedEffect(open, appDrag?.active == true) {
        if (appDrag?.active == true) return@LaunchedEffect
        if (!open) {
            // Clear the search first: the scrolls below can be cut short if the drawer opens again quickly.
            query = ""
            focusManager.clearFocus()
            keyboard?.hide()
            runCatching { gridState.scrollToItem(0) }
            runCatching { listState.scrollToItem(0) }
        } else if (prefs.drawerAutoKeyboard) {
            runCatching { focus.requestFocus(); keyboard?.show() }
        }
    }
    LaunchedEffect(focusKey) {
        if (focusKey > 0) runCatching { focus.requestFocus(); keyboard?.show() }
    }

    val visible = remember(vm.apps, prefs.hiddenApps, prefs.drawerOrder) {
        val shown = vm.apps.filter { it.key !in prefs.hiddenApps }
        if (prefs.drawerOrder == com.monodot.launcher.data.DrawerOrder.NEWEST) shown.sortedByDescending { it.installedAt } else shown
    }
    // With home screen only on there is no app list: only what you search for shows.
    val results = remember(visible, query, prefs.homeOnly) { if (prefs.homeOnly && query.isBlank()) emptyList() else filterApps(visible, query) }

    val clearScope = androidx.compose.runtime.rememberCoroutineScope()
    fun launch(app: AppEntry, v: android.view.View?, r: android.graphics.Rect?) {
        vm.launch(app, v, r)
        onLaunched()
        // The app is opening over the drawer, so clear the search once it's out of sight.
        if (query.isNotEmpty()) clearScope.launch { kotlinx.coroutines.delay(300); query = "" }
    }

    val headerDrag = rememberDraggableState { onHeaderDrag(it) }

    val search: @Composable () -> Unit = {
      // On a wide screen (sideways, a tablet) the bar stays a comfortable width in the middle.
      Box(
          Modifier.fillMaxWidth().draggable(headerDrag, Orientation.Vertical, onDragStopped = { onHeaderDragStop(it) }),
          contentAlignment = Alignment.TopCenter,
      ) {
        Row(
            Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .clip(RoundedCornerShape(50))
                .background(p.card)
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DotSprite(Sprites.SEARCH, p.fg2, Modifier.size(16.dp))
            Spacer(Modifier.width(12.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) Text("Search apps", color = p.fg3, fontSize = 16.sp)
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(color = p.fg, fontSize = 16.sp),
                    cursorBrush = SolidColor(p.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = {
                        val first = results.firstOrNull()
                        if (first != null) launch(first, null, null) else if (query.isNotBlank()) { vm.openWebSearch(query); onLaunched() }
                    }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
            if (query.isNotEmpty()) {
                Text("Clear", color = p.fg2, fontSize = 14.sp, modifier = Modifier.clickable { query = "" }.padding(start = 8.dp))
            }
        }
      }
    }

    val menu: @Composable androidx.compose.foundation.layout.ColumnScope.(AppEntry, () -> Unit) -> Unit = { app, close ->
        MenuItem("Rename") { close(); renaming = app }
        MenuItem("Text size") { close(); sizing = app }
        MenuItem("Change icon") { close(); vm.changingIcon = app }
        MenuItem("Hide") { close(); vm.setHidden(app, true) }
        MenuItem("App info") { close(); vm.openAppInfo(app) }
        if (!app.isSystem) MenuItem("Uninstall", danger = true) { close(); vm.uninstall(app) }
    }


    Column(
        modifier
            .fillMaxSize()
            .background(p.bg.copy(alpha = if (vm.prefs.menuBlur) vm.prefs.menuOpacity * 0.55f else vm.prefs.menuOpacity))
            // Fixed insets, so nothing shifts while the status bar slides in or out.
            .windowInsetsPadding(WindowInsets.statusSafe)
            .windowInsetsPadding(WindowInsets.navSafe)
            .imePadding(),
    ) {
        // A strip at the top you can drag down to close; nothing drawn in it.
        Box(
            Modifier
                .fillMaxWidth()
                .height(18.dp)
                .draggable(headerDrag, Orientation.Vertical, onDragStopped = { onHeaderDragStop(it) }),
        )
        if ((prefs.drawerSearch || prefs.homeOnly) && !prefs.drawerSearchBottom) search()

        val web: @Composable () -> Unit = {
            if (query.isNotBlank()) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { vm.openWebSearch(query); onLaunched() }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val ink = LocalLabelColor.current ?: p.fg
                    DotSprite(Sprites.GLOBE, ink, Modifier.size(18.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(tr("Search the web for") + " \"$query\"", color = ink, fontSize = 15.sp)
                }
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
          // No stretch at the ends: at the top, a pull down belongs to the drawer itself.
          CompositionLocalProvider(LocalOverscrollConfiguration provides null) {
            if (prefs.drawerLayout == DrawerLayout.GRID) BoxWithConstraints(Modifier.fillMaxSize()) {
                // The Columns setting is for the phone held upright. A wider screen (sideways, a tablet) gets more
                // columns of about the same width instead of the same few stretched apart, so icons stay evenly spaced.
                val chosen = prefs.drawerColumns.coerceIn(3, 6)
                val conf = androidx.compose.ui.platform.LocalConfiguration.current
                val shortSide = minOf(conf.screenWidthDp, conf.screenHeightDp).dp
                val tile = ((shortSide - 20.dp) / chosen).coerceIn(64.dp, 112.dp * prefs.iconScale.coerceAtLeast(1f))
                val cols = maxOf(chosen, kotlin.math.floor((maxWidth - 20.dp) / tile).toInt()).coerceAtMost(14)
                LazyVerticalGrid(
                    columns = GridCells.Fixed(cols),
                    state = gridState,
                    modifier = Modifier.fillMaxSize().nestedScroll(nestedScroll),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(results, key = { it.key }, contentType = { "app" }) { app ->
                        AppTile(
                            app = app, iconSize = (56 * prefs.iconScale).dp, style = prefs.iconStyle, shape = prefs.iconShape,
                            showLabel = prefs.drawerLabels, labelFont = prefs.labelFont, labelSize = prefs.drawerSizeFor(app.key),
                            labelLines = 3,
                            onOpen = { v, r -> launch(app, v, r) },
                            dragOut = appDrag,
                        ) { close -> menu(app, close) }
                    }
                    item(span = { GridItemSpan(maxLineSpan) }) { web() }
                }
            } else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                // One column of names reads best at a phone's width, so on a wide screen it stays in the middle.
                LazyColumn(
                    Modifier.widthIn(max = 640.dp).fillMaxSize().nestedScroll(nestedScroll),
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                ) {
                    items(results, key = { it.key }, contentType = { "app" }) { app ->
                        var menuOpen by remember { mutableStateOf(false) }
                        Box {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .then(
                                        if (appDrag != null) Modifier.drawerItemGestures(
                                            app, appDrag, null,
                                            onTap = { launch(app, view, null) },
                                            onHeld = { haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); menuOpen = true },
                                            onMenu = { menuOpen = true },
                                            onDragOut = { menuOpen = false },
                                        ) else Modifier.combinedClickableCompat(onClick = { launch(app, view, null) }, onLongClick = { menuOpen = true }),
                                    )
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                AppIcon(app, prefs.iconStyle, prefs.iconShape, (40 * prefs.iconScale).dp)
                                Spacer(Modifier.width(16.dp))
                                AppLabel(app.label, prefs.labelFont, prefs.drawerSizeFor(app.key) + 4f, Modifier.weight(1f), androidx.compose.ui.text.style.TextAlign.Start)
                                if (app.key in LocalNewApps.current) NewMark(Modifier.padding(start = 8.dp))
                            }
                            MonoMenu(menuOpen, { menuOpen = false }) { menu(app) { menuOpen = false } }
                        }
                    }
                    item { web() }
                }
            }
          }
        }
        if ((prefs.drawerSearch || prefs.homeOnly) && prefs.drawerSearchBottom) search()
    }

    sizing?.let { app ->
        TextSizeDialog(app, prefs.labelFont, prefs.drawerSizeFor(app.key), "Use drawer size", { prefs.setDrawerSize(app.key, it) }) { sizing = null }
    }
    renaming?.let { app -> RenameDialog(vm, app) { renaming = null } }
}
