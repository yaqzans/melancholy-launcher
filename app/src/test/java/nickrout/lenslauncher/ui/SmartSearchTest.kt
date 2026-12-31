package nickrout.lenslauncher.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import nickrout.lenslauncher.AppsSingleton
import nickrout.lenslauncher.R
import nickrout.lenslauncher.model.App
import nickrout.lenslauncher.util.Changes
import nickrout.lenslauncher.util.Flick
import nickrout.lenslauncher.util.FocusHours
import nickrout.lenslauncher.util.Notices
import nickrout.lenslauncher.util.Settings
import nickrout.lenslauncher.util.SettingsMatch
import nickrout.lenslauncher.util.Suggestions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

/** Both searches on the real screens: they do things, undo them, answer, learn; and the picture of home can be tapped. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-night-xhdpi", application = PlainApp::class)
class SmartSearchTest {
    private val c get() = RuntimeEnvironment.getApplication()
    private val s get() = Settings(c)
    private fun idle(ms: Long = 400) = Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun until(what: String, ok: () -> Boolean) { repeat(100) { idle(60); if (ok()) return; Thread.sleep(15) }; fail("never: $what") }
    private fun all(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList()
    private fun draw(v: View, name: String) {
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); val k = Canvas(b); k.drawColor(Color.rgb(13, 13, 14)); v.draw(k)
        File("build/pictures").apply { mkdirs() }.resolve("$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun started(): Intent? { var last: Intent? = null; while (true) last = Shadows.shadowOf(c).nextStartedActivity ?: return last }

    @Before
    fun someApps() {
        val names = listOf("Phone", "Phone Duel", "Camera", "Messages", "Clock", "Maps", "Music", "Notes", "Photos", "Uber", "Instagram", "Calculator", "Calendar", "Files", "Gmail", "Browser", "Zoom")
        val pkgs = mapOf("Uber" to "com.ubercab", "Instagram" to "com.instagram.android")
        val apps = ArrayList<App>(); val icons = ArrayList<Bitmap>()
        for ((i, n) in names.withIndex()) {
            apps += App().apply { label = n; packageName = pkgs[n] ?: "p.${n.lowercase().replace(" ", "")}"; name = "a"; installDate = 0L; id = i }
            icons += Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888).also { b -> Canvas(b).drawCircle(48f, 48f, 46f, android.graphics.Paint(1).apply { color = Color.HSVToColor(floatArrayOf(i * 47f % 360, 0.6f, 0.9f)) }) }
        }
        AppsSingleton.getInstance().apps = apps; AppsSingleton.getInstance().appIcons = icons
        s.apply { save(Settings.KEY_WALKTHROUGH_DONE, true); save(Settings.KEY_NIGHT_MODE, 2) }
        nickrout.lenslauncher.util.AppWords.forget(c)
        nothingChanged()
    }

    private fun nothingChanged() { Changes.look(c); (Changes::class.java.getDeclaredField("log").apply { isAccessible = true }.get(null) as Changes.Log).steps.clear() }

    private fun home(): HomeActivity { val a = Robolectric.buildActivity(HomeActivity::class.java).setup().get(); until("home") { a.window.decorView.width > 0 }; idle(); started(); return a }

    private inner class Panel(a: HomeActivity) {
        val panel = AppListPanel(a, a, object : LeavePanel { override fun now() {}; override fun down() {} })
        val box: EditText = panel.view.findViewById(R.id.app_list_search)
        private val list: RecyclerView = panel.view.findViewById(R.id.app_list_recycler)
        init { (a.findViewById<ViewGroup>(android.R.id.content)).addView(panel.view, ViewGroup.LayoutParams(-1, -1)); panel.opening(); idle() }
        fun type(q: String): List<String> { box.setText(q); repeat(2) { idle(100) }; return rows().map { v -> (v.findViewById<TextView>(R.id.answer_title) ?: v.findViewById(R.id.app_row_name) ?: v as TextView).text.toString() } }
        fun rows() = (0 until list.childCount).map { list.getChildAt(it) }.sortedBy { it.top }
        fun tap(title: String) { rows().first { v -> all(v).any { it is TextView && it.text.toString() == title } }.performClick(); idle() }
        fun undo() { all(panel.view.rootView).first { it is TextView && it.text.toString() == c.getString(R.string.app_list_undo) && it.isShown }.performClick(); idle() }
        fun line(i: Int) = rows()[i].findViewById<TextView>(R.id.answer_line).text.toString()
    }

    @Test
    fun theAppListDoesThings() {
        val p = Panel(home())
        // said plainly first, done on a tap, taken back on another
        assertEquals("Hide Instagram", p.type("hide insta")[0]); assertTrue("nothing yet", nickrout.lenslauncher.model.AppPersistent.getAppVisibility("com.instagram.android", "a")); draw(p.panel.view, "ask-hide")
        p.tap("Hide Instagram"); assertFalse(nickrout.lenslauncher.model.AppPersistent.getAppVisibility("com.instagram.android", "a")); assertTrue("Instagram" !in p.type("instagram")); assertEquals("Show Instagram again", p.type("unhide instagram")[0]); assertEquals("looked for by its name", "Show Instagram again", p.type("insta")[0])
        p.tap("Show Instagram again"); assertTrue(nickrout.lenslauncher.model.AppPersistent.getAppVisibility("com.instagram.android", "a")); p.undo(); assertFalse(nickrout.lenslauncher.model.AppPersistent.getAppVisibility("com.instagram.android", "a"))
        nickrout.lenslauncher.model.AppPersistent.setAppVisibility("com.instagram.android", "a", true)
        // a flick: the place, whose it was, on and off again
        s.save(Settings.KEY_FLICK, false); Flick.setApps(s, listOf("p.maps-a", "", "p.zoom-a")); nothingChanged()
        assertEquals("Flick to Phone: up", p.type("put phone on flick up")[0]); assertEquals("In place of Maps. Switches Flick to open on.", p.line(0))
        p.tap("Flick to Phone: up"); assertEquals(listOf("p.phone-a", "", "p.zoom-a"), Flick.apps(s)); assertTrue(s.getBoolean(Settings.KEY_FLICK)); p.undo(); assertEquals(listOf("p.maps-a", "", "p.zoom-a"), Flick.apps(s)); assertFalse(s.getBoolean(Settings.KEY_FLICK)); idle(20_000); Changes.look(c); assertNull("undone is undone: ${Changes.last(c)?.was}", Changes.last(c))
        // understood, but nothing to do: it says so
        s.save(Settings.KEY_FLICK, true); Flick.setApps(s, listOf("p.phone-a", "", "")); assertEquals("Phone is like that already", p.type("put phone on flick up")[0]); started(); p.tap("Phone is like that already"); assertEquals("setting_flick_apps", started()!!.getStringExtra(SettingsActivity.EXTRA_FIND))
        s.save(Settings.KEY_JOYSTICK, false); assertTrue(p.type("put maps on flick left")[0].startsWith("The joystick is off")); s.save(Settings.KEY_JOYSTICK, true); assertEquals("Zoom is like that already", p.type("unhide zoom")[0])
        s.save(Settings.KEY_FLICK, false); Flick.setApps(s, listOf("p.maps-a", "", "p.zoom-a"))
        // focus: says so when it switches Focus hours on too
        s.save(Settings.KEY_FOCUS, false); assertTrue(p.type("block instagram")[0].startsWith("Pause Instagram")); assertTrue(p.line(0).endsWith("This also switches Focus hours on")); p.tap("Pause Instagram during Focus hours")
        assertTrue(s.getBoolean(Settings.KEY_FOCUS)); assertEquals(setOf("com.instagram.android"), FocusHours.apps(s)); p.undo(); assertFalse(s.getBoolean(Settings.KEY_FOCUS)); assertTrue(FocusHours.apps(s).isEmpty())
        // without Usage access a limit would do nothing: it asks for that instead
        val ops = c.getSystemService(android.app.AppOpsManager::class.java); fun usage(mode: Int) = Shadows.shadowOf(ops).setMode(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), c.packageName, mode)
        usage(android.app.AppOpsManager.MODE_IGNORED); p.type("limit instagram 30 min"); p.tap("Limit Instagram to 30 min a day"); assertTrue(FocusHours.limits(s).isEmpty()); assertEquals(PermissionsActivity::class.java.name, started()!!.component!!.className)
        usage(android.app.AppOpsManager.MODE_ALLOWED); p.type("limit instagram 45 min"); p.tap("Limit Instagram to 45 min a day"); assertEquals(mapOf("com.instagram.android" to 45), FocusHours.limits(s)); p.undo(); assertTrue(FocusHours.limits(s).isEmpty())
        // a barrier with a code cannot be talked round
        FocusHours.setLimit(s, "com.instagram.android", 30); assertEquals("Take the time limit off Instagram", p.type("remove limit from instagram")[0]); s.save(Settings.KEY_FOCUS_STRENGTH, 2); FocusHours.setCode(s, "1234")
        assertEquals("Instagram is locked by your focus code", p.type("remove limit from instagram")[0]); assertTrue(p.type("limit instagram 2 hours").none { it.startsWith("Limit Instagram") }); assertEquals("stricter is fine", "Limit Instagram to 10 min a day", p.type("limit instagram 10 min")[0])
        p.tap("Limit Instagram to 10 min a day"); assertEquals(10, FocusHours.limits(s).getValue("com.instagram.android")); assertTrue("and there is no way back without the code", all(p.panel.view.rootView).none { it is TextView && it.isShown && it.text.toString() == c.getString(R.string.app_list_undo) }); assertNull(Changes.last(c))
        FocusHours.setLimit(s, "com.instagram.android", 0); s.save(Settings.KEY_FOCUS_STRENGTH, 0); s.save(Settings.KEY_FOCUS_CODE, "")
    }

    @Test
    fun theAppListAnswersAndLearns() {
        val p = Panel(home())
        assertEquals("12 × 7 = 84", p.type("12*7")[0]); draw(p.panel.view, "ask-sum"); p.tap("12 × 7 = 84")
        assertEquals("84", (c.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).primaryClip!!.getItemAt(0).text.toString())
        assertTrue("no clock app here: not offered", p.type("timer 10 min").none { it.startsWith("Timer") })
        // what an app is for
        assertEquals(listOf("Uber"), p.type("taxi").take(1))
        assertTrue("a loose guess only when nothing fits", "Calculator" !in p.type("clo") && "Calculator" in p.type("clt"))
        // settings among the apps, and only when they fit
        p.type("dark mode").let { assertTrue("$it", c.getString(R.string.app_list_in_settings) in it) }; draw(p.panel.view, "ask-setting"); started(); p.tap("Light or dark (settings and panels)"); assertEquals("setting_night_mode", started()!!.getStringExtra(SettingsActivity.EXTRA_FIND))
        p.type("how do i lock the phone"); p.tap("Lock the phone"); assertEquals(WalkthroughActivity::class.java.name, started()!!.component!!.className)
        for (q in listOf("gm", "zoo", "insta", "xyzzy")) assertTrue(q, c.getString(R.string.app_list_in_settings) !in p.type(q))
        assertEquals("nothing at all: the web and the store", 2, p.type("xyzzy").size)
        // what you opened after typing something comes first next time
        assertEquals(listOf("Phone", "Phone Duel"), p.type("pho").take(2)); p.tap("Phone Duel"); assertEquals("Phone Duel", p.type("pho")[0])
        p.type("12*8"); p.panel.closed(); nickrout.lenslauncher.util.AppWords.opened(c, "p.messages-a"); assertEquals("a sum is not a name for the app opened next", "12 × 8 = 96", p.type("12*8")[0])
        // a search that found no app, then the app opened right after: that was meant
        p.type("groupchat"); p.panel.closed(); nickrout.lenslauncher.util.AppWords.opened(c, "p.messages-a"); assertEquals("Messages", p.type("groupchat")[0])
        // one app fits: it still opens by itself, but never while there is something to do or an answer
        started(); s.save(Settings.KEY_AUTO_OPEN, true); for (time in 1..2) { p.type("zoom"); idle(700); assertEquals("time $time", "p.zoom", started()?.component?.packageName); p.type("") }
        p.type("hide zoom"); idle(900); assertNull(started())
    }

    private fun settings(): SettingsActivity = Robolectric.buildActivity(SettingsActivity::class.java).setup().get().also { repeat(4) { idle() } }
    private fun SettingsActivity.type(q: String): ListView { findViewById<EditText>(R.id.settings_search).setText(q); repeat(2) { idle(100) }; return findViewById(R.id.settings_search_results) }
    private fun ListView.row(i: Int) = adapter.getView(i, null, this)
    private fun ListView.tap(i: Int) { performItemClick(row(i), i, 0L); repeat(3) { idle() } }
    private fun View.says() = all(this).filterIsInstance<TextView>().filter { it.visibility == View.VISIBLE && it.text.isNotEmpty() }.map { it.text.toString() }

    @Test
    fun aSettingIsSwitchedWhereItWasFoundAndTakenBack() {
        s.save(Settings.KEY_VIBRATE_APP_LAUNCH, false); s.save(Settings.KEY_USAGE_RINGS, true); nothingChanged(); home(); val a = settings(); idle(1000)
        // its own switch in the result, the real one follows
        val l = a.type("usage rings"); val row = l.row(0); val sw = all(row).filterIsInstance<androidx.appcompat.widget.SwitchCompat>().single(); assertEquals(View.VISIBLE, sw.visibility); assertTrue(sw.isChecked); draw(a.window.decorView, "result-switch")
        sw.performClick(); idle(); assertFalse(s.getBoolean(Settings.KEY_USAGE_RINGS)); idle(9000)
        // undo, by asking and from the menu
        a.type("undo").let { assertEquals("Undo: Usage rings", it.row(0).says()[1]); it.tap(0) }; assertTrue(s.getBoolean(Settings.KEY_USAGE_RINGS)); assertTrue("the switch on the page too", all(a.window.decorView).filterIsInstance<android.widget.CompoundButton>().first { it.id == R.id.switch_usage_rings }.isChecked)
        assertNull("nothing left to undo: ${Changes.last(c)?.was}", Changes.last(c))
        assertEquals("and it says so", c.getString(R.string.do_undo_none), a.type("undo").row(0).says().last())
        s.save(Settings.KEY_HOME_STYLE, 3); idle(); assertNotNull(Changes.last(c)); a.type("undo").tap(0); assertEquals(1, s.homeStyle())
        // a wish, from here as well
        assertEquals(c.getString(R.string.search_do), a.type("hide zoom").row(0).says()[0]); a.type("hide zoom").tap(0); assertFalse(nickrout.lenslauncher.model.AppPersistent.getAppVisibility("p.zoom", "a")); nickrout.lenslauncher.model.AppPersistent.setAppVisibility("p.zoom", "a", true)
        // a word nobody taught it: what is changed next was meant, and next time it knows
        a.type("wobblybits"); assertEquals(1, a.findViewById<ListView>(R.id.settings_search_results).adapter.count); a.type(""); s.save(Settings.KEY_TRAY_LETTERS, !s.getBoolean(Settings.KEY_TRAY_LETTERS)); idle()
        assertEquals("setting_tray_letters", SettingsSearch.search(c, "wobblybits").first().key)
        // but not after a search that did find something
        a.type("dark mode"); a.type(""); s.save(Settings.KEY_VIBRATE_APP_LAUNCH, true); idle(); assertEquals("setting_night_mode", SettingsSearch.search(c, "dark mode").first().key)
    }

    @Test
    fun settingsOpensOnTheOneAskedFor() {
        home()
        val a = Robolectric.buildActivity(SettingsActivity::class.java, Intent(c, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_FIND, "setting_favour_used")).setup().get(); repeat(8) { idle() }
        val f = a.supportFragmentManager.fragments.filterIsInstance<SettingsFragment>().first { it.page == SettingsFragment.PAGE_CONTROLS }.requireView()
        assertEquals("it was folded away under More", View.VISIBLE, f.findViewById<View>(R.id.more_bar).visibility); assertEquals(SettingsFragment.PAGE_CONTROLS, a.findViewById<androidx.viewpager.widget.ViewPager>(R.id.viewpager).currentItem)
    }

    @Test
    fun everythingInThePictureLeadsSomewhere() {
        s.apply { save(Settings.KEY_SHOW_CLOCK, true); save(Settings.KEY_JOYSTICK, true); save(Settings.KEY_GESTURE_PAD, true); save(Settings.KEY_USAGE_RINGS, true); save(Settings.KEY_BOTTOM_LAYOUT, 0) }
        home()
        fun at(x: Float, y: Float, spot: HomePicture.Spot? = null) = HomeActivity.whatIsAt(x, y, spot, 700, 460)
        assertEquals(c.getString(R.string.thing_clock), at(0.5f, 0.08f)!!.title); assertEquals(c.getString(R.string.thing_grid), at(0.5f, 0.5f)!!.title); assertEquals(c.getString(R.string.thing_joystick), at(0.85f, 0.9f)!!.title); assertEquals(c.getString(R.string.thing_pad), at(0.3f, 0.9f)!!.title)
        val names = SettingsMatch.KEYS; val seen = HashSet<String>(); val said = HashSet<String>()
        for (style in listOf(0, 1, 2, 3)) { s.save(Settings.KEY_HOME_STYLE, style); home(); for (spot in listOf(null) + HomePicture.Spot.values()) for (x in 0..6) for (y in 0..6) at(x / 6f, y / 6f, spot)?.let { t -> assertTrue("$spot ${t.keys - names}", names.containsAll(t.keys)); seen += t.keys; said += t.title } }
        assertTrue("$said", c.getString(R.string.thing_focus_row) in said && c.getString(R.string.thing_crosshair) in said && c.getString(R.string.thing_lens) in said)
        assertTrue("marks of their own: $seen", seen.containsAll(listOf("setting_usage_rings", "setting_fav_mark", "setting_show_new_app_tag")))
        // the whole way: tap the clock in the picture, its settings come up, tap one and you are there
        s.save(Settings.KEY_HOME_STYLE, 1); home(); val a = settings(); idle(1500)
        val pic = a.window.decorView.findViewById<HomePictureView>(R.id.home_picture); val frames = pic.getChildAt(0)
        val t = android.os.SystemClock.uptimeMillis(); val phoneLeft = (frames.width - (HomeActivity.pictureWidth(frames.height) + 10 * c.resources.displayMetrics.density + (frames.width - HomeActivity.pictureWidth(frames.height) - 10 * c.resources.displayMetrics.density))) / 2
        for (what in listOf(android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP)) frames.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t + 30, what, phoneLeft + HomeActivity.pictureWidth(frames.height) / 2f, frames.height * 0.09f, 0))
        repeat(2) { idle() }; val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog; assertTrue(dialog.isShowing); draw(dialog.window!!.decorView, "thing-clock")
        assertTrue(dialog.listView.adapter.getView(0, null, dialog.listView).let { it as View }.says().contains("Show clock and date") || dialog.listView.adapter.count >= 3)
        draw(a.window.decorView, "settings-top")
    }

    @Test
    fun itSaysWhatItNoticed() {
        val a = Robolectric.buildActivity(RoutineActivity::class.java).setup().get(); idle()
        // the page gathers its own first, and on a busy computer that ended after this list was put in
        Thread.getAllStackTraces().keys.filter { it.name == "routine" }.forEach { it.join(20_000) }; idle()
        a.noticed = listOf(Notices.Notice(Notices.Kind.FLICK_SWAP, listOf("p.messages", "p.notes"), 14, 5), Notices.Notice(Notices.Kind.OLD, listOf("p.files", "p.zoom"), 2))
        val r = Suggestions.Routine(nickrout.lenslauncher.util.Habits.Learned(emptyList(), emptyList()), emptyList(), 20, 900, null, triggered = listOf(Suggestions.Triggered("p.music", nickrout.lenslauncher.util.Habits.Why.DEVICE, "Buds Pro", 7, 8),
            Suggestions.Triggered("p.clock", nickrout.lenslauncher.util.Habits.Why.PLACE, "8:50 am", 9, 10), Suggestions.Triggered("p.zoom", nickrout.lenslauncher.util.Habits.Why.EVENT, "Class", 6, 8), Suggestions.Triggered("p.notes", nickrout.lenslauncher.util.Habits.Why.CALL, "", 5, 9)))
        a.show(r, setOf("p.messages", "p.notes", "p.files", "p.zoom"), emptyList()); val root = a.window.decorView
        root.measure(View.MeasureSpec.makeMeasureSpec(root.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(root.width * 4, View.MeasureSpec.EXACTLY)); root.layout(0, 0, root.measuredWidth, root.measuredHeight); draw(root, "noticed")
        val said = root.says().joinToString("\n")
        for (x in listOf("You open p.messages 14 times a day", "p.notes has a flick and gets less than once a day", "2 apps you have not opened for 3 months", "After Buds Pro connects", "usually reach around 8:50 am", "Around “Class” in your calendar", "After a phone call", "Learn by place")) assertTrue("$x missing in\n$said", x in said)
        // yes: the two change places
        s.save(Settings.KEY_FLICK, true); Flick.setApps(s, listOf("p.phone-a", "p.notes-a", "p.maps-a")); all(root).first { it is TextView && it.text.toString().startsWith("You open p.messages") }.let { var v: View = it; while (!v.hasOnClickListeners()) v = v.parent as View; v.performClick() }; idle()
        (org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog).getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick(); idle(); assertEquals(listOf("p.phone-a", "p.messages-a", "p.maps-a"), Flick.apps(s))
        // teaching: every app with a search box, then the days, then two clocks that say which is which
        fun latest() = org.robolectric.shadows.ShadowDialog.getLatestDialog()
        a.show(r, setOf("p.messages", "p.notes", "p.files", "p.zoom"), emptyList()); all(root).first { it is TextView && it.text.toString() == c.getString(R.string.routine_teach) }.performClick(); idle()
        latest().let { d -> val apps = d.findViewById<ListView>(R.id.focus_pick_list); assertEquals(4, apps.adapter.count); all(d.window!!.decorView).filterIsInstance<EditText>().single().setText("zoo"); idle(); assertEquals(1, apps.adapter.count); draw(d.window!!.decorView, "teach-app"); apps.performItemClick(apps.adapter.getView(0, null, apps), 0, 0L); idle() }
        for (words in listOf(R.string.routine_teach_from, R.string.routine_teach_to)) { (latest() as androidx.appcompat.app.AlertDialog).getButton(-1).performClick(); idle()
            assertTrue(c.getString(words), all(latest().window!!.decorView).filterIsInstance<TextView>().any { it.text.toString() == c.getString(words) }) }
        draw(latest().window!!.decorView, "teach-clock"); latest().dismiss()
        // forgotten apps: nothing is ticked for you, so a careless yes hides nothing
        fun dialog() = (org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog)
        fun seen(n: String) = nickrout.lenslauncher.model.AppPersistent.getAppVisibility(n, "a")
        val old = Notices.Notice(Notices.Kind.OLD, listOf("p.files", "p.zoom"), 2)
        a.hideOld(old); assertEquals(0, dialog().listView.checkedItemCount); dialog().getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick(); idle(); assertTrue(seen("p.files") && seen("p.zoom"))
        a.hideOld(old); dialog().getButton(android.app.AlertDialog.BUTTON_NEUTRAL).performClick(); assertEquals(2, dialog().listView.checkedItemCount); assertTrue("still open", dialog().isShowing); dialog().listView.let { l -> l.performItemClick(l.adapter.getView(0, null, l), 0, 0L) }
        dialog().getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick(); idle(); assertTrue("kept", seen("p.files")); assertFalse(seen("p.zoom")); nickrout.lenslauncher.model.AppPersistent.setAppVisibility("p.zoom", "a", true)
    }
}
