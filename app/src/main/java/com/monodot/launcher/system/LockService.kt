package com.monodot.launcher.system

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.view.Display
import androidx.annotation.RequiresApi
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
    override fun onServiceConnected() { instance = this; on.value = true }
    override fun onUnbind(intent: Intent?): Boolean { instance = null; on.value = false; return super.onUnbind(intent) }
    override fun onDestroy() { instance = null; on.value = false; super.onDestroy() }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    companion object {
        @Volatile private var instance: LockService? = null
        // Watched by the screen, so the blur starts the moment Android connects the service,
        // which can be a little after Monodot opens.
        private val on = androidx.compose.runtime.mutableStateOf(false)

        val isEnabled: Boolean get() = on.value && instance != null

        /** True while Android still has the service running, read without touching the screen's state. */
        val isConnected: Boolean get() = instance != null

        /** True when a picture of the home screen can be taken for the drawer blur. */
        val canCapture: Boolean get() = on.value && instance != null && Build.VERSION.SDK_INT >= 30

        /** Takes a picture of the screen, for the drawer blur only. Calls back on the main thread, with null on any failure. */
        fun capture(onDone: (Bitmap?) -> Unit) {
            val svc = instance
            if (svc == null || Build.VERSION.SDK_INT < 30) { onDone(null); return }
            runCatching { shoot(svc, onDone) }.onFailure { onDone(null) }
        }

        @RequiresApi(30)
        private fun shoot(svc: LockService, onDone: (Bitmap?) -> Unit) {
            svc.takeScreenshot(Display.DEFAULT_DISPLAY, svc.mainExecutor, object : TakeScreenshotCallback {
                override fun onSuccess(result: ScreenshotResult) {
                    val buf = result.hardwareBuffer
                    val bmp = runCatching {
                        val hw = Bitmap.wrapHardwareBuffer(buf, result.colorSpace)
                        val soft = hw?.copy(Bitmap.Config.ARGB_8888, false)
                        hw?.recycle()
                        soft
                    }.getOrNull()
                    runCatching { buf.close() }
                    onDone(bmp)
                }
                override fun onFailure(errorCode: Int) { onDone(null) }
            })
        }

        fun lock(context: Context) {
            val svc = instance
            if (svc != null && Build.VERSION.SDK_INT >= 28) {
                svc.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
                return
            }
            if (Build.VERSION.SDK_INT < 28) {
                Toast.makeText(context, com.monodot.launcher.ui.tr("Double tap to lock needs Android 9 or newer"), Toast.LENGTH_SHORT).show()
                return
            }
            Toast.makeText(context, com.monodot.launcher.ui.tr("Turn on Monodot in Accessibility to lock with a double tap"), Toast.LENGTH_LONG).show()
            context.startSafely(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
    }
}
