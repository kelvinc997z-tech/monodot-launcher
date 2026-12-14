package com.monodot.launcher

import android.app.ActivityOptions
import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.graphics.Rect
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.view.View
import android.widget.Toast
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.Collator
import java.text.Normalizer
import java.util.concurrent.ConcurrentHashMap

class LauncherViewModel(app: Application) : AndroidViewModel(app) {

    private val launcherApps = app.getSystemService(LauncherApps::class.java)
    private val iconRenderer = IconRenderer(app)
    private val iconCache = ConcurrentHashMap<String, Pair<ImageBitmap?, ImageBitmap>>()
    val prefs = Prefs(app)

    private val _apps = MutableStateFlow<List<AppEntry>>(emptyList())
    val apps: StateFlow<List<AppEntry>> = _apps.asStateFlow()

    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    private var loadJob: Job? = null

    /** Keeps the app list current when apps are installed, updated, removed or moved. */
    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) = reload(listOf(packageName))
        override fun onPackageAdded(packageName: String, user: UserHandle) = reload(listOf(packageName))
        override fun onPackageChanged(packageName: String, user: UserHandle) = reload(listOf(packageName))
        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) =
            reload(packageNames.toList())
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) =
            reload(packageNames.toList())
        override fun onPackagesSuspended(packageNames: Array<out String>, user: UserHandle) =
            reload(packageNames.toList())
        override fun onPackagesUnsuspended(packageNames: Array<out String>, user: UserHandle) =
            reload(packageNames.toList())
    }

    init {
        launcherApps.registerCallback(callback, Handler(Looper.getMainLooper()))
        reload()
    }

    /** Reloads the list. Icons are re-rendered only for [changedPackages]. */
    fun reload(changedPackages: Collection<String> = emptyList()) {
        changedPackages.forEach { pkg -> iconCache.keys.removeAll { it.startsWith("$pkg/") } }
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val list = withContext(Dispatchers.Default) { loadApps() }
            _apps.value = list
            _loaded.value = true
            if (!prefs.hasPinnedSetting) {
                prefs.setDefaultPins(DefaultApps.resolve(getApplication(), list))
            }
        }
    }

    private fun loadApps(): List<AppEntry> {
        val me = Process.myUserHandle()
        val selfPackage = getApplication<Application>().packageName
        val collator = Collator.getInstance()
        return launcherApps.getActivityList(null, me)
            .filter { it.componentName.packageName != selfPackage }
            .map { info ->
                val component = info.componentName
                val key = component.flattenToString()
                val icons = iconCache.getOrPut(key) { iconRenderer.render(info) }
                val label = info.label?.toString()?.takeIf { it.isNotBlank() } ?: component.packageName
                AppEntry(
                    key = key,
                    label = label,
                    searchKey = normalize(label),
                    component = component,
                    user = info.user,
                    mono = icons.first,
                    grey = icons.second,
                    isSystem = (info.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                )
            }
            .sortedWith { a, b -> collator.compare(a.label, b.label) }
    }

    /**
     * Opens an app. [source] is the icon's position inside [view]; Android grows the app's
     * window out of that spot, which is the launcher's open animation.
     */
    fun launch(app: AppEntry, view: View?, source: Rect?) {
        val context = getApplication<Application>()
        val options = if (view != null && source != null && !source.isEmpty) {
            ActivityOptions.makeScaleUpAnimation(view, source.left, source.top, source.width(), source.height()).toBundle()
        } else {
            null
        }
        val screenBounds = toScreen(view, source)
        try {
            launcherApps.startMainActivity(app.component, app.user, screenBounds, options)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, "${app.label} can't be opened", Toast.LENGTH_SHORT).show()
            reload(listOf(app.packageName))
        } catch (e: SecurityException) {
            Toast.makeText(context, "${app.label} can't be opened", Toast.LENGTH_SHORT).show()
        }
    }

    fun openAppInfo(app: AppEntry, view: View?, source: Rect?) {
        runCatching { launcherApps.startAppDetailsActivity(app.component, app.user, toScreen(view, source), null) }
    }

    /** [source] is relative to [view]; LauncherApps wants screen coordinates. */
    private fun toScreen(view: View?, source: Rect?): Rect? {
        if (view == null || source == null) return null
        val loc = IntArray(2)
        view.getLocationOnScreen(loc)
        return Rect(source).apply { offset(loc[0], loc[1]) }
    }

    fun uninstall(app: AppEntry) {
        val intent = Intent(Intent.ACTION_DELETE, Uri.fromParts("package", app.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { getApplication<Application>().startActivity(intent) }
    }

    override fun onCleared() {
        launcherApps.unregisterCallback(callback)
    }

    companion object {
        private val marks = Regex("\\p{Mn}+")
        fun normalize(s: String): String =
            Normalizer.normalize(s, Normalizer.Form.NFD).replace(marks, "").lowercase()
    }
}
