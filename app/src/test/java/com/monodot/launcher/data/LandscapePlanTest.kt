package com.monodot.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LandscapePlanTest {
    private fun app(id: Long, c: Int, r: Int) = Placed(HomeItem(id, appKey = "a$id", col = c, row = r), c, r, 1, 1)
    private fun widget(id: Long, c: Int, r: Int, w: Int, h: Int) =
        Placed(HomeItem(id, widget = WidgetType.BATTERY, w = w, h = h, col = c, row = r), c, r, w, h)

    // The owner's upright home: 4 columns, 7 rows a page, a second page of apps.
    private val upright = listOf(
        widget(1, 0, 0, 2, 2), widget(2, 2, 0, 2, 2), widget(3, 0, 2, 2, 2), widget(4, 2, 2, 2, 1),
        app(5, 2, 3), app(6, 3, 3), widget(7, 0, 4, 2, 1), app(8, 2, 4), app(9, 3, 4),
        app(10, 0, 5), widget(11, 1, 5, 3, 1), app(12, 0, 6), app(13, 1, 6), app(14, 2, 6), app(15, 3, 6),
    ) + (0 until 6).map { app(20L + it, it % 4, 7 + it / 4) }

    private fun check(plan: LandscapePlan, cols: Int, rows: Int) {
        assertEquals(upright.map { it.item.id }.sorted(), plan.placed.map { it.item.id }.sorted())
        val cells = HashSet<Triple<Int, Int, Int>>()
        for (p in plan.placed) {
            val page = p.row / rows
            val r = p.row % rows
            assertTrue("inside the grid: $p", p.col >= 0 && p.col + p.w <= cols && r + p.h <= rows)
            for (rr in r until r + p.h) for (cc in p.col until p.col + p.w) assertTrue("no overlap: $p", cells.add(Triple(page, rr, cc)))
        }
    }

    @Test fun phoneSideways() {
        val plan = LandscapePlan.of(upright, 7, 2, 9, 3)
        check(plan, 9, 3)
        // Home is the first page, and each upright page starts a page of its own.
        assertEquals(0, plan.pageStart[0])
        assertTrue(plan.pageStart[1] > plan.pageStart[0])
        // Upright order is kept: the first widget is top left.
        assertEquals(0, plan.placed.first { it.item.id == 1L }.col)
        assertEquals(0, plan.placed.first { it.item.id == 1L }.row)
    }

    @Test fun tabletSideways() = check(LandscapePlan.of(upright, 7, 2, 6, 4), 6, 4)

    @Test fun tooTallWidgetsAreShorter() {
        val plan = LandscapePlan.of(listOf(widget(1, 0, 0, 4, 3)), 7, 1, 9, 2)
        assertEquals(2, plan.placed.single().h)
    }

    @Test fun emptyPagesStay() {
        val plan = LandscapePlan.of(listOf(app(1, 0, 14)), 7, 3, 9, 3)
        assertEquals(listOf(0, 1, 2), plan.pageStart)
        assertEquals(2, plan.placed.single().row / 3)
    }

    @Test fun nothingUprightChanges() {
        val before = upright.map { it.item }
        LandscapePlan.of(upright, 7, 2, 9, 3)
        assertEquals(before, upright.map { it.item })
    }
}
