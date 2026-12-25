@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.monodot.launcher.ui.widgets

import com.monodot.launcher.ui.navSafe
import com.monodot.launcher.ui.statusSafe
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.WindowInsets
import android.appwidget.AppWidgetProviderInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import com.monodot.launcher.ui.Text
import com.monodot.launcher.ui.tr
import com.monodot.launcher.ui.I18n
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.monodot.launcher.LauncherViewModel
import com.monodot.launcher.data.HomeItem
import com.monodot.launcher.data.WidgetShape
import com.monodot.launcher.data.WidgetType
import com.monodot.launcher.ui.ChoiceRow
import com.monodot.launcher.ui.LocalPalette
import com.monodot.launcher.ui.PillButton
import com.monodot.launcher.ui.SectionTitle
import com.monodot.launcher.ui.SwitchRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Built-in widget types shown in the picker, in order. */
val PICKER_TYPES = WidgetType.entries.filter { it != WidgetType.ANDROID }

/** Settings for one widget on the home screen: size, shape and its own options. */
@Composable
fun WidgetOptionsDialog(item: HomeItem, vm: LauncherViewModel, onMove: () -> Unit = {}, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val live = vm.layout.items.firstOrNull { it.id == item.id } ?: run { onDismiss(); return }
    val type = live.widget ?: run { onDismiss(); return }
    val scope = rememberCoroutineScope()
    fun set(k: String, v: String) = vm.layout.setOption(live.id, k, v)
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
            Text(type.label, color = p.fg, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            val sizes = (type.sizes + (live.w to live.h)).distinct()
            ChoiceRow("Size", sizes.map { it to "${it.first}×${it.second}" }, live.w to live.h) { (w, h) ->
                vm.layout.resize(live.id, w, h, vm.prefs.homeColumns.coerceIn(3, 6))
            }
            if (type != WidgetType.ANDROID) {
                ChoiceRow("Shape", WidgetShape.entries.map { it to it.label }, live.shape) { set("shape", it.name) }
                ChoiceRow(
                    "Theme", listOf("" to "Same as launcher", "light" to "Light mode", "dark" to "Dark mode"),
                    live.opt("theme", ""),
                ) { set("theme", it) }
            }
            // The dot picture has no text, so it has no font to pick.
            if (type != WidgetType.ANDROID && type != WidgetType.PIXEL) {
                com.monodot.launcher.ui.FontSetting(
                    "Font", com.monodot.launcher.ui.Fonts.oneWidgetChoices,
                    live.opt("font", ""), com.monodot.launcher.ui.Fonts.WIDGET,
                ) { set("font", it) }
            }
            when (type) {
                WidgetType.DIGITAL_CLOCK -> {
                    SwitchRow("Show seconds", live.opt("seconds", "0") == "1") { set("seconds", if (it) "1" else "0") }
                    SwitchRow("Show date", live.opt("date", "1") == "1") { set("date", if (it) "1" else "0") }
                }
                WidgetType.ANALOG_CLOCK -> SwitchRow("Second dot", live.opt("seconds", "1") == "1") { set("seconds", if (it) "1" else "0") }
                WidgetType.BATTERY -> {
                    val wide = live.h == 1 && live.w >= 2
                    ChoiceRow("Style", listOf("ring" to "Ring", "bar" to "Bar", "cell" to "Battery"), live.opt("style", if (wide) "bar" else "ring")) { set("style", it) }
                    SwitchRow("Show label", live.opt("label", "1") == "1") { set("label", if (it) "1" else "0") }
                    SwitchRow("Show % sign", live.opt("pct", if (wide) "1" else "0") == "1") { set("pct", if (it) "1" else "0") }
                    ChoiceRow("While charging", listOf("bolt" to "Bolt", "pulse" to "Pulse", "none" to "Nothing"), live.opt("charge", "bolt")) { set("charge", it) }
                }
                WidgetType.CALENDAR -> SwitchRow("Week starts on Monday", live.opt("monday", "1") == "1") { set("monday", if (it) "1" else "0") }
                WidgetType.WEATHER -> {
                    Spacer(Modifier.height(8.dp))
                    WeatherPlacePicker(vm)
                    SwitchRow("Show city name", live.opt("city", "1") == "1") { set("city", if (it) "1" else "0") }
                    SwitchRow("Fahrenheit", vm.prefs.weatherFahrenheit) { vm.prefs.weatherFahrenheit = it }
                    Text("Weather comes from Open-Meteo for the place you pick.", color = p.fg3, fontSize = 12.sp)
                }
                WidgetType.PROGRESS -> ChoiceRow("Show progress of", listOf("tap" to "Tap to change") + PROGRESS_MODES, live.opt("pick", "tap")) { set("pick", it) }
                WidgetType.WORLD_CLOCK -> ChoiceRow("City", WORLD_CITIES.map { it.second to it.first }, live.opt("tz", "Europe/London")) { set("tz", it) }
                WidgetType.SHORTCUT -> ChoiceRow("Opens", SHORTCUT_PANELS, live.opt("panel", "wifi")) { set("panel", it) }
                WidgetType.PIXEL -> {
                    val context = LocalContext.current
                    // A new picture waits in the crop screen until it's confirmed; adjusting keeps the current one.
                    var cropping by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
                    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
                        if (uri != null) scope.launch {
                            val path = PixelArt.import(context, uri, live.id)
                            if (path != null) cropping = path to true
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    PillButton(if (live.opt("img", "").isBlank()) "Choose a picture or GIF" else "Change picture", Modifier.fillMaxWidth()) {
                        pick.launch("image/*")
                    }
                    if (live.opt("img", "").isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        PillButton("Adjust crop", Modifier.fillMaxWidth(), primary = false) { cropping = live.opt("img", "") to false }
                    }
                    cropping?.let { (path, isNew) ->
                        val dots = (live.opt("dots", "14").toIntOrNull() ?: 14).coerceIn(8, 36)
                        PixelCropDialog(
                            path = path,
                            w = live.w, h = live.h,
                            round = widgetShape(live, live.w, live.h) == androidx.compose.foundation.shape.CircleShape,
                            density = dots,
                            mono = live.opt("mono", "0") == "1",
                            start = if (isNew) null else PixelArt.Crop.parse(live.opt("crop", "")),
                            onDone = { crop ->
                                val old = live.opt("img", "")
                                set("crop", crop.save())
                                set("fit", "crop")
                                if (isNew) { set("img", path); if (old != path) PixelArt.delete(old) }
                                cropping = null
                            },
                            onCancel = {
                                if (isNew) PixelArt.delete(path)
                                cropping = null
                            },
                        )
                    }
                    // Dots across one home screen cell, from big and bold up to 36x36 like the icons.
                    val dots = (live.opt("dots", "14").toIntOrNull() ?: 14).coerceIn(8, 36)
                    com.monodot.launcher.ui.SliderRow("Dot detail", dots.toFloat(), 8f..36f, steps = 13, valueText = "$dots×$dots") {
                        val n = (kotlin.math.round(it / 2f) * 2).toInt().coerceIn(8, 36)
                        if (n != dots) set("dots", n.toString())
                    }
                    // Lifts dim pictures (or tones down bright ones) without changing their colours.
                    val bright = (live.opt("bright", "100").toIntOrNull() ?: 100).coerceIn(50, 200)
                    com.monodot.launcher.ui.SliderRow("Brightness", bright.toFloat(), 50f..200f, steps = 14, valueText = "$bright%") {
                        val n = ((kotlin.math.round(it / 10f) * 10).toInt()).coerceIn(50, 200)
                        if (n != bright) set("bright", n.toString())
                    }
                    ChoiceRow("Picture", listOf("stretch" to "Stretch to fit", "crop" to "Crop to fill"), live.opt("fit", "stretch")) { set("fit", it) }
                    ChoiceRow("Colours", listOf("0" to "Picture", "1" to "Mono"), live.opt("mono", "0")) { set("mono", it) }
                    SwitchRow("Play GIFs", live.opt("play", "1") == "1") { set("play", if (it) "1" else "0") }
                }
                WidgetType.SEARCH -> {
                    ChoiceRow("Searches with", listOf("apps" to "Monodot", "google" to "Google"), live.opt("engine", "apps")) { set("engine", it) }
                    var hint by remember { mutableStateOf(live.opt("hint", "")) }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = hint, onValueChange = { hint = it; set("hint", it) }, singleLine = true,
                        label = { Text("Text in the bar (optional)") }, modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = p.fg, unfocusedBorderColor = p.line, focusedTextColor = p.fg,
                            unfocusedTextColor = p.fg, focusedLabelColor = p.fg2, unfocusedLabelColor = p.fg3, cursorColor = p.accent,
                        ),
                    )
                }
                else -> Unit
            }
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

/** Full-screen list of widgets to add: Monodot's own, then the phone's Android widgets. */
@Composable
fun WidgetPicker(
    vm: LauncherViewModel,
    onPickBuiltin: (WidgetType) -> Unit,
    onPickAndroid: (AppWidgetProviderInfo) -> Unit,
    onClose: () -> Unit,
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val providers by produceState(emptyList<AppWidgetProviderInfo>()) {
        value = withContext(Dispatchers.IO) {
            val um = context.getSystemService(android.os.UserManager::class.java)
            val profiles = runCatching { um.userProfiles }.getOrDefault(listOf(android.os.Process.myUserHandle()))
            profiles.flatMap { runCatching { vm.widgetManager.getInstalledProvidersForProfile(it) }.getOrDefault(emptyList()) }
                .sortedWith(compareBy({ vm.providerLabel(it.provider).lowercase() }, { it.loadLabel(context.packageManager).lowercase() }))
        }
    }
    val cell = 64.dp
    Column(Modifier.fillMaxSize().background(p.bg).windowInsetsPadding(WindowInsets.statusSafe)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Add widget", color = p.fg, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            PillButton("Close", primary = false, onClick = onClose)
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp, vertical = 4.dp)) {
            item { SectionTitle("Monodot") }
            items(PICKER_TYPES) { type ->
                val (w, h) = type.sizes.first()
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).clickable { onPickBuiltin(type) }.padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(cell * 2 + 8.dp).height(cell * minOf(h, 2)), contentAlignment = Alignment.Center) {
                        val pw = cell * minOf(w, 2); val ph = cell * minOf(h, 2)
                        BuiltinWidget(
                            HomeItem(-1, widget = type, w = minOf(w, 2), h = minOf(h, 2)), minOf(w, 2), minOf(h, 2), vm,
                            onLongPress = {}, onOpenOptions = {}, onOpenSearch = {},
                            modifier = Modifier.size(pw - 6.dp, ph - 6.dp),
                        )
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(type.label, color = p.fg, fontSize = 16.sp)
                        Text(type.sizes.joinToString("  ") { "${it.first}×${it.second}" }, color = p.fg3, fontSize = 12.sp)
                    }
                }
            }
            item { SectionTitle("Android widgets") }
            if (providers.isEmpty()) item { Text("Loading…", color = p.fg3, fontSize = 14.sp) }
            items(providers, key = { it.provider.flattenToString() + it.profile.hashCode() }) { info ->
                val preview by produceState<ImageBitmap?>(null, info) {
                    value = withContext(Dispatchers.IO) {
                        runCatching {
                            val d = info.loadPreviewImage(context, context.resources.displayMetrics.densityDpi)
                                ?: info.loadIcon(context, context.resources.displayMetrics.densityDpi)
                            val wpx = d.intrinsicWidth.coerceIn(1, 480); val hpx = d.intrinsicHeight.coerceIn(1, 480)
                            val b = Bitmap.createBitmap(wpx, hpx, Bitmap.Config.ARGB_8888)
                            d.setBounds(0, 0, wpx, hpx); d.draw(Canvas(b)); b.asImageBitmap()
                        }.getOrNull()
                    }
                }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).clickable { onPickAndroid(info) }.padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(cell * 2 + 8.dp).height(cell), contentAlignment = Alignment.Center) {
                        preview?.let { Image(it, null, Modifier.fillMaxSize()) }
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(info.loadLabel(context.packageManager), color = p.fg, fontSize = 16.sp)
                        Text(vm.providerLabel(info.provider), color = p.fg3, fontSize = 12.sp)
                    }
                }
            }
            item { Spacer(Modifier.windowInsetsPadding(WindowInsets.navSafe).height(24.dp)) }
        }
    }
}


/** Type a city, pick the right one from the list, and see it on a map before trusting the weather. */
@Composable
private fun WeatherPlacePicker(vm: LauncherViewModel) {
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    var query by remember { mutableStateOf(vm.prefs.weatherCity) }
    var typed by remember { mutableStateOf(false) }
    var current by remember { mutableStateOf(vm.weather.chosen) }
    var results by remember { mutableStateOf<List<com.monodot.launcher.system.Place>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    // The place for a city saved before this version, found once so the map can show it.
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (current == null && vm.prefs.weatherCity.isNotBlank()) {
            runCatching { vm.weather.search(vm.prefs.weatherCity) }.getOrNull()?.firstOrNull()?.let {
                if (current == null) { vm.weather.choose(it); current = it }
            }
        }
    }
    androidx.compose.runtime.LaunchedEffect(query, typed) {
        val q = query.trim()
        if (!typed || q.length < 2) { results = emptyList(); searching = false; failed = false; return@LaunchedEffect }
        kotlinx.coroutines.delay(400)
        searching = true; failed = false
        val r = runCatching { vm.weather.search(q) }
        results = r.getOrDefault(emptyList())
        failed = r.isFailure
        searching = false
    }
    OutlinedTextField(
        value = query, onValueChange = { query = it; typed = true }, singleLine = true,
        label = { Text("Search for your city") }, modifier = Modifier.fillMaxWidth(),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = p.fg, unfocusedBorderColor = p.line, focusedTextColor = p.fg,
            unfocusedTextColor = p.fg, focusedLabelColor = p.fg2, unfocusedLabelColor = p.fg3, cursorColor = p.accent,
        ),
    )
    if (typed && query.trim().length >= 2) {
        Spacer(Modifier.height(6.dp))
        when {
            searching && results.isEmpty() -> Text("Searching…", color = p.fg3, fontSize = 13.sp, modifier = Modifier.padding(8.dp))
            failed -> Text("Couldn't search right now. Check your connection.", color = p.fg3, fontSize = 13.sp, modifier = Modifier.padding(8.dp))
            results.isEmpty() -> Text("No places with that name.", color = p.fg3, fontSize = 13.sp, modifier = Modifier.padding(8.dp))
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.cardHigh)) {
            results.forEach { place ->
                Column(
                    Modifier.fillMaxWidth()
                        .clickable {
                            vm.weather.choose(place)
                            current = place
                            typed = false
                            query = place.name
                            results = emptyList()
                            focus.clearFocus()
                            scope.launch { vm.weather.refresh(force = true) }
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Text(place.name, color = p.fg, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    if (place.where.isNotBlank()) Text(place.where, color = p.fg3, fontSize = 12.sp)
                }
            }
        }
    }
    current?.let { place ->
        Spacer(Modifier.height(12.dp))
        Text("Showing weather for", color = p.fg3, fontSize = 12.sp)
        Text(place.label, color = p.fg, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        PlaceMap(place.lat, place.lon, Modifier.fillMaxWidth().height(190.dp))
        Spacer(Modifier.height(4.dp))
    }
}
