package com.monodot.launcher.system

import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import kotlinx.coroutines.asCoroutineDispatcher
import com.monodot.launcher.data.Prefs

/**
 * Hides single status bar icons (clock, battery) while the home screen is showing, using the
 * system's own icon hide list. Android only allows this after the user grants
 * WRITE_SECURE_SETTINGS once over ADB, and some phone makers ignore the list.
 */
object StatusIcons {
    private const val KEY = "icon_blacklist"
    private const val SAVED = "status_icons_original"
    /** The icons Monodot itself hides. They never count as the user's own hidden icons. */
    private val MANAGED = setOf("clock", "battery")

    /** Every change runs on this one thread, in the order asked, so a hide and a restore can never cross. */
    private val executor = java.util.concurrent.Executors.newSingleThreadExecutor()
    val worker: kotlinx.coroutines.CoroutineDispatcher = executor.asCoroutineDispatcher()
    fun post(block: () -> Unit) = executor.execute(block)

    private fun userOwn(list: String?) =
        (list ?: "").split(',').map { it.trim() }.filter { it.isNotEmpty() && it !in MANAGED }

    const val ADB_COMMAND = "adb shell pm grant com.monodot.launcher android.permission.WRITE_SECURE_SETTINGS"

    fun canWrite(context: Context): Boolean =
        context.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED

    /** Hides [icons] (system names such as "clock" and "battery") on top of whatever the user already hid. */
    @Synchronized
    fun hide(context: Context, prefs: Prefs, icons: Set<String>) {
        if (!canWrite(context)) return
        val cr = context.contentResolver
        if (!prefs.sp.contains(SAVED)) {
            prefs.sp.edit().putString(SAVED, userOwn(Settings.Secure.getString(cr, KEY)).joinToString(",")).apply()
        }
        val merged = (userOwn(prefs.sp.getString(SAVED, "")) + icons).distinct().joinToString(",")
        runCatching {
            if (Settings.Secure.getString(cr, KEY) != merged) Settings.Secure.putString(cr, KEY, merged)
        }
    }

    /** Puts the status bar back the way it was before Monodot changed it. */
    @Synchronized
    fun restore(context: Context, prefs: Prefs) {
        if (!prefs.sp.contains(SAVED) || !canWrite(context)) return
        // Monodot's own icons are left out, which also mends a saved list that caught them by mistake.
        val original = userOwn(prefs.sp.getString(SAVED, "")).joinToString(",")
        runCatching {
            Settings.Secure.putString(context.contentResolver, KEY, original.ifEmpty { null })
            prefs.sp.edit().remove(SAVED).apply()
        }
    }
}
