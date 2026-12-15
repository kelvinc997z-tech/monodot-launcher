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

private const val HOME_BEFORE_ONLY = "home_before_only"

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
            snapshotFlow { listOf(iconConfig(), prefs.customLabels, prefs.iconPack to prefs.iconPackAdapt, prefs.customIcons) }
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
            fillHome()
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
        val custom = prefs.customIcons
        val list = withContext(Dispatchers.Default) {
            if (packKey != packFor) {
                sources.clear()
                pack = if (packKey.first.isBlank()) null else IconPack.load(context, packKey.first)
                packFor = packKey
            }
            val dpi = context.resources.displayMetrics.densityDpi
            raw.map { r ->
                val spec = custom[r.key]
                val src = sources.getOrPut(if (spec != null) r.key + "|" + spec else r.key) {
                    spec?.let { runCatching { customSource(it, dpi) }.getOrNull() } ?: runCatching {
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
                    installedAt = runCatching { r.info.firstInstallTime }.getOrDefault(0L),
                )
            }.sortedWith { a, b -> Collator.getInstance().compare(a.label, b.label) }
        }
        apps = list
        appsByKey = list.associateBy { it.key }
        noteNewApps(list.map { it.key }.toSet())
    }

    /** Marks apps that weren't here before as new. The very first time, nothing is new. */
    private fun noteNewApps(keys: Set<String>) {
        if (keys.isEmpty()) return
        val known = prefs.knownApps
        if (known.isNotEmpty()) {
            val added = keys - known
            val fresh = (prefs.newApps + added) intersect keys
            if (fresh != prefs.newApps) prefs.newApps = fresh
            val once = prefs.newOpenedOnce intersect fresh
            if (once != prefs.newOpenedOnce) prefs.newOpenedOnce = once
        }
        if (keys != known) prefs.knownApps = keys
    }

    /** A new app loses its NEW mark on its second opening. */
    private fun openedNew(key: String) {
        if (key !in prefs.newApps) return
        if (key in prefs.newOpenedOnce) {
            prefs.newApps = prefs.newApps - key
            prefs.newOpenedOnce = prefs.newOpenedOnce - key
        } else prefs.newOpenedOnce = prefs.newOpenedOnce + key
    }

    private val pickedPacks = java.util.concurrent.ConcurrentHashMap<String, IconPack>()

    /** One app's own icon choice: a pack icon (restyled or as the pack draws it, by the same switch as whole packs), or a picture in your Style. */
    private fun customSource(full: String, dpi: Int): IconSource? {
        val spec = full.substringBefore('#')
        val mode = full.substringAfter('#', "")
        return when {
            spec.startsWith("pack:") -> {
                val rest = spec.removePrefix("pack:")
                val pkg = rest.substringBefore(':')
                val name = rest.substringAfter(':')
                val p = pickedPacks[pkg] ?: IconPack.load(context, pkg)?.also { pickedPacks[pkg] = it }
                val adapt = when (mode) { "dots" -> true; "raw" -> false; else -> prefs.iconPackAdapt }
                p?.drawableNamed(name, dpi)?.let { engine.analyzePack(it, adapt = adapt) }
            }
            spec.startsWith("file:") -> {
                val bmp = android.graphics.BitmapFactory.decodeFile(spec.removePrefix("file:"))
                val d = bmp?.let { android.graphics.drawable.BitmapDrawable(context.resources, it) }
                if (d == null) null else if (mode == "raw") engine.analyzePack(d, adapt = false) else engine.analyze(d, fromPack = true)
            }
            else -> null
        }
    }

    /** Whether [app]'s own icon is restyled into dots: its own choice, else the pack switch (pictures default to restyled). */
    fun customRestyled(app: AppEntry): Boolean {
        val full = prefs.customIcons[app.key] ?: return prefs.iconPackAdapt
        return when (full.substringAfter('#', "")) { "dots" -> true; "raw" -> false; else -> full.startsWith("file:") || prefs.iconPackAdapt }
    }

    /** Sets the restyle choice on [app]'s own icon, if it has one. */
    fun setCustomRestyled(app: AppEntry, on: Boolean) {
        val full = prefs.customIcons[app.key] ?: return
        setCustomIcon(app, full.substringBefore('#') + if (on) "#dots" else "#raw")
    }

    /** Sets or clears ([spec] null) the icon picked for [app]. */
    fun setCustomIcon(app: AppEntry, spec: String?) {
        val m = prefs.customIcons.toMutableMap()
        val old = m[app.key]
        if (spec == null) m.remove(app.key) else m[app.key] = spec
        prefs.customIcons = m
        if (old != null && old.substringBefore('#') != spec?.substringBefore('#') && old.startsWith("file:")) runCatching { java.io.File(old.substringBefore('#').removePrefix("file:")).delete() }
    }

    fun hasCustomIcon(app: AppEntry) = prefs.customIcons.containsKey(app.key)

    /** Copies a picked picture into Monodot, square and small, and uses it as [app]'s icon. */
    fun useIconPicture(app: AppEntry, uri: android.net.Uri, restyle: Boolean = true) {
        viewModelScope.launch {
            val path = withContext(Dispatchers.IO) {
                runCatching {
                    val src = context.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it) } ?: return@runCatching null
                    val side = minOf(src.width, src.height)
                    val sq = android.graphics.Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
                    val out = android.graphics.Bitmap.createScaledBitmap(sq, 256, 256, true)
                    val dir = java.io.File(context.filesDir, "custom_icons").apply { mkdirs() }
                    val f = java.io.File(dir, "${app.key.hashCode()}-${System.currentTimeMillis()}.png")
                    f.outputStream().use { out.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                    f.absolutePath
                }.getOrNull()
            }
            if (path != null) setCustomIcon(app, "file:$path" + if (restyle) "#dots" else "#raw")
            else android.widget.Toast.makeText(context, com.monodot.launcher.ui.tr("Couldn't read that picture"), android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    /** The app whose icon is being changed, or null. */
    var changingIcon by mutableStateOf<AppEntry?>(null)

    /** The app being renamed, or whose home text size is being set, from the home screen. */
    var renamingApp by mutableStateOf<AppEntry?>(null)
    var sizingHomeApp by mutableStateOf<AppEntry?>(null)

    private fun fallbackSource(): IconSource {
        val bmp = android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888)
        return IconSource(ByteArray(IconEngine.MASK * IconEngine.MASK), bmp, android.graphics.Color.WHITE)
    }

    /** Opens [app], growing out of its icon at [bounds] (screen coordinates). */
    fun launch(app: AppEntry, view: View?, bounds: Rect?) {
        openedNew(app.key)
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
        if (!hidden) fillHome()
    }

    fun rename(app: AppEntry, newLabel: String?) {
        val m = prefs.customLabels.toMutableMap()
        if (newLabel.isNullOrBlank()) m.remove(app.key) else m[app.key] = newLabel.trim()
        prefs.customLabels = m
    }

    fun originalLabel(app: AppEntry): String = raw.firstOrNull { it.key == app.key }?.label ?: app.label

    /** With home screen only on, puts every app that isn't hidden onto the home screen. */
    fun fillHome() {
        if (!layout.isInitialised) return
        fixHomeOnly()
        if (!prefs.homeOnly) return
        val ids = layout.addMissing(apps.filter { it.key !in prefs.hiddenApps }.map { it.key })
        if (ids.isNotEmpty()) prefs.homeOnlyAdded = prefs.homeOnlyAdded + ids.map { it.toString() }
    }

    /** 3.0.8 didn't note which apps it added, so find that batch once and treat it as added. */
    private fun fixHomeOnly() {
        if (prefs.sp.getBoolean("home_only_fix_309", false)) return
        prefs.sp.edit().putBoolean("home_only_fix_309", true).apply()
        if (!prefs.sp.contains("home_only")) return
        val run = layout.bulkAddedRun()
        if (run.isEmpty()) return
        prefs.sp.edit().putString("home_backup_309", layout.rawJson()).apply()
        if (prefs.homeOnly) prefs.homeOnlyAdded = prefs.homeOnlyAdded + run.map { it.toString() }
        else layout.removeApps(run)
    }

    fun setHomeOnly(on: Boolean) {
        if (on == prefs.homeOnly) return
        if (on) {
            // Keep the home screen exactly as it is now, to put back when this is turned off.
            if (layout.isInitialised) prefs.sp.edit().putString(HOME_BEFORE_ONLY, layout.rawJson()).commit()
            prefs.homeOnly = true
            fillHome()
        } else {
            prefs.homeOnly = false
            val before = prefs.sp.getString(HOME_BEFORE_ONLY, null)
            if (before != null) {
                val now = layout.items
                layout.restoreJson(before)
                val keep = layout.items.map { it.appWidgetId }.toSet()
                now.filter { it.appWidgetId != -1 && it.appWidgetId !in keep }
                    .forEach { w -> runCatching { widgetHost.deleteAppWidgetId(w.appWidgetId) } }
                prefs.sp.edit().remove(HOME_BEFORE_ONLY).apply()
            } else {
                layout.removeApps(prefs.homeOnlyAdded.mapNotNull { it.toLongOrNull() }.toSet())
            }
            prefs.homeOnlyAdded = emptySet()
        }
    }

    /**
     * Takes [id] off the home screen. With home screen only on, an app has nowhere else to live,
     * so it is hidden instead, and Hidden apps in the drawer settings brings it back.
     */
    fun takeOffHome(id: Long) {
        val item = layout.items.firstOrNull { it.id == id }
        val key = item?.appKey
        if (prefs.homeOnly && key != null) prefs.hiddenApps = prefs.hiddenApps + key
        removeHomeItem(id)
    }

    /** Hides the app on home from everywhere (it stays in Hidden apps) and takes it off home. */
    fun hideFromHome(id: Long) {
        val key = layout.items.firstOrNull { it.id == id }?.appKey
        if (key != null) prefs.hiddenApps = prefs.hiddenApps + key
        removeHomeItem(id)
    }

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
