package com.monodot.launcher.system

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.monodot.launcher.data.Prefs

/**
 * Turns Monodot's accessibility service off while other apps are open and back on at home.
 * Some apps, banking apps above all, refuse to open while a launcher has accessibility on.
 * Needs WRITE_SECURE_SETTINGS, the same one-time ADB grant as hiding status bar icons.
 */
object AccessPause {
    private const val PAUSED = "access_paused"
    private const val LIST = Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES

    /** True while Monodot has switched its service off; screens watch it. */
    var paused by androidx.compose.runtime.mutableStateOf(false)
        private set

    /** True when accessibility stays off on home as well, and comes on only when it's needed. */
    fun onDemand(context: Context, prefs: Prefs) = prefs.accessPause && prefs.accessOnDemand && StatusIcons.canWrite(context)

    /** Reads whether Monodot left the service off, after the launcher restarts. */
    fun sync(prefs: Prefs) { paused = prefs.sp.getBoolean(PAUSED, false) }

    /**
     * Switches the service on just for a moment and waits until Android has it running.
     * True when it's ready. Call off the main thread.
     */
    fun bringBack(context: Context, prefs: Prefs, timeoutMs: Long = 1500): Boolean {
        if (LockService.isConnected) return true
        resume(context, prefs)
        val start = android.os.SystemClock.uptimeMillis()
        while (!LockService.isConnected && android.os.SystemClock.uptimeMillis() - start < timeoutMs) Thread.sleep(25)
        return LockService.isConnected
    }

    /** Called the moment a finger lands on an app icon, so accessibility can start switching off before the tap ends. */
    @Volatile var pressHook: (() -> Unit)? = null

    private fun mine(context: Context) = ComponentName(context, LockService::class.java)

    private fun items(context: Context): List<String> =
        (Settings.Secure.getString(context.contentResolver, LIST) ?: "").split(':').map { it.trim() }.filter { it.isNotEmpty() }

    private fun isMine(context: Context, entry: String) = ComponentName.unflattenFromString(entry) == mine(context)

    /** Switches the service off if it's on. True when it did, so the caller can give Android a moment. */
    fun pause(context: Context, prefs: Prefs): Boolean {
        if (!prefs.accessPause || !StatusIcons.canWrite(context)) return false
        val all = items(context)
        val rest = all.filterNot { isMine(context, it) }
        if (rest.size == all.size) return false
        return runCatching {
            prefs.sp.edit().putBoolean(PAUSED, true).commit()
            Settings.Secure.putString(context.contentResolver, LIST, rest.joinToString(":"))
            paused = true
            true
        }.getOrDefault(false)
    }

    /** Switches the service back on, if Monodot was the one that turned it off. */
    fun resume(context: Context, prefs: Prefs) {
        if (!prefs.sp.getBoolean(PAUSED, false) || !StatusIcons.canWrite(context)) return
        runCatching {
            val all = items(context)
            if (all.none { isMine(context, it) }) {
                Settings.Secure.putString(context.contentResolver, LIST, (all + mine(context).flattenToString()).joinToString(":"))
            }
            Settings.Secure.putString(context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, "1")
            prefs.sp.edit().remove(PAUSED).apply()
            paused = false
        }
    }
}
