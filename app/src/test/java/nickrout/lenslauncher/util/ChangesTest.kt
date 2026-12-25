package nickrout.lenslauncher.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Taking changes back: what is a step, and that nothing a person can change is missing from the list. */
class ChangesTest {
    private val base = mapOf<String, Any?>(Settings.KEY_TRAY_LETTERS to false, Settings.KEY_LETTER_SIZE to 5, Settings.KEY_HOME_STYLE to 1, "focus_opens" to 3)

    @Test
    fun eachChangeIsAStep() {
        val l = Changes.Log(); assertTrue(l.look(base, 0).isEmpty())
        assertEquals(setOf(Settings.KEY_TRAY_LETTERS), l.look(base + (Settings.KEY_TRAY_LETTERS to true), 10_000))
        assertTrue("a counter is not a setting", l.look(base + (Settings.KEY_TRAY_LETTERS to true) + ("focus_opens" to 4), 11_000).isEmpty())
        l.look(base + (Settings.KEY_TRAY_LETTERS to true) + (Settings.KEY_HOME_STYLE to 3), 20_000)
        assertEquals(listOf(mapOf(Settings.KEY_TRAY_LETTERS to false), mapOf(Settings.KEY_HOME_STYLE to 1)), l.steps.map { it.was.toMap() })
        // a slider being dragged is one step, back to where it started
        for ((i, v) in listOf(6, 7, 8).withIndex()) l.look(base + (Settings.KEY_TRAY_LETTERS to true) + (Settings.KEY_HOME_STYLE to 3) + (Settings.KEY_LETTER_SIZE to v), 30_000L + i * 500)
        assertEquals(3, l.steps.size); assertEquals(5, l.steps.last().was[Settings.KEY_LETTER_SIZE])
        // many at the same moment (a ready-made look): one step
        val n = Changes.Log(); n.look(base, 0); n.look(base + (Settings.KEY_TRAY_LETTERS to true), 100); n.look(base + (Settings.KEY_TRAY_LETTERS to true) + (Settings.KEY_HOME_STYLE to 0), 150)
        assertEquals(1, n.steps.size); assertEquals(2, n.steps[0].was.size)
        // on and straight off again: nothing to undo
        val o = Changes.Log(); o.look(base, 0); o.look(base + (Settings.KEY_TRAY_LETTERS to true), 1000); o.look(base, 2000); assertTrue(o.steps.isEmpty())
        // taken back a minute later by another Undo: undo must not bring it on again, but the change before it is still there
        val u = Changes.Log(); u.look(base, 0); u.look(base + (Settings.KEY_HOME_STYLE to 3), 1000); u.look(base + (Settings.KEY_HOME_STYLE to 3) + (Settings.KEY_TRAY_LETTERS to true), 20_000); u.look(base + (Settings.KEY_HOME_STYLE to 3), 90_000)
        assertEquals(listOf(mapOf(Settings.KEY_HOME_STYLE to 1)), u.steps.map { it.was.toMap() })
        // the first time ever the switches save their defaults: not something you changed
        val f = Changes.Log(); f.look(emptyMap(), 0); assertTrue(f.look(base, 200, true).isEmpty()); assertTrue(f.steps.isEmpty())
        repeat(30) { f.look(base + (Settings.KEY_HOME_STYLE to it % 4), 100_000L * (it + 1)) }; assertEquals("the last twenty", 20, f.steps.size)
    }

    @Test
    fun everythingYouCanChangeIsInTheList() {
        val page = File("src/main/java/nickrout/lenslauncher/ui/SettingsFragment.java").readText()
        val saved = Regex("mSettings\\.save\\(Settings\\.(KEY_\\w+)").findAll(page).map { it.groupValues[1] }.toSet()
        val notMine = setOf("KEY_MAGNIFIER_DOT", "KEY_ZONE_DOT", "KEY_APP_NAMES", "KEY_FLICK_USES", "KEY_FLICK_THUMB", "KEY_FOCUS_CODE") // old ones and counters; the code is not for undoing
        val value = Settings::class.java.fields.filter { it.name.startsWith("KEY_") }.associate { it.name to it.get(null) as String }
        val missing = saved.filter { it !in notMine && value.getValue(it) !in Changes.OF }
        assertTrue("can be changed but not undone: $missing", missing.isEmpty())
        val names = SettingsMatch.KEYS + "limit_add"
        assertTrue("no such setting: ${Changes.OF.values.filter { it !in names }}", Changes.OF.values.all { it in names })
    }
}
