package com.monodot.launcher

import android.app.ActivityOptions
import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.graphics.Rect
import android.net.Uri
import android.os.Process
import android.os.UserHandle
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.monodot.launcher.data.AppEntry
import com.monodot.launcher.data.DefaultApps
import com.monodot.launcher.data.HomeLayout
import com.monodot.launcher.data.Prefs
import com.monodot.launcher.icons.IconConfig
import com.monodot.launcher.icons.IconEngine
import com.monodot.launcher.icons.IconPack
import com.monodot.launcher.icons.IconSource
import com.monodot.launcher.system.WeatherRepo
import com.monodot.launcher.system.startSafely
import com.monodot.launcher.widgets.MonoWidgetHost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.Collator
import java.text.Normalizer
import java.util.concurrent.ConcurrentHashMap

class LauncherViewModel(app: Application) : AndroidViewModel(app) {
    private val context get() = getApplication<Application>()
    val prefs = Prefs(app)
    val layout = HomeLayout(prefs)
    val weather = WeatherRepo(prefs)
    val widgetHost = MonoWidgetHost(app)
    val widgetManager: AppWidgetManager = AppWidgetManager.getInstance(app)

    private val launcherApps = app.getSystemService(LauncherApps::class.java)
    private val engine = IconEngine(
        app.resources.displayMetrics.densityDpi,
        (app.resources.displayMetrics.density * 72).toInt().coerceIn(144, 256),
    )
    private val sources = ConcurrentHashMap<String, IconSource>()

    private class Raw(val key: String, val label: String, val info: LauncherActivityInfo, val isSystem: Boolean)
    private var raw: List<Raw> = emptyList()

    /** Every launchable app, hidden ones included, sorted by name. */
    var apps by mutableStateOf<List<AppEntry>>(emptyList())
        private set
    var appsByKey by mutableStateOf<Map<String, AppEntry>>(emptyMap())
        private set
    var loaded by mutableStateOf(false)
        private set

    private var loadJob: Job? = null

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) = reload(packageName)
        override fun onPackageAdded(packageName: String, user: UserHandle) = reload(packageName)
        override fun onPackageChanged(packageName: String, user: UserHandle) = reload(packageName)
        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = reload(*packageNames)
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = reload(*packageNames)
    }

    init {
        launcherApps?.registerCallback(callback)
        reload()
        viewModelScope.launch {
            snapshotFlow { Triple(iconConfig(), prefs.customLabels, prefs.iconPack to prefs.iconPackAdapt) }
                .distinctUntilChanged()
                .drop(1)
                .collectLatest { rerender() }
        }
    }

    fun iconConfig() = IconConfig(
        style = prefs.iconStyle,
        density = prefs.iconDensity,
        shaded = prefs.iconShadedDots,
        unlit = prefs.iconUnlitDots,
        dotShape = prefs.dotShape,
        adaptUnsupported = prefs.adaptUnsupported,
    )

    private fun reload(vararg changed: String) {
        changed.forEach { pkg -> sources.keys.filter { it.startsWith("$pkg/") }.forEach { sources.remove(it) } }
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            raw = withContext(Dispatchers.IO) { queryApps() }
            rerender()
            if (!layout.isInitialised && apps.isNotEmpty()) {
                layout.setDefault(DefaultApps.resolve(context, apps))
            }
            loaded = true
        }
    }

    private fun queryApps(): List<Raw> {
        val la = launcherApps ?: return emptyList()
        val profiles = runCatching { la.profiles }.getOrNull() ?: listOf(Process.myUserHandle())
        val collator = Collator.getInstance()
        val me = context.packageName
        return profiles.flatMap { user ->
            runCatching { la.getActivityList(null, user) }.getOrDefault(emptyList()).mapNotNull { info ->
                if (info.componentName.packageName == me) return@mapNotNull null
                val sys = (info.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                val suffix = if (user == Process.myUserHandle()) "" else "#${user.hashCode()}"
                Raw(info.componentName.flattenToString() + suffix, info.label?.toString() ?: info.componentName.packageName, info, sys)
            }
        }.sortedWith { a, b -> collator.compare(a.label, b.label) }
    }

    private var packFor: Pair<String, Boolean>? = null
    private var pack: IconPack? = null

    private suspend fun rerender() {
        val cfg = iconConfig()
        val labels = prefs.customLabels
        val packKey = prefs.iconPack to prefs.iconPackAdapt
        val list = withContext(Dispatchers.Default) {
            if (packKey != packFor) {
                sources.clear()
                pack = if (packKey.first.isBlank()) null else IconPack.load(context, packKey.first)
                packFor = packKey
            }
            val dpi = context.resources.displayMetrics.densityDpi
            raw.map { r ->
                val src = sources.getOrPut(r.key) {
                    runCatching {
                        val packIcon = pack?.drawableFor(r.info.componentName, dpi)
                        if (packIcon != null) engine.analyzePack(packIcon, packKey.second) else engine.analyze(r.info)
                    }.getOrElse { fallbackSource() }
                }
                val (bmp, tint) = engine.render(src, cfg)
                val label = labels[r.key] ?: r.label
                AppEntry(
                    key = r.key, label = label, searchKey = normalize(label) + " " + normalize(r.label),
                    component = r.info.componentName, user = r.info.user, isSystem = r.isSystem,
                    source = src, icon = bmp, tintable = tint, keepsOriginal = engine.keepsOriginal(src, cfg),
                )
            }.sortedWith { a, b -> Collator.getInstance().compare(a.label, b.label) }
        }
        apps = list
        appsByKey = list.associateBy { it.key }
    }

    private fun fallbackSource(): IconSource {
        val bmp = android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888)
        return IconSource(ByteArray(IconEngine.MASK * IconEngine.MASK), bmp, android.graphics.Color.WHITE)
    }

    /** Opens [app], growing out of its icon at [bounds] (screen coordinates). */
    fun launch(app: AppEntry, view: View?, bounds: Rect?) {
        // Put the status bar back before another app shows, not after.
        com.monodot.launcher.system.StatusIcons.restore(context, prefs)
        // Accessibility goes off before the app starts, so it never sees it on; give Android a moment to let go of it.
        val paused = com.monodot.launcher.system.AccessPause.pause(context, prefs)
        if (paused || (prefs.accessPause && com.monodot.launcher.system.LockService.isConnected)) {
            // Cover the wait with the launcher's own opening, then fade the app in over it.
            // The blur switches off once the panel covers the screen, so you don't see it drop.
            com.monodot.launcher.ui.LaunchCover.start(bounds)
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ com.monodot.launcher.ui.BlurState.beforeLaunch() }, 130)
            // Wait until Android has really let go of the service, not a fixed guess, then a little more.
            val handler = android.os.Handler(android.os.Looper.getMainLooper())
            val start = android.os.SystemClock.uptimeMillis()
            val check = object : Runnable {
                override fun run() {
                    val waited = android.os.SystemClock.uptimeMillis() - start
                    if ((com.monodot.launcher.system.LockService.isConnected && waited < 2000) || waited < 150) handler.postDelayed(this, 30)
                    else handler.postDelayed({ open(app, view, bounds, fade = true) }, 60)
                }
            }
            handler.post(check)
            return
        }
        // The blur goes fully off before the app starts too.
        com.monodot.launcher.ui.BlurState.beforeLaunch()
        open(app, view, bounds)
    }

    private fun open(app: AppEntry, view: View?, bounds: Rect?, fade: Boolean = false) {
        if (prefs.plainLaunch && app.user == Process.myUserHandle()) {
            val intent = Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(app.component)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            val fadeIn = if (fade) ActivityOptions.makeCustomAnimation(context, android.R.anim.fade_in, android.R.anim.fade_out).toBundle() else null
            runCatching { context.startActivity(intent, fadeIn) }
                .onFailure { android.widget.Toast.makeText(context, com.monodot.launcher.ui.tr("Couldn't open %s").format(app.label), android.widget.Toast.LENGTH_SHORT).show() }
            return
        }
        val opts = if (fade) {
            ActivityOptions.makeCustomAnimation(context, android.R.anim.fade_in, android.R.anim.fade_out).toBundle()
        } else if (view != null && bounds != null && view.isAttachedToWindow) {
            val loc = IntArray(2)
            view.getLocationOnScreen(loc)
            ActivityOptions.makeScaleUpAnimation(
                view, bounds.left - loc[0], bounds.top - loc[1], bounds.width(), bounds.height()
            ).toBundle()
        } else null
        runCatching { launcherApps?.startMainActivity(app.component, app.user, bounds, opts) }
            .onFailure { android.widget.Toast.makeText(context, com.monodot.launcher.ui.tr("Couldn't open %s").format(app.label), android.widget.Toast.LENGTH_SHORT).show() }
    }

    fun openAppInfo(app: AppEntry) {
        runCatching { launcherApps?.startAppDetailsActivity(app.component, app.user, null, null) }
    }

    fun uninstall(app: AppEntry) {
        context.startSafely(Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.packageName}")))
    }

    fun setHidden(app: AppEntry, hidden: Boolean) {
        prefs.hiddenApps = if (hidden) prefs.hiddenApps + app.key else prefs.hiddenApps - app.key
    }

    fun rename(app: AppEntry, newLabel: String?) {
        val m = prefs.customLabels.toMutableMap()
        if (newLabel.isNullOrBlank()) m.remove(app.key) else m[app.key] = newLabel.trim()
        prefs.customLabels = m
    }

    fun originalLabel(app: AppEntry): String = raw.firstOrNull { it.key == app.key }?.label ?: app.label

    fun removeHomeItem(id: Long) {
        val item = layout.items.firstOrNull { it.id == id }
        if (item != null && item.appWidgetId != -1) runCatching { widgetHost.deleteAppWidgetId(item.appWidgetId) }
        layout.remove(id)
    }

    fun resetHome() {
        layout.items.filter { it.appWidgetId != -1 }.forEach { runCatching { widgetHost.deleteAppWidgetId(it.appWidgetId) } }
        layout.setDefault(DefaultApps.resolve(context, apps))
    }

    fun openWebSearch(query: String) {
        val web = Intent(Intent.ACTION_WEB_SEARCH).putExtra(android.app.SearchManager.QUERY, query)
        if (!context.startSafely(web)) {
            context.startSafely(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(query))))
        }
    }

    /** Opens Google search: the Google app's search box if installed, otherwise google.com. */
    fun openGoogleSearch(query: String = "") {
        val gsa = "com.google.android.googlequicksearchbox"
        val tries = listOf(
            Intent("android.search.action.GLOBAL_SEARCH").setPackage(gsa).putExtra(android.app.SearchManager.QUERY, query),
            Intent(Intent.ACTION_WEB_SEARCH).setPackage(gsa).putExtra(android.app.SearchManager.QUERY, query),
            Intent(Intent.ACTION_VIEW, Uri.parse(
                if (query.isBlank()) "https://www.google.com/" else "https://www.google.com/search?q=" + Uri.encode(query)
            )),
        )
        for (i in tries) if (context.startSafely(i)) return
    }

    fun providerLabel(component: ComponentName?): String =
        component?.let { c -> apps.firstOrNull { it.packageName == c.packageName }?.label } ?: ""

    override fun onCleared() {
        launcherApps?.unregisterCallback(callback)
        super.onCleared()
    }

    companion object {
        fun normalize(s: String): String =
            Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase()
    }
}
