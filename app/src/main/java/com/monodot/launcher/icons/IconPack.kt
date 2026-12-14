package com.monodot.launcher.icons

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.drawable.Drawable
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

/** An installed third-party icon pack (the common "appfilter.xml" format used by most packs). */
class IconPack private constructor(val packageName: String, private val res: Resources, private val map: Map<String, String>) {

    @SuppressLint("DiscouragedApi")
    fun drawableFor(component: ComponentName, densityDpi: Int): Drawable? {
        val name = map[component.flattenToString()] ?: map[component.packageName] ?: return null
        val id = res.getIdentifier(name, "drawable", packageName).takeIf { it != 0 }
            ?: res.getIdentifier(name, "mipmap", packageName).takeIf { it != 0 } ?: return null
        return runCatching { res.getDrawableForDensity(id, densityDpi, null) }.getOrNull()
    }

    val size: Int get() = map.size

    /** A drawable from the pack by its resource name, for picking one icon by hand. */
    @SuppressLint("DiscouragedApi")
    fun drawableNamed(name: String, densityDpi: Int): Drawable? {
        val id = res.getIdentifier(name, "drawable", packageName).takeIf { it != 0 }
            ?: res.getIdentifier(name, "mipmap", packageName).takeIf { it != 0 } ?: return null
        return runCatching { res.getDrawableForDensity(id, densityDpi, null) }.getOrNull()
    }

    /** Every icon the pack offers: its own drawable.xml list when it has one, else the icons it maps to apps. */
    @SuppressLint("DiscouragedApi")
    fun iconNames(): List<String> {
        val names = LinkedHashSet<String>()
        runCatching {
            val xmlId = res.getIdentifier("drawable", "xml", packageName)
            val parser: XmlPullParser = if (xmlId != 0) res.getXml(xmlId) else
                XmlPullParserFactory.newInstance().newPullParser().apply { setInput(res.assets.open("drawable.xml"), "UTF-8") }
            var ev = parser.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && parser.name == "item") parser.getAttributeValue(null, "drawable")?.let { names += it }
                ev = parser.next()
            }
        }
        if (names.isEmpty()) names += map.values
        return names.toList()
    }

    /** The pack's own icon for [component], if it has one. */
    fun nameFor(component: ComponentName): String? = map[component.flattenToString()] ?: map[component.packageName]

    companion object {
        private val PACK_ACTIONS = listOf(
            "org.adw.launcher.THEMES", "com.novalauncher.THEME", "com.teslacoilsw.launcher.THEME",
            "com.gau.go.launcherex.theme", "com.anddoes.launcher.THEME",
        )

        /** Icon packs installed on the phone: package name to display name. */
        fun installed(context: Context): List<Pair<String, String>> {
            val pm = context.packageManager
            return PACK_ACTIONS.flatMap { action ->
                runCatching { pm.queryIntentActivities(Intent(action), PackageManager.GET_META_DATA) }.getOrDefault(emptyList())
            }.map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
                .distinctBy { it.first }
                .sortedBy { it.second.lowercase() }
        }

        @SuppressLint("DiscouragedApi")
        fun load(context: Context, pkg: String): IconPack? = runCatching {
            val res = context.packageManager.getResourcesForApplication(pkg)
            val map = HashMap<String, String>()
            val xmlId = res.getIdentifier("appfilter", "xml", pkg)
            val parser: XmlPullParser = if (xmlId != 0) {
                res.getXml(xmlId)
            } else {
                XmlPullParserFactory.newInstance().newPullParser().apply {
                    setInput(res.assets.open("appfilter.xml"), "UTF-8")
                }
            }
            var ev = parser.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && parser.name == "item") {
                    val comp = parser.getAttributeValue(null, "component")
                    val drawable = parser.getAttributeValue(null, "drawable")
                    if (comp != null && drawable != null && comp.startsWith("ComponentInfo{") && comp.endsWith("}")) {
                        val flat = comp.removePrefix("ComponentInfo{").removeSuffix("}")
                        map.putIfAbsent(flat, drawable)
                        ComponentName.unflattenFromString(flat)?.packageName?.let { map.putIfAbsent(it, drawable) }
                    }
                }
                ev = parser.next()
            }
            IconPack(pkg, res, map)
        }.getOrNull()
    }
}
