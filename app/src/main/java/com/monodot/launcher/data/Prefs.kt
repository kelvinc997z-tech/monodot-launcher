package com.monodot.launcher.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import org.json.JSONObject
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

enum class ThemeMode { DARK, LIGHT, SYSTEM }
enum class Accent(val argb: Long, val label: String) {
    RED(0xFFE5322D, "Red"),
    WHITE(0xFFFFFFFF, "Mono"),
    ORANGE(0xFFFF7A1A, "Orange"),
    YELLOW(0xFFF5C518, "Yellow"),
    GREEN(0xFF2FBF71, "Green"),
    BLUE(0xFF3D7BFF, "Blue"),
    PURPLE(0xFF9B5CFF, "Purple"),
}
enum class DotShape(val label: String) { CIRCLE("Round"), SQUARE("Square"), DIAMOND("Diamond") }
enum class IconStyle(val label: String) {
    DOTS("Dot matrix"), GLYPH("Simple"), ORIGINAL("Full colour"), GREYSCALE("Greyscale"), COLOR_DOTS("Colour dots")
}
enum class IconShape(val label: String) { CIRCLE("Circle"), SQUIRCLE("Squircle"), ROUNDED("Rounded"), NONE("None") }
enum class LabelFont(val label: String) { SANS("Launcher font"), MONO("Mono"), DOTS("Dots") }
enum class DrawerLayout(val label: String) { GRID("Grid"), LIST("List") }
/** How apps sit on the pages other than the home page. */
enum class PageOrder(val label: String) { ALPHA("A to Z"), FREE("Free"), NEWEST("Newly installed") }
enum class DrawerOrder(val label: String) { ALPHA("A to Z"), NEWEST("Newly installed") }
enum class BarIcons(val label: String) { WHITE("White"), BLACK("Black") }
enum class TimeFormat(val label: String) { SYSTEM("System"), H24("24-hour"), H12("12-hour") }
enum class SwipeAction(val label: String) {
    DRAWER("App drawer"), SEARCH("Search"), NOTIFICATIONS("Notifications"), QUICK_SETTINGS("Quick settings"), NONE("Nothing")
}
enum class SearchEngine(val label: String) { APPS("Monodot app search"), GOOGLE("Google") }
enum class TapAction(val label: String) { LOCK("Lock screen"), SETTINGS("Launcher settings"), DRAWER("App drawer"), NONE("Nothing") }

/** Every launcher setting, persisted in SharedPreferences and observable as Compose state. */
class Prefs(context: Context) {
    val sp: SharedPreferences = context.getSharedPreferences("monodot", Context.MODE_PRIVATE)

    // Appearance
    var themeMode by enumPref("theme", ThemeMode.DARK)
    var accent by enumPref("accent", Accent.RED)
    /** Take colours from the wallpaper (Android 12 and newer). */
    var materialYou by boolPref("material_you", false)
    var dotShape by enumPref("dot_shape", DotShape.CIRCLE)
    var appFont by enumPref("app_font", com.monodot.launcher.ui.FontChoice.SYSTEM)
    /** "dots", "app" or a FontChoice name; each widget can choose its own. */
    var widgetFont by stringPref("widget_font", "app")
    /** "adaptive" or "standard" (60 Hz). */
    var refreshMode by stringPref("refresh_mode", "adaptive")
    /** "system" follows the phone, or "en" or "id". */
    var language by stringPref("language", "system")
    var showWallpaper by boolPref("show_wallpaper", true)
    var wallpaperDim by floatPref("wallpaper_dim", 0.35f)
    var hideStatusBarOnHome by boolPref("hide_status_home", false)
    var barIcons by enumPref("bar_icons", BarIcons.WHITE)
    /** Colour of app names in the drawer. */
    var drawerText by enumPref("drawer_text", BarIcons.WHITE)
    /** Colour of app and folder names on the home screen, set apart from the drawer's. */
    var homeText by enumPref("home_text", BarIcons.WHITE)
    var hideMatchingStatusIcons by boolPref("hide_matching_icons", true)
    var timeFormat by enumPref("time_format", TimeFormat.SYSTEM)
    /** How solid the app drawer and settings are (1 = solid). */
    var menuOpacity by floatPref("menu_opacity", 0.9f)
    var menuBlur by boolPref("menu_blur", true)
    var blurHintDone by boolPref("blur_hint_done_2", false)
    var blurAccessAsked by boolPref("blur_access_asked", false)
    var blurScreenAsked by boolPref("blur_screen_asked", false)
    /** How strong the drawer blur is, 0..1. */
    var blurStrength by floatPref("blur_strength", 0.5f)

    // Home
    var homeColumns by intPref("home_cols", 4)
    var homeLabels by boolPref("home_labels", false)
    /** Home screen only: names under apps from page 2 on. Page 1 follows homeLabels. */
    var pagedLabels by boolPref("paged_labels", true)
    /** Opens apps with a plain Android launch, without the zoom from the icon. */
    var plainLaunch by boolPref("plain_launch", false)
    var accessPause by boolPref("access_pause", true)
    var widgetCards by boolPref("widget_cards", true)

    // Icons
    var iconStyle by enumPref("icon_style", IconStyle.DOTS)
    var iconShape by enumPref("icon_shape", IconShape.CIRCLE)
    var iconDensity by intPref("icon_density", 22)
    var iconShadedDots by boolPref("icon_shaded", true)
    var iconUnlitDots by boolPref("icon_unlit", false)
    var iconScale by floatPref("icon_scale", 1f)
    var iconPack by stringPref("icon_pack", "")
    var iconPackAdapt by boolPref("icon_pack_adapt", false)
    var adaptUnsupported by boolPref("adapt_unsupported", true)
    var labelFont by enumPref("label_font", LabelFont.SANS)
    var labelSize by floatPref("label_size", 12f)

    // Drawer
    var drawerLayout by enumPref("drawer_layout", DrawerLayout.GRID)
    var drawerColumns by intPref("drawer_cols", 4)
    var drawerLabels by boolPref("drawer_labels", true)
    var drawerLabelSize by floatPref("drawer_label_size", 12f)
    var drawerSearchBottom by boolPref("drawer_search_bottom", false)
    var drawerSearch by boolPref("drawer_search", true)
    // The Monodot wallpaper last set on the home screen: name|accent|the phone's wallpaper id at the time.
    var stockWallpaper by stringPref("stock_wallpaper", "")
    /** The colour version picked for each built-in wallpaper, by its name. */
    var wallTones by mapPref("wall_tones")
    // A picture chosen to stand in for the wallpaper in the blur: path|the phone's wallpaper id at the time.
    var blurPicture by stringPref("blur_picture", "")
    var drawerAutoKeyboard by boolPref("drawer_keyboard", false)
    var hiddenApps by stringSetPref("hidden_apps")
    var pageOrder by enumPref("page_order", PageOrder.ALPHA)
    var drawerOrder by enumPref("drawer_order", DrawerOrder.ALPHA)
    var newMark by boolPref("new_mark", true)
    /** Every app seen so far, to tell which ones were just installed. */
    var knownApps by stringSetPref("known_apps")
    /** Apps installed since, shown with a small NEW until opened twice. */
    var newApps by stringSetPref("new_apps")
    var newOpenedOnce by stringSetPref("new_opened_once")
    var customLabels by mapPref("custom_labels")
    /** Per-app icons: "pack:<package>:<drawable>" or "file:<path>". */
    var customIcons by mapPref("custom_icons")
    var labelSizes by mapPref("label_sizes")
    var homeLabelSizes by mapPref("home_label_sizes")

    // Gestures
    // Each home mode keeps its own gestures. Home screen only has no app drawer to open.
    var swipeUpDrawer by enumPref("swipe_up", SwipeAction.DRAWER)
    var swipeUpHome by enumPref("swipe_up_home", SwipeAction.SEARCH)
    var swipeUp: SwipeAction
        get() = if (homeOnly) swipeUpHome.let { if (it == SwipeAction.DRAWER) SwipeAction.SEARCH else it } else swipeUpDrawer
        set(v) { if (homeOnly) swipeUpHome = v else swipeUpDrawer = v }
    /** Every app lives on the home screen and there is no app list: swiping up only searches. */
    var homeOnly by boolPref("home_only", false)
    var pageDots by boolPref("page_dots", true)
    // Which home page is the home page, and how many pages there are at least, kept for each mode.
    var homePageOnly by intPref("home_page_only", 0)
    var homePageDrawer by intPref("home_page_drawer", 0)
    var homePagesOnly by intPref("home_pages_only", 1)
    var homePagesDrawer by intPref("home_pages_drawer", 1)
    /** The page that holds the widgets and that the home button comes back to. */
    var homePage: Int
        get() = (if (homeOnly) homePageOnly else homePageDrawer).coerceAtLeast(0)
        set(v) { if (homeOnly) homePageOnly = v.coerceAtLeast(0) else homePageDrawer = v.coerceAtLeast(0) }
    /** At least this many home pages, so an empty page you added stays. */
    var homePages: Int
        get() = (if (homeOnly) homePagesOnly else homePagesDrawer).coerceAtLeast(1)
        set(v) { if (homeOnly) homePagesOnly = v.coerceAtLeast(1) else homePagesDrawer = v.coerceAtLeast(1) }
    /** Home item ids that Home screen only added, taken off again when it is turned off. */
    var homeOnlyAdded by stringSetPref("home_only_added")
    var swipeDownDrawer by enumPref("swipe_down", SwipeAction.NOTIFICATIONS)
    var swipeDownHome by enumPref("swipe_down_home", SwipeAction.NOTIFICATIONS)
    var swipeDown: SwipeAction
        get() = if (homeOnly) swipeDownHome.let { if (it == SwipeAction.DRAWER) SwipeAction.NONE else it } else swipeDownDrawer
        set(v) { if (homeOnly) swipeDownHome = v else swipeDownDrawer = v }
    var doubleTapDrawer by enumPref("double_tap", TapAction.LOCK)
    var doubleTapHome by enumPref("double_tap_home", TapAction.LOCK)
    var doubleTap: TapAction
        get() = if (homeOnly) doubleTapHome.let { if (it == TapAction.DRAWER) TapAction.NONE else it } else doubleTapDrawer
        set(v) { if (homeOnly) doubleTapHome = v else doubleTapDrawer = v }

    // Weather
    var weatherCity by stringPref("weather_city", "")
    var weatherLat by floatPref("weather_lat", Float.NaN)
    var weatherLon by floatPref("weather_lon", Float.NaN)
    var weatherFahrenheit by boolPref("weather_f", false)

    var onboardingDone by boolPref("onboarding_done", false)
    /** The first-run guide was finished or skipped. */
    var setupDone by boolPref("setup_done", false)

    init {
        // Someone updating from an older Monodot already set things up, so the guide is only for new installs.
        if (!sp.contains("setup_done") && sp.contains("home_items")) sp.edit().putBoolean("setup_done", true).apply()
    }

    fun labelFor(key: String, fallback: String): String = customLabels[key] ?: fallback

    /** The drawer text size for one app: its own if you set one, otherwise the drawer's. */
    fun drawerSizeFor(key: String): Float = labelSizes[key]?.toFloatOrNull() ?: drawerLabelSize
    /** The home text size for one app: its own if you set one, otherwise home's. */
    fun toneFor(wallpaper: String): Int = wallTones[wallpaper]?.toIntOrNull() ?: 0
    fun setTone(wallpaper: String, variant: Int) {
        wallTones = if (variant == 0) wallTones - wallpaper else wallTones + (wallpaper to variant.toString())
    }
    fun homeSizeFor(key: String): Float = homeLabelSizes[key]?.toFloatOrNull() ?: labelSize
    fun setHomeSize(key: String, size: Float?) {
        homeLabelSizes = if (size == null) homeLabelSizes - key else homeLabelSizes + (key to "%.1f".format(java.util.Locale.US, size))
    }
    fun setDrawerSize(key: String, size: Float?) {
        labelSizes = if (size == null) labelSizes - key else labelSizes + (key to "%.1f".format(java.util.Locale.US, size))
    }

    // ---- tiny delegate helpers, each backed by a Compose state so the UI follows changes ----

    private abstract inner class Pref<T>(val key: String) : ReadWriteProperty<Any?, T> {
        private var state: MutableState<T>? = null
        abstract fun read(): T
        abstract fun write(e: SharedPreferences.Editor, v: T)
        private fun s(): MutableState<T> = state ?: mutableStateOf(read()).also { state = it }
        override fun getValue(thisRef: Any?, property: KProperty<*>): T = s().value
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
            s().value = value
            sp.edit().also { write(it, value) }.apply()
        }
    }

    private fun boolPref(key: String, def: Boolean) = object : Pref<Boolean>(key) {
        override fun read() = sp.getBoolean(key, def)
        override fun write(e: SharedPreferences.Editor, v: Boolean) { e.putBoolean(key, v) }
    }

    private fun intPref(key: String, def: Int) = object : Pref<Int>(key) {
        override fun read() = sp.getInt(key, def)
        override fun write(e: SharedPreferences.Editor, v: Int) { e.putInt(key, v) }
    }

    private fun floatPref(key: String, def: Float) = object : Pref<Float>(key) {
        override fun read() = sp.getFloat(key, def)
        override fun write(e: SharedPreferences.Editor, v: Float) { e.putFloat(key, v) }
    }

    private fun stringPref(key: String, def: String) = object : Pref<String>(key) {
        override fun read() = sp.getString(key, def) ?: def
        override fun write(e: SharedPreferences.Editor, v: String) { e.putString(key, v) }
    }

    private fun <E : Enum<E>> enumPref(key: String, def: E) = object : Pref<E>(key) {
        override fun read(): E {
            val name = sp.getString(key, def.name)
            return def.declaringJavaClass.enumConstants?.firstOrNull { it.name == name } ?: def
        }
        override fun write(e: SharedPreferences.Editor, v: E) { e.putString(key, v.name) }
    }

    private fun stringSetPref(key: String) = object : Pref<Set<String>>(key) {
        override fun read(): Set<String> = sp.getStringSet(key, emptySet())?.toSet() ?: emptySet()
        override fun write(e: SharedPreferences.Editor, v: Set<String>) { e.putStringSet(key, v) }
    }

    private fun mapPref(key: String) = object : Pref<Map<String, String>>(key) {
        override fun read(): Map<String, String> = runCatching {
            val o = JSONObject(sp.getString(key, "{}") ?: "{}")
            o.keys().asSequence().associateWith { o.getString(it) }
        }.getOrDefault(emptyMap())
        override fun write(e: SharedPreferences.Editor, v: Map<String, String>) {
            e.putString(key, JSONObject(v).toString())
        }
    }
}
