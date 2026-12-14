package com.monodot.launcher

import android.content.ComponentName
import android.os.UserHandle
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap

/** One launchable app activity, with its icons already rendered. */
@Immutable
data class AppEntry(
    val key: String,
    val label: String,
    val searchKey: String,
    val component: ComponentName,
    val user: UserHandle,
    /** White glyph from the app's own monochrome (themed) icon layer, if it has one. */
    val mono: ImageBitmap?,
    /** The app's normal icon converted to greyscale. */
    val grey: ImageBitmap,
    val isSystem: Boolean,
) {
    val packageName: String get() = component.packageName
}
