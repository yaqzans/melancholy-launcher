package nickrout.lenslauncher.util

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

/**
 * Remembers when each app was opened, for the usage halo on the home grid.
 * Only the last [WINDOW_MS] (14 days) count. Kept in memory, saved to a small JSON file off the main thread.
 * Key = "packageName-activityName", same as AppPersistent identifiers.
 */
object UsageTracker {

    private const val WINDOW_MS = 14L * 24 * 60 * 60 * 1000
    private const val FILE_NAME = "usage_launches.json"
    // An app needs at least this many opens in the window before it gets a halo.
    private const val MIN_OPENS_FOR_HALO = 2

    private val lock = Any()
    private val launches = HashMap<String, MutableList<Long>>()
    private val counts = HashMap<String, Int>()
    private var maxCount = 0
    private var total = 0
    private var loaded = false
    private var pendingWrite = false
    private var lastRecompute = 0L
    private const val RECOMPUTE_EVERY_MS = 60L * 60 * 1000
    private val io = Executors.newSingleThreadExecutor()

    @JvmStatic
    fun load(context: Context) {
        synchronized(lock) {
            if (loaded) { launches.clear(); loaded = false } // a restore: read the file again from scratch
        }
        val file = File(context.applicationContext.filesDir, FILE_NAME)
        io.execute {
            val read = HashMap<String, MutableList<Long>>()
            try {
                if (file.exists()) {
                    val json = JSONObject(file.readText())
                    for (key in json.keys()) {
                        val arr = json.getJSONArray(key)
                        read[key] = MutableList(arr.length()) { arr.getLong(it) }
                    }
                }
            } catch (e: Exception) {
                // corrupt file: keep it as .bak for inspection, start empty rather than crash the launcher
                e.printStackTrace()
                file.renameTo(File(file.parentFile, "$FILE_NAME.bak"))
            }
            val snapshot: String?
            synchronized(lock) {
                // merge, in case launches were recorded before the file finished loading
                for ((k, v) in read) launches.getOrPut(k) { mutableListOf() }.addAll(0, v)
                loaded = true
                recompute(System.currentTimeMillis())
                snapshot = if (pendingWrite) toJson() else null
                pendingWrite = false
            }
            if (snapshot != null) write(file, snapshot)
        }
    }

    // runs on io
    private fun write(file: File, snapshot: String) {
        try {
            val tmp = File(file.parentFile, "$FILE_NAME.tmp")
            tmp.writeText(snapshot)
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    @JvmStatic
    fun recordLaunch(context: Context, identifier: String) {
        val now = System.currentTimeMillis()
        val snapshot: String
        synchronized(lock) {
            launches.getOrPut(identifier) { mutableListOf() }.add(now)
            recompute(now)
            if (!loaded) {
                pendingWrite = true // saved as soon as the file has been read
                return
            }
            snapshot = toJson()
        }
        val file = File(context.applicationContext.filesDir, FILE_NAME)
        io.execute { write(file, snapshot) }
    }

    /** Most recently opened apps (identifiers), newest first. */
    @JvmStatic
    fun recentIdentifiers(limit: Int): List<String> = synchronized(lock) {
        launches.entries.filter { it.value.isNotEmpty() }
            .sortedByDescending { it.value.last() }
            .take(limit)
            .map { it.key }
    }

    /** The most recently opened app (identifier), or null. */
    @JvmStatic
    fun lastIdentifier(): String? = recentIdentifiers(1).firstOrNull()

    /** Settings > Clear usage history: forget every recorded launch (memory and file). */
    @JvmStatic
    fun clear(context: Context) {
        synchronized(lock) {
            launches.clear()
            recompute(System.currentTimeMillis())
        }
        val file = File(context.applicationContext.filesDir, FILE_NAME)
        io.execute { file.delete() }
    }

    /** 0 = no halo, otherwise 0..1 relative to the most used app. Cheap: safe to call from onDraw. */
    @JvmStatic
    fun haloIntensity(identifier: String): Float {
        synchronized(lock) {
            val now = System.currentTimeMillis()
            if (now - lastRecompute > RECOMPUTE_EVERY_MS) recompute(now) // let old launches age out
            val c = counts[identifier] ?: return 0f
            if (c < MIN_OPENS_FOR_HALO || maxCount == 0) return 0f
            return c.toFloat() / maxCount
        }
    }

    /** How often this app was opened from the launcher in the window; 0 outside the top [SystemUsage.TOP_APPS]. */
    @JvmStatic
    fun opens(identifier: String): Int = synchronized(lock) { counts[identifier] ?: 0 }

    /** When an app was last opened from the launcher, 0 if never. */
    @JvmStatic
    fun lastLaunchAt(): Long = synchronized(lock) { launches.values.maxOfOrNull { it.lastOrNull() ?: 0L } ?: 0L }

    /** All opens in the window, every app. */
    @JvmStatic
    fun totalOpens(): Int = synchronized(lock) { total }

    // caller holds lock
    private fun recompute(now: Long) {
        lastRecompute = now
        val cutoff = now - WINDOW_MS
        counts.clear()
        maxCount = 0
        val it = launches.entries.iterator()
        while (it.hasNext()) {
            val e = it.next()
            e.value.removeAll { t -> t < cutoff }
            if (e.value.isEmpty()) {
                it.remove()
                continue
            }
            counts[e.key] = e.value.size
        }
        total = counts.values.sum()
        // only the top 10 apps get a ring, so it means "your apps", not "everything you touched once"
        val top = counts.entries.sortedByDescending { it.value }.take(SystemUsage.TOP_APPS).map { it.key }.toSet()
        counts.keys.retainAll(top)
        maxCount = counts.values.maxOrNull() ?: 0
    }

    // caller holds lock
    private fun toJson(): String {
        val json = JSONObject()
        for ((k, v) in launches) json.put(k, JSONArray(v))
        return json.toString()
    }
}
