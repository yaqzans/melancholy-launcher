package nickrout.lenslauncher.util

/**
 * Focus hours (Settings > Focus hours): between two times of day, the apps you chose are drawn faint on home. A nudge,
 * not a lock: they still open. Times are minutes after midnight; "until" earlier than "from" runs past midnight.
 */
object FocusHours {

    /** Packages to fade right now, or null when focus hours are off or not running. */
    @JvmStatic
    fun fadedNow(settings: Settings): Set<String>? {
        if (!settings.getBoolean(Settings.KEY_FOCUS)) return null
        val apps = apps(settings)
        if (apps.isEmpty() || !inside(settings, minuteNow())) return null
        return apps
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

    private var cachedRaw: String? = null
    private var cachedApps: Set<String> = emptySet()

    @JvmStatic
    fun apps(settings: Settings): Set<String> {
        val raw = settings.getString(Settings.KEY_FOCUS_APPS)
        if (raw != cachedRaw) {
            cachedApps = raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            cachedRaw = raw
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
