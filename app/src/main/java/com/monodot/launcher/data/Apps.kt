package com.monodot.launcher.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.UserHandle
import android.provider.MediaStore
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import com.monodot.launcher.icons.IconSource

/** One launchable app activity. [icon] is already rendered in the current icon style. */
@Immutable
data class AppEntry(
    val key: String,
    val label: String,
    val searchKey: String,
    val component: ComponentName,
    val user: UserHandle,
    val isSystem: Boolean,
    val source: IconSource,
    val icon: ImageBitmap,
    /** True when [icon] is a single-colour picture that should be tinted with the theme colour. */
    val tintable: Boolean,
    /** Shown as the app's own icon (full colour, no disc) whatever the icon style. */
    val keepsOriginal: Boolean = false,
    /** When the app was first installed, for sorting newest first. */
    val installedAt: Long = 0L,
) {
    val packageName: String get() = component.packageName
}

/** Picks sensible first apps for the home screen: phone, messages, browser and camera. */
object DefaultApps {
    fun resolve(context: Context, apps: List<AppEntry>): List<String> {
        val pm = context.packageManager
        val intents = listOf(
            Intent(Intent.ACTION_DIAL),
            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING),
            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER),
            Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
        )
        val byPackage = apps.groupBy { it.packageName }
        return intents.mapNotNull { intent ->
            val pkg = runCatching {
                pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
            }.getOrNull() ?: return@mapNotNull null
            byPackage[pkg]?.firstOrNull()?.key
        }.distinct()
    }
}
