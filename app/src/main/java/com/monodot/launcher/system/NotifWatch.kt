package com.monodot.launcher.system

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.compose.runtime.mutableIntStateOf
import androidx.core.app.NotificationManagerCompat

/**
 * Only tells the home screen that a notification went away, so it can redraw the status bar icons
 * and close the gap Android leaves while the clock is hidden. It never reads what a notification says.
 */
class NotifWatch : NotificationListenerService() {
    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        main.post { removed.intValue++ }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?, rankingMap: RankingMap?) {
        main.post { removed.intValue++ }
    }

    companion object {
        private val main = Handler(Looper.getMainLooper())
        val removed = mutableIntStateOf(0)

        fun isEnabled(context: Context): Boolean =
            runCatching { NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName) }
                .getOrDefault(false)

        fun openSettings(context: Context) {
            val component = ComponentName(context, NotifWatch::class.java).flattenToString()
            val opened = Build.VERSION.SDK_INT >= 30 && context.startSafely(
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                    .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component)
            )
            if (!opened) context.startSafely(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
    }
}
