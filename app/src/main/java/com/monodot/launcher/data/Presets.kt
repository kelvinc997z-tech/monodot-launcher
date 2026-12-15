package com.monodot.launcher.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * A preset is your whole Monodot setup in one file: every setting, the home screen with its widgets and
 * their options, and the pictures and fonts those use (dot pictures, custom icons, fonts). Presets live
 * inside Monodot, and can also go out to a file and come back in.
 */
object Presets {
    private const val PREFS = "monodot"
    private const val MARK = "monodot_preset"
    /** Folders and files that are caches or the presets themselves, so they stay out of a preset. */
    private val skipTop = setOf("presets", "drawer-blur.png", "drawer-blur.tmp")
    private const val MAX_FILE = 8L * 1024 * 1024

    data class Saved(val name: String, val file: File, val savedAt: Long)

    private fun dir(context: Context) = File(context.filesDir, "presets").apply { mkdirs() }

    /** The current setup as a preset. */
    fun build(context: Context, name: String): JSONObject {
        val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val prefs = JSONObject()
        for ((k, v) in sp.all) {
            val o = JSONObject()
            when (v) {
                is Boolean -> o.put("t", "b").put("v", v)
                is Int -> o.put("t", "i").put("v", v)
                is Long -> o.put("t", "l").put("v", v)
                is Float -> o.put("t", "f").put("v", v.toDouble())
                is String -> o.put("t", "s").put("v", v)
                is Set<*> -> o.put("t", "ss").put("v", JSONArray(v.map { it.toString() }))
                else -> continue
            }
            prefs.put(k, o)
        }
        val files = JSONObject()
        val root = context.filesDir
        root.walkTopDown().filter { it.isFile }.forEach { f ->
            val rel = f.relativeTo(root).path
            if (rel.substringBefore('/') in skipTop || f.length() > MAX_FILE) return@forEach
            runCatching { files.put(rel, Base64.encodeToString(f.readBytes(), Base64.NO_WRAP)) }
        }
        return JSONObject()
            .put(MARK, 1)
            .put("name", name)
            .put("saved", System.currentTimeMillis())
            .put("prefs", prefs)
            .put("files", files)
    }

    /** Folder in the phone's storage where saved presets also go, so they're easy to find and copy. */
    const val FOLDER = "Documents/Monodot"

    /** Saves the setup inside Monodot, and a copy in [FOLDER]. Returns (saved, copied to the folder). */
    fun save(context: Context, name: String): Pair<Boolean, Boolean> {
        val clean = name.trim().ifBlank { "Preset" }
        val text = runCatching { build(context, clean).toString() }.getOrNull() ?: return false to false
        val ok = runCatching { File(dir(context), "p-${System.currentTimeMillis()}.json").writeText(text); true }.getOrDefault(false)
        val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(java.util.Date())
        val fileName = "${clean.replace(Regex("[^A-Za-z0-9 _.-]"), "_").take(40).trim()} $stamp.json"
        return ok to toFolder(context, fileName, text)
    }

    /** Writes a file into [FOLDER] (Android 10 and newer, which needs no storage permission for it). */
    private fun toFolder(context: Context, fileName: String, text: String): Boolean = runCatching {
        if (android.os.Build.VERSION.SDK_INT < 29) return false
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "application/json")
            put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOCUMENTS + "/Monodot")
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(android.provider.MediaStore.Files.getContentUri("external"), values) ?: return false
        val wrote = resolver.openOutputStream(uri)?.use { it.write(text.toByteArray()); true } ?: false
        if (!wrote) resolver.delete(uri, null, null)
        wrote
    }.getOrDefault(false)

    /** Saves straight into [FOLDER] under a dated name. */
    fun exportToFolder(context: Context): Boolean = runCatching {
        val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(java.util.Date())
        toFolder(context, "monodot-preset-$stamp.json", build(context, "Exported").toString())
    }.getOrDefault(false)

    fun list(context: Context): List<Saved> = dir(context).listFiles().orEmpty()
        .filter { it.name.endsWith(".json") }
        .mapNotNull { f ->
            runCatching {
                // Only the start of the file is read for the name, so long presets list quickly.
                val head = f.bufferedReader().use { r -> CharArray(600).let { b -> String(b, 0, r.read(b).coerceAtLeast(0)) } }
                val name = Regex("\"name\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").find(head)?.groupValues?.get(1)
                    ?.let { JSONObject("{\"n\":\"$it\"}").getString("n") } ?: f.nameWithoutExtension
                Saved(name, f, f.lastModified())
            }.getOrNull()
        }
        .sortedByDescending { it.savedAt }

    fun delete(saved: Saved) { runCatching { saved.file.delete() } }

    fun read(saved: Saved): JSONObject? = runCatching { JSONObject(saved.file.readText()) }.getOrNull()?.takeIf { it.has(MARK) }

    fun export(context: Context, uri: Uri): Boolean = runCatching {
        val text = build(context, "Exported").toString()
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) } ?: return false
        true
    }.getOrDefault(false)

    fun import(context: Context, uri: Uri): JSONObject? = runCatching {
        val text = context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: return null
        JSONObject(text)
    }.getOrNull()?.takeIf { it.has(MARK) }

    /** Keeps an imported preset in the list too, so it can be loaded again later. */
    fun keep(context: Context, preset: JSONObject) {
        runCatching { File(dir(context), "p-${System.currentTimeMillis()}.json").writeText(preset.toString()) }
    }

    /** Replaces the current setup with [preset]. Monodot has to restart afterwards to show it. */
    fun apply(context: Context, preset: JSONObject): Boolean = runCatching {
        if (!preset.has(MARK)) return false
        val root = context.filesDir.canonicalFile
        preset.optJSONObject("files")?.let { files ->
            files.keys().forEach { rel ->
                val target = File(root, rel).canonicalFile
                // Only into Monodot's own storage, never anywhere else.
                if (!target.path.startsWith(root.path + File.separator)) return@forEach
                if (rel.substringBefore('/') in skipTop) return@forEach
                target.parentFile?.mkdirs()
                runCatching { target.writeBytes(Base64.decode(files.getString(rel), Base64.NO_WRAP)) }
            }
        }
        val prefs = preset.getJSONObject("prefs")
        val e = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear()
        prefs.keys().forEach { k ->
            val o = prefs.getJSONObject(k)
            when (o.optString("t")) {
                "b" -> e.putBoolean(k, o.getBoolean("v"))
                "i" -> e.putInt(k, o.getInt("v"))
                "l" -> e.putLong(k, o.getLong("v"))
                "f" -> e.putFloat(k, o.getDouble("v").toFloat())
                "s" -> e.putString(k, o.getString("v"))
                "ss" -> e.putStringSet(k, o.getJSONArray("v").let { a -> (0 until a.length()).map { a.getString(it) }.toSet() })
            }
        }
        e.commit()
    }.getOrDefault(false)

    /** Starts Monodot afresh so every screen reads the loaded setup. */
    fun restart(context: Context) {
        val intent = Intent(context, com.monodot.launcher.MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        context.startActivity(intent)
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ android.os.Process.killProcess(android.os.Process.myPid()) }, 350)
    }
}
