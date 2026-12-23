package nickrout.lenslauncher.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.format.DateFormat
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import nickrout.lenslauncher.R
import nickrout.lenslauncher.model.AppPersistent
import nickrout.lenslauncher.util.Habits
import nickrout.lenslauncher.util.Settings
import nickrout.lenslauncher.util.Suggestions
import nickrout.lenslauncher.util.SystemUsage
import java.text.DateFormatSymbols
import java.util.Calendar

/**
 * Settings > Home > Your routine: everything Suggestions knows, so it never has to be taken on trust. The habits it is
 * sure of, the ones it is still watching, the ones it leaves out and why, how it would have done on your own last 7
 * days, and a button that shows the glow on home right now.
 */
class RoutineActivity : AppCompatActivity() {

    private lateinit var page: PanelPage

    override fun onCreate(savedInstanceState: Bundle?) {
        delegate.localNightMode = Settings(this).nightMode
        super.onCreate(savedInstanceState)
        page = PanelPage(this, R.string.routine_title)
    }

    override fun onResume() {
        super.onResume()
        if (!SystemUsage.hasAccess(this)) {
            page.clear()
            page.note(getString(R.string.usage_access_why))
            page.buttons(R.string.usage_access_open to { startActivity(Intent(this, PermissionsActivity::class.java)) })
            return
        }
        page.clear()
        page.note(getString(R.string.routine_reading))
        Thread({
            try {
                val apps = appsOnHome(this)
                val r = Suggestions.routine(this, apps)
                runOnUiThread { if (!isDestroyed) show(r, apps, null) }
                val t = Suggestions.test(this, apps)
                runOnUiThread { if (!isDestroyed) show(r, apps, t) }
            } catch (t: Throwable) {
                t.printStackTrace()
            }
        }, "routine").start()
    }

    internal fun show(r: Suggestions.Routine, apps: Set<String>, tested: List<Habits.Tested>?) {
        page.clear()
        page.note(resources.getQuantityString(R.plurals.routine_record, r.days, r.days, r.opens))
        if (!Settings(this).getBoolean(Settings.KEY_SUGGESTIONS)) page.note(getString(R.string.suggestions_off))

        page.heading(R.string.routine_sure)
        val sure = page.card()
        for (s in r.learned.slots) page.row(sure, name(s.pkg), whenText(this, s) + "\n" + (if (s.told) getString(R.string.routine_told) else getString(R.string.routine_seen, s.hits, s.chances)), icon(s.pkg),
            if (s.pkg == r.now) getString(R.string.routine_now) else null, true) { askAbout(s, sure = true) }
        for (f in r.learned.firsts) page.row(sure, name(f.pkg), getString(R.string.routine_first) + "\n" + getString(R.string.routine_seen_times, f.hits, f.chances), icon(f.pkg)) { askAbout(f.pkg, Habits.Skip(f.pkg, Habits.Why.FIRST), getString(R.string.routine_first)) }
        for (f in r.learned.follows) page.row(sure, name(f.pkg), getString(R.string.routine_after, name(f.after)) + "\n" + getString(R.string.routine_seen_times, f.hits, f.chances), icon(f.pkg)) { askAbout(f.pkg, Habits.Skip(f.pkg, Habits.Why.AFTER), getString(R.string.routine_after, name(f.after))) }
        for ((habit, words) in listOf(r.headphones to R.string.routine_headphones, r.charger to R.string.routine_charger)) {
            val (pkg, hits, all) = habit ?: continue
            page.row(sure, name(pkg), getString(words) + "\n" + getString(R.string.routine_seen_times, hits, all), icon(pkg)) {
                askAbout(pkg, Habits.Skip(pkg, if (words == R.string.routine_charger) Habits.Why.CHARGING else Habits.Why.HEADPHONES), getString(words))
            }
        }
        if (sure.childCount == 0) page.row(sure, getString(R.string.routine_none), getString(R.string.routine_none_why))

        page.buttons(R.string.routine_teach to { pickApp(apps) })

        if (r.learned.watching.isNotEmpty()) {
            page.heading(R.string.routine_watching)
            val c = page.card()
            for (s in r.learned.watching) page.row(c, name(s.pkg), whenText(this, s) + "\n" + getString(if (s.doubted) R.string.routine_doubted else R.string.routine_maybe, s.hits, s.chances), icon(s.pkg), getString(R.string.routine_right), true) { askAbout(s, sure = false) }
        }
        if (r.left.isNotEmpty()) {
            page.heading(R.string.routine_left)
            val c = page.card()
            for ((s, why) in r.left) page.row(c, name(s.pkg), whenText(this, s) + "\n" + getString(why), icon(s.pkg))
        }

        if (r.skips.isNotEmpty()) {
            page.heading(R.string.routine_skipped)
            val c = page.card()
            for (k in r.skips) page.row(c, name(k.pkg), skipText(k), icon(k.pkg), getString(R.string.routine_bring_back), true) { tell { Suggestions.skip(this, k, false) } }
        }

        page.heading(R.string.routine_out)
        val out = page.card()
        page.row(out, getString(R.string.routine_out_top), getString(R.string.routine_out_top_line, r.top.joinToString(", ") { name(it) }.ifEmpty { getString(R.string.routine_out_top_none) }),
            null, getString(if (r.leaveTop) R.string.search_on else R.string.search_off), r.leaveTop) { tell { Suggestions.setLeaveTop(this, !r.leaveTop) } }
        val never = r.never.filter { it in apps }
        page.row(out, getString(R.string.routine_out_pick), if (never.isEmpty()) getString(R.string.routine_out_pick_none) else never.map { name(it) }.sorted().joinToString(", ")) { pickLeftOut(apps, r.never) }

        page.heading(R.string.routine_test)
        val c = page.card()
        if (tested == null) page.row(c, getString(R.string.routine_testing), "")
        else if (tested.isEmpty()) page.row(c, getString(R.string.routine_quiet), getString(R.string.routine_test_how))
        else {
            page.row(c, getString(R.string.routine_score, tested.sumOf { it.right }, tested.sumOf { it.glows }), getString(R.string.routine_test_how))
            for (t in tested.take(8)) page.row(c, name(t.pkg), getString(R.string.routine_score_app, t.right, t.glows), icon(t.pkg))
        }

        val demo = r.now ?: r.learned.slots.firstOrNull()?.pkg ?: r.learned.watching.firstOrNull()?.pkg ?: apps.firstOrNull { it != packageName }
        page.buttons(R.string.routine_show to demo?.let { pkg -> {
            startActivity(Intent(this, HomeActivity::class.java).putExtra(HomeActivity.EXTRA_SHOW_GLOW, pkg))
        } }, R.string.suggestions_forget to { askForget() })
        page.note(getString(R.string.suggestions_how), 14)
    }

    // ---- telling it yourself

    // it may be busy learning: wait for that off the main thread, then show the page again
    private fun tell(what: () -> Unit) {
        Thread({
            what()
            runOnUiThread { if (!isDestroyed) onResume() }
        }, "tell").start()
    }

    private fun askAbout(s: Habits.Slot, sure: Boolean) {
        val skip = Habits.Skip(s.pkg, Habits.Why.TIME, s.days, s.centre, s.from, s.to)
        if (sure && !s.told) return askAbout(s.pkg, skip, whenText(this, s))
        val b = AlertDialog.Builder(this).setTitle(name(s.pkg)).setMessage(whenText(this, s))
            .setNeutralButton(R.string.routine_never_ask) { _, _ -> tell { Suggestions.setNever(this, s.pkg, true) } }
        if (sure) b.setPositiveButton(R.string.routine_untell) { _, _ -> tell { Suggestions.untell(this, s) } }.setNegativeButton(android.R.string.cancel, null)
        else b.setPositiveButton(R.string.routine_yes) { _, _ -> tell { Suggestions.teach(this, s.pkg, s.days, s.from, s.to) } }
            .setNegativeButton(R.string.routine_skip) { _, _ -> tell { Suggestions.skip(this, skip, true) } }
        b.show()
    }

    /** One habit it is sure of: keep it, skip just this one, or leave the whole app out. */
    private fun askAbout(pkg: String, skip: Habits.Skip, words: String) {
        AlertDialog.Builder(this).setTitle(name(pkg)).setMessage(words)
            .setPositiveButton(R.string.routine_keep, null)
            .setNegativeButton(R.string.routine_skip) { _, _ -> tell { Suggestions.skip(this, skip, true) } }
            .setNeutralButton(R.string.routine_never_ask) { _, _ -> tell { Suggestions.setNever(this, pkg, true) } }.show()
    }

    private fun skipText(k: Habits.Skip): String = when (k.why) {
        Habits.Why.TIME -> whenText(this, Habits.Slot(k.pkg, k.centre, 10, k.days, 0, 0, 0.0, k.from, k.to))
        Habits.Why.FIRST -> getString(R.string.routine_first)
        Habits.Why.AFTER -> getString(R.string.why_after)
        Habits.Why.HEADPHONES -> getString(R.string.routine_headphones)
        Habits.Why.CHARGING -> getString(R.string.routine_charger)
    }

    // the apps it must not learn from: ticks, a search box, the ticked ones on top
    private fun pickLeftOut(apps: Set<String>, now: Set<String>) {
        val d = resources.displayMetrics.density
        val ticked = now.toMutableSet()
        val all = apps.filter { it != packageName }.map { name(it) to it }.sortedWith(compareBy({ it.second !in now }, { it.first.lowercase() }))
        var shown = all
        val list = android.widget.ListView(this).apply { choiceMode = android.widget.ListView.CHOICE_MODE_MULTIPLE; divider = null; id = R.id.focus_pick_list }
        fun fill(q: String) {
            shown = all.filter { q.isBlank() || SearchMatch.score(it.first, q.trim().lowercase()) != null }
            list.adapter = android.widget.ArrayAdapter(this, android.R.layout.simple_list_item_multiple_choice, shown.map { it.first })
            shown.forEachIndexed { i, a -> list.setItemChecked(i, a.second in ticked) }
        }
        list.setOnItemClickListener { _, _, i, _ -> shown[i].second.let { if (list.isItemChecked(i)) ticked += it else ticked -= it } }
        val search = android.widget.EditText(this).apply {
            hint = getString(R.string.app_list_search_hint, all.size)
            isSingleLine = true
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: android.text.Editable?) = fill(s.toString())
            })
        }
        fill("")
        AlertDialog.Builder(this).setTitle(R.string.routine_out_pick)
            .setView(android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                setPadding((20 * d).toInt(), (8 * d).toInt(), (12 * d).toInt(), 0)
                addView(search)
                addView(list, android.widget.LinearLayout.LayoutParams(-1, 0, 1f))
            })
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.setup_done) { _, _ -> tell { Suggestions.setLeftOut(this, ticked) } }
            .show()
    }

    // Teach it one: which app, which days, from when to when
    private fun pickApp(apps: Set<String>) {
        val not = Suggestions.notTeachable(this) + packageName
        val list = apps.filter { it !in not }.map { name(it) to it }.sortedBy { it.first.lowercase() }
        AlertDialog.Builder(this).setTitle(R.string.routine_teach_app)
            .setItems(list.map { it.first }.toTypedArray()) { _, i -> pickDays(list[i].second) }.show()
    }

    private fun pickDays(pkg: String) {
        val s = DateFormatSymbols()
        val first = (Calendar.getInstance().firstDayOfWeek + 5) % 7
        val order = (0..6).map { (first + it) % 7 }
        val on = BooleanArray(7) { true }
        val d = AlertDialog.Builder(this).setTitle(getString(R.string.routine_teach_days, name(pkg)))
            .setMultiChoiceItems(order.map { s.weekdays[if (it == 6) 1 else it + 2] }.toTypedArray(), on) { dialog, i, yes ->
                on[i] = yes
                (dialog as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = on.any { it } // no day at all is no habit
            }
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.routine_next) { _, _ ->
                val days = order.indices.filter { on[it] }.fold(0) { set, i -> set or (1 shl order[i]) }
                pickTime(R.string.routine_teach_from, 8 * 60) { from ->
                    pickTime(R.string.routine_teach_to, (from + 60) % 1440) { to -> taught(pkg, days, from, to) }
                }
            }.create()
        d.show()
    }

    private fun pickTime(title: Int, at: Int, then: (Int) -> Unit) {
        android.app.TimePickerDialog(this, { _, h, m -> then(h * 60 + m) }, at / 60, at % 60, DateFormat.is24HourFormat(this)).apply { setTitle(title) }.show()
    }

    internal fun taught(pkg: String, days: Int, from: Int, to: Int) {
        // a day here runs from 4 am to 4 am: later than that is the next day's habit
        if ((to + 1200) % 1440 <= (from + 1200) % 1440) {
            android.widget.Toast.makeText(this, R.string.routine_teach_order, android.widget.Toast.LENGTH_LONG).show()
            return
        }
        tell { Suggestions.teach(this, pkg, days, from, to) }
    }

    private fun askForget() {
        AlertDialog.Builder(this).setMessage(R.string.routine_forget_ask)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.suggestions_forget) { _, _ ->
                Suggestions.forget(this)
                finish()
            }.show()
    }

    private fun name(pkg: String): String = try { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() } catch (e: Exception) { pkg }
    private fun icon(pkg: String) = try { packageManager.getApplicationIcon(pkg) } catch (e: Exception) { null }

    companion object {
        /** Packages with an app on home: a hidden app never glows. */
        fun appsOnHome(c: Context): Set<String> = c.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .filter { AppPersistent.getAppVisibility(it.activityInfo.packageName, it.activityInfo.name) }.map { it.activityInfo.packageName }.toSet()

        fun daysText(c: Context, days: Int): String {
            if (days == Habits.EVERY_DAY) return c.getString(R.string.suggestions_every_day).replaceFirstChar { it.uppercase() }
            val s = DateFormatSymbols() // counts from Sunday = 1; ours from Monday = 0
            fun at(i: Int) = if (i % 7 == 6) 1 else i % 7 + 2
            val st = Habits.stretch(days)
            return when {
                st != null && st.second == 1 -> c.getString(R.string.routine_one_day, s.weekdays[at(st.first)])
                st != null && st.second == 2 -> c.getString(R.string.routine_two_days, s.weekdays[at(st.first)], s.weekdays[at(st.first + 1)])
                st != null -> c.getString(R.string.routine_days_run, s.weekdays[at(st.first)], s.weekdays[at(st.first + st.second - 1)])
                else -> { // in the order of the week here: Sunday first where the week starts on Sunday
                    val first = (Calendar.getInstance().firstDayOfWeek + 5) % 7
                    (0..6).map { (first + it) % 7 }.filter { days shr it and 1 == 1 }.joinToString(", ") { s.shortWeekdays[at(it)] }
                }
            }.replaceFirstChar { it.uppercase() }
        }

        fun whenText(c: Context, s: Habits.Slot): String {
            fun clock(m: Int) = DateFormat.getTimeFormat(c).format(Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, m / 60); set(Calendar.MINUTE, m % 60) }.time)
            val days = daysText(c, s.days)
            return if (s.loose) c.getString(R.string.routine_between, days, clock(s.from), clock(s.to))
            else c.getString(R.string.routine_around, days, clock(s.centre))
        }
    }
}
