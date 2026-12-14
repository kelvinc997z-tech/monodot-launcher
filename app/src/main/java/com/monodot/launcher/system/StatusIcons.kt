package com.monodot.launcher.system

import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import com.monodot.launcher.data.Prefs

/**
 * Hides single status bar icons (clock, battery) while the home screen is showing, using the
 * system's own icon hide list. Android only allows this after the user grants
 * WRITE_SECURE_SETTINGS once over ADB, and some phone makers ignore the list.
 */
object StatusIcons {
    private const val KEY = "icon_blacklist"
    private const val SAVED = "status_icons_original"
    const val ADB_COMMAND = "adb shell pm grant com.monodot.launcher android.permission.WRITE_SECURE_SETTINGS"

    fun canWrite(context: Context): Boolean =
        context.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED

    /** Hides [icons] (system names such as "clock" and "battery") on top of whatever the user already hid. */
    fun hide(context: Context, prefs: Prefs, icons: Set<String>) {
        if (!canWrite(context)) return
        val cr = context.contentResolver
        if (!prefs.sp.contains(SAVED)) {
            prefs.sp.edit().putString(SAVED, Settings.Secure.getString(cr, KEY) ?: "").apply()
        }
        val original = prefs.sp.getString(SAVED, "") ?: ""
        val merged = (original.split(',').map { it.trim() }.filter { it.isNotEmpty() } + icons).distinct().joinToString(",")
        runCatching {
            if (Settings.Secure.getString(cr, KEY) != merged) Settings.Secure.putString(cr, KEY, merged)
        }
    }

    /** Puts the status bar back the way it was before Monodot changed it. */
    fun restore(context: Context, prefs: Prefs) {
        if (!prefs.sp.contains(SAVED) || !canWrite(context)) return
        val original = prefs.sp.getString(SAVED, "") ?: ""
        runCatching {
            Settings.Secure.putString(context.contentResolver, KEY, original.ifEmpty { null })
            prefs.sp.edit().remove(SAVED).apply()
        }
    }
}
