package com.monodot.launcher.system

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast

/**
 * Lets "double tap to lock" turn the screen off. It only ever performs the lock action;
 * it reads no screen content. Android requires an accessibility service for this.
 */
class LockService : AccessibilityService() {
    override fun onServiceConnected() { instance = this }
    override fun onUnbind(intent: Intent?): Boolean { instance = null; return super.onUnbind(intent) }
    override fun onDestroy() { instance = null; super.onDestroy() }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    companion object {
        @Volatile private var instance: LockService? = null

        val isEnabled: Boolean get() = instance != null

        fun lock(context: Context) {
            val svc = instance
            if (svc != null && Build.VERSION.SDK_INT >= 28) {
                svc.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
                return
            }
            if (Build.VERSION.SDK_INT < 28) {
                Toast.makeText(context, "Double tap to lock needs Android 9 or newer", Toast.LENGTH_SHORT).show()
                return
            }
            Toast.makeText(context, "Turn on Monodot in Accessibility to lock with a double tap", Toast.LENGTH_LONG).show()
            context.startSafely(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
    }
}
