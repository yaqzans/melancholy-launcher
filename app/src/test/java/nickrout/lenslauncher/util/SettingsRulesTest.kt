package nickrout.lenslauncher.util

import nickrout.lenslauncher.util.SettingsRules.Row
import nickrout.lenslauncher.util.SettingsRules.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every combination of the settings that rule each other out. */
class SettingsRulesTest {

    private val yesNo = listOf(false, true)

    private fun everyState(check: (State) -> Unit): Int {
        var n = 0
        for (bits in 0 until (1 shl 14)) {
            fun b(i: Int) = bits shr i and 1 == 1
            for (style in 0..3) for (sub in listOf(0, 1, 3)) for (breaks in listOf(0, 2)) {
                check(State(b(0), sub, style, b(1), b(2), b(3), b(4), b(5), b(6), b(7), b(8), b(9), b(10), b(11), breaks, b(12) && !b(3), flick = b(13)))
                n++
            }
        }
        return n
    }

    @Test
    fun nothingWithoutEffectIsEverOffered() {
        val n = everyState { s ->
            fun on(r: Row) = SettingsRules.applies(r, s)
            if (!s.clock) for (r in listOf(Row.CLOCK_SUBTITLE, Row.WEATHER, Row.SECOND_ZONE)) assertFalse("$r $s", on(r))
            if (s.subtitle != 3) assertFalse(on(Row.SECOND_ZONE))
            if (s.homeStyle != 3) { assertFalse(on(Row.FOCUS_ROW)); assertFalse(on(Row.FOCUS_ROW_PICK)) }
            if (!s.focusPicks) assertFalse(on(Row.FOCUS_ROW_PICK))
            if (s.freeMode) for (r in listOf(Row.LETTERS, Row.LETTER_LOOK, Row.LAST_ROW)) assertFalse("$r $s", on(r))
            if (!s.sortByName) { assertFalse(on(Row.LETTERS)); assertFalse(on(Row.LETTER_LOOK)) }
            if (!s.rings) assertFalse(on(Row.RING_STYLE))
            val byThumb = s.thumbReach && !s.freeMode
            assertEquals("$s", s.rings || byThumb, on(Row.RING_SOURCE))
            assertEquals("$s", s.joystick || s.pad || s.split || byThumb, on(Row.LEFT_HANDED))
            if (!s.joystick) { assertFalse(on(Row.JOYSTICK_LOOK)); assertFalse(on(Row.MAGNET_STRENGTH)) }
            assertEquals(s.joystick, on(Row.JOYSTICK_AIM))
            assertEquals(s.joystick && s.flick, on(Row.FLICK_APPS))
            // More under Bottom bar is there exactly when something is under it
            assertEquals(on(Row.JOYSTICK_AIM) || on(Row.PAD_HAPTICS) || on(Row.SPLIT_LINE), on(Row.MORE_BAR))
            if (!s.pad) { assertFalse(on(Row.PAD_LOOK)); assertFalse(on(Row.PAD_HAPTICS)) }
            // the light page: one note in place of the two rows it covers, never both, never neither
            assertEquals(on(Row.BACKGROUND), on(Row.TRY_WALLPAPER))
            assertTrue(on(Row.BACKGROUND) != on(Row.LIGHT_PAGE_NOTE))
            // a detail never shows without the switch it belongs to
            if (on(Row.LETTER_LOOK)) assertTrue(on(Row.LETTERS))
            if (on(Row.FOCUS_ROW_PICK)) assertTrue(on(Row.FOCUS_ROW))
        }
        assertEquals(16384 * 4 * 3 * 2, n)
    }

    @Test
    fun everyLetterStyleOfferedIsItself() {
        for (place in 0..3) for (chosen in 0..4) {
            val offered = SettingsRules.letterStyles(place)
            assertTrue(SettingsRules.letterStyle(place, chosen) in offered)
            if (chosen in offered) assertEquals(chosen, SettingsRules.letterStyle(place, chosen))
        }
        for (place in 1..3) assertFalse("a pointing line only in the corner", 4 in SettingsRules.letterStyles(place))
    }

    @Test
    fun editorialNeedsTheClock() {
        assertFalse(2 in SettingsRules.homeStyles(false))
        assertTrue(2 in SettingsRules.homeStyles(true))
    }
}
