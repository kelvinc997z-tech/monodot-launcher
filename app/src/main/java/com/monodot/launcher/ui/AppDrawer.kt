package com.monodot.launcher.ui

import android.graphics.Rect
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.monodot.launcher.AppEntry
import com.monodot.launcher.IconStyle
import com.monodot.launcher.LauncherViewModel

fun filterApps(apps: List<AppEntry>, query: String): List<AppEntry> {
    val q = LauncherViewModel.normalize(query.trim())
    if (q.isEmpty()) return apps
    return apps.mapNotNull { app ->
        val k = app.searchKey
        val rank = when {
            k.startsWith(q) -> 0
            k.split(' ', '-', '.').any { it.startsWith(q) } -> 1
            k.contains(q) -> 2
            app.packageName.contains(q) -> 3
            else -> return@mapNotNull null
        }
        app to rank
    }.sortedBy { it.second }.map { it.first }
}

@Composable
fun AppDrawer(
    apps: List<AppEntry>,
    query: String,
    onQueryChange: (String) -> Unit,
    iconStyle: IconStyle,
    isPinned: (AppEntry) -> Boolean,
    onLaunch: (AppEntry, Rect?) -> Unit,
    onTogglePin: (AppEntry) -> Unit,
    onAppInfo: (AppEntry, Rect?) -> Unit,
    onUninstall: (AppEntry) -> Unit,
    onDrag: (fractionDelta: Float) -> Unit,
    onSettle: (velocityY: Float) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val results = remember(apps, query) { filterApps(apps, query) }
    val gridState = rememberLazyGridState()
    val close by rememberUpdatedState(onClose)
    val drag by rememberUpdatedState(onDrag)
    val settle by rememberUpdatedState(onSettle)
    val pullToClosePx = with(LocalDensity.current) { 96.dp.toPx() }
    val dragDistancePx = with(LocalDensity.current) { (LocalConfiguration.current.screenHeightDp * 0.45f).dp.toPx() }

    // Pulling down past the top of the list closes the drawer.
    val pullToClose = remember(pullToClosePx) {
        object : NestedScrollConnection {
            var pulled = 0f
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f) {
                    pulled += available.y
                    if (pulled > pullToClosePx) {
                        pulled = 0f
                        close()
                    }
                } else if (consumed.y != 0f) {
                    pulled = 0f
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                pulled = 0f
                return Velocity.Zero
            }
        }
    }

    Column(
        modifier
            .fillMaxSize()
            // Swallow taps that land between items so they don't reach the home screen.
            .pointerInput(Unit) { detectTapGestures { } }
            .systemBarsPadding()
            .imePadding()
            .padding(horizontal = 14.dp),
    ) {
        // Header: drag it down to close the drawer along with your finger.
        Column(
            Modifier
                .fillMaxWidth()
                .pointerInput(dragDistancePx) {
                    val tracker = VelocityTracker()
                    detectVerticalDragGestures(
                        onDragStart = { tracker.resetTracking() },
                        onVerticalDrag = { change, dy ->
                            change.consume()
                            tracker.addPosition(change.uptimeMillis, change.position)
                            drag(-dy / dragDistancePx)
                        },
                        onDragEnd = { settle(tracker.calculateVelocity().y) },
                        onDragCancel = { settle(0f) },
                    )
                }
                .padding(horizontal = 10.dp),
        ) {
            Spacer(Modifier.height(18.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                DotMatrixText("APPS", dotPitch = 3.4.dp, color = Mono.White)
                Spacer(Modifier.weight(1f))
                DotMatrixText(results.size.toString(), dotPitch = 2.6.dp, color = Mono.Text3, animate = true, durationMillis = 300)
            }
            Spacer(Modifier.height(16.dp))
            SearchField(
                value = query,
                onValueChange = onQueryChange,
                onGo = { results.firstOrNull()?.let { onLaunch(it, null) } },
            )
            Spacer(Modifier.height(10.dp))
        }

        if (results.isEmpty()) {
            Text(
                text = if (apps.isEmpty()) "Loading apps…" else "No apps match \"$query\"",
                color = Mono.Text3,
                fontSize = 14.sp,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 24.dp),
            )
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 80.dp),
            state = gridState,
            contentPadding = PaddingValues(bottom = 24.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .nestedScroll(pullToClose),
        ) {
            items(results, key = { it.key }) { app ->
                AppTile(
                    app = app,
                    iconStyle = iconStyle,
                    onClick = { bounds -> onLaunch(app, bounds) },
                    modifier = Modifier.animateItem(),
                ) { bounds, dismiss ->
                    MenuItem(if (isPinned(app)) "Remove from home" else "Add to home") { dismiss(); onTogglePin(app) }
                    MenuItem("App info") { dismiss(); onAppInfo(app, bounds) }
                    if (!app.isSystem) MenuItem("Uninstall") { dismiss(); onUninstall(app) }
                }
            }
        }
    }
}

@Composable
private fun SearchField(value: String, onValueChange: (String) -> Unit, onGo: () -> Unit) {
    val shape = RoundedCornerShape(26.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Mono.Grey1)
            .border(1.dp, Mono.Grey3, shape)
            .padding(start = 18.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(color = Mono.White, fontSize = 16.sp),
            cursorBrush = SolidColor(Mono.White),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                imeAction = ImeAction.Go,
            ),
            keyboardActions = KeyboardActions(onGo = { onGo() }),
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 14.dp),
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) Text("Search apps", color = Mono.Text3, fontSize = 16.sp)
                    inner()
                }
            },
        )
        if (value.isNotEmpty()) {
            Box(
                Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(50))
                    .clickable { onValueChange("") },
                contentAlignment = Alignment.Center,
            ) {
                Text("✕", color = Mono.Text2, fontSize = 14.sp)
            }
        } else {
            Spacer(Modifier.width(36.dp).height(36.dp))
        }
    }
}
