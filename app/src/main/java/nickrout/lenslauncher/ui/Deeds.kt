package nickrout.lenslauncher.ui

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import nickrout.lenslauncher.AppsSingleton
import nickrout.lenslauncher.R
import nickrout.lenslauncher.background.BroadcastReceivers
import nickrout.lenslauncher.model.AppPersistent
import nickrout.lenslauncher.util.Answers
import nickrout.lenslauncher.util.Ask
import nickrout.lenslauncher.util.Flick
import nickrout.lenslauncher.util.FocusHours
import nickrout.lenslauncher.util.Settings
import nickrout.lenslauncher.util.SystemUsage

/**
 * What a search can do, not only find (util/Ask.kt, util/Answers.kt). Each is a row that says exactly what a tap will do; only
 * what makes sense right now is offered, and everything but Android's own screens can be taken back at once.
 */
object Deeds {

    /** [run] does it. It hands back what to say and how to undo it, or null when there is nothing to say. */
    class Deed(val title: String, val line: String, val icon: Bitmap?, /** Nothing to do, only something to know; a tap goes to where it is set. */ val note: Boolean = false, val run: () -> Done?)
    class Done(val words: String, val undo: (() -> Unit)?)

    private fun apps(c: Activity): List<Pair<Ask.Named, Bitmap?>> {
        val icons = AppsSingleton.getInstance().appIcons.orEmpty()
        return AppsSingleton.getInstance().apps.orEmpty().mapIndexedNotNull { i, a ->
            val pkg = a.packageName.toString()
            if (pkg == c.packageName) null else Ask.Named(a.label.toString(), pkg, AppPersistent.generateIdentifier(pkg, a.name.toString())) to icons.getOrNull(i)
        }
    }

    private fun clock(minutes: Int) = Answers.clockText(minutes / 60 % 24, minutes % 60)

    /** The rows for [query]; [undo] is offered where the settings can be put back at once (inside Settings). */
    fun read(c: Activity, query: String, undo: (() -> Deed?)? = null): List<Deed> {
        val all = apps(c)
        val icons = all.associate { it.first.id to it.second }
        val wishes = Ask.read(query, all.map { it.first })
        return wishes.mapNotNull { w ->
            if (w.what == Ask.What.UNDO) undo?.invoke() else deed(c, w, icons[w.app!!.id])?.let { d -> Deed(d.title, d.line, d.icon) {
                // a step of its own for "undo", apart from whatever changed before
                nickrout.lenslauncher.util.Changes.look(c); d.run().also { nickrout.lenslauncher.util.Changes.look(c) }
            } }
        }.ifEmpty { listOfNotNull(wishes.firstOrNull { it.app != null }?.let { why(c, it, icons[it.app!!.id]) }) }
    }

    // understood, and still nothing to do: say why, rather than look as if it was not understood
    private fun why(c: Activity, w: Ask.Wish, icon: Bitmap?): Deed {
        val s = Settings(c); val app = w.app!!
        val barrier = w.what in setOf(Ask.What.LIMIT, Ask.What.NO_LIMIT, Ask.What.FOCUS, Ask.What.NO_FOCUS)
        val flick = w.what == Ask.What.FLICK || w.what == Ask.What.NO_FLICK
        val stickOff = flick && !s.getBoolean(Settings.KEY_JOYSTICK)
        val locked = when (w.what) {
            Ask.What.NO_LIMIT -> app.pkg in FocusHours.limits(s) && FocusHours.limitsLocked(s)
            Ask.What.LIMIT -> FocusHours.limitsLocked(s) && FocusHours.limits(s)[app.pkg] != w.minutes
            Ask.What.NO_FOCUS -> app.pkg in FocusHours.apps(s) && FocusHours.locked(s)
            else -> false
        }
        val key = when { stickOff -> "setting_joystick"; flick -> "setting_flick_apps"; locked -> "setting_focus_strength"; barrier -> "setting_focus"
            w.what == Ask.What.STAR || w.what == Ask.What.UNSTAR -> "setting_fav_mark"; else -> "apps_hide" }
        return Deed(c.getString(if (locked) R.string.do_why_locked else if (stickOff) R.string.do_why_stick else R.string.do_why_already, app.label),
            c.getString(if (locked) R.string.do_why_locked_line else R.string.do_why_line), icon, note = true) {
            go(c, Intent(c, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_FIND, key)); null
        }
    }

    private fun deed(c: Activity, w: Ask.Wish, icon: Bitmap?): Deed? {
        val s = Settings(c)
        val app = w.app ?: return null
        val name = app.label
        val part = app.id.removePrefix(app.pkg + "-")
        val seen = AppPersistent.getAppVisibility(app.pkg, part)
        val limit = FocusHours.limits(s)[app.pkg]
        val weekly = app.pkg in FocusHours.weekly(s)
        fun str(id: Int, vararg a: Any) = c.getString(id, *a)
        fun span(minutes: Int) = Answers.spanText(minutes * 60)
        // behind a code or during strict focus a barrier only ever gets higher: no way back from here either
        val locked = FocusHours.locked(s) || FocusHours.limitsLocked(s)
        fun back(undo: () -> Unit): (() -> Unit)? = if (locked) null else undo
        return when (w.what) {
            Ask.What.HIDE -> if (!seen) null else Deed(str(R.string.do_hide, name), str(R.string.do_hide_line), icon) {
                show(c, app.pkg, part, false); Done(str(R.string.app_list_hidden, name)) { show(c, app.pkg, part, true) }
            }
            Ask.What.SHOW -> if (seen) null else Deed(str(R.string.do_show, name), str(R.string.do_show_line), icon) {
                show(c, app.pkg, part, true); Done(str(R.string.do_show_done, name)) { show(c, app.pkg, part, false) }
            }
            Ask.What.LIMIT -> {
                val looser = limit != null && (w.minutes > limit || w.weekly != weekly)
                if (limit == w.minutes && w.weekly == weekly || looser && FocusHours.limitsLocked(s)) null
                else Deed(str(if (w.weekly) R.string.do_limit_week else R.string.do_limit, name, span(w.minutes)),
                    if (!SystemUsage.hasAccess(c)) str(R.string.do_limit_access) else if (limit != null) str(if (weekly) R.string.do_limit_was_week else R.string.do_limit_was, span(limit)) else str(R.string.do_limit_line), icon) {
                    if (!SystemUsage.hasAccess(c)) { c.startActivity(Intent(c, PermissionsActivity::class.java)); null }
                    else { limit(c, app.pkg, w.minutes, w.weekly); Done(str(R.string.do_done_limit, name), back { limit(c, app.pkg, limit ?: 0, weekly) }) }
                }
            }
            Ask.What.NO_LIMIT -> if (limit == null || FocusHours.limitsLocked(s)) null else Deed(str(R.string.do_no_limit, name), str(if (weekly) R.string.do_limit_was_week else R.string.do_limit_was, span(limit)), icon) {
                limit(c, app.pkg, 0, false); Done(str(R.string.do_done_no_limit, name)) { limit(c, app.pkg, limit, weekly) }
            }
            Ask.What.FOCUS -> {
                val now = FocusHours.apps(s); val on = s.getBoolean(Settings.KEY_FOCUS)
                if (app.pkg in now && on) null
                else Deed(str(R.string.do_focus, name), str(if (on) R.string.do_focus_line else R.string.do_focus_line_off, clock(FocusHours.start(s)), clock(FocusHours.end(s))), icon) {
                    fun put(apps: Set<String>, focus: Boolean) { FocusHours.saveApps(s, apps); s.save(Settings.KEY_FOCUS, focus); nickrout.lenslauncher.background.PollexAccessibilityService.refreshWatch() }
                    put(now + app.pkg, true)
                    Done(str(R.string.do_done_focus, name), back { put(now, on) })
                }
            }
            Ask.What.NO_FOCUS -> FocusHours.apps(s).let { now -> if (app.pkg !in now || FocusHours.locked(s)) null else Deed(str(R.string.do_no_focus, name), "", icon) {
                fun put(apps: Set<String>) { FocusHours.saveApps(s, apps); nickrout.lenslauncher.background.PollexAccessibilityService.refreshWatch() }
                put(now - app.pkg); Done(str(R.string.do_done_no_focus, name)) { put(now) }
            } }
            Ask.What.STAR, Ask.What.UNSTAR -> {
                val add = w.what == Ask.What.STAR
                if (add == (app.id in PinStore.pinned(c))) null else Deed(str(if (add) R.string.do_star else R.string.do_unstar, name), "", icon) {
                    PinStore.setPinned(c, app.id, add); Done(str(if (add) R.string.do_done_star else R.string.do_done_unstar, name)) { PinStore.setPinned(c, app.id, !add) }
                }
            }
            Ask.What.FLICK -> flick(c, s, app, w.way, icon)
            Ask.What.NO_FLICK -> Flick.apps(s).let { now -> if (app.id !in now) null else Deed(str(R.string.do_no_flick, name), "", icon) {
                val on = s.getBoolean(Settings.KEY_FLICK); val left = now.map { if (it == app.id) "" else it }
                Flick.setApps(s, left); if (left.all { it.isEmpty() }) s.save(Settings.KEY_FLICK, false)
                Done(str(R.string.do_done_no_flick, name)) { Flick.setApps(s, now); s.save(Settings.KEY_FLICK, on) }
            } }
            Ask.What.UNINSTALL -> if (isSystem(c, app.pkg)) deed(c, w.copy(what = Ask.What.HIDE), icon)?.let { h -> Deed(h.title, str(R.string.do_uninstall_not), icon, run = h.run) } else Deed(str(R.string.do_uninstall, name), str(R.string.do_uninstall_line), icon) {
                go(c, Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.pkg}"))); null
            }
            Ask.What.INFO -> Deed(str(R.string.do_info, name), str(R.string.do_info_line), icon) {
                go(c, Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.pkg}"))); null
            }
            Ask.What.UNDO -> null
        }
    }

    /** Put [app] on a flick: the direction asked for, else a free one, else the one of the three that is opened least. */
    internal fun flick(c: Activity, s: Settings, app: Ask.Named, asked: Int, icon: Bitmap?): Deed? {
        if (!s.getBoolean(Settings.KEY_JOYSTICK)) return null
        val now = Flick.apps(s); val on = s.getBoolean(Settings.KEY_FLICK)
        val way = if (asked >= 0) asked else now.indexOf(app.id).takeIf { it >= 0 } ?: now.indexOf("").takeIf { it >= 0 } ?: now.indices.minByOrNull { nickrout.lenslauncher.util.UsageTracker.opens(now[it]) } ?: 0
        if (now[way] == app.id && on) return null
        val was = apps(c).firstOrNull { it.first.id == now[way] }?.first?.label?.takeIf { now[way] != app.id }
        val line = listOfNotNull(was?.let { c.getString(R.string.do_flick_instead, it) }, if (!on) c.getString(R.string.do_flick_on) else null).joinToString(" ")
        return Deed(c.getString(R.string.do_flick, app.label, c.getString(FlickActivity.directions(s)[way]).lowercase()), line, icon) {
            val next = now.toMutableList(); val from = next.indexOf(app.id)
            if (from >= 0) next[from] = next[way] // it had another direction: the two change places
            next[way] = app.id
            Flick.setApps(s, next); s.save(Settings.KEY_FLICK, true)
            Done(c.getString(R.string.do_done_flick, app.label)) { Flick.setApps(s, now); s.save(Settings.KEY_FLICK, on) }
        }
    }

    /** The app looked for is there but hidden: say so, instead of sending you to the store for it. */
    fun hidden(c: Activity, query: String): Deed? {
        if (query.trim().length < 3) return null
        val (app, icon) = apps(c).filter { (a, _) -> !AppPersistent.getAppVisibility(a.pkg, a.id.removePrefix(a.pkg + "-")) }
            .firstOrNull { (a, _) -> (SearchMatch.score(a.label, query.trim().lowercase()) ?: 9) <= 1 } ?: return null
        return deed(c, Ask.Wish(Ask.What.SHOW, app), icon)
    }

    /** Sums, a timer, an alarm: for the app list. */
    fun answer(c: Activity, query: String): Deed? {
        val now = java.util.Calendar.getInstance()
        return when (val a = Answers.read(query, now.get(java.util.Calendar.HOUR_OF_DAY) * 60 + now.get(java.util.Calendar.MINUTE)) ?: return null) {
            is Answers.Answer.Sum -> Deed(a.words, c.getString(R.string.answer_copy), null) {
                (c.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("", a.value))
                Done(c.getString(R.string.answer_copied, a.value), null)
            }
            is Answers.Answer.Timer -> clockDeed(c, c.getString(R.string.answer_timer, Answers.spanText(a.seconds)), R.string.answer_timer_line,
                Intent(android.provider.AlarmClock.ACTION_SET_TIMER).putExtra(android.provider.AlarmClock.EXTRA_LENGTH, a.seconds).putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, true))
            is Answers.Answer.Alarm -> clockDeed(c, c.getString(R.string.answer_alarm, Answers.clockText(a.hour, a.minute)), R.string.answer_alarm_line,
                Intent(android.provider.AlarmClock.ACTION_SET_ALARM).putExtra(android.provider.AlarmClock.EXTRA_HOUR, a.hour).putExtra(android.provider.AlarmClock.EXTRA_MINUTES, a.minute)
                    .putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, true))
        }
    }

    // only when there is a clock app that takes it
    private fun clockDeed(c: Activity, title: String, line: Int, intent: Intent): Deed? =
        if (c.packageManager.queryIntentActivities(intent, 0).isEmpty()) null else Deed(title, c.getString(line), null) { go(c, intent); null }

    private fun go(c: Activity, i: Intent) = try { c.startActivity(i) } catch (e: Exception) { e.printStackTrace() }

    private fun isSystem(c: Activity, pkg: String): Boolean = try {
        c.packageManager.getApplicationInfo(pkg, 0).flags.let { it and android.content.pm.ApplicationInfo.FLAG_SYSTEM != 0 && it and android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP == 0 }
    } catch (e: Exception) { false }

    internal fun show(c: Activity, pkg: String, name: String, visible: Boolean) {
        AppPersistent.setAppVisibility(pkg, name, visible)
        c.sendBroadcast(Intent(c, BroadcastReceivers.AppsVisibilityChangedReceiver::class.java))
    }

    private fun limit(c: Activity, pkg: String, minutes: Int, weekly: Boolean) {
        FocusHours.setLimit(Settings(c), pkg, minutes, weekly)
        nickrout.lenslauncher.background.PollexAccessibilityService.refreshWatch()
    }
}
