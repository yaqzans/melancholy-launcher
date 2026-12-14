package nickrout.lenslauncher.util

/**
 * Focus hours (Settings > Focus hours): between two times of day, the apps you chose step back. They fade (or leave
 * home), and opening one hits a barrier whose strength you pick:
 *  - Soft: a pause screen, hold for 3 s to open anyway.
 *  - Firm: the hold gets longer each time this focus, their notifications are snoozed until focus ends, and (with
 *    the accessibility service on) the pause also catches them when opened from outside home.
 *  - Strict: like Firm, but opening needs your focus code, and so does changing focus settings during focus.
 * Times are minutes after midnight; "until" earlier than "from" runs past midnight.
 */
object FocusHours {

    const val SOFT = 0
    const val FIRM = 1
    const val STRICT = 2

    /** Focus is holding apps back right now (inside the window, not on a break, not unlocked by an emergency). */
    @JvmStatic
    fun running(settings: Settings): Boolean = fadedNow(settings) != null

    @JvmStatic
    fun strength(settings: Settings): Int =
        settings.getInt(Settings.KEY_FOCUS_STRENGTH, Settings.DEFAULT_FOCUS_STRENGTH).coerceIn(SOFT, STRICT)

    /** Packages to take off home right now (Hide them from home), or null. */
    @JvmStatic
    fun hiddenNow(settings: Settings): Set<String>? =
        if (settings.getInt(Settings.KEY_FOCUS_HIDE, Settings.DEFAULT_FOCUS_HIDE) == 1) fadedNow(settings) else null

    // ---- passes: "open anyway" lets you use that app until you are back on home (or focus ends);
    //      "5 more minutes" on a used-up limit lasts until a time and only covers the limit
    private val passLock = Any()
    private val passes = HashMap<String, Long>()       // pkg -> granted at
    private val timedPasses = HashMap<String, Long>()  // pkg -> ends at

    @JvmStatic
    fun grantPass(pkg: String) = synchronized(passLock) { passes[pkg] = System.currentTimeMillis() }

    @JvmStatic
    fun grantPassFor(pkg: String, ms: Long) = synchronized(passLock) { timedPasses[pkg] = System.currentTimeMillis() + ms }

    /** Home is on screen again: passes end (but not one granted a moment ago, while the app is still opening). */
    @JvmStatic
    fun clearPasses() = synchronized(passLock) {
        val now = System.currentTimeMillis()
        val it = passes.entries.iterator()
        while (it.hasNext()) if (now - it.next().value > 4000L) it.remove()
    }

    /** Focus started or ended: no "open anyway" carries over into a new focus. */
    @JvmStatic
    fun clearAllPasses() = synchronized(passLock) { passes.clear() }

    /** An "open anyway" pass (focus). */
    @JvmStatic
    fun hasPass(pkg: String): Boolean = synchronized(passLock) { passes.containsKey(pkg) }

    /** A "5 more minutes" pass (daily limit). */
    @JvmStatic
    fun hasLimitPass(pkg: String): Boolean = synchronized(passLock) {
        val t = timedPasses[pkg] ?: return false
        if (System.currentTimeMillis() < t) return true
        timedPasses.remove(pkg)
        false
    }

    @JvmStatic
    fun passExpiry(pkg: String): Long? = synchronized(passLock) { timedPasses[pkg]?.takeIf { it > System.currentTimeMillis() } }

    /** Strict with a code: lowering your guard on daily limits (removing or raising one) needs the code, any time. */
    @JvmStatic
    fun limitsLocked(settings: Settings): Boolean = strength(settings) == STRICT && hasCode(settings)

    // ---- wrong codes: three tries, then a 30 second wait (a 4 digit code should not be guessable in a minute)
    private var wrongCodes = 0
    private var codeLockedUntil = 0L

    @JvmStatic
    fun codeWaitMs(): Long = maxOf(0L, codeLockedUntil - System.currentTimeMillis())

    @JvmStatic
    fun codeAttempt(settings: Settings, code: String): Boolean {
        if (codeWaitMs() > 0) return false
        if (checkCode(settings, code)) { wrongCodes = 0; return true }
        wrongCodes++
        if (wrongCodes >= 3) { wrongCodes = 0; codeLockedUntil = System.currentTimeMillis() + 30_000L }
        return false
    }

    /** Should opening [pkg] stop at the pause screen right now? */
    @JvmStatic
    fun blocks(context: android.content.Context, pkg: String): Boolean = reason(context, pkg) != REASON_NONE

    /** Watch app switches (accessibility): Firm and Strict focus hours, and any daily limit. */
    @JvmStatic
    fun watches(settings: Settings): Boolean =
        (settings.getBoolean(Settings.KEY_FOCUS) && strength(settings) >= FIRM && apps(settings).isNotEmpty())
            || limits(settings).isNotEmpty()

    @JvmStatic
    fun holdsNotifications(settings: Settings): Boolean = running(settings) && strength(settings) >= FIRM

    /** Strict with a code, during focus: opening a focus app or changing focus settings needs the code. */
    @JvmStatic
    fun locked(settings: Settings): Boolean =
        inWindow(settings) && !offByEmergency(settings) && strength(settings) == STRICT && hasCode(settings)

    // ---- how many times a focus app was opened anyway during this focus (Firm makes each hold longer)
    private const val KEY_OPENS_DAY = "focus_opens_day"
    private const val KEY_OPENS = "focus_opens"

    private fun windowDay(settings: Settings): String {
        val m = minuteNow()
        val back = start(settings) > end(settings) && m < end(settings) // the window began yesterday evening
        val c = java.util.Calendar.getInstance()
        if (back) c.add(java.util.Calendar.DAY_OF_YEAR, -1)
        return "${c.get(java.util.Calendar.YEAR)}-${c.get(java.util.Calendar.DAY_OF_YEAR)}"
    }

    @JvmStatic
    fun opens(context: android.content.Context): Int {
        val s = Settings(context)
        return if (s.getString(KEY_OPENS_DAY) == windowDay(s)) s.getInt(KEY_OPENS, 0) else 0
    }

    @JvmStatic
    fun recordOpen(context: android.content.Context) {
        val s = Settings(context)
        val n = opens(context) + 1
        s.save(KEY_OPENS_DAY, windowDay(s))
        s.save(KEY_OPENS, n)
    }

    /** Seconds to hold "open anyway": 3 in Soft; in Firm 3, 6, 10, 15, then 20 for every later open this focus. */
    @JvmStatic
    fun holdSeconds(context: android.content.Context): Int {
        val s = Settings(context)
        if (strength(s) == SOFT) return 3
        return intArrayOf(3, 6, 10, 15, 20)[minOf(opens(context), 4)]
    }

    /** Milliseconds from now until focus ends (for snoozing notifications). */
    @JvmStatic
    fun msToEnd(settings: Settings): Long {
        val now = System.currentTimeMillis()
        val msOfDay = Math.floorMod(now + java.util.TimeZone.getDefault().getOffset(now), 86_400_000L)
        var wait = end(settings) * 60_000L - msOfDay
        if (wait <= 0) wait += 86_400_000L
        return wait
    }

    /** "11:00 pm", in the phone's 12 or 24 hour style. */
    @JvmStatic
    fun endText(context: android.content.Context): String {
        val m = end(Settings(context))
        val c = java.util.Calendar.getInstance()
        c.set(java.util.Calendar.HOUR_OF_DAY, m / 60)
        c.set(java.util.Calendar.MINUTE, m % 60)
        return android.text.format.DateFormat.getTimeFormat(context).format(c.time)
            .replace("AM", "am").replace("PM", "pm")
    }

    // ---- the focus code (Strict): only a salted hash is kept
    @JvmStatic
    fun hasCode(settings: Settings): Boolean = settings.getString(Settings.KEY_FOCUS_CODE).isNotEmpty()

    @JvmStatic
    fun setCode(settings: Settings, code: String) = settings.save(Settings.KEY_FOCUS_CODE, hash(code))

    @JvmStatic
    fun checkCode(settings: Settings, code: String): Boolean =
        hasCode(settings) && hash(code) == settings.getString(Settings.KEY_FOCUS_CODE)

    private fun hash(code: String): String =
        java.security.MessageDigest.getInstance("SHA-256").digest("melancholy-focus:$code".toByteArray())
            .joinToString("") { "%02x".format(it) }

    /** Packages to fade right now, or null when focus hours are off or not running. */
    @JvmStatic
    fun fadedNow(settings: Settings): Set<String>? {
        if (!inWindow(settings)) return null
        if (onBreak(settings) || offByEmergency(settings)) return null
        return apps(settings)
    }

    /** Focus hours are on, have apps, and the clock is inside the window (breaks and emergency unlocks aside). */
    @JvmStatic
    fun inWindow(settings: Settings): Boolean =
        settings.getBoolean(Settings.KEY_FOCUS) && apps(settings).isNotEmpty() && inside(settings, minuteNow())

    // ---- breaks: a few minutes when focus apps open freely, a set number per focus
    private const val KEY_BREAK_UNTIL = "focus_break_until"
    private const val KEY_BREAKS_DAY = "focus_breaks_day"
    private const val KEY_BREAKS_USED = "focus_breaks_used"
    private const val KEY_OFF_UNTIL = "focus_off_until"

    @JvmStatic
    fun breakMinutes(settings: Settings): Int =
        intArrayOf(5, 10, 15, 20)[settings.getInt(Settings.KEY_FOCUS_BREAK_LEN, Settings.DEFAULT_FOCUS_BREAK_LEN).coerceIn(0, 3)]

    private fun breakUntil(settings: Settings): Long = settings.sharedLong(KEY_BREAK_UNTIL)

    @JvmStatic
    fun onBreak(settings: Settings): Boolean = System.currentTimeMillis() < breakUntil(settings)

    @JvmStatic
    fun breakMsLeft(settings: Settings): Long = maxOf(0L, breakUntil(settings) - System.currentTimeMillis())

    /** A break ended in the last two minutes (the pause then says "Break's over"). */
    @JvmStatic
    fun breakJustEnded(settings: Settings): Boolean {
        val ago = System.currentTimeMillis() - breakUntil(settings)
        return ago in 0L..120_000L
    }

    /** Breaks left this focus, or -1 for as many as you like. */
    @JvmStatic
    fun breaksLeft(context: android.content.Context): Int {
        val s = Settings(context)
        val allowed = s.getInt(Settings.KEY_FOCUS_BREAKS, Settings.DEFAULT_FOCUS_BREAKS).coerceIn(0, 4)
        if (allowed == 4) return -1
        val used = if (s.getString(KEY_BREAKS_DAY) == windowDay(s)) s.getInt(KEY_BREAKS_USED, 0) else 0
        return maxOf(0, allowed - used)
    }

    @JvmStatic
    fun startBreak(context: android.content.Context) {
        val s = Settings(context)
        val used = if (s.getString(KEY_BREAKS_DAY) == windowDay(s)) s.getInt(KEY_BREAKS_USED, 0) else 0
        s.save(KEY_BREAKS_DAY, windowDay(s))
        s.save(KEY_BREAKS_USED, used + 1)
        val until = minOf(System.currentTimeMillis() + breakMinutes(s) * 60_000L, System.currentTimeMillis() + msToEnd(s))
        s.save(KEY_BREAK_UNTIL, until)
    }

    /** Ends a running break early ("Back to focus" style). */
    @JvmStatic
    fun endBreak(context: android.content.Context) = Settings(context).save(KEY_BREAK_UNTIL, 0L)

    // ---- emergency unlock (Strict): focus off until this focus would have ended
    @JvmStatic
    fun offByEmergency(settings: Settings): Boolean = System.currentTimeMillis() < settings.sharedLong(KEY_OFF_UNTIL)

    /** Focus switched back on in Settings: an earlier emergency unlock no longer applies. */
    @JvmStatic
    fun clearEmergency(settings: Settings) = settings.save(KEY_OFF_UNTIL, 0L)

    @JvmStatic
    fun emergencyOff(context: android.content.Context) {
        val s = Settings(context)
        s.save(KEY_OFF_UNTIL, System.currentTimeMillis() + msToEnd(s))
    }

    // ---- daily limits: minutes a day per app, any time of day
    // stored as "package=minutes" (a day) or "package=minutesw" (a week, from Monday)
    private class Parsed(val raw: String, val minutes: Map<String, Int>, val weekly: Set<String>)
    @Volatile private var parsed = Parsed("\u0000", emptyMap(), emptySet())

    private fun parse(settings: Settings): Parsed {
        val raw = settings.getString(Settings.KEY_DAILY_LIMITS)
        val p = parsed
        if (raw == p.raw) return p
        val minutes = LinkedHashMap<String, Int>()
        val weekly = HashSet<String>()
        for (item in raw.split(',')) {
            val kv = item.trim().split('=')
            if (kv.size != 2) continue
            val week = kv[1].endsWith("w")
            val m = kv[1].removeSuffix("w").toIntOrNull() ?: continue
            if (m <= 0) continue
            minutes[kv[0]] = m
            if (week) weekly += kv[0]
        }
        return Parsed(raw, minutes, weekly).also { parsed = it }
    }

    /** Minutes allowed per app (a day, or a week for those in [weekly]). */
    @JvmStatic
    fun limits(settings: Settings): Map<String, Int> = parse(settings).minutes

    /** Apps whose limit is a week's time rather than a day's. */
    @JvmStatic
    fun weekly(settings: Settings): Set<String> = parse(settings).weekly

    @JvmStatic
    @JvmOverloads
    fun setLimit(settings: Settings, pkg: String, minutes: Int, perWeek: Boolean = false) {
        val p = parse(settings)
        val m = LinkedHashMap(p.minutes)
        val w = HashSet(p.weekly)
        if (minutes <= 0) { m.remove(pkg); w.remove(pkg) } else { m[pkg] = minutes; if (perWeek) w += pkg else w -= pkg }
        settings.save(Settings.KEY_DAILY_LIMITS, m.entries.joinToString(",") { "${it.key}=${it.value}${if (it.key in w) "w" else ""}" })
        usedUp = usedUp.filter { it in m }.toSet() // a removed limit stops fading at once
        forgetUsage()
    }

    private val usedCache = HashMap<String, Pair<Long, Long>>() // pkg -> (checked at, ms used in its limit's period)

    /** Screen time for [pkg] in ms in its limit's period (today, or this week for a weekly limit), cached for 15 s. */
    @JvmStatic
    fun usedToday(context: android.content.Context, pkg: String): Long {
        val now = System.currentTimeMillis()
        synchronized(usedCache) { usedCache[pkg]?.let { if (now - it.first < 15_000L) return it.second } }
        val week = pkg in weekly(Settings(context))
        val used = (if (week) SystemUsage.thisWeek(context) else SystemUsage.today(context))[pkg] ?: 0L
        synchronized(usedCache) { usedCache[pkg] = now to used }
        return used
    }

    @JvmStatic
    fun forgetUsage() = synchronized(usedCache) { usedCache.clear() }

    /** Apps whose daily limit is used up, as last worked out by [refreshUsedUp] (cheap: for drawing home). */
    @Volatile private var usedUp: Set<String> = emptySet()

    @JvmStatic
    fun usedUpCached(): Set<String> = usedUp

    /** Work out which limits are used up. Call off the main thread. */
    @JvmStatic
    fun refreshUsedUp(context: android.content.Context) {
        val s = Settings(context)
        val lim = limits(s)
        if (lim.isEmpty()) { usedUp = emptySet(); return }
        forgetUsage()
        val wk = weekly(s)
        val today = SystemUsage.today(context)
        val week = if (wk.isEmpty()) emptyMap() else SystemUsage.thisWeek(context)
        usedUp = lim.filter { ((if (it.key in wk) week else today)[it.key] ?: 0L) >= it.value * 60_000L }.keys
    }

    @JvmStatic
    fun limitReached(context: android.content.Context, pkg: String): Boolean {
        val m = limits(Settings(context))[pkg] ?: return false
        return usedToday(context, pkg) >= m * 60_000L
    }

    /** Faint on home: focus apps during focus, plus apps whose daily limit is used up. Cheap, for every frame. */
    @JvmStatic
    fun fadeNow(settings: Settings): Set<String>? {
        val f = fadedNow(settings)
        val u = usedUp
        if (u.isEmpty()) return f
        return if (f == null) u else f + u
    }

    // ---- "5 more minutes" on a used-up limit: once a day in Firm
    private const val KEY_EXTRA_DAY = "limit_extra_day"
    private const val KEY_EXTRA_PKGS = "limit_extra_pkgs"

    private fun today(): String {
        val c = java.util.Calendar.getInstance()
        return "${c.get(java.util.Calendar.YEAR)}-${c.get(java.util.Calendar.DAY_OF_YEAR)}"
    }

    @JvmStatic
    fun extraUsed(context: android.content.Context, pkg: String): Boolean {
        val s = Settings(context)
        return s.getString(KEY_EXTRA_DAY) == today() && pkg in s.getString(KEY_EXTRA_PKGS).split(',')
    }

    @JvmStatic
    fun recordExtra(context: android.content.Context, pkg: String) {
        val s = Settings(context)
        val list = if (s.getString(KEY_EXTRA_DAY) == today()) s.getString(KEY_EXTRA_PKGS) else ""
        s.save(KEY_EXTRA_DAY, today())
        s.save(KEY_EXTRA_PKGS, if (list.isEmpty()) pkg else "$list,$pkg")
    }

    const val REASON_NONE = 0
    const val REASON_FOCUS = 1
    const val REASON_LIMIT = 2

    /** Why opening [pkg] should stop at the pause right now (focus hours first, then a used-up daily limit). */
    @JvmStatic
    fun reason(context: android.content.Context, pkg: String): Int {
        val s = Settings(context)
        val faded = fadedNow(s)
        if (faded != null && pkg in faded && !hasPass(pkg)) return REASON_FOCUS
        if (pkg in limits(s) && !hasLimitPass(pkg) && !hasPass(pkg) && limitReached(context, pkg)) return REASON_LIMIT
        return REASON_NONE
    }

    /**
     * For the app-switch watch: ms until [pkg], now on screen, should meet the pause (its limit runs out, a break or
     * a "5 more minutes" ends, focus starts), or -1 when nothing will happen to it.
     */
    @JvmStatic
    fun msUntilBlocked(context: android.content.Context, pkg: String): Long {
        val s = Settings(context)
        val now = System.currentTimeMillis()
        var best = Long.MAX_VALUE
        passExpiry(pkg)?.let { best = minOf(best, it - now) }
        if (pkg in apps(s) && s.getBoolean(Settings.KEY_FOCUS)) {
            if (onBreak(s) && inWindow(s)) best = minOf(best, breakUntil(s) - now)
            if (!inWindow(s)) msToNextChange(s).takeIf { it > 0 }?.let { best = minOf(best, it) }
        }
        limits(s)[pkg]?.let { m ->
            val left = m * 60_000L - usedToday(context, pkg)
            if (left > 0) best = minOf(best, maxOf(left + 1_000L, 5_000L))
        }
        return if (best == Long.MAX_VALUE) -1L else maxOf(500L, best)
    }


    /** Milliseconds until focus hours next start or end (for one redraw then), or -1 when off. */
    @JvmStatic
    fun msToNextChange(settings: Settings): Long {
        if (!settings.getBoolean(Settings.KEY_FOCUS)) return -1L
        val now = System.currentTimeMillis()
        val tz = java.util.TimeZone.getDefault()
        val msOfDay = Math.floorMod(now + tz.getOffset(now), 86_400_000L)
        var best = Long.MAX_VALUE
        for (m in intArrayOf(start(settings), end(settings))) {
            var wait = m * 60_000L - msOfDay
            if (wait <= 0) wait += 86_400_000L
            best = minOf(best, wait)
        }
        return best + 500L
    }

    @Volatile private var cachedRaw: String? = null
    @Volatile private var cachedApps: Set<String> = emptySet()

    @JvmStatic
    fun apps(settings: Settings): Set<String> {
        val raw = settings.getString(Settings.KEY_FOCUS_APPS)
        if (raw != cachedRaw) {
            val set = raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            cachedApps = set
            cachedRaw = raw
            return set
        }
        return cachedApps
    }

    @JvmStatic
    fun saveApps(settings: Settings, packages: Collection<String>) =
        settings.save(Settings.KEY_FOCUS_APPS, packages.joinToString(","))

    @JvmStatic
    fun start(settings: Settings): Int = settings.getInt(Settings.KEY_FOCUS_START, Settings.DEFAULT_FOCUS_START)

    @JvmStatic
    fun end(settings: Settings): Int = settings.getInt(Settings.KEY_FOCUS_END, Settings.DEFAULT_FOCUS_END)

    @JvmStatic
    fun inside(settings: Settings, minute: Int): Boolean = inside(start(settings), end(settings), minute)

    /** True when [minute] is in [from, until); wraps past midnight when until < from. Equal times: never. */
    @JvmStatic
    fun inside(from: Int, until: Int, minute: Int): Boolean = when {
        from == until -> false
        from < until -> minute in from until until
        else -> minute >= from || minute < until
    }

    private fun minuteNow(): Int {
        val now = System.currentTimeMillis()
        return (Math.floorMod(now + java.util.TimeZone.getDefault().getOffset(now), 86_400_000L) / 60_000L).toInt()
    }
}
