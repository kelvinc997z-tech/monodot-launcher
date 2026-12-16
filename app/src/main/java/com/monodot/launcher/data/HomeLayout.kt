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
    PIXEL("Dot picture", listOf(2 to 2, 1 to 1, 4 to 2, 4 to 4)),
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
    /** Grid position; -1 means not placed yet. */
    val col: Int = -1,
    val row: Int = -1,
    /** Set for folders: the apps inside, in order. */
    val apps: List<String>? = null,
) {
    val isPlaced get() = col >= 0 && row >= 0
    val isApp get() = appKey != null
    val isFolder get() = apps != null
    val folderName: String get() = opt("name", "").ifBlank { "Folder" }
    fun opt(key: String, def: String) = options[key] ?: def
    val shape: WidgetShape get() = runCatching { WidgetShape.valueOf(opt("shape", "AUTO")) }.getOrDefault(WidgetShape.AUTO)

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        appKey?.let { put("app", it) }
        widget?.let { put("widget", it.name) }
        put("w", w); put("h", h)
        if (appWidgetId != -1) put("awid", appWidgetId)
        if (options.isNotEmpty()) put("opts", JSONObject(options))
        if (col >= 0) put("c", col)
        if (row >= 0) put("r", row)
        apps?.let { put("folder", JSONArray(it)) }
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
                col = o.optInt("c", -1), row = o.optInt("r", -1),
                apps = o.optJSONArray("folder")?.let { a -> (0 until a.length()).map { a.getString(it) } },
            )
        }.getOrNull()
    }
}

/** Where an item sits on the home grid. */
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

    /** Adds every app in [keys] that isn't on the home screen or in a folder yet, at the end. Returns the new ids. */
    fun addMissing(keys: List<String>): List<Long> {
        val there = HashSet<String>()
        items.forEach { it.appKey?.let(there::add); it.apps?.let(there::addAll) }
        var id = nextId()
        val add = keys.filter { it !in there }.map { HomeItem(id++, appKey = it) }
        if (add.isNotEmpty()) save(items + add)
        return add.map { it.id }
    }

    /** Takes the apps with these ids off home (widgets and folders stay). */
    fun removeApps(ids: Set<Long>) {
        if (ids.isEmpty()) return
        save(items.filterNot { it.isApp && it.id in ids })
    }

    /**
     * Ids of the apps that Home screen only added in one go before it kept track of them:
     * the longest run of back-to-back ids that are all apps, if it's long enough to be that batch.
     */
    fun bulkAddedRun(min: Int = 12): Set<Long> {
        val apps = items.filter { it.isApp }.map { it.id }.sorted()
        var best = emptyList<Long>()
        var cur = ArrayList<Long>()
        for (id in apps) {
            if (cur.isNotEmpty() && id != cur.last() + 1) cur = ArrayList()
            cur += id
            if (cur.size >= best.size) best = cur.toList()
        }
        return if (best.size >= min) best.toSet() else emptySet()
    }

    fun rawJson(): String = prefs.sp.getString(KEY, "[]") ?: "[]"

    /** Puts back a layout saved with [rawJson]. */
    fun restoreJson(json: String) {
        val list = runCatching {
            val arr = JSONArray(json)
            (0 until arr.length()).mapNotNull { HomeItem.fromJson(arr.getJSONObject(it)) }
        }.getOrNull() ?: return
        save(list)
    }

    /**
     * Adds a widget. With pages (Home screen only), widgets live on the first page only, so it goes in a free spot
     * there, and nothing is added when the first page has no room. Returns whether it was added.
     */
    fun addWidget(type: WidgetType, w: Int, h: Int, appWidgetId: Int = -1, options: Map<String, String> = emptyMap(), cols: Int = 4): Boolean {
        val pr = pageRows
        if (pr > 0) {
            val ww = w.coerceIn(1, cols)
            val hh = h.coerceAtMost(pr)
            val cells = cellsOf(items, cols, -1L)
            // The page on screen first, then the home page, then any page with room.
            val pages = listOf(currentPage, homePage).filter { it >= 0 }.distinct()
            for (pg in pages) {
                val base = pg * pr
                for (r in 0..pr - hh) for (c in 0..cols - ww) {
                    if (fits(cells, c, base + r, ww, hh, cols)) {
                        save(items + HomeItem(nextId(), widget = type, w = ww, h = hh, col = c, row = base + r, appWidgetId = appWidgetId, options = options))
                        return true
                    }
                }
            }
            val (c, r) = findSpot(cells, ww, hh, cols, visibleRows, 0, allowHome = true)
            save(items + HomeItem(nextId(), widget = type, w = ww, h = hh, col = c, row = r, appWidgetId = appWidgetId, options = options))
            return true
        }
        save(items + HomeItem(nextId(), widget = type, w = w, h = h, appWidgetId = appWidgetId, options = options))
        return true
    }

    fun remove(id: Long) = save(items.filterNot { it.id == id })

    /** Brings back an item that was just taken off home: where it was if that is still free, otherwise in a free spot. */
    fun putBack(item: HomeItem, cols: Int) {
        val rest = items.filterNot { it.id == item.id }
        val free = item.isPlaced && fits(cellsOf(rest, cols, item.id), item.col, item.row, item.w.coerceIn(1, cols), item.h, cols)
        save(rest + if (free) item else item.copy(col = -1, row = -1))
    }

    fun removeApp(appKey: String) = save(items.filterNot { it.appKey == appKey })

    fun update(id: Long, transform: (HomeItem) -> HomeItem) = save(items.map { if (it.id == id) transform(it) else it })

    fun setOption(id: Long, key: String, value: String) = update(id) { it.copy(options = it.options + (key to value)) }

    /** Rows the screen shows; set by the home screen so new items land in view. */
    var visibleRows: Int = 6

    /**
     * Rows on one page when home is split into pages (Home screen only), or 0 when it isn't.
     * Then the first page is left alone: new items go on the pages after it, and nothing sits across two pages.
     */
    var pageRows: Int = 0

    /** The page that holds the widgets, set by the home screen. New apps go on the pages after it. */
    var homePage: Int = 0

    /** The page on screen, set by the home screen; new widgets go there first. -1 when not known. */
    var currentPage: Int = -1

    private fun cellsOf(list: List<HomeItem>, cols: Int, except: Long): HashSet<Long> {
        val set = HashSet<Long>()
        for (it in list) {
            if (it.id == except || !it.isPlaced) continue
            val w = it.w.coerceIn(1, cols)
            for (r in it.row until it.row + it.h) for (c in it.col until it.col + w) set += key(c, r)
        }
        return set
    }

    private fun key(c: Int, r: Int) = r.toLong() * 1000L + c

    private fun fits(cells: Set<Long>, c: Int, r: Int, w: Int, h: Int, cols: Int): Boolean {
        if (c < 0 || r < 0 || c + w > cols) return false
        for (rr in r until r + h) for (cc in c until c + w) if (key(cc, rr) in cells) return false
        return true
    }

    /** A free spot for a [w]x[h] item, searched from the bottom of the visible grid upwards. */
    private fun findSpot(cells: Set<Long>, w: Int, h: Int, cols: Int, rows: Int, fromPage: Int = -1, allowHome: Boolean = false): Pair<Int, Int> {
        val pr = pageRows
        if (pr > 0) {
            // Pages: top-left first, starting after the home page, never across two pages.
            val hh = h.coerceAtMost(pr)
            var page = (if (fromPage < 0) homePage + 1 else fromPage).coerceAtLeast(0)
            while (page < 1000) {
                if (page == homePage && !allowHome) { page++; continue }
                for (rl in 0..pr - hh) for (c in 0..cols - w) {
                    val r = page * pr + rl
                    if (fits(cells, c, r, w, h, cols)) return c to r
                }
                page++
            }
            return 0 to page * pr
        }
        for (r in (rows - h) downTo 0) for (c in 0..cols - w) if (fits(cells, c, r, w, h, cols)) return c to r
        var r = rows
        while (true) {
            for (c in 0..cols - w) if (fits(cells, c, r, w, h, cols)) return c to r
            r++
        }
    }

    /** Gives every item a position. Old layouts without positions are packed and pushed to the bottom. */
    fun ensurePlaced(cols: Int, rows: Int) {
        visibleRows = rows
        val list = items
        if (list.isEmpty()) return
        val needs = list.any { !it.isPlaced || it.col + it.w.coerceIn(1, cols) > cols || it.w > cols }
        if (!needs) return
        val out: List<HomeItem>
        if (list.none { it.isPlaced }) {
            val packed = pack(list, cols)
            val used = packed.maxOfOrNull { it.row + it.h } ?: 0
            val shift = (rows - used).coerceAtLeast(0)
            out = packed.map { it.item.copy(col = it.col, row = it.row + shift, w = it.w) }
        } else {
            val result = list.toMutableList()
            for (i in result.indices) {
                val it = result[i]
                val w = it.w.coerceIn(1, cols)
                if (it.isPlaced && it.col + w <= cols) { result[i] = it.copy(w = w); continue }
                val cells = cellsOf(result.filterIndexed { j, x -> j != i && (j < i || x.isPlaced && x.col + x.w <= cols) }, cols, it.id)
                // A widget belongs on the home page; apps go on the pages after it.
                val (c, r) = if (it.widget != null && pageRows > 0) findSpot(cells, w, it.h, cols, rows, homePage, allowHome = true)
                    else findSpot(cells, w, it.h, cols, rows)
                result[i] = it.copy(col = c, row = r, w = w)
            }
            out = result
        }
        save(out)
    }

    /** True if [id] could sit at [col],[row] with size [w]x[h]. */
    fun canPlace(id: Long, col: Int, row: Int, w: Int, h: Int, cols: Int): Boolean =
        fits(cellsOf(items, cols, id), col, row, w, h, cols)

    /** The free 1x1 cell closest to [col],[row], within [rows] rows, or null when the screen is full. */
    fun nearestFree(col: Int, row: Int, cols: Int, rows: Int, except: Long = -1L, from: Int = 0): Pair<Int, Int>? {
        val cells = cellsOf(items, cols, except)
        var best: Pair<Int, Int>? = null
        var bestD = Int.MAX_VALUE
        for (r in from until rows) for (c in 0 until cols) {
            if (key(c, r) in cells) continue
            val d = (c - col) * (c - col) + (r - row) * (r - row)
            if (d < bestD) { bestD = d; best = c to r }
        }
        return best
    }

    /** Puts an app on the home screen at [col],[row] (moving it there if it's already on home). */
    fun placeApp(appKey: String, col: Int, row: Int, cols: Int, rows: Int, from: Int = 0) {
        val existing = items.firstOrNull { it.appKey == appKey }
        val spot = nearestFree(col, row, cols, rows, existing?.id ?: -1L, from)
        if (existing != null) {
            if (spot != null) update(existing.id) { it.copy(col = spot.first, row = spot.second) }
        } else {
            save(items + HomeItem(nextId(), appKey = appKey, col = spot?.first ?: -1, row = spot?.second ?: -1))
        }
    }

    /** The item covering [col],[row], other than [except]. */
    fun occupantAt(col: Int, row: Int, cols: Int, except: Long = -1L): HomeItem? = items.firstOrNull {
        it.id != except && it.isPlaced && col >= it.col && col < it.col + it.w.coerceIn(1, cols) && row >= it.row && row < it.row + it.h
    }

    /**
     * Drops [appKey] onto [target]: onto an app it makes a folder of the two, onto a folder it joins it.
     * Any other copy of the app on home goes, since it now lives in the folder.
     */
    fun mergeInto(appKey: String, target: HomeItem): Boolean {
        if (target.appKey == appKey) return false
        val rest = items.filterNot { it.appKey == appKey && it.id != target.id }
        val out = when {
            target.isApp -> rest.map {
                if (it.id == target.id) HomeItem(nextId(), w = 1, h = 1, col = target.col, row = target.row, apps = listOf(target.appKey!!, appKey)) else it
            }
            target.isFolder -> rest.map {
                if (it.id == target.id && appKey !in it.apps!!) it.copy(apps = it.apps + appKey) else it
            }
            else -> return false
        }
        save(out)
        return true
    }

    /** Takes [appKey] out of a folder and puts it on home near the folder. A folder left with one app turns back into that app. */
    fun takeOut(folderId: Long, appKey: String, cols: Int, rows: Int) {
        val f = items.firstOrNull { it.id == folderId && it.isFolder } ?: return
        val left = f.apps!! - appKey
        var list = items.map { if (it.id == folderId) it.copy(apps = left) else it }
        when (left.size) {
            0 -> list = list.filterNot { it.id == folderId }
            1 -> list = list.map { if (it.id == folderId) HomeItem(it.id, appKey = left[0], col = it.col, row = it.row) else it }
        }
        items = list
        val spot = nearestFree(f.col, f.row, cols, rows)
        save(list + HomeItem(nextId(), appKey = appKey, col = spot?.first ?: -1, row = spot?.second ?: -1))
    }

    /**
     * With pages: takes [appKey] out of its folder and puts it on page [page], near [near] when given, or on the
     * next page with room when that page is full. False when it had to go to another page.
     */
    fun takeOutToPage(folderId: Long, appKey: String, cols: Int, page: Int, near: Pair<Int, Int>? = null): Boolean {
        val pr = pageRows
        if (pr <= 0) return false
        removeFromFolder(folderId, appKey)
        val (nc, nr) = near ?: (0 to page * pr)
        val spot = nearestFree(nc, nr, cols, (page + 1) * pr, -1L, page * pr)
        val at = spot ?: findSpot(cellsOf(items, cols, -1L), 1, 1, cols, visibleRows, page + 1, allowHome = false)
        save(items + HomeItem(nextId(), appKey = appKey, col = at.first, row = at.second))
        return spot != null
    }

    /** Takes [appKey] out of one folder without putting it on home. A folder left with one app turns back into that app. */
    fun removeFromFolder(folderId: Long, appKey: String) {
        val f = items.firstOrNull { it.id == folderId && it.isFolder } ?: return
        val left = f.apps!! - appKey
        save(items.mapNotNull {
            if (it.id != folderId) it
            else when (left.size) {
                0 -> null
                1 -> HomeItem(it.id, appKey = left[0], col = it.col, row = it.row)
                else -> it.copy(apps = left)
            }
        })
    }

    /** Drops an app that is in a folder from it (for example when it was uninstalled or hidden). */
    fun dropFromFolders(appKey: String) {
        if (items.none { it.apps?.contains(appKey) == true }) return
        save(items.mapNotNull {
            val a = it.apps ?: return@mapNotNull it
            if (appKey !in a) return@mapNotNull it
            val left = a - appKey
            when (left.size) {
                0 -> null
                1 -> HomeItem(it.id, appKey = left[0], col = it.col, row = it.row)
                else -> it.copy(apps = left)
            }
        })
    }

    /**
     * Takes an item off the home page onto the other pages: back to [back] if that spot is still free,
     * otherwise the first free spot after home.
     */
    fun moveOffHome(id: Long, cols: Int, back: Pair<Int, Int>?): Boolean {
        val it = items.firstOrNull { x -> x.id == id } ?: return false
        val pr = pageRows
        if (pr <= 0) return false
        if (back != null && back.second / pr != homePage && back.second >= 0 && canPlace(id, back.first, back.second, it.w, it.h, cols)) {
            update(id) { x -> x.copy(col = back.first, row = back.second) }
            return true
        }
        val (c, r) = findSpot(cellsOf(items, cols, id), it.w.coerceIn(1, cols), it.h, cols, visibleRows)
        update(id) { x -> x.copy(col = c, row = r) }
        return true
    }

    fun moveTo(id: Long, col: Int, row: Int, cols: Int): Boolean {
        val it = items.firstOrNull { x -> x.id == id } ?: return false
        if (!canPlace(id, col, row, it.w, it.h, cols)) return false
        update(id) { x -> x.copy(col = col, row = row) }
        return true
    }

    /**
     * Where the 1x1 apps and folders on a page would go if item [id] were put at ([tc], [tr]) and they made way for
     * it, one cell along in reading order, toward the free cell nearest it on that page. Larger items and widgets
     * stay put and are stepped over. Null when nothing needs to move or the page has no room.
     */
    fun reflowPlan(id: Long, tc: Int, tr: Int, cols: Int): Map<Long, Pair<Int, Int>>? {
        val me = items.firstOrNull { it.id == id } ?: return null
        if (me.w != 1 || me.h != 1) return null
        return makeWay(id, tc, tr, cols)
    }

    /** The same as [reflowPlan], for an app that isn't on home yet, such as one carried out of a folder. */
    fun insertPlan(tc: Int, tr: Int, cols: Int): Map<Long, Pair<Int, Int>>? = makeWay(-1L, tc, tr, cols)

    private fun makeWay(id: Long, tc: Int, tr: Int, cols: Int): Map<Long, Pair<Int, Int>>? {
        val pr = pageRows
        if (pr <= 0) return null
        val page = tr / pr
        val small = { it: HomeItem -> it.isPlaced && it.id != id && it.w == 1 && it.h == 1 }
        val blocked = cellsOf(items.filter { it.id != id && !small(it) }, cols, -1L)
        // The cells of this page that 1x1 items may use, in reading order.
        val cells = ArrayList<Pair<Int, Int>>()
        for (r in page * pr until (page + 1) * pr) for (c in 0 until cols) if (key(c, r) !in blocked) cells += c to r
        val t = cells.indexOf(tc to tr)
        if (t < 0) return null
        val at = HashMap<Pair<Int, Int>, HomeItem>()
        items.filter(small).forEach { at[it.col to it.row] = it }
        if (at[tc to tr] == null) return null
        // The nearest free cell, before or after the target; the item's own cell counts as free while it is lifted.
        var free = -1
        for (d in 1 until cells.size) {
            val after = t + d
            if (after < cells.size && at[cells[after]] == null) { free = after; break }
            val before = t - d
            if (before >= 0 && at[cells[before]] == null) { free = before; break }
        }
        if (free < 0) return null
        val plan = HashMap<Long, Pair<Int, Int>>()
        if (free > t) for (i in t until free) at[cells[i]]?.let { plan[it.id] = cells[i + 1] }
        else for (i in free + 1..t) at[cells[i]]?.let { plan[it.id] = cells[i - 1] }
        return plan
    }

    /** Puts several items in new cells at once, such as a dropped app and the ones that made way for it. */
    fun placeAll(moves: Map<Long, Pair<Int, Int>>) {
        if (moves.isEmpty()) return
        save(items.map { moves[it.id]?.let { (c, r) -> it.copy(col = c, row = r) } ?: it })
    }

    /** Resizes in place if there's room, otherwise moves the item to a free spot. */
    fun resize(id: Long, w: Int, h: Int, cols: Int): Boolean {
        val it = items.firstOrNull { x -> x.id == id } ?: return false
        val ww = w.coerceIn(1, cols)
        if (canPlace(id, it.col.coerceAtLeast(0), it.row.coerceAtLeast(0), ww, h, cols) && it.isPlaced && it.col + ww <= cols) {
            update(id) { x -> x.copy(w = ww, h = h) }
            return true
        }
        val (c, r) = findSpot(cellsOf(items, cols, id), ww, h, cols, visibleRows, if (pageRows > 0) it.row.coerceAtLeast(0) / pageRows else -1, allowHome = true)
        update(id) { x -> x.copy(w = ww, h = h, col = c, row = r) }
        return true
    }

    /** Resizes only if the new size fits where the item already is. */
    fun tryResize(id: Long, w: Int, h: Int, cols: Int): Boolean {
        val it = items.firstOrNull { x -> x.id == id } ?: return false
        if (!canPlace(id, it.col, it.row, w, h, cols)) return false
        update(id) { x -> x.copy(w = w, h = h) }
        return true
    }

    /**
     * Where the 1x1 apps and folders under item [id] would go if it grew to [w]x[h] where it is: on to the free
     * cells after it on its page, then onto the next pages. Null when another widget is in the way or it's too big.
     */
    fun resizePushPlan(id: Long, w: Int, h: Int, cols: Int): Map<Long, Pair<Int, Int>>? {
        val pr = pageRows
        if (pr <= 0) return null
        val me = items.firstOrNull { it.id == id && it.isPlaced } ?: return null
        val ww = w.coerceIn(1, cols)
        if (me.col + ww > cols || h > pr) return null
        val page = me.row / pr
        if ((me.row + h - 1) / pr != page) return null
        val small = { it: HomeItem -> it.isPlaced && it.id != id && it.w == 1 && it.h == 1 }
        val inArea = { it: HomeItem -> it.col in me.col until me.col + ww && it.row in me.row until me.row + h }
        // A larger item in the way: no room to grow.
        val big = items.filter { it.isPlaced && it.id != id && !small(it) }
        val area = HashSet<Long>()
        for (r in me.row until me.row + h) for (c in me.col until me.col + ww) area += key(c, r)
        if (cellsOf(big, cols, -1L).any { it in area }) return null
        val pushed = items.filter { small(it) && inArea(it) }.sortedWith(compareBy({ it.row }, { it.col }))
        if (pushed.isEmpty()) return emptyMap()
        val taken = cellsOf(items.filter { it.id != id && !(small(it) && inArea(it)) }, cols, -1L)
        taken += area
        val plan = HashMap<Long, Pair<Int, Int>>()
        val queue = ArrayDeque(pushed)
        // This page first, from the widget on; then the pages after it, skipping home.
        for (r in me.row until (page + 1) * pr) for (c in 0 until cols) {
            if (queue.isEmpty()) break
            if (key(c, r) in taken) continue
            plan[queue.removeFirst().id] = c to r; taken += key(c, r)
        }
        var p = page + 1
        while (queue.isNotEmpty() && p < 1000) {
            if (p != homePage) for (r in p * pr until (p + 1) * pr) for (c in 0 until cols) {
                if (queue.isEmpty()) break
                if (key(c, r) in taken) continue
                plan[queue.removeFirst().id] = c to r; taken += key(c, r)
            }
            p++
        }
        return plan
    }

    /** Grows or shrinks item [id] where it is, moving the apps under it out of the way. */
    fun resizePushing(id: Long, w: Int, h: Int, cols: Int): Boolean {
        val plan = resizePushPlan(id, w, h, cols) ?: return false
        val ww = w.coerceIn(1, cols)
        save(items.map {
            when {
                it.id == id -> it.copy(w = ww, h = h)
                else -> plan[it.id]?.let { (c, r) -> it.copy(col = c, row = r) } ?: it
            }
        })
        return true
    }

    /**
     * Moves page [from] to position [to] among the pages, with everything on it; the pages between shift over by one.
     * [count] is how many pages there are, empty ones included.
     */
    fun movePage(from: Int, to: Int, count: Int) {
        val pr = pageRows
        if (pr <= 0 || from == to) return
        val n = maxOf(count, from + 1, to + 1, (items.filter { it.isPlaced }.maxOfOrNull { it.row / pr } ?: 0) + 1)
        val order = (0 until n).toMutableList()
        order.remove(from)
        order.add(to.coerceIn(0, n - 1), from)
        val newOf = IntArray(n).also { a -> order.forEachIndexed { i, old -> a[old] = i } }
        save(items.map {
            if (!it.isPlaced) it else {
                val pg = it.row / pr
                if (pg >= n) it else it.copy(row = newOf[pg] * pr + it.row % pr)
            }
        })
    }

    /** Takes out page [page], which should be empty: the pages after it move back by one. */
    fun removePage(page: Int) {
        val pr = pageRows
        if (pr <= 0) return
        if (items.any { it.isPlaced && it.row / pr == page }) return
        save(items.map { if (it.isPlaced && it.row / pr > page) it.copy(row = it.row - pr) else it })
    }

    /** Whether page [page] has nothing on it. */
    fun pageEmpty(page: Int): Boolean {
        val pr = pageRows
        return pr > 0 && items.none { it.isPlaced && it.row / pr == page }
    }

    /**
     * Lines up the apps and folders on every page except the home page in A to Z order, with no gaps, page after
     * page. Widgets and anything larger than one cell stay where they are.
     */
    fun sortAppPages(cols: Int, order: Comparator<HomeItem>) {
        val pr = pageRows
        if (pr <= 0) return
        val loose = items.filter { it.isPlaced && it.row / pr != homePage && it.w == 1 && it.h == 1 && it.isApp }
        if (loose.isEmpty()) return
        val looseIds = loose.map { it.id }.toSet()
        val blocked = cellsOf(items.filter { it.id !in looseIds }, cols, -1L)
        val sorted = loose.sortedWith(order)
        val spots = ArrayList<Pair<Int, Int>>()
        var page = 0
        while (spots.size < sorted.size && page < 1000) {
            if (page != homePage) {
                for (r in 0 until pr) for (c in 0 until cols) {
                    val row = page * pr + r
                    if (key(c, row) !in blocked) spots += c to row
                }
            }
            page++
        }
        val at = HashMap<Long, Pair<Int, Int>>()
        sorted.forEachIndexed { i, it -> if (i < spots.size) at[it.id] = spots[i] }
        val next = items.map { at[it.id]?.let { (c, r) -> it.copy(col = c, row = r) } ?: it }
        if (next != items) save(next)
    }

    /** Moves everything up so the layout fits in [rows] rows, as far as the empty rows on top allow. */
    fun liftInto(rows: Int) {
        val placed = items.filter { it.isPlaced }
        if (placed.isEmpty()) return
        val over = placed.maxOf { it.row + it.h } - rows
        val shift = minOf(over, placed.minOf { it.row })
        if (shift <= 0) return
        save(items.map { if (it.isPlaced) it.copy(row = it.row - shift) else it })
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
