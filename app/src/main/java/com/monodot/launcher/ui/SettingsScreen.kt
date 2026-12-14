package com.monodot.launcher.ui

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(vm: LauncherViewModel, onClose: () -> Unit, onAddWidget: () -> Unit, onRequestDefault: () -> Unit) {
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
    val lockOn = remember(resumeTick) { LockService.isEnabled }
    val packs by produceState(emptyList<Pair<String, String>>()) { value = withContext(Dispatchers.IO) { IconPack.installed(context) } }

    Column(Modifier.fillMaxSize().background(p.bg).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            DotMatrixText("SETTINGS", dotPitch = 3.2.dp, color = p.fg, modifier = Modifier.weight(1f, fill = false))
            Spacer(Modifier.weight(1f))
            PillButton("Done", primary = false, onClick = onClose)
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp)) {
            if (!isDefault) item {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(p.accent).clickable(onClick = onRequestDefault).padding(18.dp)
                ) {
                    Text("Set Monodot as your home app", color = p.onAccent, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text("Needed for swipe up and the home button to come back here.", color = p.onAccent.copy(alpha = 0.8f), fontSize = 13.sp)
                }
            }

            item { SectionTitle("Look") }
            item { ChoiceRow("Theme", ThemeMode.entries.map { it to it.name.lowercase().replaceFirstChar(Char::titlecase) }, prefs.themeMode) { prefs.themeMode = it } }
            item {
                Column(Modifier.padding(vertical = 8.dp, horizontal = 4.dp)) {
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
                }
            }
            item { ChoiceRow("Dot shape", DotShape.entries.map { it to it.label }, prefs.dotShape) { prefs.dotShape = it } }
            item { SwitchRow("Show wallpaper", prefs.showWallpaper) { prefs.showWallpaper = it } }
            if (prefs.showWallpaper) item {
                SliderRow("Dim wallpaper", prefs.wallpaperDim, 0f..0.9f, valueText = "${(prefs.wallpaperDim * 100).roundToInt()}%") { prefs.wallpaperDim = it }
            }
            item { SwitchRow("Widget backgrounds", prefs.widgetCards, "Circles and pills behind widgets") { prefs.widgetCards = it } }

            item { SectionTitle("Icons") }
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
            item {
                ChoiceRow(
                    "Icon pack",
                    listOf("" to "None") + packs,
                    prefs.iconPack,
                    subtitle = if (packs.isEmpty()) "Install an icon pack from the Play Store to use it here" else null,
                ) { prefs.iconPack = it }
            }
            if (prefs.iconPack.isNotBlank()) item {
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
            item { SwitchRow("Labels on home screen", prefs.homeLabels) { prefs.homeLabels = it } }

            item { SectionTitle("Home screen") }
            item { ChoiceRow("Grid columns", (3..6).map { it to "$it" }, prefs.homeColumns) { prefs.homeColumns = it } }
            item { ActionRow("Add widget", "Clock, weather, torch, search bar and Android widgets") { onAddWidget() } }
            item { ActionRow("Reset home screen", "Puts back the starting widgets and apps") { vm.resetHome() } }

            item { SectionTitle("App drawer") }
            item { ChoiceRow("Layout", DrawerLayout.entries.map { it to it.label }, prefs.drawerLayout) { prefs.drawerLayout = it } }
            if (prefs.drawerLayout == DrawerLayout.GRID) item {
                ChoiceRow("Columns", (3..6).map { it to "$it" }, prefs.drawerColumns) { prefs.drawerColumns = it }
            }
            item { SwitchRow("Labels in drawer", prefs.drawerLabels) { prefs.drawerLabels = it } }
            item { SwitchRow("Search bar at the bottom", prefs.drawerSearchBottom) { prefs.drawerSearchBottom = it } }
            item { SwitchRow("Open keyboard with the drawer", prefs.drawerAutoKeyboard) { prefs.drawerAutoKeyboard = it } }
            val hidden = vm.apps.filter { it.key in prefs.hiddenApps }
            item {
                Text(
                    if (hidden.isEmpty()) "No hidden apps. Long-press an app in the drawer to hide it." else "Hidden apps (tap to show again)",
                    color = p.fg3, fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                )
            }
            hidden.forEach { app ->
                item(key = "hidden-" + app.key) {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { vm.setHidden(app, false) }.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppIcon(app, prefs.iconStyle, prefs.iconShape, 34.dp)
                        Spacer(Modifier.width(14.dp))
                        Text(app.label, color = p.fg, fontSize = 15.sp, modifier = Modifier.weight(1f))
                        Text("Show", color = p.accent, fontSize = 14.sp)
                    }
                }
            }

            item { SectionTitle("Gestures") }
            item { ChoiceRow("Swipe up", SwipeAction.entries.map { it to it.label }, prefs.swipeUp) { prefs.swipeUp = it } }
            item { ChoiceRow("Swipe down", SwipeAction.entries.map { it to it.label }, prefs.swipeDown) { prefs.swipeDown = it } }
            item {
                ChoiceRow(
                    "Double tap", TapAction.entries.map { it to it.label }, prefs.doubleTap,
                    subtitle = if (prefs.doubleTap == TapAction.LOCK && !lockOn) "Locking needs Monodot turned on in Accessibility. It only turns the screen off." else null,
                ) { prefs.doubleTap = it }
            }
            if (prefs.doubleTap == TapAction.LOCK && !lockOn) item {
                ActionRow("Open Accessibility settings") { context.startSafely(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            }

            item { SectionTitle("Status bar") }
            item {
                SwitchRow(
                    "Hide icons your widgets already show", prefs.hideMatchingStatusIcons,
                    "With a clock widget on home, the status bar clock hides there. Same for the battery widget.",
                ) { prefs.hideMatchingStatusIcons = it }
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
                        Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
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
            item { ChoiceRow("Clock format", TimeFormat.entries.map { it to it.label }, prefs.timeFormat) { prefs.timeFormat = it } }

            item { SectionTitle("About") }
            item {
                ActionRow("Default home app", if (isDefault) "Monodot is your home app" else "Monodot isn't your home app yet") {
                    context.startSafely(HomeRole.settingsIntent())
                }
            }
            item { Text("Monodot 2.0", color = p.fg3, fontSize = 13.sp, modifier = Modifier.padding(4.dp)) }
            item { Spacer(Modifier.navigationBarsPadding().height(32.dp)) }
        }
    }
}
