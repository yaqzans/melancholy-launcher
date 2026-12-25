package nickrout.lenslauncher.util

import android.content.Context
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors

/**
 * How fast and how surely the magnifier gets you to an app (Settings › Magnifier › Your speed). One short line for each
 * time you let go, kept on this phone only and without saying which app it was. The last [KEEP] are kept.
 */
object Aim {
    enum class How { JOYSTICK, FINGER, FLICK, TAP }
    enum class End { OPENED, NOTHING, CANCELLED }

    /** [dx], [dy]: where you let go, from the middle of the app, in cells. [leaned]: the nearest icon was another one. */
    data class Try(val at: Long, val how: How, val ms: Long, val end: End, val leaned: Boolean, val dx: Float, val dy: Float, val wrong: Boolean = false) {
        fun line() = String.format(Locale.US, "%d,%s,%d,%s,%d,%.2f,%.2f,%d", at, how, ms, end, if (leaned) 1 else 0, dx, dy, if (wrong) 1 else 0)
    }

    const val KEEP = 600
    /** Back home this soon, then another app: the first one was not the one you wanted. */
    const val REGRET_MS = 5_000L
    const val INSTEAD_MS = 10_000L
    /** Longer than this is looking around, not reaching for an app. */
    const val LOOKING_MS = 10_000L
    /** Fewer opens than this say nothing yet. */
    const val ENOUGH = 10

    fun parse(line: String): Try? = try {
        val p = line.split(',')
        Try(p[0].toLong(), How.valueOf(p[1]), p[2].toLong(), End.valueOf(p[3]), p[4] == "1", p[5].toFloat(), p[6].toFloat(), p[7] == "1")
    } catch (e: Exception) { null }

    /** What the page shows for one way of reaching. [typicalMs] is the middle one: half are faster. */
    class Sum(val opens: Int, val typicalMs: Long, val wrong: Int, val nothing: Int, val leaned: Int, val leanedWrong: Int)

    fun sum(all: List<Try>, how: How): Sum {
        val mine = all.filter { it.how == how }
        val opened = mine.filter { it.end == End.OPENED }
        val times = opened.map { it.ms }.filter { it <= LOOKING_MS }.sorted()
        val leaned = opened.filter { it.leaned }
        return Sum(opened.size, if (times.isEmpty()) 0L else times[times.size / 2], opened.count { it.wrong },
            mine.count { it.end == End.NOTHING }, leaned.size, leaned.count { it.wrong })
    }

    // ---- the file: only ever touched on this one thread

    private val io = Executors.newSingleThreadExecutor()
    private val tries = ArrayList<Try>()
    private var loaded = false
    private fun file(c: Context) = File(c.filesDir, "aim.csv")

    private fun onFile(c: Context, what: (Context) -> Unit) {
        val app = c.applicationContext
        io.execute {
            try {
                if (!loaded) {
                    loaded = true
                    file(app).takeIf { it.exists() }?.readLines()?.mapNotNull(::parse)?.let { tries.addAll(it.takeLast(KEEP)) }
                }
                what(app)
            } catch (e: Exception) { e.printStackTrace() } // a full disk must never stop an app from opening
        }
    }

    private fun save(app: Context) = file(app).writeText(tries.joinToString("\n") { it.line() })

    // ---- was it the wrong one? You come straight back and open something else. Main thread, in memory only: the app's
    // name is never saved

    private class Open(val app: String, val at: Long, val reached: Try?)
    private var last: Open? = null
    private var pending: Try? = null
    private var backAt = 0L

    /** The magnifier was let go. Called just before the app opens. */
    @JvmStatic
    fun letGo(c: Context, t: Try) {
        pending = t.takeIf { it.end == End.OPENED }
        onFile(c) { app ->
            tries += t
            while (tries.size > KEEP) tries.removeAt(0)
            save(app)
        }
    }

    /** An app opened from the launcher, however it was reached. */
    @JvmStatic
    fun opened(c: Context, app: String, now: Long) {
        val before = last
        val wrong = before?.reached?.takeIf {
            app != before.app && backAt in before.at..before.at + REGRET_MS && now - backAt in 0..INSTEAD_MS
        }
        last = Open(app, now, pending?.takeIf { now - it.at in 0..1_000L })
        pending = null
        backAt = 0L
        if (wrong != null) onFile(c) { a ->
            val i = tries.indexOfLast { it.at == wrong.at }
            if (i >= 0) { tries[i] = tries[i].copy(wrong = true); save(a) }
        }
    }

    @JvmStatic
    fun backHome(now: Long) { if (backAt == 0L && last != null) backAt = now }

    /** Everything kept, handed over on the main thread. */
    fun read(c: Context, then: (List<Try>) -> Unit) = onFile(c) {
        val copy = tries.toList()
        android.os.Handler(android.os.Looper.getMainLooper()).post { then(copy) }
    }

    @JvmStatic
    fun clear(c: Context) {
        last = null; pending = null
        onFile(c) { app -> tries.clear(); file(app).delete() }
    }
}
