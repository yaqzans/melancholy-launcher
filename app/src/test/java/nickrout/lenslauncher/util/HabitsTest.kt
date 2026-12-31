package nickrout.lenslauncher.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class HabitsTest {

    private val zone: TimeZone = TimeZone.getTimeZone("UTC")

    // Monday 21 December 2026 at a given time, some days back
    private fun at(daysBack: Int, hour: Int, minute: Int): Long = Calendar.getInstance(zone).run {
        clear(); set(2026, Calendar.DECEMBER, 21, hour, minute); add(Calendar.DAY_OF_YEAR, -daysBack); timeInMillis
    }

    private fun wd(daysBack: Int) = Calendar.getInstance(zone).apply { timeInMillis = at(daysBack, 12, 0) }.get(Calendar.DAY_OF_WEEK) // 1 Sunday

    private val now = at(0, 18, 0)
    private val start = at(42, 0, 0)

    /** A phone in use all day long, at no particular time. */
    private fun busy(seed: Long = 5, days: Int = 42, perDay: Int = 40): Map<String, List<Long>> {
        val r = java.util.Random(seed)
        return mapOf("feed" to (0..days).flatMap { d -> (0 until perDay).map { at(d, 7, 0) + r.nextInt(960) * 60_000L } }.filter { it <= now }.sorted())
    }

    private fun learn(opens: Map<String, List<Long>>, at: Long = now, start: Long = this.start) = Habits.learn(opens, at, start, zone)
    private fun ranked(l: Habits.Learned, opens: Map<String, List<Long>>, at: Long) = 
        // the phone was used two hours ago
        Habits.rank(l, opens.mapValues { e -> e.value.filter { it < at } } + ("feed" to listOf(at - 2 * 3_600_000L)), at, zone).map { it.pkg }
    private fun slots(opens: Map<String, List<Long>>, pkg: String) = learn(opens).slots.filter { it.pkg == pkg }

    private val r = java.util.Random(9)
    private fun daily(hour: Int, minute: Int, spread: Int, days: (Int) -> Boolean = { true }) = (1..42).filter(days).map { at(it, hour, minute) + r.nextInt(spread) * 60_000L }.sorted()

    @Test
    fun certainDaysAtSixAreFoundAndOnlyThose() {
        // Uber, Sunday Tuesday Thursday, 6 to 6:30 pm
        val opens = busy() + ("uber" to daily(18, 0, 30) { wd(it) in setOf(1, 3, 5) })
        val l = learn(opens)
        val s = l.slots.first { it.pkg == "uber" }
        assertEquals(0b1001010, s.days)
        assertTrue("$s", s.centre in 18 * 60..18 * 60 + 30)
        assertTrue("uber" in ranked(l, opens, at(6, 17, 50) + 7 * 86_400_000L)) // Tuesday
        assertTrue("uber" !in ranked(l, opens, at(5, 17, 50) + 7 * 86_400_000L)) // Wednesday
        assertTrue("uber" !in ranked(l, opens, at(6, 12, 0) + 7 * 86_400_000L)) // Tuesday noon
    }

    @Test
    fun aSundayToThursdayWeekIsFound() {
        val s = slots(busy() + ("work" to daily(8, 40, 15) { wd(it) <= 5 }), "work").single()
        assertEquals(0b1001111, s.days)
    }

    @Test
    fun anAppMayHaveAsManySpikesAsItHas() {
        // the clock when waking and before bed
        val opens = busy() + ("clock" to (daily(7, 0, 15) + daily(23, 0, 20)).sorted()) + ("pills" to listOf(6, 10, 14, 18, 22).flatMap { daily(it, 0, 10) }.sorted())
        val l = learn(opens)
        assertEquals(listOf(7, 23), l.slots.filter { it.pkg == "clock" }.map { it.centre / 60 })
        assertEquals(listOf(6, 10, 14, 18, 22), l.slots.filter { it.pkg == "pills" }.map { it.centre / 60 })
        assertTrue("clock" in ranked(l, opens, at(0, 6, 55)) && "clock" !in ranked(l, opens, at(0, 15, 0)))
        assertTrue("clock" in Habits.rank(l, opens, at(0, 22, 50), zone).map { it.pkg })
    }

    @Test
    fun scatteredUseIsNoHabitHoweverMuch() {
        var found = 0
        for (seed in 1..7L) for (n in listOf(3, 8, 25)) {
            val r = java.util.Random(seed)
            val opens = busy(seed + 50) + ("app" to (1..42).flatMap { d -> (0 until n).map { at(d, 7, 0) + r.nextInt(960) * 60_000L } }.sorted())
            val l = Habits.judged(learn(opens), Habits.trust(opens, now, start, zone))
            found += l.slots.size + l.follows.size
        }
        println("made up random $found in 21"); assertTrue("$found in 21", found <= 2)
    }

    @Test
    fun twoWeeksBeforeAnythingAMonthForAWeeklyOne() {
        val daily = daily(9, 0, 10)
        fun known(days: Int, app: List<Long>) = learn(busy(5, days) + ("a" to app.filter { it > at(days, 0, 0) }), now, at(days, 0, 0))
        assertTrue(known(10, daily).let { l -> l.slots.isEmpty() && l.watching.any { it.pkg == "a" } && Habits.rank(l, emptyMap(), at(0, 8, 50), zone).all { it.hint } })
        assertTrue("less than a week: not even a hint", Habits.rank(known(5, daily), emptyMap(), at(0, 8, 50), zone).isEmpty())
        assertTrue(known(17, daily).slots.any { it.pkg == "a" })
        val weekly = daily(17, 30, 20) { wd(it) == 2 } // Mondays, 6 of them
        assertTrue("three Mondays", known(22, weekly).slots.none { it.pkg == "a" })
        assertEquals("five Mondays", 1, known(36, weekly).slots.single { it.pkg == "a" }.days)
    }

    @Test
    fun usedJustNowIsNotSuggested() {
        val opens = busy() + ("uber" to daily(18, 0, 30))
        val l = learn(opens)
        assertTrue("uber" in ranked(l, opens, now))
        assertTrue("uber" !in ranked(l, opens + ("uber" to opens.getValue("uber") + at(0, 17, 40)), now))
    }

    @Test
    fun afterMidnightBelongsToTheEveningBefore() {
        val opens = busy() + ("reader" to daily(0, 20, 30))
        val s = slots(opens, "reader").single()
        assertTrue("$s", s.centre in 20..50)
        assertTrue("reader" in ranked(learn(opens), opens, at(0, 0, 10)))
    }

    @Test
    fun whatFollowsWhatAndTheFirstLook() {
        val hours = (1..42).map { 8 + (it * 5) % 13 }
        val maps = (1..42).map { at(it, hours[it - 1], 0) }.sorted()
        val opens = busy(5, 42, 12) + ("maps" to maps) + ("music" to maps.map { it + 2 * 60_000L }) + ("steps" to (1..42).map { at(it, 5, (it * 37) % 60) }.sorted())
        val l = learn(opens)
        assertTrue("${l.follows}", l.follows.any { it.pkg == "music" && it.after == "maps" })
        assertTrue("${l.firsts}", l.firsts.any { it.pkg == "steps" })
        val t = at(0, 13, 0)
        val p = Habits.rank(l, opens.mapValues { e -> e.value.filter { it < t - 20 * 60_000L } } + ("maps" to maps + (t - 60_000L)), t, zone).first { it.pkg == "music" }
        assertEquals(Habits.Why.AFTER, p.why)
    }

    @Test
    fun itStopsForAnAppItIsWrongAbout() {
        val opens = busy() + ("uber" to daily(18, 0, 30))
        val l = learn(opens)
        assertTrue("uber" in ranked(l, opens, now))
        val wrong = Clues.Record(apps = listOf(Clues.Kind.HOURS, Clues.Kind.PHASE).associate { (it to "uber") to (2 to 10) })
        assertTrue("uber" !in ranked(l.with(trust = mapOf("uber" to (2 to 10)), record = wrong), opens, now))
        assertTrue("uber" in ranked(l.with(trust = mapOf("uber" to (9 to 10))), opens, now))
    }

    @Test
    fun whatYouTeachCountsAtOnce() {
        val none = learn(busy(5, 3), now, at(3, 0, 0))
        val gym = Habits.told("gym", 0b1001010, 7 * 60, 10 * 60) // Sunday, Tuesday, Thursday
        val l = Habits.withTold(none, listOf(gym))
        fun gymAt(back: Int, h: Int, opens: Map<String, List<Long>> = emptyMap()) = Habits.rank(l, opens, at(back, h, 0), zone).any { it.pkg == "gym" }
        assertTrue(gymAt(6, 8)); assertTrue(!gymAt(5, 8)); assertTrue("not yet, and you said so yourself: it still asks for two hours", gymAt(6, 11)); assertTrue(!gymAt(6, 13))
        assertTrue("done", !gymAt(6, 9, mapOf("gym" to listOf(at(6, 7, 30)))))
        val late = Habits.withTold(none, listOf(Habits.told("story", Habits.EVERY_DAY, 23 * 60, 90)))
        assertEquals("past midnight", "story", Habits.rank(late, emptyMap(), at(1, 0, 40), zone).first().pkg)
        // one day taught, the others stay learned
        val news = learn(busy() + ("news" to daily(9, 0, 10)))
        assertEquals(setOf(true to 1, false to 0b1111110), Habits.withTold(news, listOf(Habits.told("news", 1, 9 * 60, 10 * 60))).slots.filter { it.pkg == "news" }.map { it.told to it.days }.toSet())
    }

    @Test
    fun skippingOneHabitKeepsTheAppsOthers() {
        val opens = busy() + ("bus" to (daily(8, 0, 10) + daily(17, 30, 10)).sorted())
        val l = Habits.without(learn(opens), listOf(Habits.Skip("bus", Habits.Why.TIME, Habits.EVERY_DAY, 8 * 60 + 5)))
        assertEquals(listOf(17), l.slots.filter { it.pkg == "bus" }.map { it.centre / 60 })
        assertTrue("bus" !in ranked(l, opens, at(0, 7, 50)))
        assertTrue("bus" in ranked(l, opens, at(0, 17, 20)))
    }

    @Test
    fun ringsAreApartAndEndWhenOpened() {
        val rings = Habits.Rings()
        val p = Habits.Pick("a", 1.0, Habits.Why.TIME, "a@600")
        assertTrue(rings.mayShow(p, now)); rings.note(p, now)
        assertTrue("another habit, the same moment", !rings.mayShow(Habits.Pick("a", 1.0, Habits.Why.FIRST), now + 10 * 60_000L))
        assertTrue(rings.mayShow(Habits.Pick("b", 1.0, Habits.Why.TIME), now + 10 * 60_000L))
        assertTrue("still not opened", rings.mayShow(p, now + 31 * 60_000L))
        assertTrue(Habits.sameHabit("a@425", "a@440") && !Habits.sameHabit("a@425", "a@1380") && !Habits.sameHabit("a@425", "b@425"))
    }

    /** People with a life of their own: rides on some days, one app first thing, one at noon, a feed all day. */
    @Test
    fun replayOfMadeUpPeople() {
        val rings = java.util.TreeMap<String, Int>(); val right = java.util.TreeMap<String, Int>()
        for (seed in 1..5L) {
            val r = java.util.Random(seed); val all = HashMap<String, MutableList<Long>>()
            for (d in 70 downTo 1) {
                fun open(p: String, m: Int) { all.getOrPut(p) { mutableListOf() } += at(d, 0, 0) + m * 60_000L + r.nextInt(60_000) }
                val wake = 7 * 60 + r.nextInt(120)
                if (r.nextDouble() < 0.8) open("insta", wake)
                if (wd(d) in setOf(1, 3, 5) && r.nextDouble() < 0.9) open("uber", 18 * 60 + r.nextInt(30))
                if (r.nextDouble() < 0.85) open("lunch", 12 * 60 + (r.nextGaussian() * 12).toInt())
                if (wd(d) == 6 && r.nextDouble() < 0.9) open("weekly", 13 * 60 + 30 + r.nextInt(30))
                repeat(12) { open("insta", wake + 3 + r.nextInt(900)) }
                repeat(22) { open("facebook", wake + 3 + r.nextInt(900)) }
                for (k in 0 until 20) if (r.nextInt(5) == 0) open("noise$k", wake + r.nextInt(900))
            }
            for (t in Habits.replay(all.mapValues { it.value.sorted() }, now, at(70, 0, 0), 14, { true }, zone)) { rings.merge(t.pkg, t.glows, Int::plus); right.merge(t.pkg, t.right, Int::plus) }
        }
        val by = rings.entries.joinToString { "${it.key} ${right[it.key]} of ${it.value}" }
        println("made up replay: ${right.values.sum()} of ${rings.values.sum()}: $by")
        assertTrue(by, "facebook" !in rings && rings.keys.none { it.startsWith("noise") })
        assertTrue(by, right.values.sum() >= rings.values.sum() * 0.75)
        for ((p, least) in listOf("uber" to 20, "lunch" to 45, "weekly" to 5)) assertTrue("$p: $by", (right[p] ?: 0) >= least)
    }

    @Test
    fun studyingIsQuick() {
        val r = java.util.Random(7)
        val opens = (0 until 100).associate { a -> "app$a" to (0..84).flatMap { d -> (0..r.nextInt(3)).map { at(d, 7 + r.nextInt(16), r.nextInt(60)) } }.filter { it < now }.sorted() }
        val t = System.nanoTime()
        learn(opens, now, at(84, 4, 0)); val one = (System.nanoTime() - t) / 1_000_000
        Habits.trust(opens, now, at(84, 4, 0), zone); val all = (System.nanoTime() - t) / 1_000_000
        println("made up study: $one ms, with its own check $all ms")
        assertTrue("$one ms, $all ms", one < 1500 && all < 20_000)
    }

    @Test
    fun headphonesFollowerIsFoundAndAFeedIsNot() {
        val plugs = (1..10).map { at(it, 22, 30) }
        val opens = mapOf("music" to plugs.drop(1).map { it + 60_000L }, "chat" to listOf(at(1, 22, 32)), "feed" to (1..10).flatMap { d -> (0 until 60).map { at(d, 20, 0) + it * 4 * 60_000L } })
        assertEquals(listOf("music"), Habits.followers(opens, plugs, now).map { it.first })
        assertTrue(Habits.followers(opens, plugs.take(4), now).isEmpty())
    }

    @Test
    fun coolingNeedsManyOpensInAnHour() {
        val busy = (0 until 8).map { now - it * 6 * 60_000L }
        val calm = (0 until 8).map { now - it * 20 * 60_000L }
        assertEquals(setOf("busy"), Habits.cooling(mapOf("busy" to busy, "calm" to calm), now))
    }

    @Test
    fun onlyAppsYouOpenYourselfCount() {
        assertTrue(Habits.cameUpAlone("com.android.deskclock.alarms.gastown.ui.GastownAlarmActivity") && Habits.cameUpAlone("com.android.incallui.InCallActivity"))
        assertTrue(!Habits.cameUpAlone("com.android.deskclock.DeskClock") && !Habits.cameUpAlone("com.sec.android.app.clockpackage.ClockPackage") && !Habits.cameUpAlone(null))
        val homes = setOf("home", "systemui")
        assertTrue(Habits.openedByYou("home", "uber", homes) && Habits.openedByYou("systemui", "uber", homes) && Habits.openedByYou(null, "uber", homes))
        assertTrue(!Habits.openedByYou("play", "scanner", homes) && !Habits.openedByYou("uber", "uber", homes) && !Habits.openedByYou("uber", "home", homes))
    }

    @Test
    fun aSkippedHabitNoLongerSpeaksAgainstTheApp() {
        // a wide evening habit, skipped: quiet through all of its hours, on the days it was skipped for only
        val opens = busy() + ("film" to daily(18, 30, 80))
        val s = learn(opens).slots.first { it.pkg == "film" }
        val skip = Habits.Skip("film", Habits.Why.TIME, 1, s.centre, s.from, s.to) // Monday, today
        val l = Habits.without(learn(opens), listOf(skip))
        assertTrue("$l", l.slots.filter { it.pkg == "film" }.all { it.days and 1 == 0 && it.days != 0 })
        for (m in 17 * 60 + 30..20 * 60 step 30) assertTrue("$m", "film" !in ranked(l, opens, at(0, m / 60, m % 60)))
        assertTrue("film" in ranked(l, opens, at(6, 18, 40) + 7 * 86_400_000L)) // Tuesday
        // and its guesses are no longer held against the app
        val all = Habits.Skip("film", Habits.Why.TIME, Habits.EVERY_DAY, s.centre, s.from, s.to)
        assertTrue((Habits.trust(opens, now, start, zone)["film"]?.second ?: 0) > 5)
        assertTrue((Habits.trust(opens, now, start, zone, listOf(all))["film"]?.second ?: 0) <= 3)
        // one whose guesses fail says so
        val doubted = Habits.judged(learn(opens), mapOf("film" to (1 to 12)))
        assertTrue(doubted.slots.none { it.pkg == "film" } && doubted.watching.any { it.pkg == "film" && it.doubted })
    }
}
