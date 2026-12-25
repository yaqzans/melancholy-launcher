package nickrout.lenslauncher.util

import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow

/**
 * Suggestions: what the phone's record of opened apps says about right now. Pure (no Android), so it is tested.
 *
 * One question, asked for every app: how likely is it opened within the next hour, and how much likelier than at any other
 * moment? Two things speak to that:
 *  - the time ([Model.time]): on how many of the past days was it opened within the hour from this very time on. Every ten
 *    minutes of the day has its own answer, so an app has as many spikes as it really has. A weekday speaks for itself once
 *    it was seen [WEEKDAY_SEEN] times (about a month): Uber on Sunday, Tuesday and Thursday.
 *  - what came before: how often the app follows the one just used, or the first look at the phone after a long break.
 * Only the difference to the app's own everyday use counts ([MIN_LIFT]): an app opened all day is likely at any moment, and
 * saying so helps nobody. Recent days count more than old ones.
 *
 * Then it learns from itself ([trust]): its guesses of the last weeks are held against what really happened, and an app for
 * which they did not come true gets no ring until they do.
 *
 * The numbers were chosen by playing the days of real people forwards (docs/DECISIONS.md, 2026-12-23).
 * A day here starts at 4 am, so an app opened at 12:30 am belongs to the evening before.
 */
object Habits {

    const val HISTORY_DAYS = 84
    const val HALF_LIFE_DAYS = 28.0    // the last month weighs most
    const val MIN_RECORD_DAYS = 14     // nothing is said from less than two weeks
    const val WEEKDAY_SEEN = 4         // a weekday has its own say from the fourth time on
    const val RARE = 0.02              // a weekday differs from the others if chance would do that once in 50 times
    const val MIN_OPENS = 4
    const val MIN_ODDS = 0.5           // more likely than not, within the hour
    const val MIN_LIFT = 0.25          // and clearly more likely than at any other moment
    const val TRUST_DAYS = 28
    private const val DOUBT_TIME = 4.0     // imaginary ordinary days, against jumping to conclusions
    private const val DOUBT_WEEKDAY = 2.0
    private const val DOUBT_AFTER = 8.0
    private const val DOUBT_SELF = 3.0
    private const val CAREFUL = 0.9        // evidence is taken a little less seriously than it looks
    const val EVERY_DAY = 0b1111111    // bit 0 = Monday
    const val WEEKDAYS = 0b0011111
    const val WEEKEND = 0b1100000

    private const val DAY_MS = 86_400_000L
    private const val HOUR_MS = 3_600_000L
    private const val DAY_START_MS = 4 * HOUR_MS
    private const val STEPS = 144      // ten minutes each
    private const val JUST_MS = 10 * 60_000L       // "just used"
    private const val FOLLOW_MS = 20 * 60_000L
    private const val BREAK_MS = 4 * HOUR_MS       // a long break: the next look at the phone is a first one

    /**
     * A habit in words: one app at one time of day on some days. [centre], [from] and [to] are minutes after midnight, [hits] of
     * [chances] such days.
     */
    data class Slot(val pkg: String, val centre: Int, val spread: Int, val days: Int, val hits: Int, val chances: Int, val odds: Double,
                    val from: Int = centre, val to: Int = centre, /** You said so yourself. */ val told: Boolean = false,
                    /** Looks like a habit, but its guesses did not come true lately. */ val doubted: Boolean = false) {
        /** A part of the day rather than a time. */
        val loose: Boolean get() = (to - from + 1440) % 1440 > 90
    }

    /** [pkg] is usually opened soon after [after] ([FIRST] = after the first look at the phone in a while). */
    data class Follow(val pkg: String, val after: String, val hits: Int, val chances: Int, val odds: Double)

    const val FIRST = ""

    /** [slots], [follows] and [firsts] are the habits in words, for Settings; [model] is what decides. */
    class Learned(val slots: List<Slot>, val follows: List<Follow>, val firsts: List<Follow> = emptyList(),
                  /** Starting to look like habits, no ring yet. */ val watching: List<Slot> = emptyList(),
                  internal val model: Model? = null, internal val skips: List<Skip> = emptyList(),
                  /** By app: how many of its guesses came true, of how many. */ val trust: Map<String, Pair<Int, Int>> = emptyMap()) {
        fun with(slots: List<Slot> = this.slots, follows: List<Follow> = this.follows, firsts: List<Follow> = this.firsts, watching: List<Slot> = this.watching,
                 skips: List<Skip> = this.skips, trust: Map<String, Pair<Int, Int>> = this.trust) = Learned(slots, follows, firsts, watching, model, skips, trust)
    }

    enum class Why { TIME, AFTER, FIRST, HEADPHONES, CHARGING, DEVICE, EVENT, CALL, PLACE, /** A habit you confirmed whose time went by without it. */ MISSED }

    /** A suggestion for right now. */
    data class Pick(val pkg: String, val score: Double, val why: Why, /** Which habit this is. */ val key: String = "$pkg@$why",
                    /** How likely within the hour, and how likely at any moment. */ val odds: Double = 1.0, val usual: Double = 0.0,
                    /** What set it off, where that has a name: the device, the event. */ val about: String = "")

    private class When(val day: Long, val weekday: Int, val minute: Int) // minute counts from 4 am

    private fun at(t: Long, zone: TimeZone): When {
        val local = t + zone.getOffset(t) - DAY_START_MS
        val day = local.floorDiv(DAY_MS)
        return When(day, (day + 3).mod(7), (local.mod(DAY_MS) / 60_000L).toInt()) // 1 January 1970 was a Thursday
    }

    private fun clock(minuteFrom4am: Int) = (minuteFrom4am + 240).mod(1440)
    private fun from4am(clock: Int) = (clock + 1200).mod(1440)

    /**
     * Did you open [pkg] yourself? Only when you came from home or recents ([homes]), or nothing is known of before.
     * An app brought up by another one (a permission page, a virus scan, a link, a notification tapped inside an app)
     * says nothing about what you look for on home.
     */
    @JvmStatic
    fun openedByYou(before: String?, pkg: String, homes: Set<String>): Boolean =
        pkg != before && pkg !in homes && (before == null || before in homes)

    /** A screen that comes up by itself: an alarm going off or a call coming in, also while the phone is in use. */
    @JvmStatic
    fun cameUpAlone(screen: String?): Boolean = screen != null && ALONE.containsMatchIn(screen.substringAfterLast('.'))
    private val ALONE = Regex("Alarm(Activity|Alert|Ring|Fir|Full|Notif)|Ringing|InCall|IncomingCall|TimerExpired|ExpiredTimer")

    // ---- learning

    private fun logit(p: Double) = p.coerceIn(0.001, 0.999).let { ln(it / (1 - it)) }
    private fun chance(x: Double) = 1 / (1 + exp(-x))

    /** What the past days say. Everything in it is "opened within the hour from then on". */
    class Model internal constructor(internal val apps: List<String>, /** At any moment with the phone in hand. */ internal val usual: DoubleArray,
                                     /** By app, weekday and ten minutes of the day. */ internal val time: Array<Array<DoubleArray>>,
                                     private val seenAfter: Map<String, Double>, private val cameAfter: Map<String, Map<String, Double>>) {
        internal fun afterOdds(i: Int, before: String): Double =
            ((cameAfter[before]?.get(apps[i]) ?: 0.0) + DOUBT_AFTER * usual[i]) / ((seenAfter[before] ?: 0.0) + DOUBT_AFTER)

        /** What each kind of evidence adds, on top of the app's everyday use. */
        internal fun timeSays(i: Int, weekday: Int, step: Int) = CAREFUL * (logit(time[i][weekday][step]) - logit(usual[i]))
        internal fun beforeSays(i: Int, before: String) = CAREFUL * (logit(afterOdds(i, before)) - logit(usual[i]))
    }

    /** Would [hits] of [times] be a rare thing (less than [rare]) if this weekday were like the others, at [p]? */
    internal fun differs(hits: Int, times: Int, p: Double, rare: Double): Boolean {
        var term = (1 - p).pow(times); var below = 0.0; var above = 0.0
        for (k in 0..times) {
            if (k <= hits) below += term
            if (k >= hits) above += term
            term *= (times - k) / (k + 1.0) * p / (1 - p)
        }
        return minOf(below, above) < rare
    }

    // each day's ten minute steps from which an open lies within the hour
    private inline fun mark(day: Int, minute: Int, set: (Int) -> Unit) {
        val step = minute / 10
        for (s in maxOf(0, step - 5)..step) set(day * STEPS + s)
    }

    private fun model(opens: Map<String, List<Long>>, now: Long, start: Long, zone: TimeZone): Model? {
        val today = at(now, zone).day
        val first = maxOf(at(start, zone).day, today - HISTORY_DAYS)
        val days = (today - first).toInt()
        if (days < 1) return null
        val seen = opens.mapValues { e -> e.value.map { it to at(it, zone) }.filter { it.second.day in first until today } }.filterValues { it.isNotEmpty() }
        val live = BooleanArray(days * STEPS)
        for (l in seen.values) for ((_, w) in l) mark((w.day - first).toInt(), w.minute) { live[it] = true }
        val weight = DoubleArray(days) { 0.5.pow((days - it) / HALF_LIFE_DAYS) }
        val weekday = IntArray(days) { (first + it + 3).mod(7) }
        val all = DoubleArray(STEPS); val on = Array(7) { DoubleArray(STEPS) }; val times = Array(7) { IntArray(STEPS) }
        for (d in 0 until days) for (s in 0 until STEPS) if (live[d * STEPS + s]) {
            all[s] += weight[d]; on[weekday[d]][s] += weight[d]; times[weekday[d]][s]++
        }
        val anyTimes = IntArray(STEPS) { s -> (0..6).sumOf { times[it][s] } }
        val apps = seen.filterValues { it.size >= MIN_OPENS }.keys.toList()
        val usual = DoubleArray(apps.size)
        val soon = BooleanArray(days * STEPS)
        val time = Array(apps.size) { i ->
            soon.fill(false)
            for ((_, w) in seen.getValue(apps[i])) mark((w.day - first).toInt(), w.minute) { soon[it] = true }
            val n = DoubleArray(STEPS); val nOn = Array(7) { DoubleArray(STEPS) }; val hits = Array(7) { IntArray(STEPS) }; val anyHits = IntArray(STEPS)
            for (d in 0 until days) for (s in 0 until STEPS) if (soon[d * STEPS + s]) { n[s] += weight[d]; nOn[weekday[d]][s] += weight[d]; hits[weekday[d]][s]++; anyHits[s]++ }
            // the more an app is opened, the more often some weekday looks special by chance: more proof for those
            val rare = RARE / maxOf(1.0, 2.0 * seen.getValue(apps[i]).size / days)
            usual[i] = n.sum() / all.sum().coerceAtLeast(1e-9)
            Array(7) { wd -> DoubleArray(STEPS) { s ->
                val any = (n[s] + DOUBT_TIME * usual[i]) / (all[s] + DOUBT_TIME)
                val here = times[wd][s]; val others = anyTimes[s] - here
                // like the other days, or not enough of them to tell: the days speak together
                if (here < WEEKDAY_SEEN || others < 1 || !differs(hits[wd][s], here, (anyHits[s] - hits[wd][s] + 0.5) / (others + 1.0), rare)) any
                else (nOn[wd][s] + DOUBT_WEEKDAY * any) / (on[wd][s] + DOUBT_WEEKDAY)
            } }
        }
        // what came within twenty minutes of what
        val line = seen.flatMap { (p, l) -> l.map { Triple(it.first, p, (it.second.day - first).toInt()) } }.sortedBy { it.first }
        val count = HashMap<String, Double>(); val came = HashMap<String, HashMap<String, Double>>()
        for ((k, a) in line.withIndex()) {
            val w = weight[a.third]
            val next = HashSet<String>()
            var j = k + 1
            while (j < line.size && line[j].first - a.first <= FOLLOW_MS) next += line[j++].second
            fun note(before: String, what: Set<String>) {
                count[before] = (count[before] ?: 0.0) + w
                val m = came.getOrPut(before) { HashMap() }
                for (p in what) m[p] = (m[p] ?: 0.0) + w
            }
            note(a.second, next)
            if (k > 0 && a.first - line[k - 1].first >= BREAK_MS) note(FIRST, next + a.second)
        }
        return Model(apps, usual, time, count, came)
    }

    /** Everything the record supports. [start] is when the record began: days before it say nothing either way. */
    @JvmStatic
    @JvmOverloads
    fun learn(opens: Map<String, List<Long>>, now: Long, start: Long, zone: TimeZone = TimeZone.getDefault()): Learned {
        val m = model(opens, now, start, zone) ?: return Learned(emptyList(), emptyList())
        val today = at(now, zone).day
        val first = maxOf(at(start, zone).day, today - HISTORY_DAYS)
        val enough = today - at(start, zone).day >= MIN_RECORD_DAYS
        val seen = opens.mapValues { e -> e.value.map { at(it, zone) }.filter { it.day in first until today } }
        val live = seen.values.flatten().map { it.day }.toSet()
        val slots = ArrayList<Slot>(); val watching = ArrayList<Slot>(); val follows = ArrayList<Follow>(); val firsts = ArrayList<Follow>()
        for ((i, pkg) in m.apps.withIndex()) {
            val mine = seen.getValue(pkg)
            val sure = inWords(pkg, m, i, mine, live, MIN_ODDS, MIN_LIFT)
            val (proved, notYet) = sure.partition { enough && it.hits >= if (Integer.bitCount(it.days) == 1) WEEKDAY_SEEN else 5 }
            slots += proved
            if (proved.isEmpty()) watching += (notYet + if (notYet.isEmpty()) inWords(pkg, m, i, mine, live, 0.35, 0.15) else emptyList()).take(2)
        }
        if (enough) {
            val line = opens.flatMap { (p, ts) -> ts.filter { at(it, zone).day in first until today }.map { it to p } }.sortedBy { it.first }
            val raw = HashMap<String, Int>(); val hits = HashMap<Pair<String, String>, Int>()
            for ((k, a) in line.withIndex()) {
                val next = HashSet<String>(); var j = k + 1
                while (j < line.size && line[j].first - a.first <= FOLLOW_MS) next += line[j++].second
                raw[a.second] = (raw[a.second] ?: 0) + 1; for (p in next) hits[a.second to p] = (hits[a.second to p] ?: 0) + 1
                if (k > 0 && a.first - line[k - 1].first >= BREAK_MS) { raw[FIRST] = (raw[FIRST] ?: 0) + 1; for (p in next + a.second) hits[FIRST to p] = (hits[FIRST to p] ?: 0) + 1 }
            }
            for ((pair, n) in hits) {
                val (before, pkg) = pair
                val i = m.apps.indexOf(pkg)
                if (i < 0 || n < 5 || before == pkg) continue
                val odds = chance(logit(m.usual[i]) + m.beforeSays(i, before))
                if (odds < MIN_ODDS || odds - m.usual[i] < MIN_LIFT) continue
                (if (before == FIRST) firsts else follows) += Follow(pkg, before, n, raw.getValue(before), odds)
            }
        }
        return Learned(slots.sortedBy { from4am(it.centre) }, follows.sortedByDescending { it.odds }, firsts.sortedByDescending { it.odds },
            watching.sortedByDescending { it.odds }.take(MAX_WATCHED), if (enough) m else null)
    }

    const val MAX_WATCHED = 4

    // the stretches of the week in which the time alone makes the app likely, put together over the weekdays that share them
    private fun inWords(pkg: String, m: Model, i: Int, mine: List<When>, live: Set<Long>, minOdds: Double, minLift: Double): List<Slot> {
        class Stretch(var lo: Int, var hi: Int, var days: Int, var odds: Double)
        val out = ArrayList<Stretch>()
        for (wd in 0..6) {
            var s = 0
            while (s < STEPS) {
                fun odds(k: Int) = chance(logit(m.usual[i]) + m.timeSays(i, wd, k))
                fun fits(k: Int) = k < STEPS && odds(k).let { it >= minOdds && it - m.usual[i] >= minLift }
                if (!fits(s)) { s++; continue }
                var e = s; var best = odds(s)
                while (fits(e + 1) || fits(e + 2)) { e++; best = maxOf(best, odds(e)) }
                val lo = s * 10; val hi = e * 10 + 60
                val same = out.firstOrNull { it.days shr wd and 1 == 0 && abs((it.lo + it.hi) / 2 - (lo + hi) / 2) <= 60 }
                if (same != null) { same.lo = minOf(same.lo, lo); same.hi = maxOf(same.hi, hi); same.days = same.days or (1 shl wd); same.odds = maxOf(same.odds, best) }
                else out += Stretch(lo, hi, 1 shl wd, best)
                s = e + 1
            }
        }
        return out.mapNotNull { r ->
            val on = mine.filter { r.days shr it.weekday and 1 == 1 && it.minute in r.lo until r.hi }.groupBy { it.day }.map { d -> d.value.minOf { it.minute } }.sorted()
            if (on.size < 3) return@mapNotNull null
            val cut = on.size / 10
            Slot(pkg, clock(on[on.size / 2]), (r.hi - r.lo) / 2, r.days, on.size, live.count { r.days shr (it + 3).mod(7) and 1 == 1 }, r.odds, clock(on[cut]), clock(on[on.size - 1 - cut]))
        }
    }

    private fun run(from: Int, length: Int): Int = (0 until length).fold(0) { set, i -> set or (1 shl (from + i) % 7) }

    /** The set as one unbroken stretch of the week (first day, length), 0 = Monday, or null when it has gaps. */
    @JvmStatic
    fun stretch(days: Int): Pair<Int, Int>? {
        val n = Integer.bitCount(days)
        if (n == 0 || n == 7) return null
        return (0..6).firstOrNull { run(it, n) == days }?.let { it to n }
    }

    // ---- choosing for now

    // the record is in order of time: from the end, the answer is there at once
    private fun lastOpen(times: List<Long>?, now: Long): Long? = times?.lastOrNull { it <= now }

    /**
     * The apps that fit this moment, best first: likely within the hour, clearly likelier than usual, not used in the last hour,
     * and trusted. What you taught comes first while its hours last.
     */
    @JvmStatic
    @JvmOverloads
    fun rank(learned: Learned, opens: Map<String, List<Long>>, now: Long, zone: TimeZone = TimeZone.getDefault(),
             /** Asked for each habit: has it had its ring just now? */ may: (Pick) -> Boolean = { true }): List<Pick> {
        val w = at(now, zone)
        val out = HashMap<String, Pick>()
        for (s in learned.slots) if (s.told && s.days shr w.weekday and 1 == 1) {
            val a = from4am(s.from); val b = from4am(s.to)
            val late = w.minute in b + 1..b + MISSED_MIN
            if (w.minute !in a - 10..b && !late) continue
            val began = now - (w.minute - (a - if (late) 120 else 30)) * 60_000L // done a good while early is done
            if ((lastOpen(opens[s.pkg], now) ?: 0L) >= began) continue
            val p = Pick(s.pkg, if (late) 0.85 else 0.9, if (late) Why.MISSED else Why.TIME, "${s.pkg}@${s.centre}")
            if (may(p)) out[s.pkg] = p
        }
        val m = learned.model
        if (m != null) {
            val last = opens.entries.mapNotNull { e -> lastOpen(e.value, now)?.let { e.key to it } }.maxByOrNull { it.second }
            val before = when { last == null || now - last.second >= BREAK_MS -> FIRST; now - last.second <= JUST_MS -> last.first; else -> null }
            for ((i, pkg) in m.apps.withIndex()) {
                if (pkg in out || (lastOpen(opens[pkg], now) ?: 0L) >= now - HOUR_MS) continue
                val usual = m.usual[i]
                val skips = learned.skips.filter { it.pkg == pkg }
                val time = if (skips.any { it.coversNow(w.weekday, clock(w.minute)) }) 0.0 else m.timeSays(i, w.weekday, w.minute / 10)
                val why = if (before == FIRST) Why.FIRST else Why.AFTER
                val prior = if (before == null || before == pkg || skips.any { it.why == why }) 0.0 else m.beforeSays(i, before)
                val odds = chance(logit(usual) + time + prior)
                if (odds < MIN_ODDS || odds - usual < MIN_LIFT || !trusted(learned.trust[pkg], odds, usual)) continue
                val pick = if (time >= prior) Pick(pkg, odds - usual, Why.TIME, "$pkg@${learned.slots.firstOrNull { it.pkg == pkg && it.days shr w.weekday and 1 == 1 &&
                        abs(from4am(it.centre) - w.minute) <= it.spread + 60 }?.centre ?: clock(w.minute / 60 * 60 + 30)}", odds, usual)
                    else Pick(pkg, odds - usual, why, "$pkg@$why", odds, usual)
                if (may(pick)) out[pkg] = pick
            }
        }
        return out.values.sortedByDescending { it.score }
    }

    // what it says now, tempered by how its guesses for this app did. A few misses are normal: it is right more often than not,
    // not always
    private fun trusted(record: Pair<Int, Int>?, odds: Double, usual: Double): Boolean {
        val (right, of) = record ?: (0 to 0)
        val real = (right + DOUBT_SELF * odds) / (of + DOUBT_SELF)
        return real >= MIN_ODDS - 0.05 && real - usual >= MIN_LIFT - 0.05
    }

    /** With the record of its own guesses: habits of an app they did not come true for go back to being watched. */
    @JvmStatic
    fun judged(learned: Learned, trust: Map<String, Pair<Int, Int>>): Learned {
        val m = learned.model ?: return learned
        fun good(pkg: String, odds: Double) = trusted(trust[pkg], odds, m.usual[m.apps.indexOf(pkg)])
        val (sure, not) = learned.slots.partition { good(it.pkg, it.odds) }
        return learned.with(sure, learned.follows.filter { good(it.pkg, it.odds) }, learned.firsts.filter { good(it.pkg, it.odds) },
            learned.watching + not.map { it.copy(doubted = true) }.take(MAX_WATCHED), trust = trust)
    }

    /** A habit you confirmed or taught yourself: no proof needed. Minutes after midnight. */
    @JvmStatic
    fun told(pkg: String, days: Int, from: Int, to: Int): Slot {
        val a = from4am(from); val b = from4am(to).coerceAtLeast(a)
        return Slot(pkg, clock((a + b) / 2), ((b - a) / 2).coerceAtLeast(10), days, 0, 0, 0.9, clock(a), clock(b), true)
    }

    /** What you told it goes first: a learned habit of the same app around the same time is the same one. */
    @JvmStatic
    fun withTold(learned: Learned, told: List<Slot>): Learned {
        if (told.isEmpty()) return learned
        fun near(a: Slot, b: Slot) = a.pkg == b.pkg && abs(from4am(a.centre) - from4am(b.centre)) <= maxOf(60, a.spread + 30)
        // the days you did not speak of stay learned: Monday taught, Tuesday to Friday still known
        fun rest(all: List<Slot>) = all.mapNotNull { s ->
            val days = told.filter { near(it, s) }.fold(s.days) { left, t -> left and t.days.inv() }
            if (days == 0) null else if (days == s.days) s else s.copy(days = days)
        }
        return learned.with(slots = (told + rest(learned.slots)).sortedBy { from4am(it.centre) }, watching = rest(learned.watching))
    }

    /** One habit you do not want shown: the app stays in, this time (or this kind) of it does not. */
    data class Skip(val pkg: String, val why: Why, val days: Int = 0, val centre: Int = 0, val from: Int = centre, val to: Int = centre) {
        private val begins get() = minOf(from4am(from), from4am(centre) - 60)
        private val ends get() = maxOf(from4am(to), from4am(centre) + 60)

        /** The days of [s] this takes away. */
        internal fun daysOf(s: Slot) = if (why == Why.TIME && pkg == s.pkg && !s.told && from4am(s.centre) in begins - 30..ends + 30) days and s.days else 0
        internal fun coversNow(weekday: Int, clock: Int) = why == Why.TIME && days shr weekday and 1 == 1 && from4am(clock) in begins - 70..ends + 10
    }

    @JvmStatic
    fun without(learned: Learned, skips: List<Skip>): Learned {
        if (skips.isEmpty()) return learned
        // only the days that were skipped: Monday off, Tuesday stays
        fun times(all: List<Slot>) = all.mapNotNull { s ->
            val days = skips.fold(s.days) { left, k -> left and k.daysOf(s).inv() }
            if (days == 0) null else if (days == s.days) s else s.copy(days = days)
        }
        fun kind(all: List<Follow>, why: Why) = all.filter { f -> skips.none { it.why == why && it.pkg == f.pkg } }
        return learned.with(times(learned.slots), kind(learned.follows, Why.AFTER), kind(learned.firsts, Why.FIRST), times(learned.watching), skips)
    }

    /** The habit behind a [Pick.key], whatever its middle moved to since: the app, and its time of day if it has one. */
    @JvmStatic
    fun sameHabit(a: String, b: String): Boolean {
        if (a == b) return true
        if (a.substringBefore('@') != b.substringBefore('@')) return false
        val x = a.substringAfter('@').toIntOrNull(); val y = b.substringAfter('@').toIntOrNull()
        return x != null && y != null && abs(from4am(x) - from4am(y)) <= 60
    }

    /**
     * When rings came up. There is no number a day: your days decide. Not opened yet and still likely, a ring may come back
     * when home does, but not at every glance: after [RING_AGAIN_MS].
     */
    class Rings {
        class Ring(val key: String, val at: Long)
        val all = ArrayList<Ring>()

        fun mayShow(p: Pick, now: Long): Boolean = all.none { it.key.substringBefore('@') == p.pkg && now - it.at in 0 until RING_AGAIN_MS }
        fun note(p: Pick, now: Long) { all += Ring(p.key, now) }
        fun forgetBefore(t: Long) { all.removeAll { it.at < t } }
    }

    const val RING_AGAIN_MS = 30 * 60_000L
    /** How long after its time a habit you confirmed still asks, when it has not happened yet. */
    const val MISSED_MIN = 120

    // ---- learning from itself

    /** How suggestions did on one app: [right] of its [glows] rings were followed by you opening it within the hour. */
    data class Tested(val pkg: String, val glows: Int, val right: Int)

    /**
     * Past days, played again: on each only the days before it are known. Every time you opened something you had just been on
     * home, so that is when a ring would have been seen. The guesses of the first weeks are only held against what happened;
     * from [days] days ago on, those that had earned trust by then count as rings.
     */
    private fun play(opens: Map<String, List<Long>>, now: Long, start: Long, days: Int, allowed: (String) -> Boolean, zone: TimeZone, skips: List<Skip>,
                     onRing: (Pick, Long) -> Unit): Pair<List<Tested>, Map<String, Pair<Int, Int>>> {
        val today = at(now, zone).day
        val first = at(start, zone).day
        val line = opens.flatMap { (p, ts) -> ts.map { it to p } }.sortedBy { it.first }
        fun cameTrue(p: String, t: Long) = opens.getValue(p).let { l -> l.binarySearch(t).let { i -> l.getOrNull(if (i >= 0) i else -i - 1) } }?.let { it - t <= HOUR_MS } == true
        val guesses = HashMap<String, ArrayList<Pair<Long, Boolean>>>() // app -> day, came true
        fun record(pkg: String, day: Long) = guesses[pkg]?.filter { day - it.first in 1..TRUST_DAYS }?.let { g -> g.count { it.second } to g.size }
        val rings = HashMap<String, IntArray>()
        val silent = Rings(); val shown = Rings()
        for ((day, moments) in line.groupBy { at(it.first, zone).day }.toSortedMap()) {
            if (day >= today || day < today - days - TRUST_DAYS || day - first < MIN_RECORD_DAYS) continue
            val dawn = moments.first().first
            val before = opens.mapValues { e -> e.value.filter { it < dawn } }.filterValues { it.isNotEmpty() }
            val m = model(before, dawn, start, zone) ?: continue
            val learned = Learned(emptyList(), emptyList(), model = m, skips = skips)
            val known = before.mapValues { it.value.toMutableList() }.toMutableMap()
            for ((t, opened) in moments) {
                for (p in rank(learned, known, t - 1000L, zone).filter { allowed(it.pkg) }) {
                    val true_ = cameTrue(p.pkg, t)
                    if (day >= today - days && trusted(record(p.pkg, day), p.odds, p.usual) && shown.mayShow(p, t)) {
                        shown.note(p, t)
                        rings.getOrPut(p.pkg) { IntArray(2) }.let { it[0]++; if (true_) it[1]++ }
                        onRing(p, t)
                    }
                    if (silent.mayShow(p, t)) { silent.note(p, t); guesses.getOrPut(p.pkg) { ArrayList() } += day to true_ }
                    if (shown.all.lastOrNull()?.at == t) break // one app at a time
                }
                known.getOrPut(opened) { mutableListOf() } += t
            }
        }
        return rings.map { Tested(it.key, it.value[0], it.value[1]) }.sortedByDescending { it.glows } to
            guesses.keys.mapNotNull { p -> record(p, today)?.takeIf { it.second > 0 }?.let { p to it } }.toMap()
    }

    /** The rings of the last [days] days, had they been today's: how often right. */
    @JvmStatic
    @JvmOverloads
    fun replay(opens: Map<String, List<Long>>, now: Long, start: Long, days: Int, allowed: (String) -> Boolean, zone: TimeZone = TimeZone.getDefault(),
               skips: List<Skip> = emptyList(), onRing: (Pick, Long) -> Unit = { _, _ -> }): List<Tested> = play(opens, now, start, days, allowed, zone, skips, onRing).first

    /** For each app, how many of the last weeks' guesses came true. */
    @JvmStatic
    @JvmOverloads
    fun trust(opens: Map<String, List<Long>>, now: Long, start: Long, zone: TimeZone = TimeZone.getDefault(), skips: List<Skip> = emptyList()): Map<String, Pair<Int, Int>> =
        play(opens, now, start, 0, { true }, zone, skips) { _, _ -> }.second

    // ---- headphones and the charger: the app you open right after connecting one

    const val PLUG_FOLLOW_MS = 3 * 60_000L

    /**
     * The app opened within [window] of at least half of the past times ([plugs]) something happened, 5 or more, and far more
     * than it is opened anyway. So a new kind of moment proves itself on you before it ever rings.
     */
    @JvmStatic
    @JvmOverloads
    fun followers(opens: Map<String, List<Long>>, plugs: List<Long>, now: Long, window: Long = PLUG_FOLLOW_MS): List<Pair<String, Double>> {
        val past = plugs.filter { it < now - window }
        if (past.size < 5) return emptyList()
        return opens.mapNotNull { (pkg, times) ->
            val hits = past.count { p -> times.any { it - p in 0..window } }
            // just as long a while, ending ten minutes to an hour earlier: what happens there without it
            val without = listOf(10, 20, 30, 60).sumOf { m -> past.count { p -> times.any { it - (p - window - m * 60_000L) in 0..window } } } / 4.0
            val share = hits.toDouble() / past.size
            if (hits >= 5 && share >= 0.5 && share - without / past.size >= 0.4) pkg to share else null
        }.sortedByDescending { it.second }
    }

    // ---- one thing inside an app (a chat), when the app tells Android which one was opened

    /**
     * The item of [items] (its id -> when it was opened) that is used around this time on most of the days the app itself is:
     * 4 days or more of the last four weeks, and 6 in 10 of them. Null when there is no such thing.
     */
    @JvmStatic
    @JvmOverloads
    fun usualItem(opens: List<Long>, items: Map<String, List<Long>>, now: Long, zone: TimeZone = TimeZone.getDefault()): String? {
        val m = at(now, zone).minute
        fun days(l: List<Long>) = l.filter { now - it in 60_000L..28 * DAY_MS }.map { at(it, zone) }.filter { abs(it.minute - m) <= 60 }.map { it.day }.toSet()
        val days = days(opens)
        return items.mapValues { (_, l) -> days(l).count { it in days } }.filterValues { it >= 4 && it >= 0.6 * days.size }.maxByOrNull { it.value }?.key
    }

    // ---- cool-down: an app opened again and again in the last hour

    const val COOL_OPENS = 8
    const val COOL_WINDOW_MS = 60 * 60_000L

    /** Apps opened at least [COOL_OPENS] times in the last hour: they fade for a while (Settings › Home › Cool-down). */
    @JvmStatic
    fun cooling(opens: Map<String, List<Long>>, now: Long): Set<String> =
        opens.filter { e -> e.value.count { now - it in 0..COOL_WINDOW_MS } >= COOL_OPENS }.keys
}
