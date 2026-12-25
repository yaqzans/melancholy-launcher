package nickrout.lenslauncher.util

import org.junit.Assert.*
import org.junit.Test
import java.util.Locale

class LeanTest {
    @Test
    fun theHeadStartGrowsWithUseAndStaysSmall() {
        assertEquals("too little to go on", 0f, Lean.headStart(10, Lean.ENOUGH - 1))
        assertEquals(0f, Lean.headStart(0, 500)); assertEquals("one in a hundred", 0f, Lean.headStart(1, 100))
        var last = 0f
        for (n in 1..200) { val h = Lean.headStart(n, 200); assertTrue(h >= last); assertTrue(h <= Lean.MOST); last = h }
        assertEquals(Lean.MOST, last)
        // the border between the most used app and one never used moves 0.12 of a cell, no more
        val b = (0..1000).first { val x = it / 1000f; Lean.score(x, 1f, Lean.MOST) > Lean.score(1f - x, 1f, 0f) } / 1000f
        assertEquals(0.62f, b, 0.002f)
    }

    @Test
    fun withoutAHeadStartTheNearestWins() {
        for (a in 0..50) for (b in 0..50) if (a != b) assertEquals(a < b, Lean.score(a * 7f, 90f, 0f) < Lean.score(b * 7f, 90f, 0f))
    }

    @Test
    fun aLineReadsBackInEveryLanguage() {
        val was = Locale.getDefault()
        try {
            for (l in listOf(Locale.US, Locale.GERMANY, Locale("ar", "EG"), Locale("bn", "BD"))) {
                Locale.setDefault(l)
                val t = Aim.Try(1798042225261L, Aim.How.JOYSTICK, 812, Aim.End.OPENED, true, -0.31f, 0.12f, true)
                assertEquals(t, Aim.parse(t.line()))
            }
        } finally { Locale.setDefault(was) }
        assertNull(Aim.parse("")); assertNull(Aim.parse("1,JOYSTICK,2")); assertNull(Aim.parse("x,y,z,a,b,c,d,e"))
    }

    @Test
    fun theSumsAreRight() {
        fun t(ms: Long, how: Aim.How = Aim.How.JOYSTICK, end: Aim.End = Aim.End.OPENED, lean: Boolean = false, wrong: Boolean = false) = Aim.Try(0, how, ms, end, lean, 0f, 0f, wrong)
        val s = Aim.sum(listOf(t(500), t(900, wrong = true), t(1500, lean = true), t(60_000), t(100, Aim.How.FINGER), t(5, end = Aim.End.NOTHING), t(5, end = Aim.End.CANCELLED), t(700, lean = true, wrong = true)), Aim.How.JOYSTICK)
        assertEquals(5, s.opens); assertEquals("a minute of looking around is not a reach", 900L, s.typicalMs)
        assertEquals(2, s.wrong); assertEquals(1, s.nothing); assertEquals(2, s.leaned); assertEquals(1, s.leanedWrong)
        assertEquals(0L, Aim.sum(emptyList(), Aim.How.FINGER).typicalMs)
    }
}
