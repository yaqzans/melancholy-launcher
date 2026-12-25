package nickrout.lenslauncher.util

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import java.util.concurrent.Executors

/**
 * The app a tap on the joystick goes back to. Just came out of one? You do not want that one again, so it is the one
 * before it, and tapping flips between two. Been a while, or the phone was locked in between? Then the last one.
 */
object LastApps {
    /** "Just came out of it": this long after leaving. */
    const val JUST_MS = 60_000L
    private const val LOOK_BACK_MS = 6 * 3_600_000L

    /** An app that was on screen; [screen] is the class of its page then, which tells apart two icons of one package. */
    data class Was(val pkg: String, val screen: String = "")

    /** [recent] newest first; [leftAt] when the newest was left, 0 when unknown or the phone was locked since. */
    class Trail(val recent: List<Was>, val leftAt: Long)

    /** [pkg] came to the front at [at], or the phone was locked then ([pkg] null). */
    class Seen(val at: Long, val pkg: String?, val screen: String = "")

    // only touched on this one thread, so a tap right after coming home waits the few milliseconds the reading takes
    private val io = Executors.newSingleThreadExecutor()
    private var trail = Trail(emptyList(), 0L)
    private var launchSeen = 0L

    fun pick(t: Trail, now: Long): Was? =
        if (t.recent.size >= 2 && t.leftAt > 0L && now - t.leftAt in 0..JUST_MS) t.recent[1] else t.recent.firstOrNull()

    /** The app to go back to, handed over on the main thread. */
    fun target(then: (Was?) -> Unit) = io.execute {
        val was = pick(trail, System.currentTimeMillis())
        android.os.Handler(android.os.Looper.getMainLooper()).post { then(was) }
    }

    /** Coming home: read which apps were on screen. [apps] = packages that have an icon to open. */
    @JvmStatic
    fun refresh(context: Context, apps: Set<String>) {
        val app = context.applicationContext
        val now = System.currentTimeMillis()
        io.execute {
            try { trail = read(app, apps, now) } catch (e: Exception) { e.printStackTrace() }
        }
    }

    private fun read(app: Context, apps: Set<String>, now: Long): Trail {
        if (!SystemUsage.hasAccess(app)) {
            // without Usage access: the apps opened from here, and "just out of it" only for one opened since last time
            val ids = UsageTracker.recentIdentifiers(12).map { Was(it.substringBefore('-'), it.substringAfter('-')) }.filter { it.pkg in apps && it.pkg != app.packageName }
            val launch = UsageTracker.lastLaunchAt()
            val left = if (ids.isEmpty()) 0L else if (launch > launchSeen) now else trail.leftAt
            launchSeen = launch
            return Trail(ids.distinctBy { it.pkg }, left)
        }
        val usm = app.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val events = usm.queryEvents(now - LOOK_BACK_MS, now) ?: return trail
        val e = UsageEvents.Event()
        val seen = ArrayList<Seen>()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            when (e.eventType) {
                1 -> e.packageName?.let { seen += Seen(e.timeStamp, it, e.className.orEmpty()) } // came to the front
                16, 17 -> seen += Seen(e.timeStamp, null)                                        // screen off, lock screen
            }
        }
        return trailOf(seen, apps, app.packageName, now)
    }

    /** [seen] oldest first. An app was left when the next thing came to the front, not when we got round to reading it. */
    internal fun trailOf(seen: List<Seen>, apps: Set<String>, home: String, now: Long): Trail {
        val recent = ArrayList<Was>()
        var locked = false
        var after = now
        var left = 0L
        for (s in seen.asReversed()) {
            val pkg = s.pkg
            if (pkg == null) { if (recent.isEmpty()) locked = true } else if (pkg != home && pkg in apps && recent.none { it.pkg == pkg }) {
                if (recent.isEmpty()) left = after
                recent += Was(pkg, s.screen)
                if (recent.size == 2) break
            }
            after = s.at
        }
        return Trail(recent, if (locked || recent.isEmpty()) 0L else left)
    }
}
