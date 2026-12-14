package nickrout.lenslauncher.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class WeekStartTest {
    @Test
    fun weekStartsOnMondayMidnightWithinTheLastWeek() {
        val start = SystemUsage.weekStart()
        val now = System.currentTimeMillis()
        assertTrue(start <= now)
        assertTrue(now - start < 8 * 86_400_000L) // a week plus a DST hour at most
        val c = Calendar.getInstance().apply { timeInMillis = start }
        assertEquals(Calendar.MONDAY, c.get(Calendar.DAY_OF_WEEK))
        assertEquals(0, c.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, c.get(Calendar.MINUTE))
    }
}
