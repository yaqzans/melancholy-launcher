package nickrout.lenslauncher.util

import nickrout.lenslauncher.util.Notices.Facts
import nickrout.lenslauncher.util.Notices.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

/** What it may point out, and when it has to keep quiet; new moments and missed habits. */
class NoticesTest {
    private val zone = TimeZone.getTimeZone("Asia/Dhaka")
    private val now = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm").apply { timeZone = zone }.parse("2026-12-24 15:00")!!.time
    private val day = 86_400_000L
    private fun at(ago: Int, h: Int, m: Int = 0) = now - ago * day + ((h - 15) * 60 + m) * 60_000L
    /** [n] opens a day for [days] days, spread over the afternoon. */
    private fun often(n: Int, days: Int = 28, from: Int = 9) = (1..days).flatMap { d -> (0 until n).map { at(d, from + it * 12 / maxOf(1, n), it % 7 * 5) } }.sorted()
    private val opens = mapOf("chat" to often(14), "phone" to often(6), "mail" to often(4), "insta" to often(20), "contacts" to often(1), "maps" to (1..4).map { at(it * 5, 12) })
    private fun facts(o: Map<String, List<Long>> = opens, days: Int = 28, flickOn: Boolean = false, flicks: List<String> = listOf("", "", ""), barred: Set<String> = emptySet(), joystick: Boolean = true, aimed: Int = 0, wrong: Int = 0) =
        Facts(o, now - days * day, now, o.keys + "tool", barred, setOf("insta"), joystick, flickOn, flicks, null, emptyMap(), emptySet(), aimed, wrong)
    private fun find(f: Facts, no: Set<String> = emptySet()) = Notices.find(f, no, zone)

    @Test
    fun theRightAppsForAFlick() {
        find(facts()).single().let { assertEquals(Kind.FLICK_ON, it.kind); assertEquals("never the feed, however often it is opened", listOf("chat", "phone", "mail"), it.pkgs); assertEquals(53, it.a) }
        val f = listOf("phone", "contacts", "mail")
        find(facts(flickOn = true, flicks = f)).single().let { assertEquals(listOf("chat", "contacts"), it.pkgs); assertEquals(14, it.a); assertEquals(10, it.b) }
        find(facts(flickOn = true, flicks = listOf("chat", "phone", ""))).single().let { assertEquals("a free one first", listOf("mail", ""), it.pkgs) }
        assertTrue("the best three are there already", find(facts(flickOn = true, flicks = listOf("chat", "phone", "mail"))).isEmpty())
        assertTrue("no joystick, no flicks", find(facts(joystick = false)).isEmpty())
        assertTrue("too early to say", find(facts(days = 5)).isEmpty())
        assertEquals("a focus app is not pushed", listOf("phone", "mail", "contacts"), find(facts(barred = setOf("chat"))).firstOrNull()?.pkgs ?: listOf("phone", "mail", "contacts"))
        assertTrue("no thanks", find(facts(), setOf("FLICK_ON")).isEmpty()); assertTrue(find(facts(flickOn = true, flicks = f), setOf("FLICK_SWAP:chat")).isEmpty())
    }

    @Test
    fun wrongAppsAndForgottenOnes() {
        assertEquals(6, find(facts(joystick = false, aimed = 60, wrong = 10)).single().a)
        for ((a, w) in listOf(60 to 8, 30 to 20, 0 to 0)) assertTrue("$a $w", find(facts(joystick = false, aimed = a, wrong = w)).isEmpty())
        val home = (1..8).map { "old$it" }.toSet() + setOf("chat", "new", "dialer", "used")
        val used = home.filter { it.startsWith("old") }.associateWith { now - (100 + it.last().digitToInt()) * day } + ("used" to now - 80 * day)
        val installed = home.associateWith { now - 400 * day } + ("new" to now - 20 * day)
        fun old(last: Map<String, Long>?, inst: Map<String, Long> = installed) = find(Facts(mapOf("chat" to often(1)), now - 28 * day, now, home, joystick = false, lastUsed = last, installed = inst, keep = setOf("dialer"))).singleOrNull()
        old(used)!!.let { assertEquals(Kind.OLD, it.kind); assertEquals(8, it.a); assertEquals("the longest ago first", "old8", it.pkgs[0]) }
        assertNull("Android does not know that far back", old(null)); assertNull("four are not worth a word", old(used + (1..4).associate { "old$it" to now - day }))
        assertNull("when it was installed is not known", old(used, emptyMap()))
    }

    @Test
    fun onlyAClearPeakIsMentioned() {
        val evening = (1..28).flatMap { d -> (0 until 8).map { at(d, 22, it * 14) } + (0 until 4).map { at(d, 10 + it * 2) } }.sorted()
        fun peak(o: List<Long>, days: Int = 28, barred: Set<String> = emptySet()) = find(facts(mapOf("insta" to o, "x" to often(1)), days, barred = barred, joystick = false)).singleOrNull()
        peak(evening)!!.let { assertEquals(Kind.PEAK, it.kind); assertEquals(22, it.a); assertTrue("${it.b}", it.b in 60..70) }
        assertNull("spread over the day", peak(often(12))); assertNull("not that much", peak(evening.filterIndexed { i, _ -> i % 3 == 0 })); assertNull("already has a limit", peak(evening, barred = setOf("insta")))
        assertNull("only lately", peak((1..28).flatMap { d -> if (d <= 13) (0 until 16).map { at(d, 22, it * 7) } else (0 until 9).map { at(d, 8 + it) } }.sorted())); assertNull(peak(evening, 14))
    }

    @Test
    fun aNewKindOfMomentHasToProveItself() {
        // at work around 8:50, the clock-in app within ten minutes on 9 of 10 days
        val there = (1..10).map { at(it, 8, 50) }; val opens = mapOf("clockin" to there.drop(1).map { it + 9 * 60_000L }, "chat" to often(14, 12, 7))
        assertEquals(listOf("clockin"), Habits.followers(opens, there, now, 20 * 60_000L).map { it.first })
        assertTrue("nine minutes is too late for headphones", Habits.followers(opens, there, now).isEmpty())
        assertTrue("four times is not a habit yet", Habits.followers(opens, there.take(4), now, 20 * 60_000L).isEmpty())
        // opened every five minutes anyway: coming there has nothing to do with it
        assertTrue(Habits.followers(mapOf("feed" to there.flatMap { t -> (-24..12).map { t + it * 5 * 60_000L } }.sorted()), there, now, 20 * 60_000L).isEmpty())
    }

    @Test
    fun aConfirmedHabitThatWasMissed() {
        val l = Habits.withTold(Habits.Learned(emptyList(), emptyList()), listOf(Habits.told("clockin", Habits.EVERY_DAY, 13 * 60, 13 * 60 + 30)))
        fun why(h: Int, m: Int, opened: List<Long> = emptyList()) = Habits.rank(l, mapOf("clockin" to opened), at(0, h, m), zone).firstOrNull()?.why
        assertNull(why(12, 30)); assertEquals(Habits.Why.TIME, why(13, 10)); assertEquals(Habits.Why.MISSED, why(14, 0)); assertEquals(Habits.Why.MISSED, why(15, 25)); assertNull("then it lets go", why(15, 40))
        assertNull("done", why(14, 0, listOf(at(0, 13, 20)))); assertNull("done a good while early", why(14, 0, listOf(at(0, 11, 30)))); assertEquals("yesterday does not count", Habits.Why.MISSED, why(14, 0, listOf(at(1, 13, 20))))
        // one it found out by itself never nags
        assertTrue(Habits.rank(Habits.Learned(listOf(Habits.told("a", 127, 780, 810).copy(told = false)), emptyList()), emptyMap(), at(0, 14), zone).isEmpty())
    }

    @Test
    fun oneChatAtItsTime() {
        val opens = (1..14).map { at(it, 22, 5) } + (1..14).map { at(it, 9) }
        val items = mapOf("mum" to (1..10).map { at(it, 22, 6) }, "work" to (1..12).map { at(it, 9, 1) }, "once" to listOf(at(3, 22, 10)))
        assertEquals("mum", Habits.usualItem(opens, items, at(0, 22), zone)); assertEquals("work", Habits.usualItem(opens, items, at(0, 9, 20), zone)); assertNull(Habits.usualItem(opens, items, at(0, 15), zone))
        assertNull("three evenings are not enough", Habits.usualItem(opens, mapOf("mum" to (1..3).map { at(it, 22, 6) }), at(0, 22), zone))
        assertNull("one evening in two", Habits.usualItem(opens, mapOf("mum" to (1..14 step 2).map { at(it, 22, 6) }), at(0, 22), zone))
    }
}
