package nickrout.lenslauncher.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import nickrout.lenslauncher.AppsSingleton
import nickrout.lenslauncher.R
import nickrout.lenslauncher.model.App
import nickrout.lenslauncher.util.Flick
import nickrout.lenslauncher.util.Settings
import nickrout.lenslauncher.util.SettingsMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

/** Choosing the flick apps from every app there is, and asking the settings search how to do things. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-night-xhdpi", application = PlainApp::class)
class PickAndFindTest {
    private val c get() = RuntimeEnvironment.getApplication()
    private val s get() = Settings(c)
    private fun idle(ms: Long = 500) = Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun draw(v: View, name: String) {
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); val k = Canvas(b); k.drawColor(Color.rgb(13, 13, 14)); v.draw(k)
        File("build/pictures").apply { mkdirs() }.resolve("$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Before
    fun someApps() {
        val names = listOf("Phone", "Camera", "Messages", "Clock", "Maps", "Music", "Notes", "Photos", "Weather", "Wallet", "Calculator", "Calendar", "Files", "Gmail", "Browser", "Zoom")
        val apps = ArrayList<App>(); val icons = ArrayList<Bitmap>()
        for ((i, n) in names.withIndex()) {
            apps += App().apply { label = n; packageName = "p.${n.lowercase()}"; name = "a"; installDate = 0L; id = i }
            icons += Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888).also { b -> Canvas(b).drawCircle(48f, 48f, 46f, android.graphics.Paint(1).apply { color = Color.HSVToColor(floatArrayOf(i * 47f % 360, 0.6f, 0.9f)) }) }
        }
        AppsSingleton.getInstance().apps = apps; AppsSingleton.getInstance().appIcons = icons
        s.apply { save(Settings.KEY_WALKTHROUGH_DONE, true); save(Settings.KEY_NIGHT_MODE, 2) }
    }

    private fun id(n: String) = "p.${n.lowercase()}-a"
    private fun three() = Flick.apps(s)
    private lateinit var ctl: org.robolectric.android.controller.ActivityController<FocusRowPickActivity>

    private fun picker(direction: Int?): FocusRowPickActivity {
        val i = Intent(c, FocusRowPickActivity::class.java); if (direction != null) i.putExtra(FocusRowPickActivity.EXTRA_FLICK, direction)
        ctl = Robolectric.buildActivity(FocusRowPickActivity::class.java, i).setup(); repeat(2) { idle() }; return ctl.get()
    }

    /** Type the name, tap the row, clear the box: what a person does. */
    private fun FocusRowPickActivity.choose(name: String) {
        val box = findViewById<EditText>(R.id.focus_pick_search); box.setText(name); repeat(2) { idle() }
        val list = findViewById<RecyclerView>(R.id.focus_pick_list)
        val row = (0 until list.childCount).map { list.getChildAt(it) }.first { it.findViewById<TextView>(R.id.focus_row_name)?.text == name }
        row.performClick(); box.setText(""); repeat(2) { idle() }
    }

    private fun FocusRowPickActivity.place(i: Int) = findViewById<LinearLayout>(R.id.focus_pick_places).getChildAt(i)

    @Test
    fun anyAppCanBeFlickedTo() {
        s.save(Settings.KEY_FLICK, true); Flick.setApps(s, listOf("", "", ""))
        val a = picker(0); assertEquals(3, a.findViewById<LinearLayout>(R.id.focus_pick_places).childCount)
        a.choose("Phone"); assertEquals(listOf(id("Phone"), "", ""), three()); assertTrue("on to the next empty one", a.place(1).isSelected)
        a.choose("Camera"); a.choose("Maps"); assertEquals(listOf(id("Phone"), id("Camera"), id("Maps")), three())
        draw(a.window.decorView, "flick-picker")
        // all three taken: nothing is greyed out, the app you tap replaces the one in the marked place
        a.place(1).performClick(); idle(); assertTrue(a.place(1).isSelected)
        a.choose("Notes"); assertEquals(listOf(id("Phone"), id("Notes"), id("Maps")), three())
        // one that is on another direction already: the two change places, never the same app twice
        a.choose("Phone"); assertEquals(listOf(id("Notes"), id("Phone"), id("Maps")), three())
        // turned round, the marked place stays marked
        val b = android.os.Bundle(); a.place(2).performClick(); ctl.saveInstanceState(b)
        ctl = Robolectric.buildActivity(FocusRowPickActivity::class.java, a.intent).setup(b); repeat(2) { idle() }; assertTrue(ctl.get().place(2).isSelected)
        // out one by one: tap the marked one. With nothing left it is off, and home knows
        val z = ctl.get(); z.place(2).performClick(); assertEquals(listOf(id("Notes"), id("Phone"), ""), three()); assertNotNull(Flick.thumb(s))
        z.place(1).performClick(); z.place(1).performClick(); z.place(0).performClick(); z.place(0).performClick(); assertEquals(listOf("", "", ""), three())
        assertFalse(s.getBoolean(Settings.KEY_FLICK)); assertNull(Flick.thumb(s))
        assertTrue("the focus row is left alone", s.focusRowPicked().isEmpty())
        // taken out to put another in: still on, as it was
        z.choose("Zoom"); assertTrue(s.getBoolean(Settings.KEY_FLICK)); assertTrue(id("Zoom") in three())
        // it was off: choosing does not switch it on by itself
        s.save(Settings.KEY_FLICK, false); val y = picker(1); y.choose("Wallet"); assertFalse(s.getBoolean(Settings.KEY_FLICK)); assertEquals(id("Wallet"), three()[1])
        // Android stopped the app behind it: no apps yet, so it steps back instead of falling over
        AppsSingleton.getInstance().apps = ArrayList(); assertTrue(picker(2).isFinishing); assertEquals(id("Wallet"), three()[1])
    }

    @Test
    fun theFocusRowStillPicksItsOwn() {
        s.save(Settings.KEY_FLICK, true); Flick.setApps(s, listOf(id("Phone"), "", ""))
        val a = picker(null); val max = s.focusRowSize()
        for (n in listOf("Gmail", "Zoom", "Files", "Clock", "Music", "Notes").take(max)) a.choose(n)
        assertEquals(max, s.focusRowPicked().size); a.choose("Wallet"); assertEquals("full", max, s.focusRowPicked().size); assertFalse(id("Wallet") in s.focusRowPicked())
        assertEquals(listOf(id("Phone"), "", ""), three())
    }

    private fun started(): Intent? { var last: Intent? = null; while (true) last = Shadows.shadowOf(c).nextStartedActivity ?: return last }

    @Test
    fun askingTakesYouThere() {
        s.save(Settings.KEY_FLICK, false)
        val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get(); repeat(3) { idle() }
        val box = a.findViewById<EditText>(R.id.settings_search); val list = a.findViewById<ListView>(R.id.settings_search_results)
        fun ask(q: String, picture: String? = null): Intent? {
            started(); box.setText(q); repeat(2) { idle() }; if (picture != null) draw(a.window.decorView, picture)
            list.performItemClick(list.adapter.getView(0, null, list), 0, 0L); repeat(3) { idle() }; return started()
        }
        val tour = WalkthroughActivity::class.java.name
        ask("where is the intro", "ask-intro")!!.let { assertEquals(tour, it.component!!.className); assertEquals(0, it.getIntExtra(WalkthroughActivity.EXTRA_PAGE, 0)) }
        ask("how do i lock my phone", "ask-lock")!!.let { assertEquals(tour, it.component!!.className); assertEquals(3, it.getIntExtra(WalkthroughActivity.EXTRA_PAGE, 0)) }
        ask("how do i choose the flick apps", "ask-flick").let { assertNull("the row itself, on its page", it) }
        val f = a.supportFragmentManager.fragments.filterIsInstance<SettingsFragment>().first { it.page == SettingsFragment.PAGE_CONTROLS }.requireView()
        assertEquals("off: no apps to choose yet, the switch is shown instead", View.GONE, f.findViewById<View>(R.id.layout_flick_apps).visibility)
        // on: the row says who is where and opens the picker
        s.save(Settings.KEY_FLICK, true); Flick.setApps(s, listOf(id("Phone"), "", id("Maps")))
        val b = Robolectric.buildActivity(SettingsActivity::class.java).setup().get(); repeat(3) { idle() }
        val g = b.supportFragmentManager.fragments.filterIsInstance<SettingsFragment>().first { it.page == SettingsFragment.PAGE_CONTROLS }.requireView()
        val row = g.findViewById<View>(R.id.layout_flick_apps); assertEquals(View.VISIBLE, row.visibility)
        assertEquals("Up: Phone\nTo the left: Maps", g.findViewById<TextView>(R.id.text_view_flick_apps).text.toString())
        // Android stopped the app behind it: the names come as soon as the apps have
        val apps = AppsSingleton.getInstance().apps; AppsSingleton.getInstance().apps = ArrayList(); f.findViewById<TextView>(R.id.text_view_flick_apps).text = c.getString(R.string.flick_apps_none)
        AppsSingleton.getInstance().apps = apps; a.supportFragmentManager.fragments.filterIsInstance<SettingsFragment>().forEach { it.showChosenApps() }
        assertEquals("Up: Phone\nTo the left: Maps", f.findViewById<TextView>(R.id.text_view_flick_apps).text.toString())
        started(); row.performClick(); assertEquals(FocusRowPickActivity::class.java.name, started()!!.component!!.className)
        // every answer opens a page of the tour that exists
        for ((k, h) in SettingsMatch.HELP) { val t = Robolectric.buildActivity(WalkthroughActivity::class.java, Intent(c, WalkthroughActivity::class.java).putExtra(WalkthroughActivity.EXTRA_PAGE, h.page)).setup().get(); idle(100)
            assertEquals(k, h.page, WalkthroughActivity::class.java.getDeclaredField("page").apply { isAccessible = true }.getInt(t)); t.finish() }
    }
}
