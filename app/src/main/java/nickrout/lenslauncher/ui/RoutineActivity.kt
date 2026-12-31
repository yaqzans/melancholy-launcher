package nickrout.lenslauncher.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.format.DateFormat
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import nickrout.lenslauncher.R
import nickrout.lenslauncher.model.AppPersistent
import nickrout.lenslauncher.util.Flick
import nickrout.lenslauncher.util.Habits
import nickrout.lenslauncher.util.Notices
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
                val seen = java.util.concurrent.LinkedBlockingQueue<List<nickrout.lenslauncher.util.Aim.Try>>()
                nickrout.lenslauncher.util.Aim.read(this) { seen.offer(it) }
                noticed = try { Notices.gather(this, apps, seen.poll(3, java.util.concurrent.TimeUnit.SECONDS).orEmpty()) } catch (e: Exception) { e.printStackTrace(); emptyList() }
                runOnUiThread { if (!isDestroyed) show(r, apps, null) }
                val t = Suggestions.test(this, apps)
                runOnUiThread { if (!isDestroyed) show(r, apps, t) }
            } catch (t: Throwable) {
                t.printStackTrace()
            }
        }, "routine").start()
    }

    internal var noticed: List<Notices.Notice> = emptyList()

    internal fun show(r: Suggestions.Routine, apps: Set<String>, tested: List<Habits.Tested>?) {
        page.clear()
        page.note(resources.getQuantityString(R.plurals.routine_record, r.days, r.days, r.opens))
        if (!Settings(this).getBoolean(Settings.KEY_SUGGESTIONS)) page.note(getString(R.string.suggestions_off))
        page.live().let { line -> Suggestions.learning(this) { l -> if (l != null && !isDestroyed) { line.text = stillLearning(this, l); line.visibility = android.view.View.VISIBLE } } }

        showNoticed(apps)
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
        for (t in r.triggered) page.row(sure, name(t.pkg), triggerText(t.why, t.about) + "\n" + getString(R.string.routine_seen_times, t.hits, t.all), icon(t.pkg)) {
            askAbout(t.pkg, Habits.Skip(t.pkg, t.why), triggerText(t.why, t.about))
        }
        if (sure.childCount == 0) page.row(sure, getString(R.string.routine_none), getString(R.string.routine_none_why))

        page.buttons(R.string.routine_teach to { pickApp(apps) })

        if (r.rings.isNotEmpty()) {
            page.heading(R.string.routine_rings)
            val c = page.card()
            val day = "EEEE"
            for ((g, answer) in r.rings) {
                val at = Calendar.getInstance().apply { timeInMillis = g.at }; val minute = at.get(Calendar.HOUR_OF_DAY) * 60 + at.get(Calendar.MINUTE)
                val words = whyText(g.why)
                val came = getString(when (answer) { Habits.Answer.TAKEN -> R.string.routine_ring_taken; Habits.Answer.LATER -> R.string.routine_ring_later
                    Habits.Answer.PASSED -> R.string.routine_ring_passed; Habits.Answer.OPEN -> R.string.routine_ring_open })
                page.row(c, name(g.pkg), words + "\n" + getString(R.string.routine_ring_line, DateFormat.format(day, g.at), DateFormat.getTimeFormat(this).format(g.at), came), icon(g.pkg)) {
                    val taught = r.learned.slots.filter { it.told && it.pkg == g.pkg }.minByOrNull { Math.abs(it.centre - minute) }
                    if (g.why == null && taught != null) askAbout(taught, sure = true) // yours: to take back, not to skip
                    // a guess about its hours looks three hours ahead
                    else askAbout(g.pkg, Habits.Skip(g.pkg, g.why ?: Habits.Why.TIME, Habits.EVERY_DAY, minute, minute, (minute + if (g.why == null) 60 else 180) % 1440), words)
                }
            }
        }

        if (r.learned.watching.isNotEmpty() || r.learned.nearly.isNotEmpty()) {
            page.heading(R.string.routine_watching)
            val c = page.card()
            for (s in r.learned.watching) page.row(c, name(s.pkg), whenText(this, s) + "\n" + getString(if (s.doubted) R.string.routine_doubted else if (someDays(s)) R.string.routine_some else R.string.routine_maybe, s.hits, s.chances), icon(s.pkg), getString(R.string.routine_right), true) { askAbout(s, sure = false) }
            for (f in r.learned.nearly) {
                val first = f.after == Habits.FIRST; val words = if (first) getString(R.string.routine_first) else getString(R.string.routine_after, name(f.after))
                page.row(c, name(f.pkg), words + "\n" + getString(R.string.routine_seen_times, f.hits, f.chances), icon(f.pkg)) { askAbout(f.pkg, Habits.Skip(f.pkg, if (first) Habits.Why.FIRST else Habits.Why.AFTER), words) }
            }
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

        page.heading(R.string.routine_knows)
        val knows = page.card()
        val places = Settings(this).getBoolean(Settings.KEY_LEARN_PLACES) && nickrout.lenslauncher.util.Weather.hasLocation(this)
        page.row(knows, getString(R.string.routine_places), getString(if (places) R.string.routine_places_on else R.string.routine_places_off), null,
            getString(if (places) R.string.search_on else R.string.search_off), places) { learnPlaces(!places) }
        val calendar = androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.READ_CALENDAR) == android.content.pm.PackageManager.PERMISSION_GRANTED
        page.row(knows, getString(R.string.routine_others), getString(R.string.routine_others_line, if (calendar) getString(R.string.routine_others_events) else ""))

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
        else b.setPositiveButton(R.string.routine_yes) { _, _ -> if (someDays(s)) pickDays(s.pkg, s) else tell { Suggestions.teach(this, s.pkg, s.days, s.from, s.to) } }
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

    private fun whyText(why: Habits.Why?): String = when (why) {
        null, Habits.Why.TIME -> getString(R.string.why_time)
        Habits.Why.AFTER -> getString(R.string.why_after)
        Habits.Why.FIRST -> getString(R.string.why_first)
        Habits.Why.HEADPHONES -> getString(R.string.routine_headphones)
        Habits.Why.CHARGING -> getString(R.string.routine_charger)
        else -> triggerText(why, "")
    }

    private fun skipText(k: Habits.Skip): String = when (k.why) {
        Habits.Why.TIME -> whenText(this, Habits.Slot(k.pkg, k.centre, 10, k.days, 0, 0, 0.0, k.from, k.to))
        Habits.Why.FIRST -> getString(R.string.routine_first)
        Habits.Why.AFTER -> getString(R.string.why_after)
        Habits.Why.HEADPHONES -> getString(R.string.routine_headphones)
        Habits.Why.CHARGING -> getString(R.string.routine_charger)
        else -> triggerText(k.why, "")
    }

    private fun triggerText(why: Habits.Why, about: String): String = when (why) {
        Habits.Why.DEVICE -> if (about.isEmpty()) getString(R.string.routine_headphones) else getString(R.string.routine_device, about)
        Habits.Why.EVENT -> if (about.isEmpty()) getString(R.string.routine_event_any) else getString(R.string.routine_event, about)
        Habits.Why.CALL -> getString(R.string.routine_call)
        Habits.Why.PLACE -> if (about.isEmpty()) getString(R.string.why_place) else getString(R.string.routine_place, about)
        Habits.Why.BACK -> getString(R.string.why_back)
        Habits.Why.PHASE -> getString(R.string.why_phase)
        Habits.Why.DAYS -> getString(R.string.why_days)
        Habits.Why.NOTICE -> getString(R.string.why_notice)
        else -> getString(R.string.why_missed)
    }

    private var askedPlaceAt = 0L

    private fun learnPlaces(on: Boolean) {
        if (on && !nickrout.lenslauncher.util.Weather.hasLocation(this)) {
            askedPlaceAt = android.os.SystemClock.elapsedRealtime()
            androidx.core.app.ActivityCompat.requestPermissions(this, arrayOf(android.Manifest.permission.ACCESS_COARSE_LOCATION), ASK_PLACE)
            return
        }
        tell { Suggestions.setLearnPlaces(this, on) }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != ASK_PLACE || permissions.isEmpty()) return
        if (nickrout.lenslauncher.util.Weather.hasLocation(this)) tell { Suggestions.setLearnPlaces(this, true) }
        else if (android.os.Build.VERSION.SDK_INT >= 23 && !shouldShowRequestPermissionRationale(permissions[0]) && android.os.SystemClock.elapsedRealtime() - askedPlaceAt < 500L) {
            // refused for good: Android answers at once, without asking (a question put away by hand takes longer). Its own page then
            startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$packageName")))
        }
    }

    // ---- things it noticed (util/Notices.kt): a row each, a tap asks, nothing happens without a yes

    private fun idOf(pkg: String): String? = nickrout.lenslauncher.AppsSingleton.getInstance().apps.orEmpty().firstOrNull { it.packageName.toString() == pkg }
        ?.let { AppPersistent.generateIdentifier(pkg, it.name.toString()) }

    private fun showNoticed(apps: Set<String>) {
        if (noticed.isEmpty()) return
        page.heading(R.string.noticed)
        val c = page.card()
        for (n in noticed) {
            val first = n.pkgs.firstOrNull().orEmpty()
            when (n.kind) {
                Notices.Kind.FLICK_ON -> notice(c, n, getString(R.string.noticed_flick_on, n.a), getString(R.string.noticed_flick_on_line, n.pkgs.joinToString(", ") { name(it) }), first, R.string.noticed_flick_on_do) {
                    val ids = n.pkgs.mapNotNull { idOf(it) }
                    if (ids.size == n.pkgs.size) { // the apps are still being read just after a start: nothing half done
                        Flick.setApps(Settings(this), ids)
                        Settings(this).save(Settings.KEY_FLICK, true)
                        startActivity(Intent(this, FlickActivity::class.java)) // to try it with your own thumb
                    }
                }
                Notices.Kind.FLICK_SWAP -> {
                    val last = n.pkgs[1]
                    val how = when { n.b >= 15 -> getString(R.string.noticed_times, Math.round(n.b / 10f)); n.b >= 7 -> getString(R.string.noticed_once); else -> getString(R.string.noticed_rarely) }
                    notice(c, n, getString(R.string.noticed_flick_swap, name(first), n.a), if (last.isEmpty()) getString(R.string.noticed_flick_free_line, name(first))
                        else getString(R.string.noticed_flick_swap_line, name(last), how, name(first)), first, if (last.isEmpty()) R.string.noticed_flick_free_do else R.string.noticed_flick_swap_do) {
                        val s = Settings(this); val now = Flick.apps(s).toMutableList()
                        val at = now.indexOfFirst { it.substringBeforeLast('-', "") == last }
                        val id = idOf(first)
                        if (at >= 0 && id != null) { now[at] = id; Flick.setApps(s, now) }
                        onResume()
                    }
                }
                Notices.Kind.WRONG -> notice(c, n, getString(R.string.noticed_wrong, n.a), getString(R.string.noticed_wrong_line), "", R.string.noticed_wrong_do) { startActivity(Intent(this, ThumbTestActivity::class.java)) }
                Notices.Kind.OLD -> notice(c, n, getString(R.string.noticed_old, n.a), getString(R.string.noticed_old_line), "", R.string.noticed_old_do) { hideOld(n) }
                Notices.Kind.PEAK -> notice(c, n, getString(R.string.noticed_peak, name(first)), getString(R.string.noticed_peak_line, n.b, hour(n.a), hour(n.a + 3)), first, R.string.noticed_peak_do) {
                    startActivity(Intent(this, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_FIND, "setting_focus"))
                }
            }
        }
    }

    private fun hour(h: Int) = nickrout.lenslauncher.util.Answers.clockText(h % 24, 0).replace(":00", "")

    private fun notice(card: android.widget.LinearLayout, n: Notices.Notice, title: String, line: String, pkg: String, action: Int, act: () -> Unit) {
        page.row(card, title, line, if (pkg.isEmpty()) null else icon(pkg), getString(action), true) {
            AlertDialog.Builder(this).setTitle(title).setMessage(line)
                .setPositiveButton(action) { _, _ -> act() }
                .setNegativeButton(R.string.noticed_not_now) { _, _ -> Notices.dismiss(this, n); onResume() }
                .show()
        }
    }

    /** The apps not opened for months, longest ago first. None is ticked for you: it can be most of a phone. */
    internal fun hideOld(n: Notices.Notice) {
        val list = n.pkgs.map { it to name(it) }
        val on = BooleanArray(list.size)
        val d = AlertDialog.Builder(this).setTitle(getString(R.string.noticed_old, list.size))
            .setMultiChoiceItems(list.map { it.second }.toTypedArray(), on) { _, i, yes -> on[i] = yes }
            .setNegativeButton(android.R.string.cancel, null)
            .setNeutralButton(R.string.noticed_old_all, null)
            .setPositiveButton(R.string.noticed_old_hide) { _, _ ->
                val gone = list.filterIndexed { i, _ -> on[i] }.map { it.first }.toSet()
                if (gone.isEmpty()) return@setPositiveButton
                for (a in nickrout.lenslauncher.AppsSingleton.getInstance().apps.orEmpty()) if (a.packageName.toString() in gone) AppPersistent.setAppVisibility(a.packageName.toString(), a.name.toString(), false)
                sendBroadcast(Intent(this, nickrout.lenslauncher.background.BroadcastReceivers.AppsVisibilityChangedReceiver::class.java))
                Notices.dismiss(this, n)
                android.widget.Toast.makeText(this, getString(R.string.noticed_old_done, gone.size), android.widget.Toast.LENGTH_LONG).show()
                onResume()
            }.show()
        d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener { // stays open, so you can take some off again
            for (i in on.indices) { on[i] = true; d.listView.setItemChecked(i, true) }
        }
    }

    // the apps it must not learn from: ticks, a search box, the ticked ones on top
    private fun pickLeftOut(apps: Set<String>, now: Set<String>) {
        val d = resources.displayMetrics.density
        val ticked = now.toMutableSet()
        val all = apps.filter { it != packageName }.map { name(it) to it }.sortedWith(compareBy({ it.second !in now }, { it.first.lowercase() }))
        var shown = all
        val list = android.widget.ListView(this).apply { choiceMode = android.widget.ListView.CHOICE_MODE_MULTIPLE; divider = null; id = R.id.focus_pick_list }
        fun fill(q: String) {
            shown = if (q.isBlank()) all else SearchMatch.best(all, q.trim().lowercase()) { it.first }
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
        // every app with its icon, and a search box: the list can be long
        val d = resources.displayMetrics.density
        var shown = list
        val rows = object : android.widget.BaseAdapter() {
            override fun getCount() = shown.size
            override fun getItem(i: Int) = shown[i]
            override fun getItemId(i: Int) = i.toLong()
            override fun getView(i: Int, old: android.view.View?, parent: android.view.ViewGroup): android.view.View {
                val v = old ?: layoutInflater.inflate(R.layout.item_app_list_row, parent, false)
                v.findViewById<android.widget.TextView>(R.id.app_row_name).text = shown[i].first
                v.findViewById<android.widget.ImageView>(R.id.app_row_icon).setImageDrawable(icon(shown[i].second))
                return v
            }
        }
        val search = android.widget.EditText(this).apply {
            hint = getString(R.string.app_list_search_hint, list.size)
            isSingleLine = true
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: android.text.Editable?) {
                    val q = s.toString().trim().lowercase()
                    shown = if (q.isEmpty()) list else SearchMatch.best(list, q) { it.first }
                    rows.notifyDataSetChanged()
                }
            })
        }
        val apps = android.widget.ListView(this).apply { divider = null; adapter = rows; id = R.id.focus_pick_list }
        val dialog = AlertDialog.Builder(this).setTitle(R.string.routine_teach_app)
            .setView(android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                setPadding((20 * d).toInt(), (8 * d).toInt(), (12 * d).toInt(), 0)
                addView(search)
                addView(apps, android.widget.LinearLayout.LayoutParams(-1, 0, 1f))
            })
            .setNegativeButton(android.R.string.cancel, null).show()
        apps.setOnItemClickListener { _, _, i, _ -> val pkg = shown[i].second; dialog.dismiss(); pickDays(pkg) }
    }

    // [hours]: its time is known, only which days it is on is not
    private fun pickDays(pkg: String, hours: Habits.Slot? = null) {
        val s = DateFormatSymbols()
        val first = (Calendar.getInstance().firstDayOfWeek + 5) % 7
        val order = (0..6).map { (first + it) % 7 }
        val on = BooleanArray(7) { hours == null }
        val d = AlertDialog.Builder(this).setTitle(getString(R.string.routine_teach_days, name(pkg)))
            .setMultiChoiceItems(order.map { s.weekdays[if (it == 6) 1 else it + 2] }.toTypedArray(), on) { dialog, i, yes ->
                on[i] = yes
                (dialog as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = on.any { it } // no day at all is no habit
            }
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.routine_next) { _, _ ->
                val days = order.indices.filter { on[it] }.fold(0) { set, i -> set or (1 shl order[i]) }
                if (hours != null) tell { Suggestions.teach(this, pkg, days, hours.from, hours.to) }
                else pickTime(R.string.routine_teach_from, 8 * 60) { from ->
                    pickTime(R.string.routine_teach_to, (from + 60) % 1440) { to -> taught(pkg, days, from, to) }
                }
            }.create()
        d.show()
        d.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = on.any { it }
    }

    private fun pickTime(title: Int, at: Int, then: (Int) -> Unit) {
        // Android's own clock dialog leaves its title out, and without one "from" and "until" look the same
        @Suppress("DEPRECATION")
        val clock = android.widget.TimePicker(this).apply { setIs24HourView(DateFormat.is24HourFormat(context)); currentHour = at / 60; currentMinute = at % 60; setPadding(0, (12 * resources.displayMetrics.density).toInt(), 0, 0) }
        AlertDialog.Builder(this).setTitle(title).setView(clock).setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                clock.clearFocus() // a number being typed counts too
                @Suppress("DEPRECATION") then(clock.currentHour * 60 + clock.currentMinute)
            }.show()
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
        private const val ASK_PLACE = 61

        /** Packages with an app on home: a hidden app never glows. */
        fun appsOnHome(c: Context): Set<String> = c.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .filter { AppPersistent.getAppVisibility(it.activityInfo.packageName, it.activityInfo.name) }.map { it.activityInfo.packageName }.toSet()

        /** "Still learning: day 12 of 14. The first ring can come on Saturday 26 December." */
        @JvmStatic
        fun stillLearning(c: Context, l: Suggestions.Learning): String = c.getString(R.string.suggestions_learning, l.day, nickrout.lenslauncher.util.Clues.MIN_DAYS,
            DateFormat.format(DateFormat.getBestDateTimePattern(java.util.Locale.getDefault(), "EEEEdMMMM"), l.firstAt))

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

        // on less than half of all days: "every day" would be a lie
        private fun someDays(s: Habits.Slot) = s.days == Habits.EVERY_DAY && s.hits * 2 < s.chances

        fun whenText(c: Context, s: Habits.Slot): String {
            fun clock(m: Int) = DateFormat.getTimeFormat(c).format(Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, m / 60); set(Calendar.MINUTE, m % 60) }.time)
            val days = if (someDays(s)) c.getString(R.string.routine_some_days) else daysText(c, s.days)
            return if (s.loose) c.getString(R.string.routine_between, days, clock(s.from), clock(s.to))
            else c.getString(R.string.routine_around, days, clock(s.centre))
        }
    }
}
