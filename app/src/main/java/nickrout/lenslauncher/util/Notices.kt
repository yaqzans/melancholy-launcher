package nickrout.lenslauncher.util

import android.content.Context
import java.util.TimeZone

/**
 * Things worth telling you that the record of your own use shows: an app you open all the time that is on no flick, apps nobody
 * opened for months, a joystick that keeps landing wrong. Shown only on Your routine, two at most, never as a popup; "No thanks"
 * keeps one away for three months. The rules are pure so they can be tested; [gather] fetches the facts.
 */
object Notices {

    enum class Kind { FLICK_ON, FLICK_SWAP, WRONG, OLD, PEAK }

    /** [a] and [b] are the numbers in its words; what they mean depends on [kind]. */
    data class Notice(val kind: Kind, val pkgs: List<String> = emptyList(), val a: Int = 0, val b: Int = 0) {
        val key: String get() = when (kind) { Kind.FLICK_SWAP, Kind.PEAK -> "$kind:${pkgs[0]}"; else -> "$kind" }
    }

    class Facts(val opens: Map<String, List<Long>>, val start: Long, val now: Long, val onHome: Set<String>,
                /** Focus apps, apps with a limit, apps left out: never pushed. */ val barred: Set<String> = emptySet(),
                /** Feeds, videos and games: never put within easier reach. */ val restless: Set<String> = emptySet(),
                val joystick: Boolean = true, val flickOn: Boolean = false, /** The app on each flick, "" when free. */ val flicks: List<String> = listOf("", "", ""),
                /** When each app was last used, as far back as Android knows; null when that is not three months. */ val lastUsed: Map<String, Long>? = null,
                val installed: Map<String, Long> = emptyMap(), /** Never called unused: the phone, messages, favourites... */ val keep: Set<String> = emptySet(),
                val aimed: Int = 0, val wrong: Int = 0)

    private const val DAY = 86_400_000L
    const val OLD_DAYS = 90
    private const val AGAIN_DAYS = 90

    fun find(f: Facts, dismissed: Set<String> = emptySet(), zone: TimeZone = TimeZone.getDefault()): List<Notice> {
        val out = ArrayList<Notice>()
        val days = ((f.now - f.start) / DAY).toInt().coerceAtMost(21)
        val count = f.opens.filterKeys { it in f.onHome }.mapValues { e -> e.value.count { f.now - it < days * DAY } }
        val all = count.values.sum()
        val good = count.filterKeys { it !in f.barred && it !in f.restless }.entries.sortedByDescending { it.value }
        if (days >= 7 && all >= 60 && f.joystick) {
            if (!f.flickOn) {
                val three = good.take(3).filter { it.value >= days / 2 }
                val share = three.sumOf { it.value } * 100 / all
                if (three.size == 3 && share >= 35) out += Notice(Kind.FLICK_ON, three.map { it.key }, share)
            } else {
                val best = good.firstOrNull { it.key !in f.flicks }
                val last = f.flicks.minByOrNull { if (it.isEmpty()) -1 else count[it] ?: 0 } ?: ""
                val had = if (last.isEmpty()) 0 else count[last] ?: 0
                // clearly more, not a coin toss that changes its mind next week
                if (best != null && best.value >= 3 * days && best.value >= 2 * had) out += Notice(Kind.FLICK_SWAP, listOf(best.key, last), Math.round(best.value / days.toFloat()), Math.round(had * 10f / days))
            }
        }
        if (f.aimed >= 40 && f.wrong * 100 >= f.aimed * 15) out += Notice(Kind.WRONG, a = Math.round(f.aimed / f.wrong.toFloat()))
        if (f.lastUsed != null) {
            val old = f.onHome.filter { it !in f.keep && f.now - (f.installed[it] ?: f.now) > OLD_DAYS * DAY && f.now - (f.lastUsed[it] ?: 0L) > OLD_DAYS * DAY && f.opens[it].orEmpty().none { t -> f.now - t < OLD_DAYS * DAY } }
            if (old.size >= 5) out += Notice(Kind.OLD, old.sortedBy { f.lastUsed[it] ?: 0L }, old.size)
        }
        f.restless.filter { it in f.onHome && it !in f.barred }.sortedByDescending { count[it] ?: 0 }.firstNotNullOfOrNull { peak(f, it, zone) }?.let { out += it }
        return out.filter { it.key !in dismissed }.take(2)
    }

    // only a clear peak that was there in both halves of the last four weeks: on real logs few busy apps have one (5 of 88)
    private fun peak(f: Facts, pkg: String, zone: TimeZone): Notice? {
        if (f.now - f.start < 21 * DAY) return null
        val l = f.opens[pkg].orEmpty().filter { f.now - it < 28 * DAY }
        if (l.size < 8 * minOf(28, ((f.now - f.start) / DAY).toInt())) return null
        fun hours(l: List<Long>) = IntArray(24).also { h -> for (t in l) h[((t + zone.getOffset(t)) / 3_600_000L).mod(24L).toInt()]++ }
        fun share(h: IntArray, at: Int, n: Int) = if (n == 0) 0f else (0..2).sumOf { h[(at + it) % 24] } / n.toFloat()
        val h = hours(l); val at = (0..23).maxWithOrNull(compareBy({ share(h, it, l.size) }, { h[it] }))!!
        val (late, early) = l.partition { f.now - it < 14 * DAY }
        if (share(h, at, l.size) < 0.35f || share(hours(late), at, late.size) < 0.25f || share(hours(early), at, early.size) < 0.25f) return null
        return Notice(Kind.PEAK, listOf(pkg), at, Math.round(share(h, at, l.size) * 100))
    }

    // ---- from the phone

    private fun prefs(c: Context) = c.getSharedPreferences("noticed", Context.MODE_PRIVATE)

    @JvmStatic
    fun dismiss(c: Context, n: Notice) = prefs(c).edit().putLong(n.key, System.currentTimeMillis()).apply()

    private fun dismissed(c: Context): Set<String> = prefs(c).all.filterValues { it is Long && System.currentTimeMillis() - it < AGAIN_DAYS * DAY }.keys

    /** Off the main thread: it asks Android about every app. */
    fun gather(c: Context, onHome: Set<String>, aimed: List<Aim.Try>): List<Notice> {
        val s = Settings(c); val now = System.currentTimeMillis()
        val (opens, start) = Suggestions.record(c)
        fun able(vararg words: String) = words.flatMapTo(HashSet()) { AppWords.packagesFor(c, it, onHome) }
        val chat = able("chat")
        val restless = (onHome.filter { AppWords.kindOf(c.packageManager, it) in setOf(0, 2, 4) } + able("social", "video")).toSet() - chat
        val stats = (c.getSystemService(Context.USAGE_STATS_SERVICE) as android.app.usage.UsageStatsManager)
            .queryUsageStats(android.app.usage.UsageStatsManager.INTERVAL_YEARLY, now - 365 * DAY, now).orEmpty()
        val known = stats.minOfOrNull { it.firstTimeStamp } ?: now
        val last = HashMap<String, Long>()
        for (u in stats) last[u.packageName] = maxOf(last[u.packageName] ?: 0L, u.lastTimeUsed)
        val pinned = nickrout.lenslauncher.ui.PinStore.pinned(c).map { it.substringBeforeLast('-') }
        val flicks = Flick.apps(s).map { it.substringBeforeLast('-', "") }
        val joystick = Aim.sum(aimed, Aim.How.JOYSTICK)
        return find(Facts(opens, start, now, onHome - c.packageName, FocusHours.limits(s).keys + FocusHours.apps(s) + Suggestions.notTeachable(c), restless,
            s.getBoolean(Settings.KEY_JOYSTICK), s.getBoolean(Settings.KEY_FLICK), flicks, if (now - known > OLD_DAYS * DAY) last else null,
            onHome.associateWith { try { c.packageManager.getPackageInfo(it, 0).firstInstallTime } catch (e: Exception) { now } },
            able("call", "sms", "camera", "contacts", "store", "alarm", "calculator", "files") + pinned + flicks + "com.android.settings",
            joystick.opens, joystick.wrong), dismissed(c))
    }
}
