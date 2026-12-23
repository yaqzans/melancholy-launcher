package nickrout.lenslauncher.util

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Is there a newer version? The app is not on the Play Store, so once a day it asks GitHub for the number of the latest
 * release (Settings › Home › Launcher, can be switched off). Only the question goes out, nothing about you or the phone.
 * It never downloads or installs anything: a tap opens the release page in the browser.
 */
object Updates {

    /** Always this address, whatever the answer says. */
    const val PAGE = "https://github.com/yaqzans/melancholy-launcher/releases/latest"
    private const val ASK = "https://api.github.com/repos/yaqzans/melancholy-launcher/releases/latest"
    private const val DAY_MS = 86_400_000L
    private const val AGAIN_MS = 6 * 3_600_000L // no connection, or GitHub busy
    private const val MAX_ANSWER = 200_000

    private val asking = AtomicBoolean(false)
    @Volatile private var shown: String? = null // the newer version, for drawing
    @Volatile private var read = false

    // everything that shows it: home's dot and the line on each Settings page. Told on the main thread when it changes
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<Runnable>()
    @JvmStatic fun listen(r: Runnable) { listeners.addIfAbsent(r) }
    @JvmStatic fun unlisten(r: Runnable) { listeners.remove(r) }

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("updates", Context.MODE_PRIVATE)
    private fun enabled(c: Context) = Settings(c).getBoolean(Settings.KEY_UPDATE_CHECK)

    private fun installed(c: Context): String = try { c.packageManager.getPackageInfo(c.packageName, 0).versionName.orEmpty() } catch (e: Exception) { "" }

    /** "3.2.5" when that is newer than this one, wanted, and not waved away. Cheap: safe while drawing. */
    @JvmStatic
    fun available(c: Context): String? {
        if (!read) refresh(c)
        return shown
    }

    /** Work it out again: after an answer, a "not now", an update or the switch. */
    @JvmStatic
    fun refresh(c: Context) {
        val before = shown
        val latest = prefs(c).getString("latest", null)
        shown = latest?.takeIf { enabled(c) && it != prefs(c).getString("not_now", null) && newer(it, installed(c)) }
        read = true
        if (shown != before) android.os.Handler(android.os.Looper.getMainLooper()).post { for (l in listeners) l.run() }
    }

    /** "Not now": this version is not mentioned again, the next one is. */
    @JvmStatic
    fun notNow(c: Context) {
        prefs(c).edit().putString("not_now", shown ?: return).apply()
        refresh(c)
    }

    /** Ask, if it is time. Whoever listens hears of anything new. */
    @JvmStatic
    fun check(c: Context) {
        val app = c.applicationContext
        if (!enabled(app)) return
        val now = System.currentTimeMillis()
        if (!due(now, prefs(app).getLong("asked", 0L), prefs(app).getLong("tried", 0L)) || !asking.compareAndSet(false, true)) return
        Thread({
            try {
                prefs(app).edit().putLong("tried", now).apply()
                val latest = ask()?.let { version(it) } ?: return@Thread
                prefs(app).edit().putLong("asked", now).putString("latest", latest).apply()
                refresh(app)
            } finally {
                asking.set(false)
            }
        }, "updates").start()
    }

    /** A day after an answer, a few hours after a try without one. A clock set back does not stop it for good. */
    internal fun due(now: Long, asked: Long, tried: Long): Boolean = now - asked !in 0 until DAY_MS && now - tried !in 0 until AGAIN_MS

    private fun ask(): String? = try {
        val c = URL(ASK).openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 8000
        c.setRequestProperty("Accept", "application/vnd.github+json")
        c.setRequestProperty("User-Agent", "Melancholy-Launcher") // GitHub wants a name; the same for everyone
        try {
            if (c.responseCode != 200) null else c.inputStream.bufferedReader().use { r ->
                val out = StringBuilder(); val part = CharArray(8192)
                while (out.length <= MAX_ANSWER) { val n = r.read(part); if (n < 0) break; out.append(part, 0, n) }
                out.toString().takeIf { it.length <= MAX_ANSWER }
            }
        } finally {
            c.disconnect()
        }
    } catch (e: Exception) {
        null // offline, or no answer: try again later
    }

    /** "3.2.5" out of GitHub's answer, or null when it is anything else. */
    internal fun version(answer: String): String? = try {
        val j = JSONObject(answer)
        if (j.optBoolean("draft") || j.optBoolean("prerelease")) null
        else j.optString("tag_name").removePrefix("v").takeIf { NUMBER.matches(it) }
    } catch (e: Exception) { null }

    private val NUMBER = Regex("\\d{1,4}(\\.\\d{1,4}){1,3}")

    /** Number by number: 3.2.10 is newer than 3.2.9, 3.2 is 3.2.0. */
    internal fun newer(a: String, b: String): Boolean {
        if (!NUMBER.matches(a) || !NUMBER.matches(b)) return false
        val x = a.split('.').map { it.toInt() }; val y = b.split('.').map { it.toInt() }
        for (i in 0 until maxOf(x.size, y.size)) (x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }).let { if (it != 0) return it > 0 }
        return false
    }
}
