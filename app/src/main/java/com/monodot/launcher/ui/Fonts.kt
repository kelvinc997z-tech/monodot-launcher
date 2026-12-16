package com.monodot.launcher.ui

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.font.FontFamily
import java.io.File

/** Fonts the launcher and its widgets can use. CUSTOM is a font file the user imported. */
enum class FontChoice(val label: String, val system: String?) {
    SYSTEM("System", "sans-serif"),
    LIGHT("Light", "sans-serif-light"),
    MEDIUM("Medium", "sans-serif-medium"),
    BOLD("Bold", "sans-serif-black"),
    CONDENSED("Condensed", "sans-serif-condensed"),
    SERIF("Serif", "serif"),
    MONO("Mono", "monospace"),
    CASUAL("Casual", "casual"),
    DOT("Dot", null),
    CUSTOM("Your font", null),
}

/** The launcher's own text font. */
val LocalAppFont = staticCompositionLocalOf<FontFamily> { FontFamily.Default }

/** The font widgets draw their small text in. Null falls back to the launcher's font. */
val LocalWidgetFont = staticCompositionLocalOf<FontFamily?> { null }

/** True when widgets draw their small text in dots too, to match the big dot numbers. */
val LocalWidgetDots = staticCompositionLocalOf { false }

object Fonts {
    const val APP = "app"
    const val WIDGET = "widget"

    /** Goes up whenever an imported font changes, so the screens pick the new one up. */
    val revision = mutableIntStateOf(0)

    private val cache = HashMap<String, Pair<Long, FontFamily>>()

    private fun file(context: Context, slot: String) = File(File(context.filesDir, "fonts"), slot)

    /** Monodot's own dot-matrix font, built from the same glyphs as the dot text (tools/make_dot_font.py). */
    private val dotFamily = FontFamily(androidx.compose.ui.text.font.Font(com.monodot.launcher.R.font.monodot_dot))
    /** The dot font itself, for screens that always use it. */
    val dot: FontFamily get() = dotFamily

    fun hasCustom(context: Context, slot: String) = file(context, slot).exists()

    /** The font for [choice]; an imported font that's missing or broken falls back to the system one. */
    fun family(context: Context, choice: FontChoice, slot: String): FontFamily {
        if (choice == FontChoice.DOT) return dotFamily
        if (choice != FontChoice.CUSTOM) {
            return if (choice == FontChoice.SYSTEM) FontFamily.Default
            else runCatching { FontFamily(Typeface.create(choice.system, Typeface.NORMAL)) }.getOrDefault(FontFamily.Default)
        }
        val f = file(context, slot)
        if (!f.exists()) return FontFamily.Default
        synchronized(cache) {
            val hit = cache[slot]
            if (hit != null && hit.first == f.lastModified()) return hit.second
            val fam = runCatching { FontFamily(Typeface.createFromFile(f)) }.getOrNull() ?: return FontFamily.Default
            cache[slot] = f.lastModified() to fam
            return fam
        }
    }

    /** Copies a .ttf or .otf file in as the font for [slot]. False when it isn't a font Android can read. */
    fun import(context: Context, uri: Uri, slot: String): Boolean = runCatching {
        val dir = File(context.filesDir, "fonts").apply { mkdirs() }
        val tmp = File(dir, "$slot.new")
        context.contentResolver.openInputStream(uri)?.use { input -> tmp.outputStream().use { input.copyTo(it) } } ?: return false
        val ok = tmp.length() in 1..(30L * 1024 * 1024) && runCatching { Typeface.createFromFile(tmp) }.getOrNull() != null
        if (!ok) { tmp.delete(); return false }
        val dest = file(context, slot)
        dest.delete()
        if (!tmp.renameTo(dest)) return false
        synchronized(cache) { cache.remove(slot) }
        revision.intValue++
        true
    }.getOrDefault(false)

    /** Widget font setting: "app" (the launcher's font) or a [FontChoice] name. Null means the launcher's font. */
    fun widgetFamily(context: Context, key: String, app: FontFamily): FontFamily? = when (key) {
        "dots", "", "app" -> app
        else -> runCatching { FontChoice.valueOf(key) }.getOrNull()?.let { family(context, it, WIDGET) }
    }

    /** A short list to pick from, with your own font last. Older choices still work if already set. */
    private val picks = listOf(FontChoice.SYSTEM, FontChoice.LIGHT, FontChoice.BOLD, FontChoice.SERIF, FontChoice.MONO, FontChoice.DOT, FontChoice.CUSTOM)

    val appChoices: List<Pair<String, String>> = picks.map { it.name to it.label }

    val widgetChoices: List<Pair<String, String>> =
        listOf("app" to "Launcher font", "dots" to "Dots") + listOf(FontChoice.LIGHT, FontChoice.BOLD, FontChoice.SERIF, FontChoice.CUSTOM).map { it.name to it.label }

    /** For one widget: follow the others, or one of a few fonts, with your own font sixth. */
    val oneWidgetChoices: List<Pair<String, String>> =
        listOf("" to "Same as others", "app" to "Launcher font", "dots" to "Dots") + listOf(FontChoice.LIGHT, FontChoice.BOLD, FontChoice.CUSTOM).map { it.name to it.label }
}
