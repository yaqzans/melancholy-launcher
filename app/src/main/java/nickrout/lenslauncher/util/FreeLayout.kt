package nickrout.lenslauncher.util

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.ceil
import kotlin.math.min

/**
 * Free mode (Settings > Home > Free mode): one order of apps and groups, like a normal home screen. On home every group
 * is a box at its place in that order, and the apps fill every other spot. Arranging happens on ArrangeActivity with big
 * icons, where a group is a tile you drag like an app.
 *
 * Entries in the order are "a:<identifier>" (an app) or "g:<id>" (a group). Apps missing from the current list (hidden,
 * or mid-update) keep their place; new apps go at the end.
 */
object FreeLayout {

    // soft colours that sit well on the dark tray and the light page; never the gold of favourites
    @JvmField
    val COLOURS = intArrayOf(0xFF5B8DEF.toInt(), 0xFFE36FA8.toInt(), 0xFF4FB37E.toInt(), 0xFFB38BF0.toInt(),
            0xFF3FB2A8.toInt(), 0xFFE58A5B.toInt(), 0xFF8FA3B8.toInt(), 0xFFD4B04A.toInt(), 0xFFE0645F.toInt(),
            0xFF7DC3E8.toInt())

    /** Group shapes: AUTO picks the one that adds no row; ROW is a single row; 2 to 4 are that many wide. */
    const val AUTO = 0
    const val ROW = 9

    class Group(@JvmField val id: Int, @JvmField var name: String, @JvmField var colour: Int, @JvmField val apps: MutableList<String>,
                @JvmField var shape: Int = AUTO)

    class State(@JvmField val order: MutableList<String>, @JvmField val groups: MutableList<Group>) {
        fun group(id: Int): Group? = groups.firstOrNull { it.id == id }
        fun groupOf(app: String): Group? = groups.firstOrNull { app in it.apps }
    }

    /** cells[i] = index into the visible identifiers, or -1 (only ever inside a box). */
    class Placement(@JvmField val count: Int, @JvmField val cols: Int, @JvmField val cells: IntArray, @JvmField val boxes: List<Box>)

    class Box(@JvmField val group: Group, @JvmField val col: Int, @JvmField val row: Int, @JvmField val w: Int, @JvmField val h: Int)

    @JvmStatic fun appKey(id: String) = "a:$id"
    @JvmStatic fun groupKey(id: Int) = "g:$id"

    private const val PREFS = "free_layout"

    /** Home's grid for free mode (columns, rows, cells), so the arrange screen can lay out exactly the same. */
    @JvmStatic
    fun saveHomeGrid(context: Context, cols: Int, rows: Int, count: Int) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val v = "$cols,$rows,$count"
        if (p.getString("home_grid", null) != v) p.edit().putString("home_grid", v).apply()
    }

    @JvmStatic
    fun homeGrid(context: Context): IntArray? = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("home_grid", null)?.split(',')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 3 }?.toIntArray()

    @JvmStatic
    fun load(context: Context): State {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val order = ArrayList<String>()
        val groups = ArrayList<Group>()
        try {
            val v3 = p.getString("v3", null)
            val v2 = p.getString("v2", null)
            if (v3 != null) {
                val o = JSONObject(v3)
                val l = o.getJSONArray("order")
                for (i in 0 until l.length()) order.add(l.getString(i))
                readGroups(o.getJSONArray("groups"), groups)
            } else if (v2 != null) {
                // take two kept loose apps and groups placed top, middle or bottom: turn that into one order
                val o = JSONObject(v2)
                val loose = o.getJSONArray("loose").let { a -> List(a.length()) { a.getString(it) } }
                val g = o.getJSONArray("groups")
                readGroups(g, groups)
                val place = HashMap<Int, Int>()
                for (i in 0 until g.length()) place[g.getJSONObject(i).getInt("id")] = g.getJSONObject(i).optInt("place", 0)
                groups.filter { place[it.id] == 0 }.forEach { order.add(groupKey(it.id)) }
                val mid = loose.size / 2
                loose.forEachIndexed { i, id ->
                    if (i == mid) groups.filter { place[it.id] == 1 }.forEach { order.add(groupKey(it.id)) }
                    order.add(appKey(id))
                }
                groups.filter { place[it.id] == 2 }.forEach { order.add(groupKey(it.id)) }
            }
        } catch (e: Exception) {
            order.clear(); groups.clear()
        }
        return State(order, groups)
    }

    private fun readGroups(g: JSONArray, out: MutableList<Group>) {
        for (i in 0 until g.length()) {
            val x = g.getJSONObject(i)
            val a = x.getJSONArray("apps")
            out.add(Group(x.getInt("id"), x.getString("name"), x.getInt("colour"), MutableList(a.length()) { a.getString(it) },
                    x.optInt("shape", AUTO)))
        }
    }

    @JvmStatic
    fun save(context: Context, s: State) {
        val g = JSONArray()
        for (group in s.groups) {
            g.put(JSONObject().put("id", group.id).put("name", group.name).put("colour", group.colour)
                    .put("apps", JSONArray(group.apps)).put("shape", group.shape))
        }
        val o = JSONObject().put("order", JSONArray(s.order)).put("groups", g)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("v3", o.toString()).apply()
    }

    /** New apps go at the end; empty groups go; every group has its tile in the order. */
    @JvmStatic
    fun sync(s: State, aToZ: Array<String>) {
        s.groups.removeAll { it.apps.isEmpty() }
        val ids = s.groups.map { it.id }.toSet()
        s.order.removeAll { it.startsWith("g:") && it.substring(2).toIntOrNull() !in ids }
        val known = HashSet<String>()
        for (k in s.order) if (k.startsWith("a:")) known.add(k.substring(2))
        for (g in s.groups) known.addAll(g.apps)
        for (g in s.groups) if (groupKey(g.id) !in s.order) s.order.add(0, groupKey(g.id))
        // an app can only be in one place: grouped apps leave the order
        val grouped = s.groups.flatMap { it.apps }.toSet()
        s.order.removeAll { it.startsWith("a:") && it.substring(2) in grouped }
        for (id in aToZ) if (known.add(id)) s.order.add(appKey(id))
    }

    /**
     * Lays the order out on the grid: each group as a box at its place in the order (the first spot from there on
     * where it fits), each app in the first free spot, so nothing is left empty. A box takes the shape that adds the
     * fewest rows; among equals, the most square one. [gridFor] gives columns and rows for a cell count.
     */
    @JvmStatic
    @JvmOverloads
    fun place(s: State, visible: Array<String>, gridFor: (Int) -> IntArray, adaptive: Boolean = true,
              fixed: Map<Int, Int>? = null): Placement {
        val index = HashMap<String, Int>(visible.size * 2)
        visible.forEachIndexed { i, id -> index[id] = i }
        // the order as items: an app index, or a group with its visible apps
        val items = ArrayList<Any>()
        for (k in s.order) {
            if (k.startsWith("a:")) index[k.substring(2)]?.let { items.add(it) }
            else s.group(k.substring(2).toIntOrNull() ?: -1)?.let { g ->
                val apps = g.apps.mapNotNull { index[it] }
                if (apps.isNotEmpty()) items.add(g to apps)
            }
        }
        var count = visible.size
        while (true) {
            val (cols, rows) = gridFor(count).let { it[0] to it[1] }
            if (cols > 0 && rows > 0) {
                // each box: try every width, keep the one that fits in the fewest cells
                val widths = HashMap<Int, Int>()
                @Suppress("UNCHECKED_CAST")
                val groups = items.filterIsInstance<Pair<Group, List<Int>>>()
                groups.forEach { (g, apps) ->
                    widths[g.id] = chosenWidth(g, apps.size, cols) ?: fixed?.get(g.id)?.coerceIn(1, min(apps.size, cols)) ?: squareWidth(apps.size, cols)
                }
                if (fixed != null) layout(items, widths, count, cols, rows, false)?.let { return it } // keep shapes still (dragging)
                // first without any empty spot; if no shape manages that, accept the fewest empty spots
                for (strict in listOf(true, false)) {
                    var best = layout(items, widths, count, cols, rows, strict)
                    if (!adaptive) { if (best != null) return best; continue } // arranging: fixed square shapes, no jumping
                    for ((g, apps) in groups) {
                        if (chosenWidth(g, apps.size, cols) != null) continue // the user picked this shape: keep it
                        for (w in 1..min(apps.size, cols)) {
                            if (w == widths[g.id]) continue
                            val keep = widths[g.id]!!
                            widths[g.id] = w
                            val p = layout(items, widths, count, cols, rows, strict)
                            if (p != null && (best == null || score(p) < score(best))) best = p else widths[g.id] = keep
                        }
                    }
                    if (best != null) return best
                }
            }
            count += maxOf(1, cols)
            if (count > visible.size * 4 + 64) return Placement(visible.size, maxOf(1, cols), IntArray(visible.size) { it }, emptyList())
        }
    }

    // fewer rows first, then fewer empty spots outside the boxes, then fewer empty spots inside them
    private fun score(p: Placement): Int {
        val last = p.cells.indexOfLast { it >= 0 }
        var holes = 0
        var inside = 0
        for (i in 0..last) {
            if (p.cells[i] >= 0) continue
            val r = i / p.cols
            val c = i % p.cols
            if (p.boxes.any { c >= it.col && c < it.col + it.w && r >= it.row && r < it.row + it.h }) inside++ else holes++
        }
        return (last / p.cols) * 10000 + holes * 100 + inside
    }

    /** The width the user chose for this group, or null for Auto. */
    private fun chosenWidth(g: Group, n: Int, cols: Int): Int? = when (g.shape) {
        AUTO -> null
        ROW -> min(n, cols)
        else -> min(g.shape, min(n, cols)).coerceAtLeast(1)
    }

    /** Width for n apps that is as square as it can be (2 up to 4 apps, 3 up to 9, then 4). */
    @JvmStatic
    fun squareWidth(n: Int, cols: Int): Int = min(cols, when {
        n <= 1 -> 1
        n <= 4 -> 2
        n <= 9 -> 3
        else -> 4
    })

    private fun layout(items: List<Any>, widths: Map<Int, Int>, count: Int, cols: Int, rows: Int, strict: Boolean): Placement? {
        val cells = IntArray(count) { -1 }
        val taken = BooleanArray(count)
        val boxes = ArrayList<Box>()
        var cursor = 0 // cells used by everything before this item, in reading order
        @Suppress("UNCHECKED_CAST")
        for (item in items) {
            if (item is Int) {
                var i = 0
                while (i < count && taken[i]) i++
                if (i >= count) return null
                cells[i] = item; taken[i] = true; cursor++
            } else {
                val (g, apps) = item as Pair<Group, List<Int>>
                val w = widths[g.id] ?: 1
                val h = ceil(apps.size / w.toDouble()).toInt()
                var placed = false
                var start = cursor
                while (!placed && start < count) {
                    val r = start / cols
                    val c = start % cols
                    if (c + w <= cols && r + h <= rows && fits(taken, count, cols, c, r, w, h)) {
                        apps.forEachIndexed { k, a -> cells[(r + k / w) * cols + c + k % w] = a }
                        for (y in r until r + h) for (x in c until c + w) taken[y * cols + x] = true
                        boxes.add(Box(g, c, r, w, h))
                        placed = true
                    } else start++
                }
                if (!placed) return null
                cursor += w * h
            }
        }
        // nothing may be left empty before the last app, except inside a box
        if (strict) {
            val last = cells.indexOfLast { it >= 0 }
            for (i in 0..last) if (!taken[i]) return null
        }
        return Placement(count, cols, cells, boxes)
    }

    private fun fits(taken: BooleanArray, count: Int, cols: Int, c: Int, r: Int, w: Int, h: Int): Boolean {
        for (y in r until r + h) for (x in c until c + w) {
            val i = y * cols + x
            if (i >= count || taken[i]) return false
        }
        return true
    }

    /** Moves an app or a group (key "a:id" / "g:id") to just before [before] (a key), or to the end. An app leaves its group. */
    @JvmStatic
    fun moveBefore(s: State, key: String, before: String?) {
        if (key == before) return
        if (key.startsWith("a:")) {
            val app = key.substring(2)
            s.groupOf(app)?.apps?.remove(app)
        }
        s.order.remove(key)
        val at = if (before == null) -1 else s.order.indexOf(before)
        s.order.add(if (at < 0) s.order.size else at, key)
        cleanEmpty(s)
    }

    /** Puts [app] into group [groupId], before [beforeApp] (or at the end). */
    @JvmStatic
    fun joinBefore(s: State, app: String, groupId: Int, beforeApp: String?) {
        val g = s.group(groupId) ?: return
        if (app == beforeApp) return
        detach(s, listOf(app))
        val at = if (beforeApp == null) -1 else g.apps.indexOf(beforeApp)
        g.apps.add(if (at < 0) g.apps.size else at, app)
        cleanEmpty(s)
    }

    /** [dragged] dropped onto [target]: joins the target's group, or the two become a new group where the target was. */
    @JvmStatic
    fun dropOnto(s: State, dragged: String, target: String, newName: String): Group? {
        if (dragged == target) return null
        val g = s.groupOf(target)
        if (g != null) {
            detach(s, listOf(dragged))
            g.apps.add(g.apps.indexOf(target) + 1, dragged)
            cleanEmpty(s)
            return null
        }
        detach(s, listOf(dragged)) // so the new box sits where the target was, not where the dragged app came from
        cleanEmpty(s)
        return newGroup(s, newName, nextColour(s), listOf(target, dragged))
    }

    /** Copy, for trying a move without keeping it. */
    @JvmStatic
    fun copy(s: State): State = State(s.order.toMutableList(), s.groups.map { Group(it.id, it.name, it.colour, it.apps.toMutableList(), it.shape) }.toMutableList())

    /** A new group from [apps], its tile where the first of them was. */
    @JvmStatic
    fun newGroup(s: State, name: String, colour: Int, apps: List<String>): Group {
        val firstPos = apps.map { s.order.indexOf(appKey(it)) }.filter { it >= 0 }.minOrNull() ?: s.order.size
        val before = s.order.subList(0, firstPos).count { k -> k.startsWith("a:") && k.substring(2) in apps }
        detach(s, apps)
        val id = (s.groups.maxOfOrNull { it.id } ?: 0) + 1
        val g = Group(id, name, colour, apps.toMutableList())
        s.groups.add(g)
        s.order.add((firstPos - before).coerceIn(0, s.order.size), groupKey(id))
        cleanEmpty(s)
        return g
    }

    /** Puts [app] into group [groupId] (at the end). */
    @JvmStatic
    fun addTo(s: State, groupId: Int, app: String) {
        val g = s.group(groupId) ?: return
        detach(s, listOf(app))
        g.apps.add(app)
        cleanEmpty(s)
    }

    /** Takes [app] out of its group; it goes right after the group's tile. */
    @JvmStatic
    fun takeOut(s: State, app: String) {
        val g = s.groupOf(app) ?: return
        g.apps.remove(app)
        val at = s.order.indexOf(groupKey(g.id))
        s.order.add(if (at < 0) s.order.size else at + 1, appKey(app))
        cleanEmpty(s)
    }

    /** Deletes the group; its apps take the tile's place, in their order. */
    @JvmStatic
    fun ungroup(s: State, groupId: Int) {
        val g = s.group(groupId) ?: return
        val at = s.order.indexOf(groupKey(groupId))
        s.order.remove(groupKey(groupId))
        s.order.addAll(if (at < 0) s.order.size else at, g.apps.map { appKey(it) })
        s.groups.remove(g)
    }

    @JvmStatic
    fun nextColour(s: State): Int {
        val used = s.groups.map { it.colour }
        return COLOURS.minByOrNull { c -> used.count { it == c } } ?: COLOURS[0]
    }

    private fun detach(s: State, apps: List<String>) {
        s.order.removeAll { it.startsWith("a:") && it.substring(2) in apps }
        for (g in s.groups) g.apps.removeAll(apps)
    }

    private fun cleanEmpty(s: State) {
        val gone = s.groups.filter { it.apps.isEmpty() }.map { it.id }.toSet()
        s.groups.removeAll { it.id in gone }
        s.order.removeAll { it.startsWith("g:") && it.substring(2).toIntOrNull() in gone }
    }
}
