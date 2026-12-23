package nickrout.lenslauncher.ui

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings as Android
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import nickrout.lenslauncher.R
import nickrout.lenslauncher.background.PollexAccessibilityService
import nickrout.lenslauncher.util.NextEvent
import nickrout.lenslauncher.util.NotificationDots
import nickrout.lenslauncher.util.Settings
import nickrout.lenslauncher.util.SystemUsage
import nickrout.lenslauncher.util.Weather

/**
 * Settings > Permissions: everything this launcher may use, on or off, in one list. Tap one to change it. Allow all and
 * Turn all off go through them one after the other: only Android itself can flip most of these, so each opens at its own
 * switch and the next one follows when you come back. All of them are optional.
 */
class PermissionsActivity : AppCompatActivity() {

    private enum class Need(val title: Int, val why: Int) {
        USAGE(R.string.setup_usage, R.string.perm_usage_why),
        NOTIFICATIONS(R.string.setup_notifications, R.string.perm_notifications_why),
        ACCESSIBILITY(R.string.setup_accessibility, R.string.perm_accessibility_why),
        CALENDAR(R.string.setup_calendar, R.string.perm_calendar_why),
        LOCATION(R.string.setup_location, R.string.perm_location_why),
    }

    private lateinit var page: PanelPage
    private val queue = ArrayList<Need>()
    private var turningOn = true
    private var askedAt = 0L
    private var away = false // sent to one of Android's pages: go on with the next when back

    override fun onCreate(savedInstanceState: Bundle?) {
        delegate.localNightMode = Settings(this).nightMode
        super.onCreate(savedInstanceState)
        page = PanelPage(this, R.string.perm_title)
        savedInstanceState?.let { s ->
            s.getIntArray("queue")?.forEach { queue += Need.values()[it] }
            turningOn = s.getBoolean("on")
            away = s.getBoolean("away")
        }
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putIntArray("queue", queue.map { it.ordinal }.toIntArray())
        out.putBoolean("on", turningOn)
        out.putBoolean("away", away)
    }

    override fun onResume() {
        super.onResume()
        show()
        if (away) {
            away = false
            next()
        }
    }

    private fun allowed(n: Need): Boolean = when (n) {
        Need.USAGE -> SystemUsage.hasAccess(this)
        Need.NOTIFICATIONS -> NotificationDots.hasAccess(this)
        Need.ACCESSIBILITY -> PollexAccessibilityService.isEnabled(this)
        Need.CALENDAR -> NextEvent.hasAccess(this)
        Need.LOCATION -> Weather.hasLocation(this)
    }

    // before Android 6 these two come with the install and cannot be changed
    private fun fixed(n: Need) = Build.VERSION.SDK_INT < 23 && (n == Need.CALENDAR || n == Need.LOCATION)

    private fun show() {
        page.clear()
        page.note(getString(R.string.perm_intro))
        val on = Need.values().filter { allowed(it) }
        val off = Need.values().filter { !allowed(it) }
        page.buttons(
            R.string.perm_allow_all to if (off.isEmpty()) null else { -> start(off, true) },
            R.string.perm_off_all to on.filter { !fixed(it) }.let { can -> if (can.isEmpty()) null else { -> askOff(can) } })
        page.heading(R.string.perm_yours)
        val card = page.card()
        for (n in Need.values()) {
            val yes = allowed(n)
            page.row(card, getString(n.title), getString(n.why), null, getString(if (yes) R.string.perm_on else R.string.perm_off), yes,
                if (fixed(n)) null else { -> start(listOf(n), !yes) })
        }
        if (Build.VERSION.SDK_INT >= 33 && (Need.NOTIFICATIONS in off || Need.ACCESSIBILITY in off)) {
            page.heading(R.string.perm_greyed)
            page.row(page.card(), getString(R.string.perm_greyed_title), getString(R.string.perm_greyed_how)) { open(details()) }
        }
        page.heading(R.string.perm_always)
        val fixed = page.card()
        for (s in resources.getStringArray(R.array.perm_always_list)) page.row(fixed, s.substringBefore('|'), s.substringAfter('|'))
    }

    private fun askOff(on: List<Need>) {
        AlertDialog.Builder(this).setTitle(R.string.perm_off_all)
            .setMessage(getString(R.string.perm_off_ask, on.joinToString("\n") { getString(it.title) }))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.perm_go) { _, _ -> start(on, false) }
            .show()
    }

    private fun start(needs: List<Need>, on: Boolean) {
        queue.clear()
        queue.addAll(needs)
        turningOn = on
        next()
    }

    private fun next() {
        // already as wanted (both of the app page's switches were flipped at once, say): nothing to do for it
        while (queue.isNotEmpty() && allowed(queue[0]) == turningOn) queue.removeAt(0)
        if (queue.isEmpty()) { show(); return }
        val n = queue.removeAt(0)
        if (n == Need.CALENDAR || n == Need.LOCATION) {
            val both = listOf(n) + queue.filter { it == Need.CALENDAR || it == Need.LOCATION }
            queue.removeAll(both)
            if (turningOn && Build.VERSION.SDK_INT >= 23) {
                askedAt = SystemClock.uptimeMillis()
                ActivityCompat.requestPermissions(this, both.map { permission(it) }.toTypedArray(), ASK)
            } else {
                hint(getString(R.string.perm_hint_app, both.joinToString(", ") { getString(it.title) }))
                go(details())
            }
            return
        }
        if (n == Need.ACCESSIBILITY && !turningOn && PollexAccessibilityService.turnOff()) {
            settle() // the one that can be switched off from here
            return
        }
        hint(getString(if (turningOn) R.string.perm_hint_on else R.string.perm_hint_off, getString(n.title)))
        go(when (n) {
            Need.USAGE -> Intent(Android.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:$packageName"))
            Need.NOTIFICATIONS -> if (Build.VERSION.SDK_INT >= 30) Intent(Android.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Android.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, ComponentName(this, nickrout.lenslauncher.util.PollexNotificationListener::class.java).flattenToString())
                else Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")
            else -> Intent(Android.ACTION_ACCESSIBILITY_SETTINGS)
        }, when (n) {
            Need.USAGE -> Intent(Android.ACTION_USAGE_ACCESS_SETTINGS)
            Need.NOTIFICATIONS -> Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")
            else -> Intent(Android.ACTION_SETTINGS)
        })
    }

    // Android takes a moment to write it down
    private fun settle() { window.decorView.postDelayed({ if (!isDestroyed) next() }, 400) }

    private fun permission(n: Need) = if (n == Need.CALENDAR) Manifest.permission.READ_CALENDAR else Manifest.permission.ACCESS_COARSE_LOCATION

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != ASK || permissions.isEmpty()) return
        val s = Settings(this)
        if (Weather.hasLocation(this) && Manifest.permission.ACCESS_COARSE_LOCATION in permissions && s.getInt(Settings.KEY_WEATHER, Settings.DEFAULT_WEATHER) == 0) {
            s.save(Settings.KEY_WEATHER, 1) // allowed for the weather: show it, as the tour does
        }
        // Android no longer asks after two refusals and answers at once: its own page is the only place left. An answer that
        // took a moment was yours, also when you just closed the question
        val stuck = if (SystemClock.uptimeMillis() - askedAt > 400) emptyList() else permissions.filterIndexed { i, p -> grantResults[i] != 0 && !ActivityCompat.shouldShowRequestPermissionRationale(this, p) }
        if (stuck.isNotEmpty()) {
            hint(getString(R.string.perm_hint_app, stuck.joinToString(", ") { getString(if (it == Manifest.permission.READ_CALENDAR) R.string.setup_calendar else R.string.setup_location) }))
            go(details())
        } else next()
    }

    private fun hint(words: String) = Toast.makeText(this, words, Toast.LENGTH_LONG).show()
    private fun details() = Intent(Android.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))

    private fun go(vararg pages: Intent) {
        away = pages.any { open(it) }
        if (!away) next()
    }

    private fun open(i: Intent): Boolean = try { startActivity(i); true } catch (e: Exception) { false }

    companion object {
        private const val ASK = 51

        /** "3 of 5 allowed", for the row in Settings. */
        @JvmStatic
        fun summary(c: android.content.Context): String {
            val on = listOf(SystemUsage.hasAccess(c), NotificationDots.hasAccess(c), PollexAccessibilityService.isEnabled(c), NextEvent.hasAccess(c), Weather.hasLocation(c))
            return c.getString(R.string.perm_summary, on.count { it }, on.size)
        }
    }
}
