package nickrout.lenslauncher.util

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process
import java.util.concurrent.Executors
import kotlin.math.sqrt

/**
 * Usage halo from Android's own screen-time data (Settings > Usage ring counts > Phone screen time).
 * Needs "Usage access", which only the user can grant (Settings > Apps > Special app access > Usage access).
 * Foreground time per app over the last 14 days; refreshed in the background at most every 30 minutes.
 */
object SystemUsage {

    private const val WINDOW_MS = 14L * 24 * 60 * 60 * 1000
    private const val REFRESH_MS = 30L * 60 * 1000
    private const val MIN_FOREGROUND_MS = 10L * 60 * 1000 // less than 10 minutes in 14 days: no halo
    const val TOP_APPS = 10

    @Volatile private var intensities: Map<String, Float> = emptyMap()
    @Volatile private var rawTimes: Map<String, Long> = emptyMap()
    @Volatile private var lastRefresh = 0L
    private val io = Executors.newSingleThreadExecutor()

    @Volatile private var accessCache = false
    @Volatile private var accessCheckedAt = 0L

    /** hasAccess() is a system call; drawing asks often, so the answer is kept for 5 seconds. */
    @JvmStatic
    fun hasAccessCached(context: Context): Boolean {
        val now = System.currentTimeMillis()
        if (now - accessCheckedAt > 5000) {
            accessCache = hasAccess(context)
            accessCheckedAt = now
        }
        return accessCache
    }

    @JvmStatic
    fun hasAccess(context: Context): Boolean {
        val ops = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** Re-read usage if it is older than 30 minutes (or [force]). Calls [onDone] on the background thread. */
    @JvmStatic
    @JvmOverloads
    fun refreshIfStale(context: Context, force: Boolean = false, onDone: Runnable? = null) {
        val now = System.currentTimeMillis()
        if (!force && now - lastRefresh < REFRESH_MS) return
        lastRefresh = now
        val app = context.applicationContext
        io.execute {
            try {
                if (!hasAccess(app)) {
                    intensities = emptyMap()
                    return@execute
                }
                val usm = app.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
                val stats = usm.queryAndAggregateUsageStats(now - WINDOW_MS, now)
                rawTimes = stats.mapValues { it.value.totalTimeInForeground }.filterKeys { it != app.packageName }
                val times = stats.mapValues { it.value.totalTimeInForeground }
                    .filter { it.value >= MIN_FOREGROUND_MS && it.key != app.packageName }
                    .entries.sortedByDescending { it.value }.take(TOP_APPS) // only your top apps get a ring
                    .associate { it.key to it.value }
                val max = times.values.maxOrNull() ?: 0L
                // square root spreads the brightness: a few heavy apps don't make everything else invisible
                intensities = if (max == 0L) emptyMap() else times.mapValues { sqrt(it.value.toFloat() / max) }
                onDone?.run()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    /**
     * Today's screen time per app (ms), newest data, from activity events since local midnight; Pollex excluded.
     * Events are more accurate than the daily buckets, which can include yesterday. Call off the main thread.
     */
    @JvmStatic
    fun today(context: Context): Map<String, Long> {
        if (!hasAccess(context)) return emptyMap()
        return range(context, midnight(0), System.currentTimeMillis())
    }

    /** Screen time per app (ms) since this week began (Monday, local midnight); for weekly limits. Off the main thread. */
    @JvmStatic
    fun thisWeek(context: Context): Map<String, Long> {
        if (!hasAccess(context)) return emptyMap()
        return range(context, weekStart(), System.currentTimeMillis())
    }

    /** Local midnight at the start of this week (Monday). */
    @JvmStatic
    fun weekStart(): Long {
        val c = java.util.Calendar.getInstance()
        val back = Math.floorMod(c.get(java.util.Calendar.DAY_OF_WEEK) - java.util.Calendar.MONDAY, 7)
        return midnight(-back)
    }

    /**
     * Total screen time for each of the last 7 days (ms), oldest first, today last (today so far). Call off the main
     * thread.
     */
    @JvmStatic
    fun week(context: Context): LongArray {
        val out = LongArray(7)
        if (!hasAccess(context)) return out
        val now = System.currentTimeMillis()
        for (i in 0 until 7) {
            val from = midnight(i - 6)
            val to = if (i == 6) now else midnight(i - 5)
            out[i] = range(context, from, to).values.sum()
        }
        return out
    }

    /**
     * The app on screen right now, from the last 15 minutes of activity events (null if unknown or nothing).
     * Used by the focus watch, which can miss a return to an app (no window event when a dialog over it closes).
     */
    @JvmStatic
    fun foreground(context: Context): String? {
        if (!hasAccess(context)) return null
        val now = System.currentTimeMillis()
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val events = usm.queryEvents(now - 15 * 60_000L, now) ?: return null
        val e = android.app.usage.UsageEvents.Event()
        var top: String? = null
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            when (e.eventType) {
                1 -> top = e.packageName // ACTIVITY_RESUMED
                2 -> if (e.packageName == top) top = null // ACTIVITY_PAUSED
                16, 17 -> top = null // screen off, keyguard
            }
        }
        return top
    }

    // local midnight, [daysFromToday] days away (0 = today, -1 = yesterday)
    @JvmStatic
    fun midnight(daysFromToday: Int): Long = java.util.Calendar.getInstance().apply {
        add(java.util.Calendar.DAY_OF_YEAR, daysFromToday)
        set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
        set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
    }.timeInMillis

    // screen time per app between two times, from activity events
    private fun range(context: Context, midnight: Long, now: Long): Map<String, Long> {
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val events = usm.queryEvents(midnight, now) ?: return emptyMap()
        val total = HashMap<String, Long>()
        val start = HashMap<String, Long>()
        val open = HashMap<String, Int>() // resumed activities per app, so two activities don't count twice
        val e = android.app.usage.UsageEvents.Event()
        var sawScreenOff = false
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.eventType == 16 || e.eventType == 17) { // SCREEN_NON_INTERACTIVE, KEYGUARD_SHOWN
                // nothing is on screen any more: close every open app here, so an app whose pause event never came
                // cannot keep counting until midnight (that made some days look 20 hours long)
                for ((p, n) in open) if (n > 0) total[p] = (total[p] ?: 0L) + (e.timeStamp - (start[p] ?: e.timeStamp))
                open.clear()
                sawScreenOff = true
                continue
            }
            val pkg = e.packageName ?: continue
            when (e.eventType) {
                1 -> { // ACTIVITY_RESUMED
                    val n = open[pkg] ?: 0
                    if (n == 0) start[pkg] = e.timeStamp
                    open[pkg] = n + 1
                }
                2 -> { // ACTIVITY_PAUSED
                    val n = open[pkg] ?: 0
                    when {
                        n == 0 -> if (pkg !in start && !sawScreenOff) total[pkg] = (total[pkg] ?: 0L) + (e.timeStamp - midnight) // opened before midnight
                        n == 1 -> {
                            total[pkg] = (total[pkg] ?: 0L) + (e.timeStamp - (start[pkg] ?: e.timeStamp))
                            open[pkg] = 0
                        }
                        else -> open[pkg] = n - 1
                    }
                }
            }
        }
        for ((pkg, n) in open) if (n > 0) total[pkg] = (total[pkg] ?: 0L) + (now - (start[pkg] ?: now))
        total.remove(context.packageName)
        return total.filterValues { it > 0 }
    }

    /** Screen time over the last 14 days, in ms (0 if unknown). */
    @JvmStatic
    fun foregroundMs(packageName: String): Long = rawTimes[packageName] ?: 0L

    /** 0..1 for a package, 0 = no halo. Cheap: safe from onDraw. */
    @JvmStatic
    fun intensity(packageName: String): Float = intensities[packageName] ?: 0f
}
