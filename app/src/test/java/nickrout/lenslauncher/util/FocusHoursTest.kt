package nickrout.lenslauncher.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FocusHoursTest {

    @Test
    fun daytimeWindow() {
        val from = 9 * 60
        val until = 17 * 60
        assertFalse(FocusHours.inside(from, until, 8 * 60 + 59))
        assertTrue(FocusHours.inside(from, until, 9 * 60))
        assertTrue(FocusHours.inside(from, until, 16 * 60 + 59))
        assertFalse(FocusHours.inside(from, until, 17 * 60)) // "until" itself is outside
    }

    @Test
    fun windowPastMidnight() {
        val from = 22 * 60
        val until = 7 * 60
        assertTrue(FocusHours.inside(from, until, 23 * 60))
        assertTrue(FocusHours.inside(from, until, 0))
        assertTrue(FocusHours.inside(from, until, 6 * 60 + 59))
        assertFalse(FocusHours.inside(from, until, 7 * 60))
        assertFalse(FocusHours.inside(from, until, 12 * 60))
    }

    @Test
    fun equalTimesMeanNever() {
        assertFalse(FocusHours.inside(600, 600, 600))
    }
}
