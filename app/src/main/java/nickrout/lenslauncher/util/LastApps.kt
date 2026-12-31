package nickrout.lenslauncher.util

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import java.util.concurrent.Executors

/**
 * The app a tap on the joystick opens: the one you were in last, always, also when you just came out of it. One rule, so you
 * know what opens before you tap.
 */
object LastApps {
    /** On screen for less than this, an app only passed something on (a browser handing a link to its app): you were not in it. */
    const val FLASH_MS = 500L
    // the last hours first, which is quick to read; after a night or a day away further back
    private val LOOK_BACK_HOURS = listOf(6, 72)

    /** An app that was on screen; [screen] is the class of its page then, which tells apart two icons of one package. */
    data class Was(val pkg: String, val screen: String = "")

    /** [pkg] came to the front at [at]. */
    class Seen(val at: Long, val pkg: String, val screen: String = "")

    // only touched on this one thread, so a tap right after coming home waits the few milliseconds the reading takes
    private val io = Executors.newSingleThreadExecutor()
    private var last: Was? = null

    /** The app to open, handed over on the main thread. */
    fun target(then: (Was?) -> Unit) = io.execute {
        val was = last
        android.os.Handler(android.os.Looper.getMainLooper()).post { then(was) }
    }

    /** Coming home: read which app was on screen last. [apps] = packages that have an icon to open. */
    @JvmStatic
    fun refresh(context: Context, apps: Set<String>) {
        val app = context.applicationContext
        val now = System.currentTimeMillis()
        io.execute {
            try { last = read(app, apps, now) } catch (e: Exception) { e.printStackTrace() }
        }
    }

    private fun read(app: Context, apps: Set<String>, now: Long): Was? {
        // without Usage access: the last app opened from here
        if (!SystemUsage.hasAccess(app)) return UsageTracker.recentIdentifiers(12).map { Was(it.substringBefore('-'), it.substringAfter('-')) }
            .firstOrNull { it.pkg in apps && it.pkg != app.packageName }
        val usm = app.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        return LOOK_BACK_HOURS.firstNotNullOfOrNull { hours ->
            val events = usm.queryEvents(now - hours * 3_600_000L, now) ?: return last
            val e = UsageEvents.Event()
            val seen = ArrayList<Seen>()
            while (events.hasNextEvent()) {
                events.getNextEvent(e)
                if (e.eventType == 1) e.packageName?.let { seen += Seen(e.timeStamp, it, e.className.orEmpty()) } // came to the front
            }
            lastOf(seen, apps, app.packageName, now)
        }
    }

    /** [seen] oldest first. An app may have shown several pages in a row: they count as one stay, opened on its newest page. */
    internal fun lastOf(seen: List<Seen>, apps: Set<String>, home: String, now: Long): Was? {
        var page: Seen? = null // the newest page of the stay being looked at
        var left = now         // when that stay ended
        var after = now
        for (s in seen.asReversed()) {
            if (s.pkg != page?.pkg) { page = s; left = after }
            after = s.at
            if (s.pkg != home && s.pkg in apps && left - s.at >= FLASH_MS) return Was(s.pkg, page!!.screen)
        }
        return null
    }
}
