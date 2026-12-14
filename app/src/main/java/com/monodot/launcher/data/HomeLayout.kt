package com.monodot.launcher.data

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject

/** Built-in widgets, with the sizes (columns x rows) each one can take. */
enum class WidgetType(val label: String, val sizes: List<Pair<Int, Int>>) {
    DIGITAL_CLOCK("Dot clock", listOf(4 to 2, 2 to 1, 2 to 2)),
    ANALOG_CLOCK("Analog clock", listOf(2 to 2, 1 to 1)),
    DATE("Date", listOf(1 to 1, 2 to 1, 2 to 2)),
    CALENDAR("Month", listOf(2 to 2, 4 to 2)),
    WEATHER("Weather", listOf(1 to 1, 2 to 1, 2 to 2)),
    BATTERY("Battery", listOf(1 to 1, 2 to 1, 2 to 2)),
    TORCH("Torch", listOf(2 to 1, 1 to 1)),
    AUTO_ROTATE("Auto-rotate", listOf(2 to 2, 1 to 1, 2 to 1)),
    PROGRESS("Progress", listOf(2 to 1, 4 to 1, 2 to 2)),
    WORLD_CLOCK("World clock", listOf(1 to 1, 2 to 1)),
    SHORTCUT("Quick panel", listOf(1 to 1, 2 to 1)),
    STORAGE("Storage", listOf(1 to 1, 2 to 1)),
    SEARCH("Search bar", listOf(4 to 1, 3 to 1, 2 to 1, 1 to 1)),
    ANDROID("Android widget", listOf(2 to 1, 2 to 2, 4 to 1, 4 to 2, 4 to 3)),
}

enum class WidgetShape(val label: String) { AUTO("Auto"), CIRCLE("Circle"), SQUARE("Square"), NONE("No background") }

@Immutable
data class HomeItem(
    val id: Long,
    /** Set for apps. */
    val appKey: String? = null,
    /** Set for widgets. */
    val widget: WidgetType? = null,
    val w: Int = 1,
    val h: Int = 1,
    val appWidgetId: Int = -1,
    val options: Map<String, String> = emptyMap(),
) {
    val isApp get() = appKey != null
    fun opt(key: String, def: String) = options[key] ?: def
    val shape: WidgetShape get() = runCatching { WidgetShape.valueOf(opt("shape", "AUTO")) }.getOrDefault(WidgetShape.AUTO)

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        appKey?.let { put("app", it) }
        widget?.let { put("widget", it.name) }
        put("w", w); put("h", h)
        if (appWidgetId != -1) put("awid", appWidgetId)
        if (options.isNotEmpty()) put("opts", JSONObject(options))
    }

    companion object {
        fun fromJson(o: JSONObject): HomeItem? = runCatching {
            val opts = o.optJSONObject("opts")?.let { j -> j.keys().asSequence().associateWith { j.getString(it) } } ?: emptyMap()
            HomeItem(
                id = o.getLong("id"),
                appKey = if (o.has("app")) o.getString("app") else null,
                widget = if (o.has("widget")) WidgetType.valueOf(o.getString("widget")) else null,
                w = o.optInt("w", 1), h = o.optInt("h", 1),
                appWidgetId = o.optInt("awid", -1),
                options = opts,
            )
        }.getOrNull()
    }
}

/** Where an item sits on the home grid after packing. */
data class Placed(val item: HomeItem, val col: Int, val row: Int, val w: Int, val h: Int)

/** The ordered list of things on the home screen. */
class HomeLayout(private val prefs: Prefs) {
    var items: List<HomeItem> by mutableStateOf(load())
        private set

    val isInitialised: Boolean get() = prefs.sp.contains(KEY)

    private fun load(): List<HomeItem> = runCatching {
        val arr = JSONArray(prefs.sp.getString(KEY, "[]"))
        (0 until arr.length()).mapNotNull { HomeItem.fromJson(arr.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    private fun save(list: List<HomeItem>) {
        items = list
        val arr = JSONArray().apply { list.forEach { put(it.toJson()) } }
        prefs.sp.edit().putString(KEY, arr.toString()).apply()
    }

    private fun nextId() = (items.maxOfOrNull { it.id } ?: 0L) + 1L

    fun setDefault(appKeys: List<String>) {
        var id = 1L
        val list = mutableListOf(
            HomeItem(id++, widget = WidgetType.DIGITAL_CLOCK, w = 4, h = 2, options = mapOf("shape" to "NONE")),
            HomeItem(id++, widget = WidgetType.DATE, w = 1, h = 1),
            HomeItem(id++, widget = WidgetType.WEATHER, w = 1, h = 1),
            HomeItem(id++, widget = WidgetType.TORCH, w = 2, h = 1),
            HomeItem(id++, widget = WidgetType.AUTO_ROTATE, w = 2, h = 2),
            HomeItem(id++, widget = WidgetType.BATTERY, w = 2, h = 1),
        )
        appKeys.take(4).forEach { list += HomeItem(id++, appKey = it) }
        list += HomeItem(id++, widget = WidgetType.SEARCH, w = 4, h = 1)
        save(list)
    }

    fun contains(appKey: String) = items.any { it.appKey == appKey }

    fun addApp(appKey: String) {
        if (!contains(appKey)) save(items + HomeItem(nextId(), appKey = appKey))
    }

    fun addWidget(type: WidgetType, w: Int, h: Int, appWidgetId: Int = -1, options: Map<String, String> = emptyMap()) {
        save(items + HomeItem(nextId(), widget = type, w = w, h = h, appWidgetId = appWidgetId, options = options))
    }

    fun remove(id: Long) = save(items.filterNot { it.id == id })

    fun removeApp(appKey: String) = save(items.filterNot { it.appKey == appKey })

    fun update(id: Long, transform: (HomeItem) -> HomeItem) = save(items.map { if (it.id == id) transform(it) else it })

    fun setOption(id: Long, key: String, value: String) = update(id) { it.copy(options = it.options + (key to value)) }

    fun move(id: Long, delta: Int) {
        val list = items.toMutableList()
        val from = list.indexOfFirst { it.id == id }
        if (from < 0) return
        val to = (from + delta).coerceIn(0, list.lastIndex)
        if (from == to) return
        list.add(to, list.removeAt(from))
        save(list)
    }

    companion object {
        private const val KEY = "home_items"

        /** Packs items into a grid of [columns], left to right and top to bottom, filling gaps. */
        fun pack(items: List<HomeItem>, columns: Int): List<Placed> {
            val occupied = mutableListOf<BooleanArray>()
            fun free(r: Int, c: Int, w: Int, h: Int): Boolean {
                if (c + w > columns) return false
                for (rr in r until r + h) {
                    while (occupied.size <= rr) occupied.add(BooleanArray(columns))
                    for (cc in c until c + w) if (occupied[rr][cc]) return false
                }
                return true
            }
            val out = ArrayList<Placed>()
            for (item in items) {
                val w = item.w.coerceIn(1, columns)
                val h = item.h.coerceAtLeast(1)
                var r = 0
                var placed = false
                while (!placed) {
                    for (c in 0..columns - w) {
                        if (free(r, c, w, h)) {
                            for (rr in r until r + h) for (cc in c until c + w) occupied[rr][cc] = true
                            out += Placed(item, c, r, w, h)
                            placed = true
                            break
                        }
                    }
                    r++
                }
            }
            return out
        }
    }
}
