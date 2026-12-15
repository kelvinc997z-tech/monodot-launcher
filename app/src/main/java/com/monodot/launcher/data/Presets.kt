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

    /** A saved preset: a file in [FOLDER] ([uri]), or one kept inside Monodot by an older version ([file]). */
    data class Saved(val name: String, val savedAt: Long, val uri: Uri? = null, val file: File? = null)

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

    /** Folder in the phone's storage where presets are saved as files, so they're easy to find and copy. */
    const val FOLDER = "Documents/Monodot"
    private const val REL = "Documents/Monodot/"

    /** True where presets go to [FOLDER]. Older Android keeps them inside Monodot instead. */
    val usesFolder get() = android.os.Build.VERSION.SDK_INT >= 29

    private fun stamp() = java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(java.util.Date())
    private fun fileName(name: String) =
        "${name.replace(Regex("[^A-Za-z0-9 _.-]"), "_").take(40).trim().ifBlank { "Preset" }} ${stamp()}.json"

    /** Saves the setup as a .json file in [FOLDER] (inside Monodot on Android 9 and older). */
    fun save(context: Context, name: String): Boolean {
        val clean = name.trim().ifBlank { "Preset" }
        val text = runCatching { build(context, clean).toString() }.getOrNull() ?: return false
        return if (usesFolder) toFolder(context, fileName(clean), text)
        else runCatching { File(dir(context), "p-${System.currentTimeMillis()}.json").writeText(text); true }.getOrDefault(false)
    }

    /** Writes a file into [FOLDER] (Android 10 and newer, which needs no storage permission for it). */
    private fun toFolder(context: Context, fileName: String, text: String): Boolean = runCatching {
        if (!usesFolder) return false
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

    /** Moves presets that older versions kept inside Monodot into [FOLDER], once. */
    private fun migrate(context: Context) {
        if (!usesFolder) return
        dir(context).listFiles().orEmpty().filter { it.name.endsWith(".json") }.forEach { f ->
            runCatching {
                val text = f.readText()
                val name = runCatching { JSONObject(text).optString("name") }.getOrNull().orEmpty().ifBlank { "Preset" }
                if (toFolder(context, fileName(name), text)) f.delete()
            }
        }
    }

    private val nameRx = Regex("\"name\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")
    private val savedRx = Regex("\"saved\"\\s*:\\s*(\\d+)")

    /** Reads just the start of a preset for its name and time, so long presets list quickly. */
    private fun head(open: () -> java.io.InputStream?): Pair<String?, Long?> {
        val text = open()?.bufferedReader()?.use { r -> CharArray(600).let { b -> String(b, 0, r.read(b).coerceAtLeast(0)) } } ?: return null to null
        val name = nameRx.find(text)?.groupValues?.get(1)?.let { runCatching { JSONObject("{\"n\":\"$it\"}").getString("n") }.getOrNull() }
        return name to savedRx.find(text)?.groupValues?.get(1)?.toLongOrNull()
    }

    /** Every saved preset, newest first. */
    fun list(context: Context): List<Saved> {
        migrate(context)
        val out = mutableListOf<Saved>()
        if (usesFolder) runCatching {
            val base = android.provider.MediaStore.Files.getContentUri("external")
            val cols = arrayOf(
                android.provider.MediaStore.MediaColumns._ID,
                android.provider.MediaStore.MediaColumns.DISPLAY_NAME,
                android.provider.MediaStore.MediaColumns.DATE_MODIFIED,
            )
            context.contentResolver.query(
                base, cols,
                "${android.provider.MediaStore.MediaColumns.RELATIVE_PATH} = ? AND ${android.provider.MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?",
                arrayOf(REL, "%.json"), null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val uri = android.content.ContentUris.withAppendedId(base, c.getLong(0))
                    val (name, at) = runCatching { head { context.contentResolver.openInputStream(uri) } }.getOrDefault(null to null)
                    out += Saved(name ?: c.getString(1).removeSuffix(".json"), at ?: c.getLong(2) * 1000, uri = uri)
                }
            }
        }
        dir(context).listFiles().orEmpty().filter { it.name.endsWith(".json") }.forEach { f ->
            runCatching {
                val (name, at) = head { f.inputStream() }
                out += Saved(name ?: f.nameWithoutExtension, at ?: f.lastModified(), file = f)
            }
        }
        return out.sortedByDescending { it.savedAt }
    }

    fun delete(context: Context, saved: Saved) {
        runCatching {
            saved.uri?.let { context.contentResolver.delete(it, null, null) }
            saved.file?.delete()
        }
    }

    fun read(context: Context, saved: Saved): JSONObject? = runCatching {
        val text = saved.uri?.let { u -> context.contentResolver.openInputStream(u)?.use { it.readBytes().toString(Charsets.UTF_8) } }
            ?: saved.file?.readText() ?: return null
        JSONObject(text)
    }.getOrNull()?.takeIf { it.has(MARK) }

    fun export(context: Context, uri: Uri): Boolean = runCatching {
        val text = build(context, "Exported").toString()
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) } ?: return false
        true
    }.getOrDefault(false)

    fun import(context: Context, uri: Uri): JSONObject? = runCatching {
        val text = context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: return null
        JSONObject(text)
    }.getOrNull()?.takeIf { it.has(MARK) }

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
