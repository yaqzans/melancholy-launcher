package nickrout.lenslauncher.util

import java.util.TimeZone
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow

/**
 * The hints: what usually comes next, for people who do not live by the clock (nobody does). Pure, so it is tested.
 *
 * [Habits] looks for clockwork: an app more likely than not within the hour. Most lives never give that. Here five kinds of clue
 * each look for their own thing, and what just happened says far more than the time of day:
 *  - [Kind.AFTER]: B usually follows A within half an hour.
 *  - [Kind.FIRST]: among the first things after a long break.
 *  - [Kind.BACK]: opened three times in two hours, then left for a while: you are in the middle of something.
 *  - [Kind.HOURS]: these are the app's own hours of the day, or the same weekday every time.
 *  - [Kind.DAYS]: only on some days of the week, any of them: Sundays, or Sunday and Wednesday. In three weeks chance alone makes
 *    plenty of those (they came true no more often than luck), so an app first has to show that it keeps to them.
 *  - [Kind.PHASE]: opened in these hours on the last days. Phases end without a word, so an app first has to show that its
 *    phases last.
 *
 * A clue says how likely the app is; its record then says how far to believe it: how often this kind of clue came true on this
 * person, and for this app. What is left has to be well above the app's own luck. An app in use all day says nothing either way
 * and never gets a hint. Wrong is allowed, a hint opens nothing: about every second one is.
 *
 * The numbers were chosen on half of a group of real people and checked on the other half (docs/DECISIONS.md, 2026-12-31).
 */
object Clues {

    enum class Kind(/** Right means opened within this time. */ val hours: Double, /** How often it comes true on people. */ val usual: Double, val why: Habits.Why) {
        AFTER(0.5, 0.33, Habits.Why.AFTER), FIRST(0.75, 0.42, Habits.Why.FIRST), BACK(1.0, 0.40, Habits.Why.BACK),
        HOURS(3.0, 0.28, Habits.Why.TIME), PHASE(3.0, 0.30, Habits.Why.PHASE), DAYS(3.0, 0.30, Habits.Why.DAYS),
        /** Something new came in, and this app is usually opened soon when it does. */ NOTICE(0.5, 0.40, Habits.Why.NOTICE),
        /** Something else happened: you got somewhere, a call ended, headphones or the charger, an event. */ MOMENT(0.5, 0.40, Habits.Why.PLACE)
    }

    /** [odds] by the clue alone, [luck] = the same app at any moment. [after] for [Kind.AFTER]: the app before. */
    class Clue(val pkg: String, val kind: Kind, val odds: Double, val luck: Double, val after: String = "", val why: Habits.Why = kind.why)

    /** What only the phone knows, right now: clues from outside the record of opens, and how long the last stay in an app was. */
    class Live(val clues: List<Clue> = emptyList(), val stays: Map<String, Long> = emptyMap())

    /** How the guesses of each kind did, in all and by app: came true, of how many. */
    class Record(val kinds: Map<Kind, Pair<Int, Int>> = emptyMap(), val apps: Map<Pair<Kind, String>, Pair<Int, Int>> = emptyMap())

    const val MIN_DAYS = 7             // a week, then it may speak
    const val BUSY_OPENS = 5.0         // an app opened this often a day, on most days, is in use all day
    private const val AFTER_ODDS = 0.4
    private const val FIRST_ODDS = 0.28
    private const val BACK_OPENS = 3
    private const val BACK_ODDS = 0.42
    // a glance says less than a real stay: 32 and 41% came back after less than 15 seconds, 52 to 58% after a minute or more
    private fun backOdds(stay: Long?) = when { stay == null -> BACK_ODDS; stay < 15_000L -> 0.35; stay < 60_000L -> BACK_ODDS; else -> 0.5 }
    private const val FLOOR = 0.27; private const val LIFT = 2.0
    private const val FLOOR_FIRST = 0.2; private const val LIFT_FIRST = 1.6 // the first hint of a day needs a little less
    private const val DOUBT_KIND = 6; private const val DOUBT_APP = 3
    private const val WAKING_HOURS = 14.0

    private const val MINUTE = 60_000L
    private const val HOUR = 3_600_000L
    private const val DAY = 86_400_000L
    private const val SOON = HOUR / 2

    private fun day(t: Long, zone: TimeZone) = (t + zone.getOffset(t) - 4 * HOUR).floorDiv(DAY)
    private fun weekday(day: Long) = (day + 3).mod(7) // 0 = Monday
    // the chance of [hits] or more in [of], each at [p]
    private fun atLeast(hits: Int, of: Int, p: Double): Double {
        var term = (1 - p).pow(of); var sum = 0.0
        for (k in 0..of) { if (k >= hits) sum += term; term *= (of - k) / (k + 1.0) * p / (1 - p) }
        return sum
    }
    private fun hour(t: Long, zone: TimeZone) = (t + zone.getOffset(t) - 4 * HOUR).mod(DAY) / HOUR.toDouble() // counted from 4 am

    internal class Use {
        var opens = 0
        val days = ArrayList<Int>()          // on which of the days (their place in [Past.days])
        val hours = ArrayList<DoubleArray>() // and when on each of them
    }

    /** What the days before [today] say. They are added one by one, in order. */
    class Past internal constructor() {
        internal var today = 0L
        internal val days = ArrayList<Long>()
        private val uses = HashMap<String, Use>()
        private val seen = HashMap<String, Int>()
        private val came = HashMap<String, HashMap<String, IntArray>>() // app before -> app after -> times, days, the last of those days
        private var last: String? = null; private var lastAt = 0L

        /** One day, in order of time. */
        internal fun add(line: List<Pair<Long, String>>, day: Long, zone: TimeZone) {
            if (line.isEmpty()) return
            val d = days.size
            days += day
            for ((p, l) in line.groupBy({ it.second }, { it.first })) uses.getOrPut(p) { Use() }.let { u -> u.opens += l.size; u.days += d; u.hours += DoubleArray(l.size) { hour(l[it], zone) } }
            for ((i, a) in line.withIndex()) {
                val next = HashSet<String>(); var j = i + 1
                while (j < line.size && line[j].first - a.first <= SOON) next += line[j++].second
                fun note(key: String, what: Set<String>) {
                    seen[key] = (seen[key] ?: 0) + 1
                    val m = came.getOrPut(key) { HashMap() }
                    for (p in what) m.getOrPut(p) { intArrayOf(0, 0, -1) }.let { it[0]++; if (it[2] != d) { it[1]++; it[2] = d } }
                }
                if (last != a.second || a.first - lastAt > SOON) note(a.second, next - a.second)
                if (last != null && a.first - lastAt >= 4 * HOUR) note(FIRST, next + a.second)
                last = a.second; lastAt = a.first
            }
        }

        private fun perHour(u: Use) = u.opens / days.size.toDouble() / WAKING_HOURS
        private fun known(u: Use) = u.opens >= 3 && u.days.size >= 2
        private fun busy(u: Use) = u.opens >= BUSY_OPENS * u.days.size && u.days.size >= 0.6 * days.size || perHour(u) >= 0.43
        internal fun luck(pkg: String, hours: Double) = 1 - exp(-(uses[pkg]?.let { perHour(it) } ?: 0.0) * hours)

        /** In use all day: such an app has no routine to speak of. */
        fun busy(pkg: String) = uses[pkg]?.let { busy(it) } == true

        // seen after [before] on two days at least: one long evening of going back and forth is no habit
        private fun next(before: String, pkg: String, hours: Double): Double? = came[before]?.get(pkg)?.takeIf { it[0] >= 3 && it[1] >= 2 }?.let { (it[0] + 2 * luck(pkg, hours)) / (seen.getValue(before) + 2) }

        /** Every clue that speaks up at [t], about apps not touched in the last hour (or, for [Kind.BACK], left for a while). */
        internal fun at(t: Long, opens: Map<String, List<Long>>, zone: TimeZone): List<Clue> {
            var last: String? = null; var lastAt = 0L
            val recent = HashMap<String, Int>() // how many of its opens lie before t
            for ((p, l) in opens) {
                val n = before(l, t); recent[p] = n
                if (n > 0 && l[n - 1] > lastAt) { last = p; lastAt = l[n - 1] }
            }
            val fresh = last == null || t - lastAt >= 4 * HOUR
            val h = hour(t, zone); val same = days.count { (today - it).mod(7) == 0 }; val all = days.indices.sumOf { weight(it) }
            val out = ArrayList<Clue>()
            for ((p, u) in uses) if (known(u) && !busy(u)) {
                val l = opens[p].orEmpty(); val n = recent[p] ?: 0
                val since = if (n == 0) Long.MAX_VALUE else t - l[n - 1]
                if (since < HOUR) {
                    if (p != last && since >= 12 * MINUTE && n >= BACK_OPENS && t - l[n - BACK_OPENS] <= 2 * HOUR) out += Clue(p, Kind.BACK, BACK_ODDS, luck(p, 1.0))
                    continue
                }
                if (!fresh && t - lastAt < 10 * MINUTE) next(last!!, p, 0.5)?.takeIf { it >= AFTER_ODDS }?.let { out += Clue(p, Kind.AFTER, it, luck(p, 0.5), last) }
                if (fresh) next(FIRST, p, 0.75)?.takeIf { it >= FIRST_ODDS }?.let { out += Clue(p, Kind.FIRST, it, luck(p, 0.75)) }
                if (since < 1.5 * HOUR && n > 0 && day(l[n - 1], zone) == today) continue // its hours came and it was there
                hours(p, u, h, same, all)?.let { out += it }
                onDays[p]?.let { d -> if (d.days shr weekday(today) and 1 == 1 && h >= d.centre - 2 && h <= d.centre + 1.5) out += Clue(p, Kind.DAYS, (d.hits + 2 * luck(p, 3.0)) / (d.chances + 2), luck(p, 3.0)) }
            }
            return out
        }

        /** An app that keeps to some days of the week ([days], bit 0 = Monday): around [centre] and [from] to [to], in hours after 4 am. */
        internal class OnDays(val days: Int, val centre: Double, val from: Double, val to: Double, val hits: Int, val chances: Int, val rare: Double)

        private var known: Pair<Int, Map<String, OnDays>>? = null
        internal val onDays: Map<String, OnDays> get() = known?.takeIf { it.first == days.size }?.second ?: findDays().also { known = days.size to it }

        // any days at all, found from the days themselves: each of them two times or more and on most of its turns, hardly ever on the others
        private fun findDays(): Map<String, OnDays> {
            val turns = IntArray(7); for (d in days) turns[weekday(d)]++
            val out = HashMap<String, OnDays>()
            for ((p, u) in uses) if (known(u) && !busy(u) && u.days.size >= 3) {
                var best: OnDays? = null
                for (c in 1..22) {
                    val came = IntArray(7); val at = ArrayList<Double>()
                    for (k in u.days.indices) u.hours[k].firstOrNull { it >= c - 1.5 && it < c + 1.5 }?.let { came[weekday(days[u.days[k]])]++; at += it }
                    if (at.size < 3) continue
                    val set = (0..6).filter { came[it] >= 2 && came[it] >= 0.6 * turns[it] }
                    val hits = set.sumOf { came[it] }; val of = set.sumOf { turns[it] }; val others = days.size - of
                    if (set.size !in 1..5 || hits < 3 || others < 3 || (at.size - hits) / others.toDouble() > 0.35 * hits / of) continue
                    val rare = atLeast(hits, of, at.size / days.size.toDouble())
                    if (rare > 0.05 || best != null && best.rare <= rare) continue
                    val mask = set.fold(0) { m, w -> m or (1 shl w) }
                    val mine = u.days.indices.filter { mask shr weekday(days[u.days[it]]) and 1 == 1 }.mapNotNull { k -> u.hours[k].firstOrNull { it >= c - 1.5 && it < c + 1.5 } }.sorted()
                    best = OnDays(mask, mine[mine.size / 2], mine.first(), mine.last(), hits, of, rare)
                }
                best?.let { out[p] = it }
            }
            return out
        }

        // from half an hour ago to three hours ahead: on which days was it opened then? [same] = how many of the days were this day
        // of the week, [all] = the weight of all days. Asked for every app at every look at home, so it only counts
        private fun hours(p: String, u: Use, h: Double, same: Int, all: Double): List<Clue>? {
            val n = days.size
            var hits = 0; var within = 0; var lately = 0; var week = 0; var sameHits = 0; var with = 0.0
            for (k in u.days.indices) {
                var c = 0
                for (x in u.hours[k]) if (x >= h - 0.5 && x <= h + 3) c++
                if (c == 0) continue
                val i = u.days[k]
                hits++; within += c; with += weight(n - 1 - i)
                if (i >= n - 3) lately++
                if (i >= n - 7) week++
                if ((today - days[i]).mod(7) == 0) sameHits++
            }
            if (hits < 2 || hits >= 3 && same >= 2 && sameHits == 0) return null // known, but never on this day of the week
            val luck = luck(p, 3.0)
            val own = within / u.opens.toDouble() // how much of its use lies in these hours
            val out = ArrayList<Clue>(2)
            if (lately >= 2 && own >= 0.5) out += Clue(p, Kind.PHASE, 0.25 + 0.1 * (lately - 1), luck)
            if (hits >= 3) {
                val odds = (with + 3 * luck) / (all + 3) // the last days count most, against jumping to conclusions a little luck
                val weekly = same >= 2 && sameHits == same && own >= 0.3
                if ((own >= 0.6 && lately >= 1 || week >= 5 || weekly) && odds >= 1.5 * luck)
                    out += Clue(p, Kind.HOURS, if (sameHits == same && same >= 2) maxOf(odds, 0.75 * (same + 1) / (same + 2)) else odds, luck)
            }
            return out
        }

        /** What is known of each kind, best first, for Your routine: (app, app before or "", times it came, of). */
        internal fun sequences(): List<Habits.Follow> = came.flatMap { (a, m) -> m.mapNotNull { (p, n) ->
            val u = uses[p]
            if (u == null || !known(u) || busy(u) || a == p) null
            else next(a, p, if (a == FIRST) 0.75 else 0.5)?.let { Habits.Follow(p, a, n[0], seen.getValue(a), it) }
        } }.sortedByDescending { it.odds }
    }

    private const val FIRST = Habits.FIRST
    private val WEIGHT = DoubleArray(100) { 0.5.pow(it / 5.0) }
    private fun weight(daysBack: Int) = if (daysBack < WEIGHT.size) WEIGHT[daysBack] else 0.0

    private fun before(l: List<Long>, t: Long): Int { val i = l.binarySearch(t); return if (i >= 0) i else -i - 1 }

    /** Learn from the days before the one [now] lies in. */
    fun past(opens: Map<String, List<Long>>, now: Long, zone: TimeZone): Past {
        val today = day(now, zone)
        val past = Past()
        for ((d, l) in opens.flatMap { (p, l) -> l.map { it to p } }.sortedBy { it.first }.groupBy { day(it.first, zone) }) if (d < today) past.add(l, d, zone)
        past.today = today
        return past
    }

    /** What is left of a clue once its record is asked; 0 when it has nothing to show for itself. */
    internal fun believed(c: Clue, r: Record): Double {
        val (kr, kn) = r.kinds[c.kind] ?: (0 to 0); val (ar, an) = r.apps[c.kind to c.pkg] ?: (0 to 0)
        if ((c.kind == Kind.PHASE || c.kind == Kind.DAYS) && (ar < 2 || ar < 0.4 * an)) return 0.0
        val kind = (kr + DOUBT_KIND * c.kind.usual) / (kn + DOUBT_KIND)
        return (ar + DOUBT_APP * c.odds * min(1.25, kind / c.kind.usual)) / (an + DOUBT_APP)
    }

    /** The clues worth a ring, best first: likely enough, and well above luck. [first] = no hint yet today. */
    fun hints(past: Past, record: Record, opens: Map<String, List<Long>>, t: Long, first: Boolean, zone: TimeZone, live: Live = Live()): List<Pair<Clue, Double>> {
        if (past.days.size < MIN_DAYS) return emptyList()
        return (past.at(t, opens, zone).map { if (it.kind == Kind.BACK) Clue(it.pkg, it.kind, backOdds(live.stays[it.pkg]), it.luck) else it } + live.clues.filter { !past.busy(it.pkg) })
            .map { it to believed(it, record) }
            .filter { (c, p) -> p >= (if (first) FLOOR_FIRST else FLOOR) && p >= (if (first) LIFT_FIRST else LIFT) * maxOf(c.luck, 0.01) }
            .sortedByDescending { (c, p) -> p / maxOf(c.luck, 0.01).pow(0.35) }
            .distinctBy { it.first.pkg }
    }

    private fun clueOf(f: Habits.Follow, past: Past?) = (if (f.after == FIRST) Kind.FIRST else Kind.AFTER).let { Clue(f.pkg, it, f.odds, past?.luck(f.pkg, it.hours) ?: 0.0, f.after) }

    /** Often enough for a ring, and well above the app's own luck. */
    internal fun sure(f: Habits.Follow, past: Past) = f.odds >= (if (f.after == FIRST) FIRST_ODDS else AFTER_ODDS) && f.odds >= LIFT_FIRST * clueOf(f, past).luck
    internal fun stillSure(f: Habits.Follow, r: Record, past: Past?) = clueOf(f, past).let { c -> believed(c, r).let { it >= FLOOR && it >= LIFT_FIRST * c.luck } }

    /** How often [pkg] was opened within [window] of [times], when that is often enough: three times, on two days, 4 in 10. If not, then on this
     *  day of the week: the gym's app at the gym, but only on Mondays. */
    internal fun soonAfter(times: List<Long>, opens: List<Long>, now: Long, window: Long, luck: Double, zone: TimeZone): Double? =
        soon(times, opens, now, window, luck, zone) ?: soon(times.filter { (day(it, zone) - day(now, zone)).mod(7) == 0 }, opens, now, window, luck, zone)

    private fun soon(times: List<Long>, opens: List<Long>, now: Long, window: Long, luck: Double, zone: TimeZone): Double? {
        val past = times.filter { it < now - window }
        val hits = past.filter { t -> before(opens, t).let { it < opens.size && opens[it] - t <= window } }
        if (hits.size < 3 || hits.map { day(it, zone) }.distinct().size < 2) return null
        return ((hits.size + 2 * luck) / (past.size + 2)).takeIf { it >= AFTER_ODDS }
    }

    private val OUTSIDE = setOf(Habits.Why.PLACE, Habits.Why.CALL, Habits.Why.DEVICE, Habits.Why.HEADPHONES, Habits.Why.CHARGING, Habits.Why.EVENT)
    internal fun kindOf(why: Habits.Why): Kind? = if (why in OUTSIDE) Kind.MOMENT else Kind.values().firstOrNull { it.why == why }

    /** How far ahead a hint of this kind looks. */
    fun hours(why: Habits.Why): Double = kindOf(why)?.hours ?: 1.0

    /**
     * What you did with the rings you saw, on top of the record: one taken within minutes speaks for its kind of clue once more, one
     * passed over speaks against it. Opened later says neither. [Kind.NOTICE] and [Kind.MOMENT] carry their record in their odds: every
     * time counts there, with or without a ring, so they are not silenced by one.
     */
    internal fun withAnswers(r: Record, rings: List<Habits.Rings.Ring>, opens: Map<String, List<Long>>, now: Long): Record {
        val kinds = HashMap(r.kinds); val apps = HashMap(r.apps)
        for (g in rings) {
            val why = g.why ?: continue; val kind = kindOf(why) ?: continue
            if (kind == Kind.NOTICE || kind == Kind.MOMENT) continue
            val taken = when (g.answer(opens[g.pkg].orEmpty(), now)) { Habits.Answer.TAKEN -> true; Habits.Answer.PASSED -> false; else -> continue }
            fun add(p: Pair<Int, Int>?) = ((p?.first ?: 0) + if (taken) 1 else 0) to ((p?.second ?: 0) + 1)
            kinds[kind] = add(kinds[kind]); apps[kind to g.pkg] = add(apps[kind to g.pkg])
        }
        return Record(kinds, apps)
    }

    /** Keeps the record: every clue that spoke up, shown or not, held against what happened. Once in an hour and a half for each app. */
    class Judge {
        private val asked = HashMap<Pair<Kind, String>, Long>()
        private val said = ArrayList<Triple<Pair<Kind, String>, Long, Boolean>>() // clue, day, came true
        fun hear(c: Clue, t: Long, day: Long, came: Boolean) {
            val k = c.kind to c.pkg
            if (t - (asked[k] ?: 0L) < 1.5 * HOUR) return
            // one Sunday is one proof, however often you look at home on it
            if (c.kind == Kind.DAYS && said.any { it.first == k && it.second == day }) return
            asked[k] = t; said += Triple(k, day, came)
        }
        /** From the days before [day], the last [Habits.TRUST_DAYS] of them. */
        fun record(day: Long): Record {
            val l = said.filter { day - it.second in 1..Habits.TRUST_DAYS }
            fun <K> sum(by: (Triple<Pair<Kind, String>, Long, Boolean>) -> K) = l.groupBy(by).mapValues { e -> e.value.count { it.third } to e.value.size }
            return Record(sum { it.first.first }, sum { it.first })
        }
    }
}
