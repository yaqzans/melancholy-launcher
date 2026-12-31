package nickrout.lenslauncher.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class CluesTest {

    private val zone: TimeZone = TimeZone.getTimeZone("UTC")
    // Monday 21 December 2026 at a given time, some days back
    private fun at(daysBack: Int, hour: Int, minute: Int = 0): Long = Calendar.getInstance(zone).run {
        clear(); set(2026, Calendar.DECEMBER, 21, hour, minute); add(Calendar.DAY_OF_YEAR, -daysBack); timeInMillis
    }
    private val min = 60_000L

    /** Two weeks with a feed in use all day, every 40 minutes from 8 am to 11 pm. */
    private fun feed(days: Int = 14) = (0..days).flatMap { d -> (8 * 60..23 * 60 step 40).map { at(d, 0) + it * min } }
    private fun hints(opens: Map<String, List<Long>>, t: Long, first: Boolean = false, record: Clues.Record = Clues.Record()): List<Pair<String, Clues.Kind>> {
        val known = opens.mapValues { e -> e.value.filter { it < t }.sorted() }.filterValues { it.isNotEmpty() }
        return Clues.hints(Clues.past(known, t, zone), record, known, t, first, zone).map { it.first.pkg to it.first.kind }
    }

    @Test
    fun oneAppAfterAnother() {
        // the bank after the wallet, whatever the time; the wallet on six days
        val pay = listOf(1 to 9, 3 to 14, 5 to 20, 8 to 11, 10 to 17, 12 to 13).map { (d, h) -> at(d, h, 7) }
        val opens = mapOf("feed" to feed(), "wallet" to pay + at(0, 15, 7), "bank" to pay.map { it + 4 * min })
        assertEquals(listOf("bank" to Clues.Kind.AFTER), hints(opens, at(0, 15, 9)))
        assertTrue("too late for it", hints(opens, at(0, 15, 25)).isEmpty())
        assertTrue("without the wallet", hints(opens - "wallet" + ("wallet" to pay), at(0, 15, 9)).isEmpty())
        // back and forth on one day only is no habit
        val once = (0 until 6).map { at(1, 10 + it) }
        assertTrue(hints(mapOf("feed" to feed(), "wallet" to once + at(0, 15, 7), "bank" to once.map { it + 4 * min }), at(0, 15, 9)).none { it.second == Clues.Kind.AFTER })
    }

    @Test
    fun firstThingAfterALongBreak() {
        val opens = mapOf("feed" to feed(), "scores" to listOf(1, 2, 4, 5, 7, 8, 10, 11, 13).map { at(it, 7, (it * 7) % 40) })
        assertTrue(hints(opens, at(0, 7, 5)).contains("scores" to Clues.Kind.FIRST))
        assertTrue("in the middle of the day", hints(opens, at(0, 13, 5)).isEmpty())
    }

    @Test
    fun comingBackToItAgainAndAgain() {
        // three times this afternoon, at a time it is never opened otherwise
        val old = listOf(at(9, 12), at(5, 18), at(2, 20))
        val busy = mapOf("feed" to feed() + at(0, 15, 50), "shop" to old + listOf(at(0, 14, 30), at(0, 14, 55), at(0, 15, 30)))
        assertEquals(listOf("shop" to Clues.Kind.BACK), hints(busy, at(0, 15, 52)))
        assertTrue("a second time is not again and again", hints(busy + ("shop" to old + listOf(at(0, 14, 55), at(0, 15, 30))), at(0, 15, 52)).isEmpty())
        assertTrue("just closed", hints(busy + ("shop" to busy.getValue("shop") + at(0, 15, 51)), at(0, 15, 53)).none { it.second == Clues.Kind.BACK })
        assertTrue("hours ago", hints(busy, at(0, 17, 10)).none { it.second == Clues.Kind.BACK })
    }

    @Test
    fun itsOwnHoursAndNotTheRestOfTheDay() {
        // food, on half of the days, always in the afternoon
        val opens = mapOf("feed" to feed(), "food" to listOf(1, 2, 4, 7, 8, 11, 13).map { at(it, 14 + it % 3, 10 * (it % 5)) })
        assertTrue(hints(opens, at(0, 13, 58)).any { it.first == "food" })
        assertTrue(hints(opens, at(0, 9, 30)).isEmpty() && hints(opens, at(0, 20, 30)).isEmpty())
        assertTrue("it was there today", hints(opens + ("food" to opens.getValue("food") + at(0, 14, 5)), at(0, 14, 40)).none { it.first == "food" })
    }

    @Test
    fun aPhaseHasToShowThatPhasesLast() {
        val opens = mapOf("feed" to feed(20), "food" to listOf(1, 2, 12, 13, 14, 15).map { at(it, 15, 5 * (it % 7)) })
        val known = opens.mapValues { e -> e.value.filter { it < at(0, 14, 40) }.sorted() }
        val c = Clues.past(known, at(0, 14, 40), zone).at(at(0, 14, 40), known, zone).first { it.kind == Clues.Kind.PHASE }
        assertEquals("nothing to show yet", 0.0, Clues.believed(c, Clues.Record()), 0.0)
        assertTrue("its phases lasted", Clues.believed(c, Clues.Record(apps = mapOf((Clues.Kind.PHASE to "food") to (3 to 5)))) > 0.35)
        assertEquals("they did not", 0.0, Clues.believed(c, Clues.Record(apps = mapOf((Clues.Kind.PHASE to "food") to (2 to 9)))), 0.0)
    }

    @Test
    fun anAppInUseAllDayGetsNone() {
        val opens = mapOf("feed" to feed(), "chat" to feed().map { it + 5 * min }, "rare" to listOf(at(3, 12), at(6, 12), at(9, 12)))
        for (h in 7..23) for (m in listOf(1, 9, 30)) assertTrue("$h:$m", hints(opens, at(0, h, m), first = true).none { it.first == "feed" || it.first == "chat" })
        assertTrue(Clues.past(opens, at(0, 12), zone).busy("chat"))
        // and none of them is worth watching either
        val l = Habits.learn(opens.mapValues { it.value.sorted() }, at(0, 12), at(14, 0), zone)
        assertTrue("${l.watching}", l.watching.none { it.pkg == "feed" || it.pkg == "chat" })
    }

    @Test
    fun aWeekBeforeTheFirstOne() {
        fun shop(days: Int) = mapOf("feed" to feed(days) + at(0, 15, 50), "shop" to listOf(at(4, 12), at(3, 12), at(2, 18), at(0, 14, 30), at(0, 14, 55), at(0, 15, 30)), "x" to listOf(at(1, 9)))
        assertTrue(hints(shop(5), at(0, 15, 52), first = true).isEmpty()); assertTrue(hints(shop(9), at(0, 15, 52), first = true).isNotEmpty())
    }

    @Test
    fun wrongAgainAndAgainMeansQuiet() {
        val c = Clues.Clue("shop", Clues.Kind.BACK, 0.42, 0.05)
        assertTrue(Clues.believed(c, Clues.Record()) in 0.41..0.43)
        assertTrue("this app", Clues.believed(c, Clues.Record(apps = mapOf((Clues.Kind.BACK to "shop") to (0 to 5)))) < 0.2)
        assertTrue("this kind", Clues.believed(c, Clues.Record(kinds = mapOf(Clues.Kind.BACK to (1 to 30)))) < 0.2)
        assertTrue("and right means more", Clues.believed(c, Clues.Record(mapOf(Clues.Kind.BACK to (20 to 30)), mapOf((Clues.Kind.BACK to "shop") to (4 to 5)))) > 0.6)
    }

    @Test
    fun hintsKeepTheirDistance() {
        val rings = Habits.Rings(); val now = at(0, 12)
        fun hint(p: String) = Habits.Pick(p, 0.2, Habits.Why.BACK, "$p@BACK", hint = true)
        assertTrue(rings.noneToday(now, zone) && rings.mayShow(hint("a"), now)); rings.note(hint("a"), now)
        assertTrue(!rings.noneToday(now + min, zone) && rings.noneToday(now + 17 * 60 * min, zone))
        assertTrue("another one at once", !rings.mayShow(hint("b"), now + 10 * min) && rings.mayShow(hint("b"), now + 21 * min))
        assertTrue("a firm habit need not wait", rings.mayShow(Habits.Pick("b", 1.0, Habits.Why.TIME), now + 10 * min))
        assertTrue(!rings.mayShow(hint("a"), now + 80 * min) && rings.mayShow(hint("a"), now + 91 * min)); rings.note(hint("a"), now + 91 * min)
        assertTrue("passed over twice", !rings.mayShow(hint("a"), now + 400 * min))
    }

    @Test
    fun aSkippedKindStaysAway() {
        val pay = listOf(1 to 9, 3 to 14, 5 to 20, 8 to 11, 10 to 17, 12 to 13).map { (d, h) -> at(d, h, 7) }.sorted(); val t = at(0, 15, 9)
        val opens = mapOf("feed" to feed().filter { it < t }.sorted(), "wallet" to pay + at(0, 15, 7), "bank" to pay.map { it + 4 * min })
        val l = Habits.learn(opens, t, at(14, 0), zone)
        assertEquals(listOf("bank"), l.follows.map { it.pkg })
        assertEquals(Habits.Why.AFTER, Habits.rank(l, opens, t, zone).single { it.pkg == "bank" }.why)
        assertTrue(Habits.rank(Habits.without(l, listOf(Habits.Skip("bank", Habits.Why.AFTER))), opens, t, zone).none { it.pkg == "bank" })
    }

    @Test
    fun aSkippedTimeIsSkippedInAdvance() {
        // the hours look three hours ahead: the evening that was skipped must not ring in the afternoon
        val opens = mapOf("feed" to feed(), "film" to (1..13).map { at(it, 18, 10) }.sorted()); val t = at(0, 15, 30)
        val known = opens.mapValues { e -> e.value.filter { it < t } }; val l = Habits.learn(known, t, at(14, 0), zone)
        assertTrue(Habits.rank(l, known, t, zone).any { it.pkg == "film" })
        val skip = Habits.Skip("film", Habits.Why.TIME, Habits.EVERY_DAY, 18 * 60 + 10)
        for (h in 14..18) assertTrue("$h", Habits.rank(Habits.without(l, listOf(skip)), known, at(0, h, 1), zone).none { it.pkg == "film" })
    }

    @Test
    fun aHintNeverHoldsBackAFirmHabit() {
        val hint = Habits.Pick("a", 0.24, Habits.Why.BACK, hint = true); val better = Habits.Pick("b", 0.25, Habits.Why.FIRST, hint = true); val firm = Habits.Pick("c", 0.26, Habits.Why.TIME)
        assertEquals("c", Habits.keep(hint, firm)!!.pkg); assertEquals("b", Habits.keep(hint, better)!!.pkg)
        assertEquals("a firm one stays for a slightly better one", "c", Habits.keep(firm, Habits.Pick("d", 0.3, Habits.Why.TIME))!!.pkg)
        assertEquals("d", Habits.keep(null, Habits.Pick("d", 0.3, Habits.Why.TIME))!!.pkg)
    }

    @Test
    fun whatIsListedCanRing() {
        // often in use, so being among the first things in the morning says little
        val much = (1..14).flatMap { d -> (8..20 step 3).map { at(d, it, 2) } }.sorted()
        val past = Clues.past(mapOf("feed" to feed(), "much" to much), at(0, 12), zone)
        val f = Habits.Follow("much", Habits.FIRST, 5, 14, 0.3)
        assertTrue(!Clues.sure(f, past) && Clues.sure(f.copy(pkg = "rare"), past))
    }

    @Test
    fun aRealStaySaysMoreThanAGlance() {
        val old = listOf(at(9, 12), at(5, 18), at(2, 20)); val t = at(0, 15, 52)
        val opens = mapOf("feed" to (feed() + at(0, 15, 50)).filter { it < t }.sorted(), "shop" to old.sorted() + listOf(at(0, 14, 30), at(0, 14, 55), at(0, 15, 30)))
        fun odds(stay: Long?) = Clues.hints(Clues.past(opens, t, zone), Clues.Record(), opens, t, true, zone, Clues.Live(stays = if (stay == null) emptyMap() else mapOf("shop" to stay))).single { it.first.pkg == "shop" }.second
        assertTrue(odds(5_000L) < odds(30_000L) && odds(30_000L) < odds(300_000L)); assertEquals(odds(null), odds(30_000L), 1e-9)
    }

    @Test
    fun ringsTakenAndPassedOver() {
        val t = at(1, 12); val rings = Habits.Rings(); val back = Habits.Pick("a", 0.2, Habits.Why.BACK, "a@BACK", hint = true)
        rings.note(back, t); rings.note(back, t + 2_000L)
        assertEquals("a tap is told twice and counts once", 1, rings.all.size)
        val g = rings.all.single(); assertEquals(Habits.Why.BACK, g.why); assertEquals(null, Habits.Rings.Ring("a@600", t).why)
        assertEquals(Habits.Answer.TAKEN, g.answer(listOf(at(3, 1), t - 1_000L), at(0, 12))); assertEquals(Habits.Answer.LATER, g.answer(listOf(t + 40 * min), at(0, 12)))
        assertEquals(Habits.Answer.PASSED, g.answer(listOf(at(3, 1), t + 90 * min), at(0, 12))); assertEquals(Habits.Answer.OPEN, g.answer(emptyList(), t + 20 * min))
        val key = Clues.Kind.BACK to "a"
        assertEquals(1 to 1, Clues.withAnswers(Clues.Record(), rings.all, mapOf("a" to listOf(t)), at(0, 12)).apps[key])
        assertEquals(3 to 6, Clues.withAnswers(Clues.Record(apps = mapOf(key to (3 to 5))), rings.all, emptyMap(), at(0, 12)).apps[key])
        assertTrue("these are judged by every time it came in", Clues.withAnswers(Clues.Record(), listOf(Habits.Rings.Ring("a@NOTICE", t)), emptyMap(), at(0, 12)).apps.isEmpty())
        assertEquals("later says neither", null, Clues.withAnswers(Clues.Record(), rings.all, mapOf("a" to listOf(t + 40 * min)), at(0, 12)).apps[key])
    }

    @Test
    fun whatCameInHasToHaveBeenAnsweredBefore() {
        val came = (1..8).map { at(it, 13, 5) }.sorted(); val w = 30 * min
        assertTrue(Clues.soonAfter(came, came.map { it + 6 * min }, at(0, 13, 10), w, 0.05, zone)!! > 0.75)
        assertEquals("answered twice in eight", null, Clues.soonAfter(came, came.take(2).map { it + 6 * min }, at(0, 13, 10), w, 0.05, zone))
        assertEquals("never opened", null, Clues.soonAfter(came, emptyList(), at(0, 13, 10), w, 0.05, zone))
        val oneDay = (9..14).map { at(1, it) }
        assertEquals("one day only", null, Clues.soonAfter(oneDay, oneDay.map { it + min }, at(0, 13, 10), w, 0.05, zone))
        // it goes the same way as every other clue, and an app in use all day stays out
        val opens = mapOf("feed" to feed().filter { it < at(0, 13) }.sorted(), "mail" to came.map { it + 6 * min }.sorted()); val t = at(0, 20, 1); val past = Clues.past(opens, t, zone)
        fun live(p: String) = Clues.hints(past, Clues.Record(), opens, t, false, zone, Clues.Live(listOf(Clues.Clue(p, Clues.Kind.NOTICE, 0.7, 0.05)))).map { it.first.why }
        assertEquals(listOf(Habits.Why.NOTICE), live("mail")); assertTrue(live("feed").isEmpty())
        assertEquals(0.5, Clues.hours(Habits.Why.CALL), 0.0); assertEquals(Clues.Kind.MOMENT, Clues.kindOf(Habits.Why.PLACE))
    }

    @Test
    fun anyMixOfDays() {
        fun wd(back: Int) = (0 - back).mod(7) // today is a Monday: 0 = Monday
        fun on(vararg d: Int, hour: Int = 12) = (1..27).filter { wd(it) in d.toList() }.map { at(it, hour, (it * 7) % 30) }.sorted()
        fun found(l: List<Long>) = Habits.learn(mapOf("feed" to feed(27).filter { it < at(0, 9) }.sorted(), "app" to l), at(0, 9), at(27, 0), zone).let { (it.watching + it.slots).filter { s -> s.pkg == "app" }.fold(0) { d, s -> d or s.days } }
        assertEquals("Sunday", 1 shl 6, found(on(6))); assertEquals("Sunday and Wednesday", (1 shl 6) or (1 shl 2), found(on(6, 2)))
        assertEquals("Sunday and Monday", (1 shl 6) or 1, found(on(6, 0))); assertEquals("Monday, Thursday, Saturday", 1 or (1 shl 3) or (1 shl 5), found(on(0, 3, 5)))
        // missed once, and once on another day: still its days
        assertEquals((1 shl 6) or (1 shl 2), found((on(6, 2).drop(1) + at(4, 12, 10)).sorted()))
        // twice is no pattern, and use on any day is none either
        assertTrue(Clues.past(mapOf("feed" to feed(27), "app" to on(6).takeLast(2) + at(3, 20)), at(0, 9), zone).onDays.isEmpty())
        assertTrue(Clues.past(mapOf("feed" to feed(27), "app" to (1..27 step 2).map { at(it, 12) }), at(0, 9), zone).onDays.isEmpty())
    }

    @Test
    fun itsDaysPracticeBeforeTheyRing() {
        fun wd(back: Int) = (0 - back).mod(7)
        val opens = mapOf("feed" to feed(27).filter { it < at(0, 11) }.sorted(), "app" to (1..27).filter { wd(it) in listOf(0, 3) }.map { at(it, 12, 5) }.sorted()); val past = Clues.past(opens, at(0, 11), zone)
        val c = past.at(at(0, 11), opens, zone).first { it.kind == Clues.Kind.DAYS }
        assertEquals(0.0, Clues.believed(c, Clues.Record()), 0.0); assertTrue(Clues.believed(c, Clues.Record(apps = mapOf((Clues.Kind.DAYS to "app") to (3 to 4)))) > 0.5)
        val tuesday = at(-1, 11); val p2 = Clues.past(opens, tuesday, zone)
        assertTrue("not one of its days", p2.at(tuesday, opens, zone).none { it.pkg == "app" && it.kind == Clues.Kind.DAYS })
        // confirmed, it needs no proof
        val s = Habits.learn(opens, at(0, 11), at(27, 0), zone).let { (it.watching + it.slots).first { s -> s.pkg == "app" } }
        val l = Habits.withTold(Habits.Learned(emptyList(), emptyList()), listOf(Habits.told("app", s.days, s.from, s.to)))
        assertTrue(Habits.rank(l, opens, at(0, 12), zone).any { it.pkg == "app" } && Habits.rank(l, opens, at(-1, 12), zone).none { it.pkg == "app" })
    }

    @Test
    fun aPlaceOnACertainDay() {
        // every day at the place, the app only on Mondays
        val there = (1..34).map { at(it, 18) }.sorted(); val mondays = there.filter { (at(0, 18) - it) % (7 * 24 * 60 * min) == 0L }
        val opens = mondays.map { it + 5 * min }
        assertTrue(Clues.soonAfter(there, opens, at(0, 18, 2), 30 * min, 0.02, zone)!! > 0.6)
        assertEquals("Tuesday", null, Clues.soonAfter(there + at(0, 18), opens, at(-1, 18, 2), 30 * min, 0.02, zone))
    }

    @Test
    fun oneDayIsOneProofAndAnotherTimeIsAnotherHabit() {
        val judge = Clues.Judge(); val c = Clues.Clue("a", Clues.Kind.DAYS, 0.8, 0.1)
        judge.hear(c, at(1, 10), 5, true); judge.hear(c, at(1, 12), 5, true); assertEquals(1 to 1, judge.record(6).apps[Clues.Kind.DAYS to "a"])
        judge.hear(c, at(0, 10), 6, true); assertEquals(2 to 2, judge.record(7).apps[Clues.Kind.DAYS to "a"])
        // at 9 every morning, and at 8 on Sunday evenings
        val app = (1..27).map { at(it, 9, 5) } + listOf(1, 8, 15, 22).map { at(it, 20, 10) }
        val l = Habits.learn(mapOf("feed" to feed(27).filter { it < at(0, 8) }.sorted(), "app" to app.sorted()), at(0, 8), at(27, 0), zone)
        assertTrue("${l.slots} ${l.watching}", l.slots.any { it.pkg == "app" && it.centre / 60 == 9 } && (l.slots + l.watching).any { it.pkg == "app" && it.centre / 60 == 20 && it.days == 1 shl 6 })
    }
}
