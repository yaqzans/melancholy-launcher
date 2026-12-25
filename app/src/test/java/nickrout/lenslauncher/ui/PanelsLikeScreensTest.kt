package nickrout.lenslauncher.ui

import android.content.Intent
import android.graphics.Bitmap
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import androidx.core.view.WindowCompat
import androidx.recyclerview.widget.RecyclerView
import nickrout.lenslauncher.AppsSingleton
import nickrout.lenslauncher.R
import nickrout.lenslauncher.model.App
import nickrout.lenslauncher.model.AppPersistent
import nickrout.lenslauncher.util.Settings
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers
import java.time.Duration

/** The app list and the widgets were screens of their own until 3.2.4. What Android did for them then, home has to do now. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-night-xhdpi", application = PlainApp::class)
class PanelsLikeScreensTest {
    private val c get() = RuntimeEnvironment.getApplication()
    private val s get() = Settings(c)
    private fun idle(ms: Long = 400) = Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun until(what: String, ok: () -> Boolean) { repeat(100) { idle(60); if (ok()) return; Thread.sleep(15) }; fail("never: $what") }
    private fun all(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList()
    private fun started(): Intent? { var last: Intent? = null; while (true) last = Shadows.shadowOf(c).nextStartedActivity ?: return last }
    private lateinit var ctl: org.robolectric.android.controller.ActivityController<HomeActivity>

    @Before
    fun someApps() {
        val names = listOf("Camera", "Clock", "Instagram", "Maps", "Notes", "Zoom"); val apps = ArrayList<App>(); val icons = ArrayList<Bitmap>()
        for ((i, n) in names.withIndex()) { apps += App().apply { label = n; packageName = "p.${n.lowercase()}"; name = "a"; installDate = 0L; id = i }; icons += Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888) }
        AppsSingleton.getInstance().apps = apps; AppsSingleton.getInstance().appIcons = icons
        s.apply { save(Settings.KEY_WALKTHROUGH_DONE, true); save(Settings.KEY_NIGHT_MODE, 2) }
    }

    private fun home(): HomeActivity { ctl = Robolectric.buildActivity(HomeActivity::class.java).setup(); val a = ctl.get(); until("home") { a.window.decorView.width > 0 }; idle(); started(); return a }
    private val HomeActivity.panels get() = ReflectionHelpers.getField<HomePanels>(this, "mPanels")
    private fun HomeActivity.open(side: HomePanels.Side) { panels.open(side); idle(1500); assertTrue(panels.isOpen) }
    private fun HomeActivity.box() = all(window.decorView).filterIsInstance<EditText>().first { it.id == R.id.app_list_search }
    private fun HomeActivity.names(): List<String> { val l = all(window.decorView).filterIsInstance<RecyclerView>().first { it.id == R.id.app_list_recycler }; return (0 until l.childCount).mapNotNull { l.getChildAt(it).findViewById<TextView>(R.id.app_row_name)?.text?.toString() } }

    @Test
    fun theIconsInTheBarsGoWithWhatIsUnderThem() {
        val a = home(); val bars = WindowCompat.getInsetsController(a.window, a.window.decorView)
        ReflectionHelpers.setField(a, "mWallpaperIsLight", true); ReflectionHelpers.setField(a, "mLightWallpaper", null); ReflectionHelpers.callInstanceMethod<Unit>(a, "applyInk")
        assertTrue("dark icons on a light wallpaper", bars.isAppearanceLightStatusBars)
        for (side in HomePanels.Side.entries) {
            a.panels.drag(side, 40f); assertTrue("$side only peeks", bars.isAppearanceLightStatusBars)
            a.open(side); assertFalse("$side is dark: light icons", bars.isAppearanceLightStatusBars); assertFalse(bars.isAppearanceLightNavigationBars)
            ReflectionHelpers.callInstanceMethod<Unit>(a, "applyInk"); assertFalse(bars.isAppearanceLightStatusBars)
            a.panels.close(); idle(1500); assertTrue("$side gone", bars.isAppearanceLightStatusBars); assertTrue(bars.isAppearanceLightNavigationBars)
        }
    }

    @Test
    fun homeKnowsWhatWasDoneInTheList() {
        val a = home(); val lens = a.findViewById<LensView>(R.id.lens_view_apps); fun marked() = ReflectionHelpers.getField<BooleanArray>(lens, "mFavourite").count { it }
        val was = marked(); a.open(HomePanels.Side.APPS)
        a.box().setText("pin zoom"); idle(); a.box().onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH); idle()
        assertEquals("the mark is on home before you are back on it", was + 1, marked())
        all(a.window.decorView).first { it is TextView && it.text.toString() == c.getString(R.string.app_list_undo) && it.isShown }.performClick(); idle(); assertEquals(was, marked())
    }

    @Test
    fun homeMadeAgainKeepsTheListAndWhatWasTyped() {
        s.save(Settings.KEY_AUTO_OPEN, true); val first = home(); first.open(HomePanels.Side.APPS); first.box().setText("zoo"); ctl.recreate(); val a = ctl.get(); assertNotSame(first, a); idle(1500)
        assertTrue("still open", a.panels.isOpen); assertEquals("zoo", a.box().text.toString()); assertEquals(listOf("Zoom"), a.names()); assertNull("nothing opens by itself for being turned", started())
        a.onBackPressedDispatcher.onBackPressed(); idle(1500); assertFalse(a.panels.isOpen)
        ctl.recreate(); idle(1500); assertFalse("closed stays closed", ctl.get().panels.isOpen)
        ctl.get().open(HomePanels.Side.WIDGETS); ctl.recreate(); idle(1500); assertTrue(ctl.get().panels.isOpen)
    }

    @Test
    fun theHomeButtonWinsOverAListComingBack() {
        val a = home(); a.open(HomePanels.Side.APPS); val state = android.os.Bundle(); ctl.pause().saveInstanceState(state).stop().destroy()
        ctl = Robolectric.buildActivity(HomeActivity::class.java).create(state).start().newIntent(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)).resume().visible(); idle(1500); assertFalse(ctl.get().panels.isOpen)
        ctl.pause().stop().destroy(); ctl = Robolectric.buildActivity(HomeActivity::class.java).create(state).start().resume().visible(); idle(1500); assertTrue("without it the list is back", ctl.get().panels.isOpen)
    }

    @Test
    fun nothingOpensByItselfBecauseTheAppsWereReadAgain() {
        s.save(Settings.KEY_AUTO_OPEN, true); val a = home(); a.open(HomePanels.Side.APPS); a.box().setText("zoo"); idle(100); val one = AppsSingleton.getInstance()
        one.apps = ArrayList(one.apps.map { o -> App().apply { label = o.label; packageName = o.packageName; name = o.name; installDate = 0L; id = o.id } }); nickrout.lenslauncher.background.LoadedObservable.getInstance().updateValue(null); idle(2000)
        assertNull(started()); assertEquals("zoo", a.box().text.toString()); assertEquals(listOf("Zoom"), a.names())
    }

    @Test
    fun aMatchDoesNotOpenOnceTheListIsLeaving() {
        s.save(Settings.KEY_AUTO_OPEN, true); val a = home(); a.open(HomePanels.Side.APPS); a.box().setText("zoo"); idle(200); a.panels.close(); idle(330); assertNull("while it slides away", started()); idle(2000); assertNull(started())
        a.open(HomePanels.Side.APPS); a.box().setText("zoo"); idle(700); assertEquals("staying in it still opens it", "p.zoom", started()?.component?.packageName)
    }

    @Test
    fun hidingOneAndShowingAnotherReachesTheList() {
        AppPersistent.setAppVisibility("p.maps", "a", false); val a = home(); a.open(HomePanels.Side.APPS); assertTrue("Maps" !in a.names() && "Notes" in a.names()); a.panels.close(); idle(1500)
        AppPersistent.setAppVisibility("p.maps", "a", true); AppPersistent.setAppVisibility("p.notes", "a", false) // as many hidden as before
        a.open(HomePanels.Side.APPS); assertTrue("${a.names()}", "Maps" in a.names() && "Notes" !in a.names()); AppPersistent.setAppVisibility("p.notes", "a", true)
    }

    @Test
    fun anAppRemovedWhileTheListIsOutLeavesItAtOnce() {
        val a = home(); a.open(HomePanels.Side.APPS); assertTrue("Zoom" in a.names()); val one = AppsSingleton.getInstance()
        one.apps = ArrayList(one.apps.dropLast(1)); one.appIcons = ArrayList(one.appIcons.dropLast(1)); nickrout.lenslauncher.background.LoadedObservable.getInstance().updateValue(null); idle()
        assertTrue("${a.names()}", "Zoom" !in a.names() && "Notes" in a.names())
    }

    @Test
    fun homeMadeAgainRightAfterAnAppWasOpenedHasNoListOnIt() {
        val a = home(); a.open(HomePanels.Side.APPS); a.box().setText("zoo"); idle(100); a.box().onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH); idle(100); assertEquals("p.zoom", started()?.component?.packageName)
        ctl.recreate(); idle(1500); assertFalse(ctl.get().panels.isOpen)
    }

    @Test
    fun theFocusRowIsNotEmptyBecauseItsAppsAreGone() {
        s.save(Settings.KEY_HOME_STYLE, 3); PinStore.setPinned(c, "p.gone-a", true); s.save(Settings.KEY_FOCUS_ROW_APPS, "p.away-a"); val pm = Shadows.shadowOf(c.packageManager)
        pm.addResolveInfoForIntent(Intent(Intent.ACTION_DIAL), android.content.pm.ResolveInfo().apply { activityInfo = android.content.pm.ActivityInfo().apply { packageName = "p.notes"; name = "x" } })
        for (picks in listOf(false, true)) { s.save(Settings.KEY_FOCUS_ROW_MODE, if (picks) 1 else 0); assertTrue("picks $picks", home().findViewById<ViewGroup>(R.id.focus_row).childCount > 0) }
        PinStore.setPinned(c, "p.gone-a", false)
    }

    @Test
    fun aWidgetThatWasNotReadyIsLookedForAgain() {
        WidgetStore.add(c, 4711); val a = home(); a.open(HomePanels.Side.WIDGETS); val w = ReflectionHelpers.getField<WidgetsPanel>(a.panels, "widgets")
        val column = ReflectionHelpers.getField<ViewGroup>(w, "column")
        fun missing(): List<Int> = ReflectionHelpers.getField(w, "missing")
        assertEquals("its app is updating: not done with it", listOf(4711), missing()); assertEquals("and never forgotten", listOf(4711), WidgetStore.ids(c)); a.panels.close(); idle(1500)
        column.addView(View(a)); a.open(HomePanels.Side.WIDGETS); assertEquals("still gone: the others are not made again for it", 1, column.childCount); a.panels.close(); idle(1500)
        Shadows.shadowOf(android.appwidget.AppWidgetManager.getInstance(c)).addBoundWidget(4711, android.appwidget.AppWidgetProviderInfo().apply { provider = android.content.ComponentName("p.zoom", "W") })
        try { a.open(HomePanels.Side.WIDGETS) } catch (e: Exception) { } // this widget has no layout to show here; that it was tried is the point
        assertTrue("it is back", missing().isEmpty()); WidgetStore.remove(c, 4711)
    }

    @Test
    fun dotsSwitchedOnInASearchResultAskForAccessToo() {
        s.save(Settings.KEY_NOTIFICATION_DOTS, false); home(); val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get(); repeat(4) { idle() }; idle(1000); started()
        a.findViewById<EditText>(R.id.settings_search).setText("notification dots"); repeat(2) { idle(100) }; val l = a.findViewById<ListView>(R.id.settings_search_results)
        val row = (0 until l.adapter.count).map { l.adapter.getView(it, null, l) }.first { r -> all(r).any { it is TextView && it.text.toString() == c.getString(R.string.setting_notification_dots).substringBefore('\n') } }
        all(row).filterIsInstance<androidx.appcompat.widget.SwitchCompat>().single().performClick(); idle()
        assertTrue(s.getBoolean(Settings.KEY_NOTIFICATION_DOTS)); assertEquals(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS, started()?.action); s.save(Settings.KEY_NOTIFICATION_DOTS, false)
    }
}
