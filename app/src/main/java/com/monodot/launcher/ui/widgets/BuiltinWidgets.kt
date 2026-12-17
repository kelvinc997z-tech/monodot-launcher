package com.monodot.launcher.ui.widgets

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import android.provider.Settings
import android.text.format.DateFormat
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.monodot.launcher.ui.Text
import com.monodot.launcher.ui.TapTrack
import com.monodot.launcher.ui.trackTap
import com.monodot.launcher.ui.tr
import com.monodot.launcher.ui.I18n
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.monodot.launcher.LauncherViewModel
import com.monodot.launcher.data.HomeItem
import com.monodot.launcher.data.TimeFormat
import com.monodot.launcher.data.WidgetShape
import com.monodot.launcher.data.WidgetType
import com.monodot.launcher.system.AutoRotate
import com.monodot.launcher.system.Sky
import com.monodot.launcher.system.WeatherState
import com.monodot.launcher.system.readStorage
import com.monodot.launcher.system.rememberAutoRotate
import com.monodot.launcher.system.rememberBattery
import com.monodot.launcher.system.rememberNow
import com.monodot.launcher.system.rememberTorch
import com.monodot.launcher.system.shortText
import com.monodot.launcher.system.startSafely
import com.monodot.launcher.ui.DotFont
import com.monodot.launcher.ui.DotMatrixText
import com.monodot.launcher.ui.LocalDotShape
import com.monodot.launcher.ui.LocalPalette
import com.monodot.launcher.ui.YouColors
import com.monodot.launcher.ui.withMode
import com.monodot.launcher.ui.drawDot
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Colours for content inside a widget (they flip when a toggle widget is switched on). */
@Immutable
data class WColors(val fg: Color, val fg2: Color, val off: Color, val accent: Color)

val LocalW = staticCompositionLocalOf { WColors(Color.White, Color.Gray, Color.DarkGray, Color.Red) }

/** Cities for the world clock widget. */
val WORLD_CITIES = listOf(
    "London" to "Europe/London", "New York" to "America/New_York", "Los Angeles" to "America/Los_Angeles",
    "Paris" to "Europe/Paris", "Berlin" to "Europe/Berlin", "Dubai" to "Asia/Dubai", "Mumbai" to "Asia/Kolkata",
    "Singapore" to "Asia/Singapore", "Jakarta" to "Asia/Jakarta", "Hong Kong" to "Asia/Hong_Kong",
    "Tokyo" to "Asia/Tokyo", "Seoul" to "Asia/Seoul", "Sydney" to "Australia/Sydney", "Sao Paulo" to "America/Sao_Paulo",
)

val SHORTCUT_PANELS = listOf("wifi" to "Wi-Fi", "internet" to "Internet", "volume" to "Volume", "bluetooth" to "Bluetooth")
val PROGRESS_MODES = listOf("day" to "Day", "week" to "Week", "month" to "Month", "year" to "Year")

/** The background shape a widget gets for its size and shape setting; null means no background. */
/** The shape a widget's frame is cut to, so dots inside can follow its curve. Null when there's no frame. */
val LocalFrameShape = androidx.compose.runtime.staticCompositionLocalOf<Shape?> { null }

fun widgetShape(item: HomeItem, w: Int, h: Int): Shape? {
    val round = RoundedCornerShape(28.dp)
    val pill = RoundedCornerShape(50)
    return when (item.shape) {
        WidgetShape.NONE -> null
        WidgetShape.CIRCLE -> if (w == h) CircleShape else pill
        WidgetShape.SQUARE -> round
        WidgetShape.AUTO -> when {
            w == 1 && h == 1 -> CircleShape
            h == 1 -> pill
            w == h && item.widget in setOf(WidgetType.AUTO_ROTATE, WidgetType.ANALOG_CLOCK, WidgetType.BATTERY, WidgetType.WEATHER) -> CircleShape
            else -> round
        }
    }
}

private fun contrast(c: Color): Color = if (0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue > 0.55f) Color.Black else Color.White

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WidgetFrame(
    item: HomeItem,
    w: Int,
    h: Int,
    cards: Boolean,
    onClick: (() -> Unit)?,
    onLongPress: (() -> Unit)?,
    modifier: Modifier = Modifier,
    fill: Color? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val p = LocalPalette.current
    val haptics = LocalHapticFeedback.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale = animateFloatAsState(if (pressed) 0.94f else 1f, spring(0.6f, Spring.StiffnessMedium), label = "w")
    val base = widgetShape(item, w, h)
    val shape: Shape? = when {
        fill != null -> base ?: widgetShape(item.copy(options = item.options - "shape"), w, h)
        !cards && item.shape == WidgetShape.AUTO -> null
        else -> base
    }
    val bg = fill ?: p.card
    val colors = if (fill != null) {
        val f = contrast(fill)
        WColors(f, f.copy(alpha = 0.7f), f.copy(alpha = 0.18f), f)
    } else WColors(p.fg, p.fg2, p.dotOff, p.accent)
    val tap = remember { TapTrack() }
    Box(
        modifier
            .graphicsLayer { val k = scale.value; scaleX = k; scaleY = k }
            .then(if (shape != null) Modifier.clip(shape).background(bg) else Modifier)
            .trackTap(tap)
            .combinedClickable(
                interactionSource = source,
                indication = null,
                onClick = { if (tap.allows()) onClick?.invoke() },
                onLongClick = onLongPress?.let { act ->
                    {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        act()
                    }
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalW provides colors, LocalFrameShape provides shape) { content() }
    }
}

@Composable
private fun Label(text: String, size: TextUnit, color: Color = LocalW.current.fg2, weight: FontWeight = FontWeight.Medium, modifier: Modifier = Modifier) {
    if (com.monodot.launcher.ui.LocalWidgetDots.current) { DotLabel(text, size, color, modifier); return }
    Text(
        text, color = color, fontSize = size, fontWeight = weight, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        fontFamily = com.monodot.launcher.ui.LocalWidgetFont.current ?: com.monodot.launcher.ui.LocalAppFont.current, modifier = modifier,
    )
}

/** Small text drawn in dots, about as tall as the [size] text it stands in for, shortened to fit. */
@Composable
private fun DotLabel(text: String, size: TextUnit, color: Color, modifier: Modifier) {
    val clean = remember(text, I18n.lang) { com.monodot.launcher.ui.DotFont.sanitize(tr(text)) }
    if (clean.isEmpty()) return
    val pitch = (size.value * 0.16f).coerceIn(1.4f, 3.2f).dp
    androidx.compose.foundation.layout.BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val fitted = remember(clean, maxWidth, pitch) {
            val cols = if (maxWidth == Dp.Infinity) Int.MAX_VALUE else (maxWidth / pitch).toInt()
            com.monodot.launcher.ui.DotFont.fit(clean, cols)
        }
        com.monodot.launcher.ui.DotMatrixText(fitted, dotPitch = pitch, color = color, dotRatio = 0.82f)
    }
}

/** Dot text scaled to fit [maxW] x [maxH]. */
@Composable
private fun FitDots(text: String, maxW: Dp, maxH: Dp, color: Color = LocalW.current.fg, maxPitch: Dp = 12.dp, animate: Boolean = true) {
    // Big numbers and dot words always stay dots; the widget font is for the small text under them.
    val laid = remember(text) { DotFont.layout(text) }
    val cols = laid.columns.coerceAtLeast(1)
    val pitch = min(min(maxW / cols, maxH / laid.rows), maxPitch)
    DotMatrixText(text, dotPitch = pitch, color = color, animate = animate)
}


fun is24(vm: LauncherViewModel, context: Context) = when (vm.prefs.timeFormat) {
    TimeFormat.H24 -> true
    TimeFormat.H12 -> false
    TimeFormat.SYSTEM -> DateFormat.is24HourFormat(context)
}

private fun cal(now: Long, tz: TimeZone? = null) = Calendar.getInstance().apply {
    if (tz != null) timeZone = tz
    timeInMillis = now
}

private fun hourText(c: Calendar, is24: Boolean): Int {
    val h = c.get(Calendar.HOUR_OF_DAY)
    return if (is24) h else (h % 12).let { if (it == 0) 12 else it }
}

private fun weekdayShort(c: Calendar) = c.getDisplayName(Calendar.DAY_OF_WEEK, Calendar.SHORT, I18n.locale)?.uppercase() ?: ""
private fun monthShort(c: Calendar) = c.getDisplayName(Calendar.MONTH, Calendar.SHORT, I18n.locale)?.uppercase() ?: ""
private fun monthLong(c: Calendar) = c.getDisplayName(Calendar.MONTH, Calendar.LONG, I18n.locale) ?: ""
private fun weekdayLong(c: Calendar) = c.getDisplayName(Calendar.DAY_OF_WEEK, Calendar.LONG, I18n.locale) ?: ""

/** One built-in widget, sized by the caller. */
@Composable
fun BuiltinWidget(
    item: HomeItem,
    w: Int,
    h: Int,
    vm: LauncherViewModel,
    onLongPress: (() -> Unit)?,
    onOpenOptions: () -> Unit,
    onOpenSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val cards = vm.prefs.widgetCards
    val type = item.widget ?: return
    val own = item.opt("font", "")
    val appFont = com.monodot.launcher.ui.LocalAppFont.current
    val rev = com.monodot.launcher.ui.Fonts.revision.intValue
    val font = if (own.isEmpty()) com.monodot.launcher.ui.LocalWidgetFont.current
        else remember(own, appFont, rev) { com.monodot.launcher.ui.Fonts.widgetFamily(context, own, appFont) }
    val dots = if (own.isEmpty()) com.monodot.launcher.ui.LocalWidgetDots.current else own == "dots"
    // A widget can be light or dark on its own, whatever the rest of the launcher uses.
    val base = LocalPalette.current
    val mode = when (item.opt("theme", "")) { "light" -> false; "dark" -> true; else -> null }
    val pal = if (mode == null) base else remember(base, mode, YouColors.seed) { base.withMode(mode, vm.prefs) }
    CompositionLocalProvider(
        LocalPalette provides pal,
        com.monodot.launcher.ui.LocalWidgetFont provides font,
        com.monodot.launcher.ui.LocalWidgetDots provides dots,
    ) { BuiltinWidgetBody(item, w, h, vm, onLongPress, onOpenOptions, onOpenSearch, modifier, type) }
}

@Composable
private fun BuiltinWidgetBody(
    item: HomeItem, w: Int, h: Int, vm: LauncherViewModel, onLongPress: (() -> Unit)?, onOpenOptions: () -> Unit,
    onOpenSearch: () -> Unit, modifier: Modifier, type: WidgetType,
) {
    val context = LocalContext.current
    val cards = vm.prefs.widgetCards
    when (type) {
        WidgetType.DIGITAL_CLOCK -> WidgetFrame(item, w, h, cards, { context.startSafely(Intent(AlarmClock.ACTION_SHOW_ALARMS)) }, onLongPress, modifier) {
            DigitalClock(item, w, h, is24(vm, context))
        }
        WidgetType.ANALOG_CLOCK -> WidgetFrame(item, w, h, cards, { context.startSafely(Intent(AlarmClock.ACTION_SHOW_ALARMS)) }, onLongPress, modifier) {
            AnalogClock(item.opt("seconds", "1") == "1", Modifier.fillMaxSize().padding(if (w == 1) 8.dp else 14.dp))
        }
        WidgetType.DATE -> WidgetFrame(item, w, h, cards, { openCalendar(context) }, onLongPress, modifier) { DateWidget(w, h) }
        WidgetType.CALENDAR -> WidgetFrame(item, w, h, cards, { openCalendar(context) }, onLongPress, modifier) {
            MonthWidget(w, item.opt("monday", "1") == "1")
        }
        WidgetType.WEATHER -> {
            val state by vm.weather.state.collectAsState()
            val scope = rememberCoroutineScope()
            val now by rememberNow()
            val tick = now / (10 * 60_000L)
            LaunchedEffect(vm.prefs.weatherCity, tick) { vm.weather.refresh() }
            WidgetFrame(item, w, h, cards, {
                if (state is WeatherState.Ready) scope.launch { vm.weather.refresh(force = true) } else onOpenOptions()
            }, onLongPress, modifier) {
                WeatherWidget(state, w, h, vm.prefs.weatherFahrenheit, if (item.opt("city", "1") == "1") vm.weather.displayCity else "")
            }
        }
        WidgetType.BATTERY -> WidgetFrame(item, w, h, cards, { context.startSafely(Intent(Intent.ACTION_POWER_USAGE_SUMMARY)) }, onLongPress, modifier) {
            BatteryWidget(item, w, h)
        }
        WidgetType.TORCH -> {
            val torch = rememberTorch()
            WidgetFrame(item, w, h, cards, { torch.toggle(context) }, onLongPress, modifier, fill = if (torch.on) LocalPalette.current.accent else null) {
                ToggleContent(Sprites.TORCH, "Torch", if (torch.on) "On" else "Off", w, h)
            }
        }
        WidgetType.AUTO_ROTATE -> {
            val on by rememberAutoRotate()
            WidgetFrame(item, w, h, cards, { AutoRotate.toggle(context) }, onLongPress, modifier, fill = if (on) LocalPalette.current.fg else null) {
                ToggleContent(Sprites.ROTATE, "Auto-rotate", if (on) "On" else "Off", w, h)
            }
        }
        WidgetType.PROGRESS -> {
            // "Tap to change" cycles day, week, month and year; any other choice stays fixed.
            val pick = item.opt("pick", "tap")
            val mode = if (pick == "tap") item.opt("mode", "day") else pick
            WidgetFrame(item, w, h, cards, {
                if (pick == "tap") {
                    val i = PROGRESS_MODES.indexOfFirst { it.first == mode }
                    vm.layout.setOption(item.id, "mode", PROGRESS_MODES[(i + 1) % PROGRESS_MODES.size].first)
                }
            }, onLongPress, modifier) {
                androidx.compose.animation.Crossfade(mode, animationSpec = tween(280), label = "progressMode") { m -> ProgressWidget(m, w, h) }
            }
        }
        WidgetType.WORLD_CLOCK -> WidgetFrame(item, w, h, cards, { context.startSafely(Intent(AlarmClock.ACTION_SHOW_ALARMS)) }, onLongPress, modifier) {
            WorldClock(item.opt("tz", "Europe/London"), w, is24(vm, context))
        }
        WidgetType.SHORTCUT -> {
            val panel = item.opt("panel", "wifi")
            WidgetFrame(item, w, h, cards, { openPanel(context, panel) }, onLongPress, modifier) { ShortcutWidget(panel, w) }
        }
        WidgetType.STORAGE -> WidgetFrame(item, w, h, cards, { context.startSafely(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)) }, onLongPress, modifier) {
            StorageWidget(w)
        }
        WidgetType.SEARCH -> {
            val google = item.opt("engine", "apps") == "google"
            WidgetFrame(item, w, h, cards, { if (google) vm.openGoogleSearch() else onOpenSearch() }, onLongPress, modifier) {
                SearchWidget(google, w, item.opt("hint", ""))
            }
        }
        WidgetType.PIXEL -> {
            val path = item.opt("img", "").ifBlank { null }
            WidgetFrame(item, w, h, cards, { if (path == null) onOpenOptions() }, onLongPress, modifier) {
                PixelWidget(
                    path, w, h,
                    density = item.opt("dots", "14").toIntOrNull() ?: 14,
                    mono = item.opt("mono", "0") == "1",
                    play = item.opt("play", "1") == "1",
                    focus = false,
                    stretch = item.opt("fit", "stretch") == "stretch",
                    bright = (item.opt("bright", "100").toIntOrNull() ?: 100).coerceIn(50, 200) / 100f,
                    crop = if (item.opt("fit", "stretch") == "crop") PixelArt.Crop.parse(item.opt("crop", "")) else null,
                )
            }
        }
        WidgetType.ANDROID -> Unit
    }
}

private fun openCalendar(context: Context) {
    val uri = Uri.parse("content://com.android.calendar/time/${System.currentTimeMillis()}")
    if (!context.startSafely(Intent(Intent.ACTION_VIEW, uri))) {
        context.startSafely(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR))
    }
}

private fun openPanel(context: Context, panel: String) {
    val q = Build.VERSION.SDK_INT >= 29
    val intent = when (panel) {
        "wifi" -> Intent(if (q) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS)
        "internet" -> Intent(if (q) Settings.Panel.ACTION_INTERNET_CONNECTIVITY else Settings.ACTION_WIRELESS_SETTINGS)
        "volume" -> Intent(if (q) Settings.Panel.ACTION_VOLUME else Settings.ACTION_SOUND_SETTINGS)
        else -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
    }
    if (!context.startSafely(intent)) context.startSafely(Intent(Settings.ACTION_SETTINGS))
}

// ---------------------------------------------------------------------------------------------

@Composable
private fun DigitalClock(item: HomeItem, w: Int, h: Int, is24: Boolean) {
    val now by rememberNow()
    val c = cal(now)
    val hh = "%02d".format(hourText(c, is24))
    val mm = "%02d".format(c.get(Calendar.MINUTE))
    val ss = "%02d".format(c.get(Calendar.SECOND))
    val seconds = item.opt("seconds", "0") == "1"
    val showDate = item.opt("date", "1") == "1"
    val col = LocalW.current
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
        val maxWidth = this.maxWidth; val maxHeight = this.maxHeight
        if (w == h && w >= 2) {
            // Stacked: hours over minutes.
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                val lineH = maxHeight * (if (showDate) 0.36f else 0.44f)
                FitDots(hh, maxWidth, lineH, col.fg, 20.dp)
                Spacer(Modifier.height(maxHeight * 0.05f))
                FitDots(mm, maxWidth, lineH, if (seconds) col.accent else col.fg, 20.dp)
                if (showDate) {
                    Spacer(Modifier.height(maxHeight * 0.06f))
                    FitDots("${weekdayShort(c)} ${c.get(Calendar.DAY_OF_MONTH)}", maxWidth, maxHeight * 0.1f, col.fg2, 3.dp)
                }
            }
        } else {
            val text = if (seconds && h >= 2) "$hh:$mm:$ss" else "$hh:$mm"
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                val dateRow = showDate && h >= 2
                FitDots(text, maxWidth, if (dateRow) maxHeight * 0.66f else maxHeight * 0.8f, col.fg, 16.dp)
                if (dateRow) {
                    Spacer(Modifier.height(maxHeight * 0.08f))
                    FitDots("${weekdayShort(c)} ${c.get(Calendar.DAY_OF_MONTH)} ${monthShort(c)}", maxWidth * 0.8f, maxHeight * 0.14f, col.fg2, 3.5.dp)
                }
            }
        }
    }
}

@Composable
private fun AnalogClock(seconds: Boolean, modifier: Modifier) {
    val now by rememberNow()
    val c = cal(now)
    val col = LocalW.current
    val shape = LocalDotShape.current
    Canvas(modifier) {
        val r = size.minDimension / 2f
        val ctr = center
        for (i in 0 until 12) {
            val a = 2 * PI * i / 12 - PI / 2
            val big = i % 3 == 0
            val pos = Offset(ctr.x + (r * 0.9f * cos(a)).toFloat(), ctr.y + (r * 0.9f * sin(a)).toFloat())
            drawDot(shape, if (big) col.fg else col.fg2.copy(alpha = 0.5f), pos, r * if (big) 0.055f else 0.035f)
        }
        fun hand(angle: Double, len: Float, dots: Int, color: Color, rad: Float) {
            for (k in 1..dots) {
                val d = len * k / dots
                drawDot(shape, color, Offset(ctr.x + (d * cos(angle)).toFloat(), ctr.y + (d * sin(angle)).toFloat()), rad)
            }
        }
        val min = c.get(Calendar.MINUTE) + c.get(Calendar.SECOND) / 60.0
        val hr = (c.get(Calendar.HOUR) + min / 60.0)
        hand(2 * PI * hr / 12 - PI / 2, r * 0.48f, 5, col.fg, r * 0.05f)
        hand(2 * PI * min / 60 - PI / 2, r * 0.72f, 8, col.fg, r * 0.04f)
        if (seconds) {
            val sa = 2 * PI * c.get(Calendar.SECOND) / 60 - PI / 2
            drawDot(shape, col.accent, Offset(ctr.x + (r * 0.74f * cos(sa)).toFloat(), ctr.y + (r * 0.74f * sin(sa)).toFloat()), r * 0.05f)
        }
        drawDot(shape, col.accent, ctr, r * 0.06f)
    }
}

@Composable
private fun DateWidget(w: Int, h: Int) {
    val now by rememberNow()
    val c = cal(now)
    val col = LocalW.current
    val day = c.get(Calendar.DAY_OF_MONTH).toString()
    BoxWithConstraints(Modifier.fillMaxSize().padding(10.dp), contentAlignment = Alignment.Center) {
        val maxWidth = this.maxWidth; val maxHeight = this.maxHeight
        val small = (maxHeight.value * if (h == 1 && w == 1) 0.15f else 0.12f).coerceIn(9f, 16f).sp
        when {
            w >= 2 && h == 1 -> Row(verticalAlignment = Alignment.CenterVertically) {
                FitDots(day, maxWidth * 0.4f, maxHeight * 0.62f, col.fg, 9.dp)
                Spacer(Modifier.width(10.dp))
                Column {
                    Label(weekdayLong(c), small, col.accent)
                    Label(monthLong(c), small, col.fg2)
                }
            }
            else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Label(if (w >= 2) weekdayLong(c) else weekdayShort(c), small, col.accent)
                Spacer(Modifier.height(maxHeight * 0.04f))
                FitDots(day, maxWidth * 0.7f, maxHeight * 0.45f, col.fg, 12.dp)
                if (w >= 2 || h >= 2) {
                    Spacer(Modifier.height(maxHeight * 0.04f))
                    Label(monthLong(c), small, col.fg2)
                }
            }
        }
    }
}

@Composable
private fun MonthWidget(w: Int, mondayFirst: Boolean) {
    val now by rememberNow()
    val today = cal(now)
    val col = LocalW.current
    val p = LocalPalette.current
    val first = (today.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, 1) }
    val daysIn = today.getActualMaximum(Calendar.DAY_OF_MONTH)
    val startDow = first.get(Calendar.DAY_OF_WEEK) // 1 = Sunday
    val offset = if (mondayFirst) (startDow + 5) % 7 else startDow - 1
    val heads = if (I18n.lang == "id") { if (mondayFirst) listOf("S", "S", "R", "K", "J", "S", "M") else listOf("M", "S", "S", "R", "K", "J", "S") }
        else if (mondayFirst) listOf("M", "T", "W", "T", "F", "S", "S") else listOf("S", "M", "T", "W", "T", "F", "S")
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp)) {
        val maxWidth = this.maxWidth; val maxHeight = this.maxHeight
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            if (w >= 4) {
                Column(Modifier.fillMaxHeight().weight(0.8f), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Label(weekdayLong(today), 13.sp, col.accent)
                    Spacer(Modifier.height(6.dp))
                    FitDots(today.get(Calendar.DAY_OF_MONTH).toString(), maxWidth * 0.3f, maxHeight * 0.45f, col.fg, 10.dp)
                    Spacer(Modifier.height(6.dp))
                    Label(monthLong(today), 13.sp, col.fg2)
                }
                Spacer(Modifier.width(8.dp))
            }
            Column(Modifier.fillMaxHeight().weight(1.2f), verticalArrangement = Arrangement.SpaceEvenly) {
                if (w < 4) Label(monthLong(today), 11.sp, col.fg, FontWeight.SemiBold, Modifier.fillMaxWidth())
                val rows = (offset + daysIn + 6) / 7
                val fs = (maxHeight.value / (rows + 2) * 0.55f).coerceIn(7f, 12f).sp
                Row(Modifier.fillMaxWidth()) { heads.forEach { Label(it, fs, col.fg2.copy(alpha = 0.6f), modifier = Modifier.weight(1f)) } }
                for (r in 0 until rows) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        for (d in 0 until 7) {
                            val n = r * 7 + d - offset + 1
                            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                if (n in 1..daysIn) {
                                    val isToday = n == today.get(Calendar.DAY_OF_MONTH)
                                    Box(
                                        Modifier.size((fs.value * 1.9f).dp).then(if (isToday) Modifier.clip(CircleShape).background(col.accent) else Modifier),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Label(n.toString(), fs, if (isToday) p.onAccent else col.fg, if (isToday) FontWeight.Bold else FontWeight.Normal)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun skySprite(sky: Sky, day: Boolean) = when (sky) {
    Sky.CLEAR -> if (day) Sprites.SUN else Sprites.MOON
    Sky.PARTLY -> if (day) Sprites.PARTLY else Sprites.CLOUD
    Sky.CLOUDY -> Sprites.CLOUD
    Sky.FOG -> Sprites.FOG
    Sky.RAIN -> Sprites.RAIN
    Sky.SNOW -> Sprites.SNOW
    Sky.STORM -> Sprites.STORM
}

private fun temp(c: Double, f: Boolean) = (if (f) c * 9 / 5 + 32 else c).roundToInt().toString() + "°"

@Composable
private fun WeatherWidget(state: WeatherState, w: Int, h: Int, fahrenheit: Boolean, city: String) {
    val col = LocalW.current
    BoxWithConstraints(Modifier.fillMaxSize().padding(12.dp), contentAlignment = Alignment.Center) {
        val maxWidth = this.maxWidth; val maxHeight = this.maxHeight
        when (state) {
            is WeatherState.Ready -> {
                val wx = state.weather
                val sprite = skySprite(wx.sky, wx.isDay)
                when {
                    w == 1 && h == 1 -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        DotSprite(sprite, col.fg, Modifier.size(maxWidth * 0.42f))
                        Spacer(Modifier.height(maxHeight * 0.05f))
                        FitDots(temp(wx.tempC, fahrenheit), maxWidth * 0.6f, maxHeight * 0.22f, col.fg, 4.dp)
                    }
                    h == 1 -> Row(verticalAlignment = Alignment.CenterVertically) {
                        DotSprite(sprite, col.fg, Modifier.size(maxHeight * 0.8f))
                        Spacer(Modifier.width(10.dp))
                        Column {
                            FitDots(temp(wx.tempC, fahrenheit), maxWidth * 0.45f, maxHeight * 0.4f, col.fg, 5.dp)
                            if (city.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Label(city, 11.sp)
                            }
                        }
                    }
                    else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        if (city.isNotBlank()) {
                            Label(city, 12.sp, col.fg2)
                            Spacer(Modifier.height(maxHeight * 0.04f))
                        }
                        DotSprite(sprite, col.fg, Modifier.size(maxWidth * 0.34f))
                        Spacer(Modifier.height(maxHeight * 0.05f))
                        FitDots(temp(wx.tempC, fahrenheit), maxWidth * 0.6f, maxHeight * 0.2f, col.fg, 7.dp)
                        Spacer(Modifier.height(maxHeight * 0.04f))
                        Label("H ${temp(wx.highC, fahrenheit)}  L ${temp(wx.lowC, fahrenheit)}", 11.sp)
                    }
                }
            }
            WeatherState.Loading -> DotSprite(Sprites.CLOUD, col.off, Modifier.size(maxWidth * 0.45f))
            WeatherState.NeedsCity, is WeatherState.Failed -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                DotSprite(Sprites.PARTLY, col.fg2, Modifier.size(minOf(maxWidth, maxHeight) * 0.42f))
                if (w > 1 || h > 1) {
                    Spacer(Modifier.height(6.dp))
                    Label(if (state is WeatherState.Failed) "Tap to fix city" else "Tap to set city", 11.sp)
                }
            }
        }
    }
}

@Composable
private fun BatteryWidget(item: HomeItem, w: Int, h: Int) {
    val battery = rememberBattery()
    val col = LocalW.current
    val pct = battery?.percent ?: 0
    val charging = battery?.charging == true
    val low = pct <= 15 && !charging
    val wide = h == 1 && w >= 2
    val style = item.opt("style", if (wide) "bar" else "ring")
    val showLabel = item.opt("label", "1") == "1"
    val showSign = item.opt("pct", if (wide) "1" else "0") == "1"
    val chargeMark = item.opt("charge", "bolt")
    // While charging, the lit dots can breathe gently.
    val pulse = if (charging && chargeMark == "pulse") {
        val t = rememberInfiniteTransition(label = "charge")
        t.animateFloat(1f, 0.45f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "chargeA").value
    } else 1f
    val litColor = (if (low) col.accent else col.fg).let { it.copy(alpha = it.alpha * pulse) }
    val number = if (showSign) "$pct%" else "$pct"
    val bolt = charging && chargeMark == "bolt"
    BoxWithConstraints(Modifier.fillMaxSize().padding(10.dp), contentAlignment = Alignment.Center) {
        val maxWidth = this.maxWidth; val maxHeight = this.maxHeight
        if (wide) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp)) {
                when (style) {
                    "ring" -> DotRing(pct / 100f, litColor, col.off, Modifier.size(maxHeight * 0.8f), count = 20)
                    "cell" -> DotBattery(pct / 100f, litColor, col.off, col.fg, Modifier.width(maxWidth * 0.5f).height(maxHeight * 0.6f))
                    else -> DotBar(pct / 100f, 10, 3, litColor, col.off, Modifier.width(maxWidth * 0.55f).height(maxHeight * 0.55f))
                }
                Spacer(Modifier.width(10.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (bolt) DotSprite(Sprites.BOLT, col.accent, Modifier.size(maxHeight * 0.3f))
                        FitDots(number, maxWidth * (if (bolt) 0.24f else 0.32f), maxHeight * 0.42f, col.fg, 4.dp)
                    }
                    if (showLabel && maxHeight > 64.dp) Label(if (charging) "Charging" else "Battery", 10.sp)
                }
            }
        } else if (style == "ring") {
            DotRing(pct / 100f, litColor, col.off, Modifier.fillMaxSize(), count = if (w == 1) 20 else 30)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (bolt) DotSprite(Sprites.BOLT, col.accent, Modifier.size(maxWidth * 0.16f))
                FitDots(number, maxWidth * 0.45f, maxHeight * 0.22f, col.fg, 6.dp)
                if (w >= 2 && showLabel) {
                    Spacer(Modifier.height(6.dp))
                    Label(if (charging) "Charging" else "Battery", 11.sp)
                }
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (style == "cell") DotBattery(pct / 100f, litColor, col.off, col.fg, Modifier.fillMaxWidth(0.8f).height(maxHeight * 0.3f))
                else DotBar(pct / 100f, 10, 3, litColor, col.off, Modifier.fillMaxWidth(0.8f).height(maxHeight * 0.24f))
                Spacer(Modifier.height(maxHeight * 0.06f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (bolt) DotSprite(Sprites.BOLT, col.accent, Modifier.size(maxWidth * 0.14f))
                    FitDots(number, maxWidth * 0.5f, maxHeight * 0.24f, col.fg, 6.dp)
                }
                if (w >= 2 && showLabel) {
                    Spacer(Modifier.height(4.dp))
                    Label(if (charging) "Charging" else "Battery", 11.sp)
                }
            }
        }
    }
}

@Composable
private fun ToggleContent(sprite: List<String>, title: String, state: String, w: Int, h: Int) {
    val col = LocalW.current
    BoxWithConstraints(Modifier.fillMaxSize().padding(12.dp), contentAlignment = Alignment.Center) {
        val maxWidth = this.maxWidth; val maxHeight = this.maxHeight
        when {
            w == 1 && h == 1 -> DotSprite(sprite, col.fg, Modifier.size(maxWidth * 0.5f))
            h == 1 -> Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp)) {
                DotSprite(sprite, col.fg, Modifier.size(maxHeight * 0.62f))
                Spacer(Modifier.width(10.dp))
                Column {
                    Label(title, 14.sp, col.fg, FontWeight.SemiBold)
                    Label(state, 11.sp)
                }
            }
            else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                DotSprite(sprite, col.fg, Modifier.size(maxWidth * 0.32f))
                Spacer(Modifier.height(maxHeight * 0.06f))
                Label(title, 15.sp, col.fg, FontWeight.SemiBold)
                Label(state, 12.sp)
            }
        }
    }
}

private fun progressOf(mode: String, now: Long): Float {
    val c = cal(now)
    val dayFrac = (c.get(Calendar.HOUR_OF_DAY) * 3600 + c.get(Calendar.MINUTE) * 60 + c.get(Calendar.SECOND)) / 86400f
    return when (mode) {
        "week" -> ((c.get(Calendar.DAY_OF_WEEK) + 5) % 7 + dayFrac) / 7f
        "month" -> (c.get(Calendar.DAY_OF_MONTH) - 1 + dayFrac) / c.getActualMaximum(Calendar.DAY_OF_MONTH)
        "year" -> (c.get(Calendar.DAY_OF_YEAR) - 1 + dayFrac) / c.getActualMaximum(Calendar.DAY_OF_YEAR)
        else -> dayFrac
    }
}

@Composable
private fun ProgressWidget(mode: String, w: Int, h: Int) {
    val now by rememberNow()
    val frac = progressOf(mode, now)
    val col = LocalW.current
    val label = PROGRESS_MODES.firstOrNull { it.first == mode }?.second ?: "Day"
    val pct = "${(frac * 100).toInt()}%"
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
        val maxWidth = this.maxWidth; val maxHeight = this.maxHeight
        if (h >= 2) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                DotBar(frac, 10, 10, col.fg, col.off, Modifier.size(maxWidth * 0.66f), edgeColor = col.accent, columnMajor = false)
                Spacer(Modifier.height(8.dp))
                Label("${tr(label)} $pct", 12.sp)
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val cols = if (w >= 4) 24 else 10
                DotBar(frac, cols, 3, col.fg, col.off, Modifier.width(maxWidth * 0.62f).height(maxHeight * 0.62f), edgeColor = col.accent)
                Spacer(Modifier.width(10.dp))
                Column {
                    FitDots(pct, maxWidth * 0.3f, maxHeight * 0.34f, col.fg, 4.dp)
                    Spacer(Modifier.height(3.dp))
                    Label(label, 10.sp)
                }
            }
        }
    }
}

@Composable
private fun WorldClock(tzId: String, w: Int, is24: Boolean) {
    val now by rememberNow()
    val tz = TimeZone.getTimeZone(tzId)
    val c = cal(now, tz)
    val col = LocalW.current
    val city = WORLD_CITIES.firstOrNull { it.second == tzId }?.first ?: tzId.substringAfter('/').replace('_', ' ')
    val diffH = (tz.getOffset(now) - TimeZone.getDefault().getOffset(now)) / 3_600_000f
    val diff = when {
        diffH == 0f -> "Same time"
        diffH % 1f == 0f -> (if (diffH > 0) "+" else "") + diffH.toInt() + "h"
        else -> (if (diffH > 0) "+" else "") + diffH + "h"
    }
    val time = "%02d:%02d".format(hourText(c, is24), c.get(Calendar.MINUTE))
    BoxWithConstraints(Modifier.fillMaxSize().padding(10.dp), contentAlignment = Alignment.Center) {
        val maxWidth = this.maxWidth; val maxHeight = this.maxHeight
        if (w == 1) Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Label(city.take(3).uppercase(), 10.sp, col.accent)
            Spacer(Modifier.height(4.dp))
            FitDots(time, maxWidth * 0.8f, maxHeight * 0.3f, col.fg, 3.dp)
        } else Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(start = 8.dp)) {
                Label(city, 13.sp, col.fg, FontWeight.SemiBold)
                Label(diff, 11.sp)
            }
            FitDots(time, maxWidth * 0.5f, maxHeight * 0.4f, col.fg, 4.dp)
            Spacer(Modifier.width(8.dp))
        }
    }
}

@Composable
private fun ShortcutWidget(panel: String, w: Int) {
    val col = LocalW.current
    val sprite = when (panel) {
        "wifi" -> Sprites.WIFI
        "internet" -> Sprites.GLOBE
        "volume" -> Sprites.VOLUME
        else -> Sprites.BLUETOOTH
    }
    val label = SHORTCUT_PANELS.firstOrNull { it.first == panel }?.second ?: "Panel"
    BoxWithConstraints(Modifier.fillMaxSize().padding(12.dp), contentAlignment = Alignment.Center) {
        val maxWidth = this.maxWidth; val maxHeight = this.maxHeight
        if (w == 1) DotSprite(sprite, col.fg, Modifier.size(maxWidth * 0.5f))
        else Row(verticalAlignment = Alignment.CenterVertically) {
            DotSprite(sprite, col.fg, Modifier.size(maxHeight * 0.6f))
            Spacer(Modifier.width(10.dp))
            Label(label, 14.sp, col.fg, FontWeight.SemiBold)
        }
    }
}

@Composable
private fun StorageWidget(w: Int) {
    val now by rememberNow()
    val info = remember(now / 60_000L) { readStorage() }
    val col = LocalW.current
    BoxWithConstraints(Modifier.fillMaxSize().padding(10.dp), contentAlignment = Alignment.Center) {
        val maxWidth = this.maxWidth; val maxHeight = this.maxHeight
        if (w == 1) {
            DotRing(info.fraction, col.fg, col.off, Modifier.fillMaxSize(), count = 20)
            FitDots("${(info.fraction * 100).toInt()}%", maxWidth * 0.5f, maxHeight * 0.18f, col.fg, 3.dp)
        } else Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp)) {
            DotSprite(Sprites.STORAGE, col.fg2, Modifier.size(maxHeight * 0.5f))
            Spacer(Modifier.width(10.dp))
            Column {
                DotBar(info.fraction, 12, 2, col.fg, col.off, Modifier.width(maxWidth * 0.5f).height(maxHeight * 0.25f))
                Spacer(Modifier.height(4.dp))
                Label(info.shortText(), 11.sp)
            }
        }
    }
}

@Composable
private fun SearchWidget(google: Boolean, w: Int, hint: String) {
    val col = LocalW.current
    val text = hint.ifBlank { if (google) "Search Google" else "Search" }
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
        val maxWidth = this.maxWidth; val maxHeight = this.maxHeight
        if (w == 1) DotSprite(Sprites.SEARCH, col.fg, Modifier.size(maxHeight * 0.4f))
        else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            DotSprite(Sprites.SEARCH, col.fg, Modifier.size(maxHeight * 0.34f))
            Spacer(Modifier.width(12.dp))
            Text(text, color = col.fg2, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (google) Label("G", 15.sp, col.fg, FontWeight.Bold)
        }
    }
}
