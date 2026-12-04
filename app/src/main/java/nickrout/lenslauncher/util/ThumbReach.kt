package nickrout.lenslauncher.util

import android.content.Context
import nickrout.lenslauncher.model.AppPersistent
import kotlin.math.hypot

/**
 * Sort "Thumb reach": the most-used apps sit in the grid corner nearest the thumb (bottom right, or bottom left in
 * left-handed mode), less used ones further away. The ranking is frozen for a week so icons don't wander:
 * muscle memory matters more than perfect order. Clearing usage history or changing the usage source resets it.
 */
object ThumbReach {

    private const val PREFS = "pollex_thumb_reach"
    private const val WEEK_MS = 7L * 24 * 60 * 60 * 1000

    // cache of the last mapping
    private var key = ""
    private var slotToApp = IntArray(0)
    private var appToSlot = IntArray(0)

    /** Forget the frozen ranking (usage cleared, source changed). */
    @JvmStatic
    fun reset(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        synchronized(this) { key = ""; cachedFor = "" }
    }

    /**
     * Grid slot (row-major, 0 = top left) -> index into the app list. Slots past the last app are not mapped.
     * [identifiers] and [packages] are aligned with the app list.
     */
    @JvmStatic
    fun mapping(context: Context, identifiers: Array<String>, packages: Array<String>, cols: Int, rows: Int,
                leftHanded: Boolean, useScreenTime: Boolean): IntArray {
        val n = identifiers.size
        if (n == 0 || cols <= 0) return IntArray(0)
        val ranking = ranking(context, identifiers, packages, useScreenTime)
        val k = "$n|$cols|$rows|$leftHanded|${ranking.hashCode()}"
        synchronized(this) {
            if (k == key) return slotToApp
        }
        // slots that exist (the last row is filled from the left), ordered by distance from the thumb corner
        val ax = if (leftHanded) 0f else cols.toFloat()
        val ay = rows.toFloat()
        val slots = (0 until n).sortedBy { s ->
            val x = s % cols + 0.5f
            val y = s / cols + 0.5f
            hypot(x - ax, (y - ay) * 0.85f) // a bit more weight on columns: the thumb sweeps sideways easily
        }
        val position = identifiers.withIndex().associate { it.value to it.index }
        val orderedApps = ranking.mapNotNull { position[it] }
        val s2a = IntArray(n) { it }
        val a2s = IntArray(n) { it }
        for (i in orderedApps.indices) {
            s2a[slots[i]] = orderedApps[i]
            a2s[orderedApps[i]] = slots[i]
        }
        synchronized(this) {
            key = k
            slotToApp = s2a
            appToSlot = a2s
            return s2a
        }
    }

    @JvmStatic
    fun slotOf(appIndex: Int): Int = synchronized(this) {
        if (appIndex in appToSlot.indices) appToSlot[appIndex] else appIndex
    }

    // in-memory copy of the frozen ranking, so drawing never touches storage
    private var cachedFor = ""
    private var cachedRanking: List<String> = emptyList()
    private var cachedAt = 0L

    private fun ranking(context: Context, identifiers: Array<String>, packages: Array<String>, useScreenTime: Boolean): List<String> {
        val forKey = "${identifiers.contentHashCode()}|$useScreenTime"
        val now = System.currentTimeMillis()
        synchronized(this) {
            if (forKey == cachedFor && now - cachedAt < 60_000L) return cachedRanking
        }
        val r = loadRanking(context, identifiers, packages, useScreenTime)
        synchronized(this) {
            cachedFor = forKey
            cachedRanking = r
            cachedAt = now
        }
        return r
    }

    // identifiers ordered most-used first; frozen for a week, new apps appended
    private fun loadRanking(context: Context, identifiers: Array<String>, packages: Array<String>, useScreenTime: Boolean): List<String> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val saved = prefs.getString("order", null)
        val savedAt = prefs.getLong("at", 0L)
        val savedSource = prefs.getBoolean("screen_time", false)
        val present = identifiers.toSet()
        if (saved != null && now - savedAt < WEEK_MS && savedSource == useScreenTime) {
            val order = saved.split('\n').filter { it in present }
            val have = order.toSet()
            return order + identifiers.filter { it !in have }
        }
        val score = identifiers.indices.associate { i ->
            val s = if (useScreenTime) SystemUsage.foregroundMs(packages[i]).toDouble()
            else AppPersistent.getAppOpenCount(packages[i], identifiers[i].substringAfter('-')).toDouble()
            identifiers[i] to s
        }
        val position = identifiers.withIndex().associate { it.value to it.index }
        val order = identifiers.sortedWith(compareByDescending<String> { score[it] ?: 0.0 }.thenBy { position[it] ?: 0 })
        if ((score.values.maxOrNull() ?: 0.0) <= 0.0) {
            return order // no usage known yet (fresh, just cleared, or screen time still loading): don't freeze it
        }
        prefs.edit().putString("order", order.joinToString("\n")).putLong("at", now)
            .putBoolean("screen_time", useScreenTime).apply()
        return order
    }
}
