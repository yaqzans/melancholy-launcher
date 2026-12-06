package nickrout.lenslauncher.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FreeLayoutTest {

    private fun state(vararg apps: String) =
            FreeLayout.State(apps.map { FreeLayout.appKey(it) }.toMutableList(), ArrayList())
    private val grid4 = { n: Int -> intArrayOf(4, (n + 3) / 4) }
    private val grid8 = { n: Int -> intArrayOf(8, (n + 7) / 8) }

    private fun noEmptyOutsideBoxes(p: FreeLayout.Placement) {
        val last = p.cells.indexOfLast { it >= 0 }
        for (i in 0..last) {
            if (p.cells[i] >= 0) continue
            val r = i / p.cols; val c = i % p.cols
            assertTrue("empty spot $i outside a box", p.boxes.any { c >= it.col && c < it.col + it.w && r >= it.row && r < it.row + it.h })
        }
    }

    @Test
    fun aGroupTakesTheTileOfItsFirstApp() {
        val s = state("a", "b", "c", "d", "e")
        FreeLayout.newGroup(s, "G", 0, listOf("c", "e"))
        assertEquals(listOf("a:a", "a:b", "g:1", "a:d"), s.order)
    }

    @Test
    fun theBoxSitsWhereItsTileIsAndNothingIsEmpty() {
        val s = state("a", "b", "c", "d", "e", "f", "g", "h")
        FreeLayout.newGroup(s, "G", 0, listOf("a", "b", "c", "d")) // tile first: 2x2 box top-left
        val ids = arrayOf("a", "b", "c", "d", "e", "f", "g", "h")
        val p = FreeLayout.place(s, ids, grid4)
        assertEquals(0, p.boxes[0].col); assertEquals(0, p.boxes[0].row)
        noEmptyOutsideBoxes(p)
    }

    @Test
    fun aBoxAtTheEndAddsNoRow() {
        // 35 loose apps and a 5-app group last, 8 columns: 40 apps fit in 5 rows only if the box is one row of 5
        val loose = (1..35).map { "l$it" }
        val s = state(*loose.toTypedArray(), "t1", "t2", "t3", "t4", "t5")
        FreeLayout.newGroup(s, "Tools", 0, listOf("t1", "t2", "t3", "t4", "t5"))
        val ids = (loose + listOf("t1", "t2", "t3", "t4", "t5")).toTypedArray()
        val p = FreeLayout.place(s, ids, grid8)
        val last = p.cells.indexOfLast { it >= 0 }
        assertEquals(4, last / 8) // still 5 rows
        assertEquals(1, p.boxes[0].h)
        noEmptyOutsideBoxes(p)
    }

    @Test
    fun takeOutPutsTheAppNextToTheTile() {
        val s = state("a", "b", "c")
        val g = FreeLayout.newGroup(s, "G", 0, listOf("a", "b"))
        FreeLayout.takeOut(s, "a")
        assertEquals(listOf("g:${g.id}", "a:a", "a:c"), s.order)
        assertEquals(listOf("b"), g.apps)
    }

    @Test
    fun ungroupPutsTheAppsWhereTheTileWas() {
        val s = state("x", "a", "b", "y")
        val g = FreeLayout.newGroup(s, "G", 0, listOf("a", "b"))
        FreeLayout.ungroup(s, g.id)
        assertEquals(listOf("a:x", "a:a", "a:b", "a:y"), s.order)
        assertEquals(0, s.groups.size)
    }

    @Test
    fun addToMovesTheAppAndAnEmptyGroupGoes() {
        val s = state("a", "b", "c")
        val g = FreeLayout.newGroup(s, "G", 0, listOf("a"))
        val h = FreeLayout.newGroup(s, "H", 0, listOf("b"))
        FreeLayout.addTo(s, h.id, "a")
        assertEquals(null, s.group(g.id))
        assertTrue("g:${g.id}" !in s.order)
        assertEquals(listOf("b", "a"), h.apps)
    }

    @Test
    fun newAppsGoAtTheEndAndHiddenOnesKeepTheirPlace() {
        val s = state("a", "b", "c")
        FreeLayout.sync(s, arrayOf("a", "c", "z"))
        assertEquals(listOf("a:a", "a:b", "a:c", "a:z"), s.order)
        val p = FreeLayout.place(s, arrayOf("a", "c", "z"), grid4)
        assertEquals(listOf(0, 1, 2), p.cells.take(3).toList())
    }
}
