@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.monodot.launcher.ui

import android.os.Build
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.WindowInsets
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import android.app.WallpaperManager
import com.monodot.launcher.system.StockWallpaper
import com.monodot.launcher.ui.widgets.Sprites
import androidx.compose.foundation.layout.widthIn
import kotlinx.coroutines.launch
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.monodot.launcher.LauncherViewModel
import com.monodot.launcher.data.Accent
import com.monodot.launcher.data.DotShape
import com.monodot.launcher.data.DrawerLayout
import com.monodot.launcher.data.PageOrder
import com.monodot.launcher.data.BarIcons
import com.monodot.launcher.data.IconShape
import com.monodot.launcher.data.IconStyle
import com.monodot.launcher.data.LabelFont
import com.monodot.launcher.data.SwipeAction
import com.monodot.launcher.data.TapAction
import com.monodot.launcher.data.ThemeMode
import com.monodot.launcher.data.TimeFormat
import com.monodot.launcher.icons.IconPack
import com.monodot.launcher.system.HomeRole
import com.monodot.launcher.system.LockService
import com.monodot.launcher.system.StatusIcons
import com.monodot.launcher.system.startSafely
import com.monodot.launcher.system.LiveDots
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    vm: LauncherViewModel,
    tab: SettingsTab?,
    onTabChange: (SettingsTab?) -> Unit,
    onClose: () -> Unit,
    onAddWidget: () -> Unit,
    onRequestDefault: () -> Unit,
    onOpenGuide: () -> Unit = {},
) {
    val p = LocalPalette.current
    val prefs = vm.prefs
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var resumeTick by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumeTick++
        onPauseOrDispose { }
    }
    val isDefault = remember(resumeTick) { HomeRole.isDefault(context) }
    val canHideIcons = remember(resumeTick) { StatusIcons.canWrite(context) }
    val lockOn = remember(resumeTick) { LockService.isEnabled || com.monodot.launcher.system.AccessPause.paused }
    val packs by produceState(emptyList<Pair<String, String>>()) { value = withContext(Dispatchers.IO) { IconPack.installed(context) } }

    val listState = rememberLazyListState()
    LaunchedEffect(tab) { listState.scrollToItem(0) }

    Column(Modifier.fillMaxSize().background(p.bg).windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            if (tab != null) {
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(p.card).clickable { onTabChange(if (tab == SettingsTab.HIDDEN) SettingsTab.DRAWER else null) },
                    contentAlignment = Alignment.Center,
                ) { Text("‹", color = p.fg, fontSize = 24.sp) }
                Spacer(Modifier.width(14.dp))
            }
            if (tab == null) {
                DotMatrixText(tr("SETTINGS"), dotPitch = 3.2.dp, color = p.fg, modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.weight(1f))
            } else {
                FitText(tab.label, color = p.fg, maxSize = 22.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), minSize = 15f)
            }
        }
        CompositionLocalProvider(LocalSettingCards provides true) {
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            when (tab) {
                null -> settingsMenu(vm, onTabChange)
                SettingsTab.LOOK -> {
                        item { ChoiceRow("Theme", ThemeMode.entries.map { it to themeLabel(it) }, prefs.themeMode) { prefs.themeMode = it } }
            if (android.os.Build.VERSION.SDK_INT >= 31) item {
                SwitchRow("Material You", prefs.materialYou, "Colours from your wallpaper, for menus, accent and icons") { prefs.materialYou = it }
            }
            if (!prefs.materialYou || android.os.Build.VERSION.SDK_INT < 31) item {
                SettingCard { Column {
                    Text("Accent", color = p.fg, fontSize = 16.sp)
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Accent.entries.forEach { a ->
                            val on = a == prefs.accent
                            Box(
                                Modifier.size(40.dp).clip(CircleShape).background(if (on) p.fg else Color.Transparent).padding(3.dp)
                                    .clip(CircleShape).background(p.bg).padding(3.dp).clip(CircleShape).background(Color(a.argb))
                                    .clickable { prefs.accent = a },
                            )
                        }
                    }
                } }
            }
            item { ChoiceRow("Dot shape", DotShape.entries.map { it to it.label }, prefs.dotShape) { prefs.dotShape = it } }
            item {
                FontSetting("Font", Fonts.appChoices, prefs.appFont.name, Fonts.APP) {
                    prefs.appFont = FontChoice.valueOf(it)
                }
            }
            item { SectionTitle("Wallpaper on home") }
            item { SwitchRow("Show wallpaper", prefs.showWallpaper) { prefs.showWallpaper = it } }
            if (prefs.showWallpaper) item {
                SliderRow("Dim wallpaper", prefs.wallpaperDim, 0f..0.9f, valueText = "${(prefs.wallpaperDim * 100).roundToInt()}%") { prefs.wallpaperDim = it }
            }
            item { SectionTitle("Widgets") }
            item { SwitchRow("Widget backgrounds", prefs.widgetCards, "Circles and pills behind widgets") { prefs.widgetCards = it } }
            item { FontSetting("Widget text font", Fonts.widgetChoices, prefs.widgetFont, Fonts.WIDGET) { prefs.widgetFont = it } }

                }
                SettingsTab.WALLPAPER -> wallpaperItems(vm)
                SettingsTab.PRESETS -> presetItems(vm)
                SettingsTab.HIDDEN -> hiddenItems(vm)
                SettingsTab.ICONS -> {
                        item {
                val sample = vm.apps.filter { it.key !in prefs.hiddenApps }.take(5)
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(p.card).padding(vertical = 16.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    sample.forEach { AppIcon(it, prefs.iconStyle, prefs.iconShape, (48 * prefs.iconScale).dp) }
                }
            }
            item { ChoiceRow("Style", IconStyle.entries.map { it to it.label }, prefs.iconStyle) { prefs.iconStyle = it } }
            item { ChoiceRow("Background", IconShape.entries.map { it to it.label }, prefs.iconShape) { prefs.iconShape = it } }
            if (prefs.iconStyle == IconStyle.DOTS || prefs.iconStyle == IconStyle.COLOR_DOTS) {
                item {
                    SliderRow("Dot detail", prefs.iconDensity.toFloat(), 12f..36f, steps = 11, valueText = "${prefs.iconDensity}×${prefs.iconDensity}") {
                        prefs.iconDensity = (it / 2).roundToInt() * 2
                    }
                }
                item { SwitchRow("Shaded dots", prefs.iconShadedDots, "Dot size follows the icon's shading") { prefs.iconShadedDots = it } }
                item { SwitchRow("Show unlit dots", prefs.iconUnlitDots, "Faint dots fill the empty grid") { prefs.iconUnlitDots = it } }
            }
            item { SliderRow("Icon size", prefs.iconScale, 0.7f..1.3f, valueText = "${(prefs.iconScale * 100).roundToInt()}%") { prefs.iconScale = it } }
            item { SectionTitle("Icon packs") }
            item {
                ChoiceRow(
                    "Icon pack",
                    listOf("" to "None") + packs,
                    prefs.iconPack,
                    subtitle = if (packs.isEmpty()) "Install an icon pack from the Play Store to use it here" else null,
                ) { prefs.iconPack = it }
            }
            // Also shown when single apps use a pack icon picked with Change icon, since it applies to those too.
            if (prefs.iconPack.isNotBlank() || prefs.customIcons.values.any { it.startsWith("pack:") }) item {
                SwitchRow("Restyle icon pack icons", prefs.iconPackAdapt, "Turn the pack's icons into dots or simple shapes. Off keeps them as the pack draws them.") {
                    prefs.iconPackAdapt = it
                }
            }
            item {
                SwitchRow(
                    "Adapt apps without a Monodot icon", prefs.adaptUnsupported,
                    "Games and apps with no themed icon get restyled too. Off keeps their own colour icon.",
                ) { prefs.adaptUnsupported = it }
            }

            item { SectionTitle("Labels") }
            item { ChoiceRow("Font", LabelFont.entries.map { it to it.label }, prefs.labelFont) { prefs.labelFont = it } }
            item { SliderRow("Label size", prefs.labelSize, 9f..16f, steps = 6, valueText = "${prefs.labelSize.roundToInt()}") { prefs.labelSize = it } }
            item { SwitchRow("App and folder names on home", prefs.homeLabels) { prefs.homeLabels = it } }

                }
                SettingsTab.HOME -> {
                        item { SwitchRow("App and folder names", prefs.homeLabels, "Shows the name under each app and folder on the home screen") { prefs.homeLabels = it } }
                        if (prefs.homeLabels) item { ChoiceRow("Name colour", BarIcons.entries.map { it to it.label }, prefs.homeText, "The drawer has its own setting.") { prefs.homeText = it } }
                        item { ChoiceRow("Grid columns", (3..6).map { it to "$it" }, prefs.homeColumns) { prefs.homeColumns = it } }
            item { SectionTitle("Widgets") }
            item { ActionRow("Add widget", "Clock, weather, torch, search bar and Android widgets") { onAddWidget() } }
            item { SwitchRow("Hide page dots", !prefs.pageDots, "The small dots at the bottom that show which page you're on") { prefs.pageDots = !it } }
            item { ActionRow("Reset home screen", "Puts back the starting widgets and apps") { vm.resetHome() } }

            item {
                Text(
                    "Hold an app or widget for a moment to pick it up and drag it. Widgets stay picked up when you let go, so you can resize them from the dot in their corner. Keep holding still for the menu. Pinch home to see all your pages and choose your home page.",
                    color = p.fg3, fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                )
            }
                }
                SettingsTab.DRAWER -> {
                        item {
                            SwitchRow(
                                "Home screen only", prefs.homeOnly,
                                "Your home page stays as it is. Every other app goes on the other pages, which you swipe left and right. Turning this off puts your home back as it was.",
                            ) { vm.setHomeOnly(it) }
                        }
                        if (prefs.homeOnly) item {
                            ChoiceRow("Other pages", PageOrder.entries.map { it to it.label }, prefs.pageOrder) { prefs.pageOrder = it }
                        }
                        if (prefs.homeOnly) item {
                            Text(
                                when (prefs.pageOrder) {
                                    PageOrder.ALPHA -> "Apps on pages other than your home page stay in A to Z order, also when you move them back from home."
                                    PageOrder.NEWEST -> "Apps on pages other than your home page are ordered by install date, newest first."
                                    PageOrder.FREE -> "Apps on pages other than your home page stay where you put them."
                                },
                                color = p.fg3, fontSize = 13.sp, modifier = Modifier.padding(vertical = 4.dp, horizontal = 4.dp),
                            )
                        }
                        item { SwitchRow("NEW label on new apps", prefs.newMark, "A small NEW above apps you just installed, until you have opened them twice") { prefs.newMark = it } }
                        if (!prefs.homeOnly) item {
                            ChoiceRow("App list order", com.monodot.launcher.data.DrawerOrder.entries.map { it to it.label }, prefs.drawerOrder) { prefs.drawerOrder = it }
                        }
                        if (!prefs.homeOnly) item { ChoiceRow("Layout", DrawerLayout.entries.map { it to it.label }, prefs.drawerLayout) { prefs.drawerLayout = it } }
                        item { ChoiceRow("App name colour", BarIcons.entries.map { it to it.label }, prefs.drawerText) { prefs.drawerText = it } }
                        if (prefs.homeOnly) item { SwitchRow("Show app names", prefs.pagedLabels, "For pages other than your home page") { prefs.pagedLabels = it } }
            if (!prefs.homeOnly) item {
                SliderRow("Transparency", 1f - prefs.menuOpacity, 0f..1f, valueText = "${((1f - prefs.menuOpacity) * 100).roundToInt()}%") {
                    prefs.menuOpacity = 1f - it
                }
            }
            if (!prefs.homeOnly) item {
                SwitchRow("Blur", prefs.menuBlur, "Frosts the wallpaper and home screen behind the drawer") { prefs.menuBlur = it }
            }
            if (!prefs.homeOnly && !canHideIcons) item {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(p.card).padding(16.dp)
                ) {
                    Text("One-time setup needed", color = p.fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Blur needs a permission you can only allow from a computer, so it can keep the picture behind the drawer up to date. " +
                            "Turn on USB debugging, connect your phone, and run this once:",
                        color = p.fg2, fontSize = 13.sp,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        StatusIcons.ADB_COMMAND, color = p.fg, fontSize = 12.sp, fontFamily = FontFamily.Monospace,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(p.cardHigh).padding(12.dp),
                    )
                    Spacer(Modifier.height(10.dp))
                    PillButton("Copy command", primary = false) {
                        clipboard.setText(AnnotatedString(StatusIcons.ADB_COMMAND))
                        Toast.makeText(context, tr("Copied"), Toast.LENGTH_SHORT).show()
                    }
                }
            }
            if (!prefs.homeOnly && prefs.menuBlur && Build.VERSION.SDK_INT >= 30 && !lockOn && BlurState.liveWallpaperApp(context) != null) item {
                val ctx = context
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Turn on Monodot in Accessibility so the blur can follow your wallpaper", color = p.fg3, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(12.dp))
                    PillButton("Turn on") { ctx.startSafely(android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                }
            }
            if (prefs.menuBlur && !prefs.homeOnly) item {
                SliderRow("Blur strength", prefs.blurStrength, 0.1f..1f, valueText = "${(prefs.blurStrength * 100).roundToInt()}%") { prefs.blurStrength = it }
            }
            if (prefs.drawerLayout == DrawerLayout.GRID && !prefs.homeOnly) item {
                ChoiceRow("Columns", (3..6).map { it to "$it" }, prefs.drawerColumns) { prefs.drawerColumns = it }
            }
            if (!prefs.homeOnly) item { SwitchRow("Labels in drawer", prefs.drawerLabels) { prefs.drawerLabels = it } }
            if (prefs.drawerLabels && !prefs.homeOnly) item {
                SliderRow("Text size", prefs.drawerLabelSize, 9f..18f, steps = 8, valueText = "${prefs.drawerLabelSize.roundToInt()}") { prefs.drawerLabelSize = it }
            }
            if (!prefs.homeOnly) item { SwitchRow("Search bar", prefs.drawerSearch, "Hide it for a cleaner drawer. Swiping up to search still works.") { prefs.drawerSearch = it } }
            if (prefs.drawerSearch && !prefs.homeOnly) item { SwitchRow("Search bar at the bottom", prefs.drawerSearchBottom) { prefs.drawerSearchBottom = it } }
            if (!prefs.homeOnly) item { SwitchRow("Open keyboard with the drawer", prefs.drawerAutoKeyboard) { prefs.drawerAutoKeyboard = it } }
            item {
                val n = vm.apps.count { it.key in prefs.hiddenApps }
                Column(Modifier.padding(vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(p.card).padding(vertical = 6.dp)) {
                    MenuRow(SettingsTab.HIDDEN, (if (n == 0) tr("None") else tr("%d apps").format(n)) to false) { onTabChange(SettingsTab.HIDDEN) }
                }
            }

                }
                SettingsTab.PERMISSIONS -> {
                        item {
                            SwitchRow(
                                "Accessibility only when needed", prefs.accessPause,
                                "Banking apps won't open while a launcher has accessibility on. This keeps it off, so apps open straight away, and switches it on for a moment when you double tap to lock or the drawer blur needs a fresh picture.",
                            ) {
                                prefs.accessPause = it
                                if (!it) com.monodot.launcher.system.AccessPause.resume(context, prefs)
                            }
                        }
                        item {
                            SwitchRow(
                                "Simple app opening", prefs.plainLaunch,
                                "Opens apps the standard Android way, without the zoom from the icon. Try this if a banking app won't open.",
                            ) { prefs.plainLaunch = it }
                        }
                        item {
                            Column(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(p.card).padding(16.dp)
                            ) {
                                Text(
                                    if (canHideIcons) "One-time setup: done" else "One-time setup",
                                    color = if (canHideIcons) p.accent else p.fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    if (canHideIcons) "Monodot has the permission it needs to switch accessibility and hide status bar icons."
                                    else "Monodot needs this permission to switch accessibility off and on, and to hide status bar icons. " +
                                        "Turn on USB debugging, connect your phone to a computer, and run this once:",
                                    color = p.fg2, fontSize = 13.sp,
                                )
                                Spacer(Modifier.height(10.dp))
                                Row(
                                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(p.cardHigh).padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        StatusIcons.ADB_COMMAND, color = p.fg, fontSize = 12.sp, fontFamily = FontFamily.Monospace,
                                        modifier = Modifier.weight(1f).padding(vertical = 6.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        "Copy", color = p.accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.clip(RoundedCornerShape(50)).clickable {
                                            clipboard.setText(AnnotatedString(StatusIcons.ADB_COMMAND))
                                            Toast.makeText(context, tr("Copied"), Toast.LENGTH_SHORT).show()
                                        }.padding(horizontal = 12.dp, vertical = 8.dp),
                                    )
                                }
                            }
                        }
                }
                SettingsTab.GESTURES -> {
                        val swipes = SwipeAction.entries.filter { !prefs.homeOnly || it != SwipeAction.DRAWER }.map { it to it.label }
                        item { ChoiceRow("Swipe up", swipes, prefs.swipeUp) { prefs.swipeUp = it } }
            item { ChoiceRow("Swipe down", swipes, prefs.swipeDown) { prefs.swipeDown = it } }
            item {
                ChoiceRow(
                    "Double tap", TapAction.entries.filter { !prefs.homeOnly || it != TapAction.DRAWER }.map { it to it.label }, prefs.doubleTap,
                    subtitle = if (prefs.doubleTap == TapAction.LOCK && !lockOn) "Locking needs Monodot turned on in Accessibility. It only turns the screen off." else null,
                ) { prefs.doubleTap = it }
            }
            if (prefs.doubleTap == TapAction.LOCK && !lockOn) item {
                ActionRow("Open Accessibility settings") { context.startSafely(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            }

                }
                SettingsTab.STATUS_BAR -> {
                        item {
                SwitchRow(
                    "Hide icons your widgets already show", prefs.hideMatchingStatusIcons,
                    "With a clock widget on home, the status bar clock hides there. Same for the battery widget.",
                ) { prefs.hideMatchingStatusIcons = it }
            }
            if (prefs.hideMatchingStatusIcons && canHideIcons) item {
                val notifOn = remember(resumeTick) { com.monodot.launcher.system.NotifWatch.isEnabled(context) }
                SwitchRow(
                    "Close the gap when notifications go", notifOn,
                    "Lets Monodot notice when a notification goes away, so the other icons move back to the corner straight away. " +
                        "Android warns that it could read notifications, but Monodot only counts them and never reads them.",
                ) { com.monodot.launcher.system.NotifWatch.openSettings(context) }
            }
            if (prefs.hideMatchingStatusIcons && !canHideIcons) item {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(p.card).padding(16.dp)
                ) {
                    Text("One-time setup needed", color = p.fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Android only lets a launcher hide single icons after you allow it from a computer. " +
                            "Turn on USB debugging, connect your phone, and run this once:",
                        color = p.fg2, fontSize = 13.sp,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        StatusIcons.ADB_COMMAND, color = p.fg, fontSize = 12.sp, fontFamily = FontFamily.Monospace,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(p.cardHigh).padding(12.dp),
                    )
                    Spacer(Modifier.height(10.dp))
                    PillButton("Copy command", primary = false) {
                        clipboard.setText(AnnotatedString(StatusIcons.ADB_COMMAND))
                        Toast.makeText(context, tr("Copied"), Toast.LENGTH_SHORT).show()
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Some phones (often Samsung and Xiaomi) ignore this. The option below works everywhere.", color = p.fg3, fontSize = 12.sp)
                }
            }
            item {
                SwitchRow("Hide the whole status bar on home", prefs.hideStatusBarOnHome, "Swipe down from the top edge to peek at it") {
                    prefs.hideStatusBarOnHome = it
                }
            }
            item { ChoiceRow("Status bar colour", BarIcons.entries.map { it to it.label }, prefs.barIcons) { prefs.barIcons = it } }
            item { ChoiceRow("Clock format", TimeFormat.entries.map { it to it.label }, prefs.timeFormat) { prefs.timeFormat = it } }

                }
                SettingsTab.REFRESH -> {
                    item {
                        ChoiceRow(
                            "Refresh rate", listOf("adaptive" to "Adaptive", "standard" to "Standard"), prefs.refreshMode,
                            if (prefs.refreshMode == "adaptive") "Your phone's highest rate while you touch, scroll or swipe, then 60 Hz once nothing moves"
                            else "Stays at 60 Hz, which saves the most battery",
                        ) { prefs.refreshMode = it }
                    }
                }
                SettingsTab.LANGUAGE -> {
                    item {
                        ChoiceRow(
                            "Language", listOf("system" to "System", "en" to "English", "id" to "Indonesian"), prefs.language,
                            "System follows your phone's language",
                        ) { prefs.language = it }
                    }
                }
                SettingsTab.ABOUT -> {
                        item {
                ActionRow("Default home app", if (isDefault) "Monodot is your home app" else "Monodot isn't your home app yet") {
                    context.startSafely(HomeRole.settingsIntent())
                }
            }
            item { ActionRow("Setup", "Choose the first options again", onClick = onOpenGuide) }
            item { Text("Monodot 3.1.12", color = p.fg3, fontSize = 13.sp, modifier = Modifier.padding(4.dp)) }
                }
            }
            item { Spacer(Modifier.windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility).height(32.dp)) }
        }
        }
    }
}

enum class SettingsTab(val label: String, val sprite: List<String>) {
    LOOK("Look", Sprites.PALETTE),
    WALLPAPER("Wallpaper", Sprites.PICTURE),
    REFRESH("Refresh rate", Sprites.BOLT),
    ICONS("Icons and labels", Sprites.APPS),
    HOME("Home screen", Sprites.HOME),
    DRAWER("App drawer", Sprites.DRAWER),
    GESTURES("Gestures", Sprites.SWIPE),
    STATUS_BAR("Status bar", Sprites.STATUS),
    PERMISSIONS("Accessibility and permissions", Sprites.SHIELD),
    PRESETS("Presets", Sprites.SAVE),
    HIDDEN("Hidden apps", Sprites.HIDDEN),
    LANGUAGE("Language", Sprites.GLOBE),
    ABOUT("About", Sprites.INFO),
}

/** The first settings page: categories in grouped cards, like a phone's settings app. */
private fun LazyListScope.settingsMenu(vm: LauncherViewModel, open: (SettingsTab) -> Unit) {
    val groups = listOf(
        listOf(SettingsTab.LOOK, SettingsTab.WALLPAPER, SettingsTab.REFRESH),
        listOf(SettingsTab.ICONS, SettingsTab.HOME, SettingsTab.DRAWER),
        listOf(SettingsTab.GESTURES, SettingsTab.STATUS_BAR, SettingsTab.PERMISSIONS),
        listOf(SettingsTab.LANGUAGE, SettingsTab.PRESETS, SettingsTab.ABOUT),
    )
    groups.forEachIndexed { gi, group ->
        item(key = "group-$gi") {
            val p = LocalPalette.current
            Column(
                Modifier
                    .padding(vertical = 8.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(p.card)
                    .padding(vertical = 6.dp),
            ) {
                var languagePopup by remember { mutableStateOf(false) }
                if (languagePopup) {
                    ChoiceDialog(
                        "Language", listOf("system" to "System", "en" to "English", "id" to "Indonesian"), vm.prefs.language,
                        { vm.prefs.language = it },
                    ) { languagePopup = false }
                }
                group.forEachIndexed { i, t ->
                    MenuRow(t, summary(vm, t)) { if (t == SettingsTab.LANGUAGE) languagePopup = true else open(t) }
                    if (i < group.lastIndex) {
                        Box(Modifier.padding(start = 76.dp, end = 18.dp).fillMaxWidth().height(1.dp).background(p.line))
                    }
                }
            }
        }
    }
}

@Composable
private fun summary(vm: LauncherViewModel, t: SettingsTab): Pair<String, Boolean> {
    val prefs = vm.prefs
    return when (t) {
        SettingsTab.LOOK -> "${themeLabel(prefs.themeMode)}, ${if (prefs.materialYou && android.os.Build.VERSION.SDK_INT >= 31) "Material You" else tr(prefs.accent.label)}" to false
        SettingsTab.WALLPAPER -> (if (prefs.showWallpaper) "Shown" else "Hidden") to false
        SettingsTab.ICONS -> prefs.iconStyle.label to false
        SettingsTab.HOME -> tr("%d columns").format(prefs.homeColumns) to false
        SettingsTab.DRAWER -> (if (prefs.homeOnly) "Home screen only" else prefs.drawerLayout.label) to false
        SettingsTab.GESTURES -> tr("Up: %s").format(tr(prefs.swipeUp.label)) to false
        SettingsTab.STATUS_BAR -> (if (prefs.hideMatchingStatusIcons || prefs.hideStatusBarOnHome) "On" else "Off") to
            (prefs.hideMatchingStatusIcons || prefs.hideStatusBarOnHome)
        SettingsTab.PERMISSIONS -> (if (StatusIcons.canWrite(LocalContext.current)) "Ready" else "Setup needed") to false
        SettingsTab.REFRESH -> (if (prefs.refreshMode == "adaptive") "Adaptive" else "Standard") to false
        SettingsTab.PRESETS -> "Save and load" to false
        SettingsTab.HIDDEN -> "" to false
        SettingsTab.LANGUAGE -> (when (prefs.language) { "en" -> "English"; "id" -> "Indonesian"; else -> "System" }) to false
        SettingsTab.ABOUT -> "3.1.12" to false
    }
}

@Composable
private fun MenuRow(t: SettingsTab, summary: Pair<String, Boolean>, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(46.dp).clip(RoundedCornerShape(15.dp)).background(p.cardHigh),
            contentAlignment = Alignment.Center,
        ) {
            com.monodot.launcher.ui.widgets.DotSprite(t.sprite, p.fg, Modifier.size(22.dp))
        }
        Spacer(Modifier.width(14.dp))
        Text(t.label, color = p.fg, fontSize = 17.sp, modifier = Modifier.weight(1f))
        FitText(
            summary.first, color = if (summary.second) p.accent else p.fg3, maxSize = 14.sp,
            modifier = Modifier.padding(start = 8.dp).widthIn(max = 130.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text("›", color = p.fg3, fontSize = 22.sp)
    }
}

/** The Wallpaper tab: Monodot's own dot wallpapers, plus the phone's picker. */
private fun LazyListScope.wallpaperItems(vm: LauncherViewModel) {
    item { WallpaperGrid(vm) }
}

@Composable
private fun WallpaperGrid(vm: LauncherViewModel) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = vm.prefs
    val accent = LocalPalette.current.accent.toArgb()
    var choosing by remember { mutableStateOf<StockWallpaper?>(null) }
    val previews by produceState<Map<StockWallpaper, ImageBitmap>>(emptyMap(), accent, choosing == null) {
        val (sw, sh) = StockWallpaper.screenSize(context)
        val w = 240
        val h = (w * sh.toFloat() / sw).toInt()
        val out = LinkedHashMap<StockWallpaper, ImageBitmap>()
        // Cached ones show at once; the rest are drawn in the background, a few at a time.
        // Each one shows in the colour version last picked for it.
        fun pk(wp: StockWallpaper) = com.monodot.launcher.system.WallTone.pack(accent, prefs.toneFor(wp.name))
        for (wp in StockWallpaper.entries) WallpaperThumbs.get(wp, pk(wp))?.let { out[wp] = it }
        value = LinkedHashMap(out)
        for (wp in StockWallpaper.entries) {
            if (out.containsKey(wp)) continue
            val pkd = pk(wp)
            val img = withContext(Dispatchers.Default) { wp.render(w, h, pkd).asImageBitmap() }
            WallpaperThumbs.put(wp, pkd, img)
            out[wp] = img
            value = LinkedHashMap(out)
        }
    }
    var busy by remember { mutableStateOf(false) }
    // A photo picked to animate, waiting for the choice of home screen, lock screen or both.
    var photoFor by remember { mutableStateOf<String?>(null) }
    val lockNote = "Set on the lock screen. Android only animates the home screen, so the lock screen shows it still."
    fun applyLive(which: Int, save: () -> Unit, lockStill: () -> android.graphics.Bitmap?) {
        val wm = WallpaperManager.getInstance(context)
        scope.launch {
            if (which == WallpaperManager.FLAG_LOCK) {
                val ok = withContext(Dispatchers.Default) {
                    runCatching { lockStill()?.let { wm.setBitmap(it, null, true, WallpaperManager.FLAG_LOCK) } != null }.getOrDefault(false)
                }
                Toast.makeText(context, tr(if (ok) lockNote else "Couldn't set the wallpaper"), Toast.LENGTH_LONG).show()
                return@launch
            }
            withContext(Dispatchers.Default) {
                if (which and WallpaperManager.FLAG_LOCK != 0) LiveDots.shareLock(context) else LiveDots.keepLock(context, prefs.sp)
            }
            save()
            if (!prefs.showWallpaper) prefs.showWallpaper = true
            if (LiveDots.isActive(context)) Toast.makeText(context, tr("Animated wallpaper updated"), Toast.LENGTH_SHORT).show()
            else if (!LiveDots.openSetter(context)) Toast.makeText(context, tr("This phone doesn't offer animated wallpapers"), Toast.LENGTH_SHORT).show()
        }
    }
    val pickLive = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            val path = withContext(Dispatchers.IO) { LiveDots.importPicture(context, uri) }
            if (path == null) { Toast.makeText(context, tr("Couldn't open that picture"), Toast.LENGTH_SHORT).show(); return@launch }
            photoFor = path
        }
    }
    val (sw, sh) = remember { StockWallpaper.screenSize(context) }

    Column {
        Text(
            "Wallpapers made for Monodot, using your accent colour. Tap one to preview it, and switch on Animated to push, drag and flick its shapes with your finger.",
            color = p.fg3, fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
        )
        StockWallpaper.entries.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { wp ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .aspectRatio(sw.toFloat() / sh)
                                .clip(RoundedCornerShape(16.dp))
                                .background(p.card)
                                .border(1.dp, p.line, RoundedCornerShape(16.dp))
                                .clickable(enabled = !busy) { choosing = wp },
                        ) {
                            previews[wp]?.let {
                                Image(it, wp.label, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(wp.label, color = p.fg2, fontSize = 13.sp)
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Spacer(Modifier.height(8.dp))
        ActionRow("Animate a photo", "Your own picture, with Monodot dots that ripple when you tap") { pickLive.launch("image/*") }
        ActionRow("Use a photo or another wallpaper", "Opens your phone's wallpaper picker") {
            context.startSafely(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Wallpaper"))
        }
        if (!prefs.showWallpaper) {
            Text("Show wallpaper is off in Look, so the home screen hides it.", color = p.accent, fontSize = 13.sp, modifier = Modifier.padding(4.dp))
        }
    }

    val start = choosing
    if (start != null) {
        WallpaperPreview(vm, start, accent, onApply = { wp, which, tinted ->
            choosing = null
            busy = true
            scope.launch {
                val ok = withContext(Dispatchers.Default) { StockWallpaper.apply(context, wp, tinted, which) }
                busy = false
                if (ok && which and WallpaperManager.FLAG_SYSTEM != 0) {
                    val id = runCatching { WallpaperManager.getInstance(context).getWallpaperId(WallpaperManager.FLAG_SYSTEM) }.getOrDefault(-1)
                    prefs.stockWallpaper = "${wp.name}|$tinted|$id"
                }
                if (ok && !prefs.showWallpaper) prefs.showWallpaper = true
                Toast.makeText(context, tr(if (ok) "Wallpaper set" else "Couldn't set the wallpaper"), Toast.LENGTH_SHORT).show()
            }
        }, onDismiss = { choosing = null }, onApplyLive = { wp, which, tinted ->
            choosing = null
            applyLive(which, save = {
                prefs.sp.edit()
                    .putString(LiveDots.PREF_BASE, "stock")
                    .putString(LiveDots.PREF_STOCK, wp.name)
                    .putInt(LiveDots.PREF_ACCENT, tinted)
                    .putBoolean(LiveDots.PREF_MOTION, true)
                    .apply()
            }, lockStill = { wp.render(sw, sh, tinted) })
        })
    }
    photoFor?.let { path ->
        androidx.compose.ui.window.Dialog(onDismissRequest = { photoFor = null }) {
            Column(
                Modifier.clip(RoundedCornerShape(24.dp)).background(p.card).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Where should the photo go?", color = p.fg, fontSize = 17.sp)
                Text("The home screen animates it. The lock screen shows it still.", color = p.fg2, fontSize = 13.sp)
                listOf(
                    "Home screen" to WallpaperManager.FLAG_SYSTEM,
                    "Lock screen" to WallpaperManager.FLAG_LOCK,
                    "Both" to (WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK),
                ).forEach { (label, which) ->
                    PillButton(label, Modifier.fillMaxWidth(), primary = label == "Both") {
                        photoFor = null
                        applyLive(which, save = {
                            prefs.sp.edit()
                                .putString(LiveDots.PREF_BASE, "picture")
                                .putString(LiveDots.PREF_PICTURE, path)
                                .putInt(LiveDots.PREF_ACCENT, accent)
                                .apply()
                        }, lockStill = { LiveDots.decodeCover(path, sw, sh) })
                    }
                }
            }
        }
    }
}


/** Says what the blur is made from, and offers a way to use the real wallpaper picture when the phone hides it. */
@Composable
private fun BlurPictureRow(vm: LauncherViewModel) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val prefs = vm.prefs
    val source = BlurState.source
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val path = BlurState.importPicture(context, uri)
            if (path != null) prefs.blurPicture = "$path|${BlurState.wallpaperId(context)}"
        }
    }
    val askAccess = rememberWallpaperAccessRequest()
    val granted = WallpaperAccess.granted(context)
    val note = when (source) {
        BlurSource.MONODOT -> "Blurring your Monodot wallpaper. It follows whatever wallpaper you set."
        BlurSource.PHONE, BlurSource.SCREEN -> "Blurring your wallpaper. It follows whatever wallpaper you set."
        BlurSource.PICKED -> "Blurring the picture you chose."
        BlurSource.PREVIEW, BlurSource.COLOURS, BlurSource.NONE -> {
            val liveApp = BlurState.liveWallpaperApp(context)
            val why = if (liveApp != null) tr("Your wallpaper is a live wallpaper from %s, and Android keeps those private from other apps.").format(liveApp) else null
            when {
                BlurState.usingSystemBlur -> listOfNotNull(why, "The blur uses your phone's own system blur, so it follows your wallpaper by itself.").joinToString(" ")
                liveApp != null -> "$why Your phone's system blur is also switched off, so the blur can only use the wallpaper's colours. Choose the same picture to blur it exactly."
                !granted -> "Allow access so the blur can use your wallpaper and follow it from now on. Until then it uses your wallpaper's colours."
                else -> "Your phone won't share this wallpaper with apps, so the blur uses its colours. Choose the same picture to blur it exactly."
            }
        }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp)) {
        Text(note, color = p.fg3, fontSize = 13.sp)
        if (source != BlurSource.MONODOT && source != BlurSource.PHONE && !BlurState.usingSystemBlur) {
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!granted && BlurState.liveWallpaperApp(context) == null) PillButton("Allow access") { askAccess() }
                PillButton(if (source == BlurSource.PICKED) "Change picture" else "Choose picture", primary = false) { pick.launch("image/*") }
            }
        }
    }
}

/** "Light" means a thin font elsewhere, so the theme's own word is picked here. */
private fun themeLabel(m: ThemeMode): String = when (m) {
    ThemeMode.DARK -> tr("Dark")
    ThemeMode.LIGHT -> if (I18n.lang == "id") "Terang" else "Light"
    ThemeMode.SYSTEM -> tr("System")
}

/** Hidden apps: one tidy card, a row per app with a Show button. */
private fun LazyListScope.hiddenItems(vm: LauncherViewModel) {
    val prefs = vm.prefs
    val hidden = vm.apps.filter { it.key in prefs.hiddenApps }
    item {
        val p = LocalPalette.current
        Text(
            if (hidden.isEmpty()) "No hidden apps. Long-press an app to hide it." else "Hidden apps don't show on home, in the drawer or in search.",
            color = p.fg3, fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
        )
    }
    if (hidden.isNotEmpty()) item(key = "hidden-card") {
        val p = LocalPalette.current
        Column(Modifier.padding(vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(p.card).padding(vertical = 6.dp)) {
            hidden.forEachIndexed { i, app ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppIcon(app, prefs.iconStyle, prefs.iconShape, 42.dp)
                    Spacer(Modifier.width(14.dp))
                    Text(app.label, color = p.fg, fontSize = 16.sp, maxLines = 1, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    PillButton("Show", primary = false) { vm.setHidden(app, false) }
                }
                if (i < hidden.lastIndex) {
                    Box(Modifier.padding(start = 72.dp, end = 18.dp).fillMaxWidth().height(1.dp).background(p.line))
                }
            }
        }
    }
}
