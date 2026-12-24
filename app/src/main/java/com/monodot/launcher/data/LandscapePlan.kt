package com.monodot.launcher.data

/**
 * Home turned sideways gets a wider grid of its own. It is worked out from the upright layout every
 * time it is shown and never saved, so turning the phone back always finds every icon where it was.
 *
 * Each upright page becomes one sideways page (or more, when it doesn't fit). Things keep their upright
 * order, top to bottom and left to right, and fill the wide grid from its top left. A widget taller
 * than the sideways grid is shown as tall as the grid allows.
 */
class LandscapePlan(
    /** Where everything shows sideways. Rows run on across pages, as upright: row / rows is the page. */
    val placed: List<Placed>,
    /** The sideways page that each upright page starts on. */
    val pageStart: List<Int>,
    /** The upright page that each sideways page shows. */
    val pageOwner: List<Int>,
) {
    val pages: Int get() = pageOwner.size

    companion object {
        fun of(upright: List<Placed>, uprightRows: Int, uprightPages: Int, cols: Int, rows: Int): LandscapePlan {
            val r0 = uprightRows.coerceAtLeast(1)
            val c = cols.coerceAtLeast(1)
            val rs = rows.coerceAtLeast(1)
            val byPage = upright.groupBy { it.row / r0 }
            val lastPage = maxOf(uprightPages, (byPage.keys.maxOrNull() ?: -1) + 1, 1)
            val out = ArrayList<Placed>(upright.size)
            val start = ArrayList<Int>()
            val owner = ArrayList<Int>()
            for (p in 0 until lastPage) {
                start += owner.size
                owner += p
                var page = owner.size - 1
                val taken = HashSet<Int>()
                fun free(col: Int, row: Int, w: Int, h: Int): Boolean {
                    if (col + w > c || row + h > rs) return false
                    for (rr in row until row + h) for (cc in col until col + w) if (rr * c + cc in taken) return false
                    return true
                }
                val list = byPage[p].orEmpty().sortedWith(compareBy({ it.row }, { it.col }))
                for (pl in list) {
                    val w = pl.w.coerceIn(1, c)
                    val h = pl.h.coerceIn(1, rs)
                    var spot: Pair<Int, Int>? = null
                    search@ for (rr in 0 until rs) for (cc in 0 until c) if (free(cc, rr, w, h)) { spot = cc to rr; break@search }
                    if (spot == null) {
                        // This upright page has more than one sideways page holds: it runs on to another page.
                        owner += p
                        page = owner.size - 1
                        taken.clear()
                        spot = 0 to 0
                    }
                    val (sc, sr) = spot
                    for (rr in sr until sr + h) for (cc in sc until sc + w) taken += rr * c + cc
                    out += Placed(pl.item, sc, page * rs + sr, w, h)
                }
            }
            return LandscapePlan(out, start, owner)
        }
    }
}
