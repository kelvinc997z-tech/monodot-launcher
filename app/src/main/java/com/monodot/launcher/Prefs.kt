package com.monodot.launcher

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class IconStyle { GREYSCALE, LETTER }

/** Launcher settings, backed by SharedPreferences and readable as Compose state. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("monodot", Context.MODE_PRIVATE)

    var pinned: List<String> by mutableStateOf(readPinned())
        private set
    var iconStyle: IconStyle by mutableStateOf(
        runCatching { IconStyle.valueOf(sp.getString(K_ICON_STYLE, null) ?: "") }.getOrDefault(IconStyle.GREYSCALE)
    )
        private set
    var dimDots: Boolean by mutableStateOf(sp.getBoolean(K_DIM_DOTS, true))
        private set
    var showWallpaper: Boolean by mutableStateOf(sp.getBoolean(K_WALLPAPER, false))
        private set
    var showBattery: Boolean by mutableStateOf(sp.getBoolean(K_BATTERY, true))
        private set

    val hasPinnedSetting: Boolean get() = sp.contains(K_PINNED)

    private fun readPinned(): List<String> =
        sp.getString(K_PINNED, null)?.split('\n')?.filter { it.isNotBlank() } ?: emptyList()

    private fun savePinned(list: List<String>) {
        pinned = list
        sp.edit().putString(K_PINNED, list.joinToString("\n")).apply()
    }

    fun isPinned(key: String) = key in pinned

    /** Returns false if the home screen is already full. */
    fun pin(key: String): Boolean {
        if (key in pinned) return true
        if (pinned.size >= MAX_PINNED) return false
        savePinned(pinned + key)
        return true
    }

    fun unpin(key: String) = savePinned(pinned - key)

    fun move(key: String, delta: Int) {
        val list = pinned.toMutableList()
        val from = list.indexOf(key)
        if (from < 0) return
        val to = (from + delta).coerceIn(0, list.lastIndex)
        if (to == from) return
        list.removeAt(from)
        list.add(to, key)
        savePinned(list)
    }

    fun setDefaultPins(keys: List<String>) = savePinned(keys.take(MAX_PINNED))

    fun updateIconStyle(v: IconStyle) { iconStyle = v; sp.edit().putString(K_ICON_STYLE, v.name).apply() }
    fun updateDimDots(v: Boolean) { dimDots = v; sp.edit().putBoolean(K_DIM_DOTS, v).apply() }
    fun updateShowWallpaper(v: Boolean) { showWallpaper = v; sp.edit().putBoolean(K_WALLPAPER, v).apply() }
    fun updateShowBattery(v: Boolean) { showBattery = v; sp.edit().putBoolean(K_BATTERY, v).apply() }

    companion object {
        const val MAX_PINNED = 8
        private const val K_PINNED = "pinned"
        private const val K_ICON_STYLE = "icon_style"
        private const val K_DIM_DOTS = "dim_dots"
        private const val K_WALLPAPER = "show_wallpaper"
        private const val K_BATTERY = "show_battery"
    }
}
