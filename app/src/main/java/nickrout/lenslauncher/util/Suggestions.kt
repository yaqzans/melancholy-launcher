package nickrout.lenslauncher.util

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

/**
 * Suggestions (Settings > Home > Suggestions): a green ring on the one app you usually open around now.
 *
 * Works only with Usage access, which only you can grant: without it nothing is recorded, learned or shown. Android
 * keeps its list of opened apps for a few days only, so this keeps its own (the last 8 weeks, in one small file that
 * never leaves the phone). [Habits] finds the patterns: times of day, on which days, and which app follows which.
 * Taken out here:
 * Besides the clock it knows a few moments: headphones or a car by name, the charger, an event starting, a call ending, and coming
 * to a place (only when you switch that on). Each has to show a habit on you first.
 *  - focus apps and apps with a daily limit (you said they distract you), the apps you left out, the launcher itself;
 * It stays in the background: one app at a time, a ring of a few seconds while its time lasts, gone as soon
 * as the app is opened. How often is up to your own days: an app with three spikes has three times for it. With Suggestions and Cool-down both off, nothing is recorded.
 */
object Suggestions {

    private const val VERSION = 3
    private const val FILE = "suggest_opens.json"
    private const val KEEP_MS = (Habits.HISTORY_DAYS + 1) * 86_400_000L
    private const val MERGE_MS = 3 * 60_000L        // opens of one app this close together are one open
    private const val GLANCE_MS = 5_000L           // left again within 5 seconds: opened by mistake
    private const val SAVE_MS = 10 * 60_000L

    private val lock = Any()
    private val opens = HashMap<String, MutableList<Long>>()
    private var start = 0L            // when the record began
    private var synced = 0L           // usage events read up to here
    private var lastFront: String? = null // the app at the front when events were last read
    private var frontSince = 0L
    private var stayed = 0L; private var onSince = 0L             // time in it so far with the screen on, and since when it is on
    private val stays = HashMap<String, Long>()                   // how long the last stay in each app was, since the launcher started
    private var screenOff = false // both as of the last event read; a phone can come back on without its lock screen
    private var lockScreen = false
    private var learned: Habits.Learned? = null
    private var learnedAt = 0L
    private var savedAt = 0L
    private var lastRefresh = 0L      // when refresh last ran (home open)
    private val told = ArrayList<Habits.Slot>()                   // habits you confirmed or taught
    private val never = HashSet<String>()                         // apps you left out: nothing about them is kept
    private val skips = ArrayList<Habits.Skip>()                  // single habits you did not want
    private var leaveTop = false                                  // your most used apps are left out too
    private val rings = Habits.Rings()                            // today's rings: which habit, when
    const val TOP_APPS = 5
    private val charges = ArrayList<Long>()                       // when the charger was connected
    private val plugs = ArrayList<Long>()                         // when headphones were connected
    private const val PLUG_GLOW_MS = 10 * 60_000L                 // a suggestion after connecting something lasts 10 minutes
    // other moments that may set an app off: "d:Buds Pro" connected, "c:" a call ended, "p:3" came to place 3. Kept silently; Habits.followers
    // has to find a habit in them before anything rings
    private val moments = HashMap<String, MutableList<Long>>()
    private val places = ArrayList<DoubleArray>()                 // only with Learn by place on: about 1 km exact, never sent
    private var placeNow = -1
    private val chats = HashMap<String, MutableList<Long>>()      // "app\nitem" -> when, for apps that tell Android which chat was opened
    @Volatile private var events: Map<String, List<Long>> = emptyMap() // your calendar's repeated events, read once a day, never stored
    private const val PLACE_KM = 2.5f
    @Volatile private var cooling: Set<String> = emptySet()
    private var loaded = false
    private val io = Executors.newSingleThreadExecutor()

    @Volatile private var current: Habits.Pick? = null
    @Volatile private var currentSince = 0L

    /** The app suggested right now (package), or null. */
    @JvmStatic
    fun currentPackage(): String? = current?.pkg

    /** Switched on, and allowed to read which apps are opened when. */
    @JvmStatic
    fun enabled(context: Context): Boolean =
        Settings(context).getBoolean(Settings.KEY_SUGGESTIONS) && SystemUsage.hasAccess(context)

    // Cool-down reads the same record, so either one keeps it going
    private fun recording(context: Context): Boolean = SystemUsage.hasAccess(context) &&
        Settings(context).let { it.getBoolean(Settings.KEY_SUGGESTIONS) || it.getBoolean(Settings.KEY_COOL_DOWN) }

    // ---- the record

    private fun file(context: Context) = File(context.applicationContext.filesDir, FILE)

    private fun ensureLoaded(context: Context) {
        if (loaded) return
        try {
            val f = file(context)
            if (f.exists()) {
                val j = JSONObject(f.readText())
                // an older record also counted alarms ringing and apps that other apps opened: read the events again instead
                // what you said yourself outlives any change in how opens are read
                j.optJSONArray("never")?.let { a -> for (i in 0 until a.length()) never += a.getString(i) }
                leaveTop = j.optBoolean("leaveTop")
                j.optJSONArray("skips")?.let { a -> for (i in 0 until a.length()) a.getJSONObject(i).let { skips += Habits.Skip(it.getString("pkg"), Habits.Why.valueOf(it.getString("why")), it.getInt("days"), it.getInt("centre"),
                    it.optInt("from", it.getInt("centre")), it.optInt("to", it.getInt("centre"))) } }
                j.optJSONArray("told")?.let { a -> for (i in 0 until a.length()) a.getJSONObject(i).let { told += Habits.told(it.getString("pkg"), it.getInt("days"), it.getInt("from"), it.getInt("to")) } }
                if (j.optInt("version") != VERSION) throw java.io.IOException("older record")
                start = j.optLong("start", 0L)
                synced = j.optLong("synced", 0L)
                val o = j.optJSONObject("opens") ?: JSONObject()
                for (k in o.keys()) {
                    val a = o.getJSONArray(k)
                    opens[k] = MutableList(a.length()) { a.getLong(it) }
                }
                j.optJSONArray("rings")?.let { a -> for (i in 0 until a.length()) a.getJSONObject(i).let { rings.all += Habits.Rings.Ring(it.getString("key"), it.getLong("at")) } }
                val pl = j.optJSONArray("plugs") ?: JSONArray()
                for (i in 0 until pl.length()) plugs.add(pl.getLong(i))
                val ch = j.optJSONArray("charges") ?: JSONArray()
                for (i in 0 until ch.length()) charges.add(ch.getLong(i))
                for ((name, into) in listOf("moments" to moments, "chats" to chats)) j.optJSONObject(name)?.let { o2 -> for (k in o2.keys()) into[k] = o2.getJSONArray(k).let { a -> MutableList(a.length()) { a.getLong(it) } } }
                j.optJSONArray("places")?.let { a -> for (i in 0 until a.length()) places += a.getJSONArray(i).let { doubleArrayOf(it.getDouble(0), it.getDouble(1)) } }
                placeNow = j.optInt("placeNow", -1)
            }
        } catch (e: Exception) {
            e.printStackTrace() // a broken file: start a fresh record rather than crash home
            opens.clear(); plugs.clear(); charges.clear(); moments.clear(); places.clear(); chats.clear(); placeNow = -1; lastFront = null; start = 0L; synced = 0L
        }
        if (start == 0L) start = System.currentTimeMillis()
        loaded = true
    }

    private fun save(context: Context) {
        try {
            val j = JSONObject()
            j.put("version", VERSION)
            j.put("start", start)
            j.put("synced", synced)
            val o = JSONObject()
            for ((k, v) in opens) o.put(k, JSONArray(v))
            j.put("opens", o)
            j.put("plugs", JSONArray(plugs))
            j.put("charges", JSONArray(charges))
            for ((name, from) in listOf("moments" to moments, "chats" to chats)) j.put(name, JSONObject().apply { for ((k, v) in from) put(k, JSONArray(v)) })
            j.put("places", JSONArray(places.map { JSONArray(it.toList()) }))
            j.put("placeNow", placeNow)
            j.put("never", JSONArray(never.toList()))
            j.put("leaveTop", leaveTop)
            j.put("skips", JSONArray(skips.map { JSONObject().put("pkg", it.pkg).put("why", it.why.name).put("days", it.days).put("centre", it.centre).put("from", it.from).put("to", it.to) }))
            j.put("rings", JSONArray(rings.all.map { JSONObject().put("key", it.key).put("at", it.at) }))
            j.put("told", JSONArray(told.map { JSONObject().put("pkg", it.pkg).put("days", it.days).put("from", it.from).put("to", it.to) }))
            val f = file(context)
            val tmp = File(f.parentFile, "$FILE.tmp")
            tmp.writeText(j.toString())
            if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
            savedAt = System.currentTimeMillis()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun addOpen(pkg: String, t: Long) {
        if (pkg in never) return // left out: not even counted
        val list = opens.getOrPut(pkg) { mutableListOf() }
        if (list.isNotEmpty() && Math.abs(list.last() - t) < MERGE_MS) return
        list.add(t)
    }

    /** An app opened from the launcher: if it was the glowing one, the glow has done its job. Usage events record it. */
    @JvmStatic
    fun recordLaunch(context: Context, pkg: String) {
        val p = current ?: return
        if (p.pkg != pkg) return
        val seen = drawn == p.key // it may have been chosen and never come up
        val app = context.applicationContext
        io.execute {
            try { synchronized(lock) {
                ensureLoaded(app)
                if (seen) rings.note(p, System.currentTimeMillis())
                current = null
                save(app)
            } } catch (e: Throwable) { e.printStackTrace() }
        }
    }

    // UsageEvents.Event numbers; Android 9 and newer report them, older ones never do
    private const val SCREEN_ON = 15
    private const val SCREEN_OFF = 16
    private const val LOCK_SHOWN = 17
    private const val LOCK_GONE = 18
    private const val ITEM_OPENED = 8 // Event.SHORTCUT_INVOCATION: an app says which of its own chats or pages was opened
    private val CALL = Regex("InCall|IncallUI|CallActivity|Voip|OngoingCall", RegexOption.IGNORE_CASE)
    private var callSince = 0L // a call on the screen since then, 0 for none

    // usage events since the last read: each time an app comes to the front after another one is an open
    private fun sync(context: Context, now: Long) {
        if (!SystemUsage.hasAccess(context)) return
        val from = maxOf(synced, now - 10L * 86_400_000L) // Android keeps only a few days of events anyway
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val events = usm.queryEvents(from, now) ?: return
        val e = UsageEvents.Event()
        var front: String? = lastFront // carried over, so the same app resuming in the next read is not a new open
        var first = Long.MAX_VALUE
        @Suppress("DEPRECATION")
        val resumed = if (android.os.Build.VERSION.SDK_INT >= 29) UsageEvents.Event.ACTIVITY_RESUMED else UsageEvents.Event.MOVE_TO_FOREGROUND
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            when (e.eventType) {
                SCREEN_OFF -> { screenOff = true; if (onSince > 0) stayed += e.timeStamp - onSince; onSince = 0L }
                SCREEN_ON -> { screenOff = false; if (onSince == 0L) onSince = e.timeStamp }
                LOCK_SHOWN -> lockScreen = true
                LOCK_GONE -> lockScreen = false
            }
            if (e.eventType == ITEM_OPENED && android.os.Build.VERSION.SDK_INT >= 25) {
                val p = e.packageName; val id = e.shortcutId
                if (p != null && !id.isNullOrEmpty() && p !in never) note(chats, "$p\n$id", e.timeStamp)
                continue
            }
            if (e.eventType != resumed) continue
            val pkg = e.packageName ?: continue
            val call = e.className?.substringAfterLast('.')?.let { CALL.containsMatchIn(it) } == true
            if (call) { if (callSince == 0L) callSince = e.timeStamp }
            else if (callSince != 0L) {
                if (e.timeStamp - callSince in 10_000L..4 * 3_600_000L) note(moments, "c:", e.timeStamp)
                callSince = 0L
            }
            if (pkg != front) {
                // gone again within seconds: a mistake, not a habit
                front?.let { f -> if (frontSince > 0) stays[f] = stayed + if (onSince > 0) e.timeStamp - onSince else 0L }
                stayed = 0L; onSince = e.timeStamp
                front?.let { f -> if (frontSince > 0 && e.timeStamp - frontSince < GLANCE_MS) opens[f]?.remove(frontSince) }
                frontSince = e.timeStamp
                // an alarm ringing, a call or a workout on the lock screen came up by itself
                if (!screenOff && !lockScreen && !Habits.cameUpAlone(e.className) && Habits.openedByYou(front, pkg, homes(context))) addOpen(pkg, e.timeStamp)
                front = pkg
            }
            first = minOf(first, e.timeStamp)
        }
        // a record that started now but has days of events behind it begins with the oldest event
        if (first < start) start = first
        synced = now
        lastFront = front
    }

    private fun note(into: HashMap<String, MutableList<Long>>, key: String, t: Long) {
        val l = into.getOrPut(key) { mutableListOf() }
        if (l.isEmpty() || t - l.last() > 5 * 60_000L) l.add(t)
    }

    private var homes: Set<String>? = null
    /** Every launcher on the phone (this one too) and the system screens (recents, notifications). */
    private fun homes(context: Context): Set<String> {
        return homes ?: run {
            val i = android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_HOME)
            val set = context.packageManager.queryIntentActivities(i, 0).map { it.activityInfo.packageName }.toMutableSet()
            set += "com.android.systemui"
            set += context.packageName
            set -= "com.android.settings" // has a stand-in home for the first seconds after a restart, but is an app
            set.also { homes = it }
        }
    }

    private fun prune(now: Long) {
        val it = opens.entries.iterator()
        while (it.hasNext()) {
            val en = it.next()
            en.value.removeAll { t -> now - t > KEEP_MS }
            en.value.sort()
            // opens recorded twice (a launcher open, then the same one from usage events) are one
            val merged = ArrayList<Long>(en.value.size)
            for (t in en.value) if (merged.isEmpty() || t - merged.last() >= MERGE_MS) merged.add(t)
            if (merged.size != en.value.size) { en.value.clear(); en.value.addAll(merged) }
            if (en.value.isEmpty()) it.remove()
        }
        if (now - start > KEEP_MS) start = now - KEEP_MS
        plugs.removeAll { now - it > KEEP_MS }
        rings.forgetBefore(now - Habits.TRUST_DAYS * 86_400_000L)
        charges.removeAll { now - it > KEEP_MS }
        for (m in listOf(moments, chats)) { m.values.forEach { l -> l.removeAll { now - it > KEEP_MS } }; m.values.removeAll { it.isEmpty() } }
        if (chats.size > 80) chats.entries.sortedBy { it.value.last() }.take(chats.size - 80).map { it.key }.forEach { chats.remove(it) }
    }

    // ---- choosing

    private fun excluded(context: Context): Set<String> {
        val settings = Settings(context)
        val out = HashSet<String>()
        settings.getString(Settings.KEY_FOCUS_APPS).split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { out += it }
        out += FocusHours.limits(settings).keys
        out += context.packageName
        out += never
        if (leaveTop) out += top(System.currentTimeMillis()) - told.map { it.pkg }.toSet()
        return out
    }

    /**
     * Read new usage, pick the app for now and call [done] on the main thread with its package (or null).
     * [installed] = packages on home (anything else, such as a removed app or a hidden one, is never suggested).
     */
    @JvmStatic
    fun refresh(context: Context, installed: Set<String>, done: (String?) -> Unit) {
        val app = context.applicationContext
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        if (!recording(app)) {
            current = null
            cooling = emptySet()
            main.post { done(null) }
            return
        }
        io.execute {
            var pick: Habits.Pick? = null
            try {
                synchronized(lock) {
                    ensureLoaded(app)
                    val now = System.currentTimeMillis()
                    try { sync(app, now) } catch (e: Exception) { e.printStackTrace() }
                    prune(now)
                    cooling = Habits.cooling(opens, now)
                    val before = current
                    if (enabled(app)) {
                        val skip = excluded(app)
                        seePlace(app, now)
                        val ranked = Habits.rank(learnedNow(app, now), opens, now, first = rings.noneToday(now), live = live(learnedNow(app, now), now, installed)) { rings.mayShow(it, now) }.filter { it.pkg in installed && it.pkg !in skip }
                        val best = ranked.firstOrNull()
                        val same = ranked.firstOrNull { it.pkg == before?.pkg }
                        pick = triggers(now).firstNotNullOfOrNull { connectedPick(it, now, installed, skip) }
                            ?: Habits.keep(same, best)
                    }
                    if (pick != null && pick?.pkg != before?.pkg) currentSince = now
                    chat = pick?.let { p -> Habits.usualItem(opens[p.pkg].orEmpty(), chats.filterKeys { it.startsWith(p.pkg + "\n") }.mapKeys { it.key.substringAfter('\n') }, now) }
                    current = pick
                    lastRefresh = now
                    // coming home happens all day: the file is written now and then, usage events fill any gap
                    if (now - savedAt > SAVE_MS) save(app)
                }
            } catch (t: Throwable) {
                t.printStackTrace() // never take home down over a suggestion
            }
            val chosen = pick?.pkg
            main.post { done(chosen) }
        }
    }

    private fun learnedNow(context: Context, now: Long): Habits.Learned {
        val l = learned
        // only days that are over count, so once a day is enough (or when you change something)
        if (l != null && today(learnedAt) == today(now)) return l
        return study(context, now).also { learned = it; learnedAt = now }
    }

    // the habits in the record, without the apps left out and the habits skipped, with what you taught, and with how well its
    // guesses of the last weeks came true
    private fun study(context: Context, now: Long): Habits.Learned {
        events = try { readEvents(context, now) } catch (e: Exception) { e.printStackTrace(); emptyMap() }
        val from = studied(now)
        val (trust, record) = Habits.tried(from, now, start, skips = skips)
        val l = Habits.judged(Habits.learn(from, now, start), trust, Clues.withAnswers(record, rings.all, opens, now))
        return Habits.withTold(Habits.without(l, skips), told)
    }

    private fun studied(now: Long): Map<String, List<Long>> = if (!leaveTop) opens else top(now).let { t -> opens.filterKeys { it !in t } }

    // the apps you open most: the last 30 days
    private fun top(now: Long): Set<String> = opens.mapValues { e -> e.value.count { now - it < 30L * 86_400_000L } }
        .filterValues { it > 0 }.entries.sortedByDescending { it.value }.take(TOP_APPS).map { it.key }.toSet()

    // the day as habits count it: from 4 am
    private fun today(now: Long): Long = (now + java.util.TimeZone.getDefault().getOffset(now) - 4 * 3_600_000L).floorDiv(86_400_000L)

    /** What the ring is about to show, to hand back to [shown]: by then something else may be suggested. */
    @JvmStatic
    fun showing(): Habits.Pick? = current

    @Volatile private var drawn: String? = null

    /** The ring for [p] is coming up now. */
    @JvmStatic
    fun drawn(p: Habits.Pick) { drawn = p.key }

    /** The ring had its moment on home and was there long enough to see: not again today for the same habit. */
    @JvmStatic
    fun shown(context: Context, p: Habits.Pick) {
        val app = context.applicationContext
        val now = System.currentTimeMillis()
        io.execute {
            try { synchronized(lock) {
                ensureLoaded(app)
                rings.note(p, now)
                if (current?.key == p.key) current = null
                save(app)
            } } catch (e: Throwable) { e.printStackTrace() }
        }
    }

    // something that may set an app off: when it happened, how soon the app follows, how long the ring may wait for you
    private class Trigger(val why: Habits.Why, val about: String, val times: List<Long>, val window: Long, val glow: Long)

    private fun triggers(now: Long): List<Trigger> {
        val out = ArrayList<Trigger>()
        for ((k, l) in moments) if (k.startsWith("d:")) out += Trigger(Habits.Why.DEVICE, k.substring(2), l, Habits.PLUG_FOLLOW_MS, PLUG_GLOW_MS)
        out += Trigger(Habits.Why.HEADPHONES, "", plugs, Habits.PLUG_FOLLOW_MS, PLUG_GLOW_MS)
        out += Trigger(Habits.Why.CHARGING, "", charges, Habits.PLUG_FOLLOW_MS, PLUG_GLOW_MS)
        // from ten minutes before it starts to a quarter of an hour in; one event by name first, then anything in the calendar
        for ((title, begins) in events.entries.sortedBy { it.key.isEmpty() }) out += Trigger(Habits.Why.EVENT, title, begins.map { it - 10 * 60_000L }, 25 * 60_000L, 25 * 60_000L)
        for ((k, l) in moments) if (k.startsWith("p:")) out += Trigger(Habits.Why.PLACE, usualTime(l), l, 20 * 60_000L, 20 * 60_000L)
        moments["c:"]?.let { out += Trigger(Habits.Why.CALL, "", it, 5 * 60_000L, 5 * 60_000L) }
        return out
    }

    // "8:50 am": when you usually get there, which says which place is meant without a name for it
    private fun usualTime(l: List<Long>): String {
        val z = java.util.TimeZone.getDefault()
        val m = l.map { (((it + z.getOffset(it)) / 60_000L) % 1440).toInt() }.sorted().let { it[it.size / 2] }
        return Answers.clockText(m / 60, m % 60)
    }

    /** Events that came back five times or more in the last weeks, by title ("" = any event at all), with today's still to come. */
    private fun readEvents(context: Context, now: Long): Map<String, List<Long>> {
        if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_CALENDAR) != android.content.pm.PackageManager.PERMISSION_GRANTED) return emptyMap()
        val uri = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            android.content.ContentUris.appendId(it, now - Habits.HISTORY_DAYS * 86_400_000L); android.content.ContentUris.appendId(it, now + 30 * 3_600_000L)
        }.build()
        val all = ArrayList<Pair<String, Long>>()
        context.contentResolver.query(uri, arrayOf(android.provider.CalendarContract.Instances.TITLE, android.provider.CalendarContract.Instances.BEGIN),
            "${android.provider.CalendarContract.Instances.ALL_DAY} = 0", null, null)?.use { c -> while (c.moveToNext()) all += c.getString(0).orEmpty().trim() to c.getLong(1) }
        val sorted = all.sortedBy { it.second }
        return (sorted.groupBy({ it.first }, { it.second }).filterKeys { it.isNotEmpty() } + ("" to sorted.map { it.second })).mapValues { it.value.distinct() }.filterValues { l -> l.count { it < now } >= 5 }
    }

    // with Learn by place on: are you somewhere else than the last time home was open? Only where Android already knows you are; nothing
    // is switched on for it, and it is kept to about a kilometre
    private fun seePlace(context: Context, now: Long) {
        if (!Settings(context).getBoolean(Settings.KEY_LEARN_PLACES) || !Weather.hasLocation(context)) return
        val l = Weather.lastLocation(context) ?: return
        if (now - l.time > 30 * 60_000L) return
        arrive(Math.round(l.latitude * 100) / 100.0, Math.round(l.longitude * 100) / 100.0, now)
    }

    internal fun arrive(lat: Double, lon: Double, now: Long) {
        val far = FloatArray(1)
        fun km(p: DoubleArray): Float { android.location.Location.distanceBetween(p[0], p[1], lat, lon, far); return far[0] / 1000f }
        if (placeNow in places.indices && km(places[placeNow]) < PLACE_KM + 1f) return // still there: the rough location wanders a little
        var i = places.indices.filter { km(places[it]) < PLACE_KM }.minByOrNull { km(places[it]) } ?: -1
        if (i < 0) { if (places.size >= 12) { placeNow = -1; return }; places += doubleArrayOf(lat, lon); i = places.size - 1 }
        val first = placeNow < 0 && moments.keys.none { it.startsWith("p:") }
        placeNow = i
        if (!first) note(moments, "p:$i", now)
    }

    /** Learn by place on or off (Your routine). Off forgets the places too. */
    @JvmStatic
    fun setLearnPlaces(context: Context, on: Boolean) {
        Settings(context).save(Settings.KEY_LEARN_PLACES, on)
        if (!on) change(context) { places.clear(); placeNow = -1; moments.keys.removeAll { it.startsWith("p:") } }
    }

    // "not when headphones connect" also means your own pair by its name, which is learned apart since 3.2.5
    internal fun covers(skipped: Habits.Why, why: Habits.Why) = skipped == why || skipped == Habits.Why.HEADPHONES && why == Habits.Why.DEVICE

    // hints from what else just happened: less proof than [connectedPick] asks for, and so only a guess
    private fun live(l: Habits.Learned, now: Long, installed: Set<String>): Clues.Live {
        val past = l.past ?: return Clues.Live()
        val zone = java.util.TimeZone.getDefault(); val out = ArrayList<Clues.Clue>()
        for (t in triggers(now)) {
            val at = t.times.lastOrNull { it <= now } ?: continue
            if (now - at > t.glow) continue
            for ((p, o) in opens) {
                if (p !in installed || past.busy(p) || o.any { it >= at || now - it in 0 until 3_600_000L } || skips.any { covers(it.why, t.why) && it.pkg == p }) continue
                val luck = past.luck(p, t.window / 3_600_000.0)
                Clues.soonAfter(t.times, o, now, t.window, luck, zone)?.let { out += Clues.Clue(p, Clues.Kind.MOMENT, it, luck, t.about, t.why) }
            }
        }
        for ((k, times) in moments) if (k.startsWith(NEW)) {
            val p = k.substring(NEW.length); val at = times.lastOrNull() ?: continue; val o = opens[p] ?: continue
            if (now - at !in 0..NEW_MS || p !in installed || past.busy(p) || !NotificationDots.has(p) || o.any { it >= at - 5 * 60_000L }) continue
            val luck = past.luck(p, 0.5)
            Clues.soonAfter(times, o, now, NEW_MS, luck, zone)?.let { out += Clues.Clue(p, Clues.Kind.NOTICE, it, luck) }
        }
        return Clues.Live(out, stays)
    }

    private const val NEW = "n:"
    private const val NEW_MS = 30 * 60_000L

    /** [pkg] has something new waiting. Only that and when, and only while the dots are on. Never what it says. */
    @JvmStatic
    fun noteNew(context: Context, pkg: String) {
        val app = context.applicationContext; val t = System.currentTimeMillis()
        io.execute { try {
            if (!enabled(app) || !Settings(app).getBoolean(Settings.KEY_NOTIFICATION_DOTS)) return@execute
            synchronized(lock) { ensureLoaded(app); if (pkg !in never) { note(moments, NEW + pkg, t); moments.getValue(NEW + pkg).let { if (it.size > 100) it.removeAt(0) } } }
        } catch (e: Throwable) { e.printStackTrace() } }
    }

    // it happened just now: the app you usually open next, until you open it
    private fun connectedPick(on: Trigger, now: Long, installed: Set<String>, skip: Set<String>): Habits.Pick? {
        val times = on.times; val why = on.why
        val plug = times.lastOrNull { it <= now } ?: return null
        if (now - plug > on.glow) return null
        val f = Habits.followers(opens, times, plug + 1, on.window).firstOrNull {
            it.first in installed && it.first !in skip && (opens[it.first]?.none { t -> t >= plug } ?: true) &&
                skips.none { s -> covers(s.why, why) && s.pkg == it.first }
        } ?: return null
        return Habits.Pick(f.first, 1.0 + f.second, why, "${f.first}@$why", about = on.about).takeIf { p -> rings.mayShow(p, now) }
    }

    /** Headphones (wired, USB or Bluetooth) were just connected. */
    @JvmStatic
    fun notePlug(context: Context) = noteConnected(context, plugs)

    /** Something that plays sound was connected, by its own name ("Buds Pro", a car): each may have an app of its own. */
    @JvmStatic
    fun noteDevice(context: Context, name: String) {
        if (name.isBlank() || !enabled(context)) return
        val app = context.applicationContext; val t = System.currentTimeMillis()
        io.execute { try { synchronized(lock) { ensureLoaded(app); note(moments, "d:" + name.trim().take(40), t); save(app) } } catch (e: Throwable) { e.printStackTrace() } }
    }

    /** The charger was just connected. */
    @JvmStatic
    fun noteCharger(context: Context) = noteConnected(context, charges)

    private fun noteConnected(context: Context, times: MutableList<Long>) {
        if (!enabled(context)) return
        val app = context.applicationContext
        val t = System.currentTimeMillis()
        io.execute {
            try { synchronized(lock) {
                ensureLoaded(app)
                if (times.isEmpty() || t - times.last() > 5 * 60_000L) times.add(t) // a quick reconnect is the same one
                save(app)
            } } catch (e: Throwable) { e.printStackTrace() }
        }
    }

    /** Apps opened again and again in the last hour (Settings › Home › Cool-down fades them). */
    @JvmStatic
    fun coolingPackages(): Set<String> = cooling

    /** An app that follows something other than the clock: [hits] of [all] times. */
    class Triggered(val pkg: String, val why: Habits.Why, val about: String, val hits: Int, val all: Int)

    private fun triggered(context: Context, installed: Set<String>, now: Long): List<Triggered> {
        val skip = excluded(context)
        val found = triggers(now).filter { it.why != Habits.Why.HEADPHONES && it.why != Habits.Why.CHARGING }.mapNotNull { t ->
            val f = Habits.followers(opens, t.times, now, t.window).firstOrNull { c -> c.first in installed && c.first !in skip && skips.none { covers(it.why, t.why) && it.pkg == c.first } } ?: return@mapNotNull null
            val past = t.times.count { it < now - t.window }
            Triggered(f.first, t.why, t.about, Math.round(f.second * past).toInt(), past)
        }
        return found.filter { t -> t.why != Habits.Why.EVENT || t.about.isNotEmpty() || found.none { it.why == t.why && it.pkg == t.pkg && it.about.isNotEmpty() } }
    }

    /** Everything the Your routine page shows. [left] = habits found in apps that never glow, by package, with why not. */
    class Routine(val learned: Habits.Learned, val left: List<Pair<Habits.Slot, Int>>, val days: Int, val opens: Int, val now: String?,
                  val headphones: Triple<String, Int, Int>? = null, val charger: Triple<String, Int, Int>? = null, val never: Set<String> = emptySet(),
                  val skips: List<Habits.Skip> = emptyList(), val leaveTop: Boolean = false, val top: Set<String> = emptySet(), val triggered: List<Triggered> = emptyList(),
                  /** The rings of the last week, newest first, and what came of them. */ val rings: List<Pair<Habits.Rings.Ring, Habits.Answer>> = emptyList())

    @JvmStatic
    fun routine(context: Context, installed: Set<String>): Routine {
        val shown = learned(context, installed)
        return synchronized(lock) {
            val all = learned ?: shown
            val limits = FocusHours.limits(Settings(context)).keys
            val skip = excluded(context)
            val left = all.slots.filter { it.pkg in installed && it.pkg != context.packageName }.mapNotNull { s ->
                when {
                    s.pkg in never -> null // listed on its own
                    s.pkg in limits -> s to nickrout.lenslauncher.R.string.routine_left_limit
                    s.pkg in skip -> s to nickrout.lenslauncher.R.string.routine_left_focus
                    else -> null
                }
            }
            Routine(shown, left, ((System.currentTimeMillis() - start) / 86_400_000L).toInt(), opens.values.sumOf { it.size }, current?.pkg,
                headphonesHabit(context, installed), chargerHabit(context, installed), never.toSet(), skips.toList(), leaveTop, top(System.currentTimeMillis()), triggered(context, installed, System.currentTimeMillis()),
                System.currentTimeMillis().let { now -> rings.all.filter { it.pkg in installed && now - it.at < 7 * 86_400_000L }.takeLast(10).reversed().map { it to it.answer(opens[it.pkg].orEmpty(), now) } })
        }
    }

    /** Your last 7 days played again, each knowing only the days before it. Takes a while: off the main thread. */
    @JvmStatic
    fun test(context: Context, installed: Set<String>): List<Habits.Tested> {
        var copy: Map<String, List<Long>> = emptyMap(); var from = 0L; var out: Set<String> = emptySet(); var no: List<Habits.Skip> = emptyList()
        synchronized(lock) {
            ensureLoaded(context)
            copy = studied(System.currentTimeMillis()).mapValues { it.value.toList() }
            from = start
            out = excluded(context)
            no = skips.toList()
        }
        return Habits.replay(copy, System.currentTimeMillis(), from, 7, { it in installed && it !in out }, skips = no)
    }

    // ---- what you say yourself (Your routine page)

    /** [pkg] belongs to these days and hours (minutes after midnight): suggested from now on, no proof needed. */
    @JvmStatic
    fun teach(context: Context, pkg: String, days: Int, from: Int, to: Int) = change(context) {
        told.removeAll { it.pkg == pkg && it.days == days && Math.abs(it.from - from) < 60 }
        told += Habits.told(pkg, days, from, to)
        never -= pkg
    }

    /** Apps you marked as distracting (focus apps, daily limits): those cannot be taught, they would never be suggested. */
    @JvmStatic
    fun notTeachable(context: Context): Set<String> {
        val settings = Settings(context)
        return FocusHours.limits(settings).keys + settings.getString(Settings.KEY_FOCUS_APPS).split(',').map { it.trim() }.filter { it.isNotEmpty() }
    }

    /** Take back something you taught or confirmed. */
    @JvmStatic
    fun untell(context: Context, slot: Habits.Slot) = change(context) {
        told.removeAll { it.pkg == slot.pkg && it.days == slot.days && it.from == slot.from }
    }

    /** Leave these apps out altogether: nothing is learned from them, and what was recorded about them is deleted. */
    @JvmStatic
    fun setLeftOut(context: Context, pkgs: Set<String>) = change(context) {
        never.clear()
        never += pkgs
        opens.keys.removeAll(pkgs)
        chats.keys.removeAll { it.substringBefore('\n') in pkgs }
        moments.keys.removeAll { it.startsWith(NEW) && it.substring(NEW.length) in pkgs }
        rings.all.removeAll { it.pkg in pkgs }
        told.removeAll { it.pkg in pkgs }
        skips.removeAll { it.pkg in pkgs }
        if (current?.pkg in pkgs) current = null
    }

    @JvmStatic
    fun setNever(context: Context, pkg: String, on: Boolean) = setLeftOut(context, synchronized(lock) { ensureLoaded(context); if (on) never + pkg else never - pkg })

    /** Leave out the [TOP_APPS] apps you open most, whichever they are at the time. They are still counted, to know which. */
    @JvmStatic
    fun setLeaveTop(context: Context, on: Boolean) = change(context) { leaveTop = on }

    /** Not this one habit; the app stays in. */
    @JvmStatic
    fun skip(context: Context, s: Habits.Skip, on: Boolean) = change(context) {
        if (on) { if (s !in skips) skips += s } else skips -= s
        if (on && current?.pkg == s.pkg) current = null
    }

    private fun change(context: Context, what: () -> Unit) {
        val app = context.applicationContext
        synchronized(lock) {
            ensureLoaded(app)
            what()
            learned = null
            save(app)
        }
    }

    /** Why [currentPackage] is suggested, in a few words, or null. */
    @JvmStatic
    fun currentWhy(context: Context): String? {
        val p = current ?: return null
        return context.getString(when (p.why) {
            Habits.Why.TIME -> nickrout.lenslauncher.R.string.why_time
            Habits.Why.FIRST -> nickrout.lenslauncher.R.string.why_first
            Habits.Why.HEADPHONES -> nickrout.lenslauncher.R.string.why_headphones
            Habits.Why.CHARGING -> nickrout.lenslauncher.R.string.why_charging
            Habits.Why.AFTER -> nickrout.lenslauncher.R.string.why_after
            Habits.Why.DEVICE -> return context.getString(nickrout.lenslauncher.R.string.why_device, p.about)
            Habits.Why.EVENT -> return if (p.about.isEmpty()) context.getString(nickrout.lenslauncher.R.string.why_event_any) else context.getString(nickrout.lenslauncher.R.string.why_event, p.about.take(24))
            Habits.Why.CALL -> nickrout.lenslauncher.R.string.why_call
            Habits.Why.PLACE -> nickrout.lenslauncher.R.string.why_place
            Habits.Why.MISSED -> nickrout.lenslauncher.R.string.why_missed
            Habits.Why.BACK -> nickrout.lenslauncher.R.string.why_back
            Habits.Why.PHASE -> nickrout.lenslauncher.R.string.why_phase
            Habits.Why.DAYS -> nickrout.lenslauncher.R.string.why_days
            Habits.Why.NOTICE -> nickrout.lenslauncher.R.string.why_notice
        })
    }

    @Volatile private var chat: String? = null

    /** The chat (or page) inside [currentPackage] you usually open around now: the app's own name for it, or null. */
    @JvmStatic
    fun currentChat(): String? = if (current == null) null else chat

    /** A copy of the record and when it began, for what else can be read from it (util/Notices.kt). */
    fun record(context: Context): Pair<Map<String, List<Long>>, Long> = synchronized(lock) { ensureLoaded(context); opens.mapValues { it.value.toList() } to start }

    /** What it has learned, for Settings: only what could really glow (favourites and the rest are left out). */
    @JvmStatic
    fun learned(context: Context, installed: Set<String>): Habits.Learned = synchronized(lock) {
        ensureLoaded(context)
        val now = System.currentTimeMillis()
        try { sync(context, now) } catch (e: Exception) { e.printStackTrace() }
        prune(now)
        val skip = excluded(context)
        fun fits(p: String) = p in installed && p !in skip
        val l = study(context, now)
        learned = l
        learnedAt = now
        l.with(l.slots.filter { fits(it.pkg) }, l.follows.filter { fits(it.pkg) },
            l.firsts.filter { fits(it.pkg) }, l.watching.filter { fits(it.pkg) }, nearly = l.nearly.filter { fits(it.pkg) })
    }

    /** The app that follows headphones, with how many of the past connections it followed: (package, hits, plugs). */
    @JvmStatic
    fun headphonesHabit(context: Context, installed: Set<String>) = connectedHabit(context, installed, plugs)

    /** The same for the charger. */
    @JvmStatic
    fun chargerHabit(context: Context, installed: Set<String>) = connectedHabit(context, installed, charges)

    private fun connectedHabit(context: Context, installed: Set<String>, times: List<Long>): Triple<String, Int, Int>? = synchronized(lock) {
        ensureLoaded(context)
        val now = System.currentTimeMillis()
        val skip = excluded(context)
        val why = if (times === charges) Habits.Why.CHARGING else Habits.Why.HEADPHONES
        val f = Habits.followers(opens, times, now).firstOrNull { c -> c.first in installed && c.first !in skip && skips.none { it.why == why && it.pkg == c.first } } ?: return null
        val past = times.count { it < now - Habits.PLUG_FOLLOW_MS }
        Triple(f.first, Math.round(f.second * past).toInt(), past)
    }

    /** While it is still learning: which day of [Clues.MIN_DAYS] today is, and when the first ring can come. */
    class Learning(@JvmField val day: Int, @JvmField val firstAt: Long)

    // days as habits count them, from 4 am; null once it knows enough
    internal fun learningOn(start: Long, now: Long, zone: java.util.TimeZone = java.util.TimeZone.getDefault()): Learning? {
        fun day(t: Long) = (t + zone.getOffset(t) - 4 * 3_600_000L).floorDiv(86_400_000L)
        val gone = (day(now) - day(start)).toInt()
        if (start <= 0L || gone >= Clues.MIN_DAYS) return null
        val first = (day(start) + Clues.MIN_DAYS) * 86_400_000L + 4 * 3_600_000L
        return Learning((gone + 1).coerceAtMost(Clues.MIN_DAYS), first - zone.getOffset(first))
    }

    /** Handed over on the main thread: null when it is not learning (switched off, no access, or it knows enough). */
    @JvmStatic
    fun learning(context: Context, then: (Learning?) -> Unit) {
        val app = context.applicationContext
        io.execute {
            val l = try { if (!enabled(app)) null else synchronized(lock) { ensureLoaded(app); learningOn(start, System.currentTimeMillis()) } } catch (e: Exception) { null }
            android.os.Handler(android.os.Looper.getMainLooper()).post { then(l) }
        }
    }

    /** Days of record so far. */
    @JvmStatic
    fun recordDays(context: Context): Int = synchronized(lock) {
        ensureLoaded(context)
        ((System.currentTimeMillis() - start) / 86_400_000L).toInt()
    }


    /** Forget everything learned (Settings > Suggestions > Forget). */
    @JvmStatic
    fun forget(context: Context) {
        val app = context.applicationContext
        io.execute {
            try { synchronized(lock) {
                opens.clear(); plugs.clear(); charges.clear(); moments.clear(); places.clear(); chats.clear(); placeNow = -1; AppWords.forget(app); told.clear(); skips.clear(); rings.all.clear(); lastFront = null; learned = null
                start = System.currentTimeMillis(); synced = start; current = null
                loaded = true
                save(app) // the apps you left out stay left out
            } } catch (e: Throwable) { e.printStackTrace() }
        }
    }
}
