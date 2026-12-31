package nickrout.lenslauncher.ui

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import nickrout.lenslauncher.AppsSingleton
import nickrout.lenslauncher.R
import nickrout.lenslauncher.model.App
import nickrout.lenslauncher.util.Settings
import nickrout.lenslauncher.util.Suggestions
import org.junit.After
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
import java.io.File
import java.time.Duration

class PlainApp : android.app.Application() {
    override fun onCreate() { super.onCreate(); 
        // made here, not by the database library: it looks for its tables by reading the build folder, and cannot when that
        // folder's path has a space in it. Phones have no such path
        openOrCreateDatabase("app_persistent.db", MODE_PRIVATE, null).use { db ->
            db.execSQL("CREATE TABLE IF NOT EXISTS APP_PERSISTENT (ID INTEGER PRIMARY KEY AUTOINCREMENT, M_PACKAGE_NAME TEXT, M_NAME TEXT, M_IDENTIFIER TEXT, M_OPEN_COUNT INTEGER, M_ORDER_NUMBER INTEGER, M_APP_VISIBLE INTEGER)")
            db.version = 7
        }
        com.orm.SugarContext.init(this)
    }
    override fun onTerminate() { com.orm.SugarContext.terminate(); super.onTerminate() }
}

/** The real home and settings screens: a photo tried as wallpaper, the picture that scrolls away, what counts as an open. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-night-xhdpi", application = PlainApp::class)
class HomeScreensTest {

    private val c get() = RuntimeEnvironment.getApplication()
    private fun idle() = Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600))
    private fun until(what: String, ok: () -> Boolean) {
        repeat(100) { idle(); if (ok()) return; Thread.sleep(50) }
        fail("never: $what")
    }

    @Before
    fun someApps() {
        val apps = ArrayList<App>(); val icons = ArrayList<Bitmap>()
        for (i in 0 until 90) {
            apps += App().apply { label = "${'A' + i * 26 / 90} app $i"; packageName = "p$i"; name = "a"; installDate = 0L; id = i }
            val b = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
            Canvas(b).drawCircle(48f, 48f, 46f, android.graphics.Paint(1).apply { color = Color.HSVToColor(floatArrayOf(i * 37f % 360, 0.6f, 0.9f)) })
            icons += b
        }
        AppsSingleton.getInstance().apps = apps; AppsSingleton.getInstance().appIcons = icons
        Settings(c).apply { save(Settings.KEY_HOME_STYLE, 1); save(Settings.KEY_WALKTHROUGH_DONE, true); save(Settings.KEY_NIGHT_MODE, 2) }
    }

    private fun draw(v: View, name: String): Bitmap {
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        File("build/pictures").apply { mkdirs() }.resolve("$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return b
    }

    private fun all(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList()
    private fun text(root: View, id: Int) = all(root).first { it is TextView && it.isShown && it.text.toString() == c.getString(id) }

    private fun photo(dark: Boolean): Uri {
        val b = Bitmap.createBitmap(1600, 1200, Bitmap.Config.ARGB_8888)
        val p = android.graphics.Paint().apply { shader = android.graphics.LinearGradient(0f, 0f, 1600f, 1200f,
            if (dark) intArrayOf(0xFF101830.toInt(), 0xFF6A2C50.toInt(), 0xFF201008.toInt()) else intArrayOf(0xFFF6F0E0.toInt(), 0xFFFFFFFF.toInt(), 0xFFE0ECF6.toInt()), null, android.graphics.Shader.TileMode.CLAMP) }
        Canvas(b).apply { drawPaint(p); p.shader = null; p.color = 0xFFFFC060.toInt(); drawCircle(1000f, 420f, 130f, p) }
        val f = File(c.cacheDir, "photo$dark.png"); f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return Uri.fromFile(f)
    }

    private fun touch(v: View, action: Int, x: Float, y: Float, t: Long) = v.dispatchTouchEvent(MotionEvent.obtain(1000L, 1000L + t, action, x, y, 0))

    @Test
    fun aPhotoIsTriedOnAStillHome() {
        val ctl = Robolectric.buildActivity(HomeActivity::class.java, Intent(c, HomeActivity::class.java).putExtra(HomeActivity.EXTRA_WALLPAPER_PREVIEW, photo(true))).setup()
        val a = ctl.get(); val root = a.window.decorView
        until("photo shown") { all(root).any { it is PhotoTouch && it.place != null } }
        val before = draw(root, "wallpaper1")
        val cover = all(root).first { it is PhotoTouch } as PhotoTouch
        assertEquals("covers all of home", listOf(root.width, root.height), listOf(cover.width, cover.height))
        // drag: only the photo moves, and nothing on home reacts
        touch(root, MotionEvent.ACTION_DOWN, 400f, 900f, 0)
        for (k in 1..10) touch(root, MotionEvent.ACTION_MOVE, 400f + k * 25, 900f, k * 16L)
        touch(root, MotionEvent.ACTION_UP, 650f, 900f, 200)
        idle()
        assertTrue("photo followed the finger", cover.place!!.cx < 0.45f)
        val after = draw(root, "wallpaper2")
        assertFalse(before.sameAs(after))
        assertNull("nothing opened", Shadows.shadowOf(a).nextStartedActivity)
        // another photo that cannot be opened: the first one stays where it is
        val broken = File(c.cacheDir, "broken.jpg").apply { writeText("not a picture") }
        HomeActivity::class.java.getDeclaredMethod("startWallpaperPreview", Uri::class.java).apply { isAccessible = true }.invoke(a, Uri.fromFile(broken))
        until("bar ready again") { text(root, R.string.wallpaper_preview_set).isEnabled }
        assertTrue(cover.isAttachedToWindow && cover.place!!.cx < 0.45f)
        // turned or rebuilt: the photo stays where it was put
        val x = cover.place!!.cx
        ctl.recreate()
        val b = ctl.get()
        until("photo back") { all(b.window.decorView).any { it is PhotoTouch && it.place != null } }
        assertEquals(x, (all(b.window.decorView).first { it is PhotoTouch } as PhotoTouch).place!!.cx, 0.02f)
        // Cancel: home as before, back in Settings, nothing set
        text(b.window.decorView, R.string.wallpaper_preview_cancel).performClick()
        idle()
        assertTrue(all(b.window.decorView).none { it is PhotoTouch })
        assertEquals(SettingsActivity::class.java.name, Shadows.shadowOf(b).nextStartedActivity.component!!.className)
    }

    @Test
    fun aLightPhotoGetsDarkLetters() {
        val a = Robolectric.buildActivity(HomeActivity::class.java, Intent(c, HomeActivity::class.java).putExtra(HomeActivity.EXTRA_WALLPAPER_PREVIEW, photo(false))).setup().get()
        until("photo shown") { all(a.window.decorView).any { it is PhotoTouch && it.place != null } }
        val b = draw(a.window.decorView, "wallpaper3")
        assertTrue("no dark edges over it", Color.luminance(b.getPixel(20, 0)) > 0.7f && Color.luminance(b.getPixel(20, b.height - 1)) > 0.7f)
        assertTrue(Color.luminance(a.findViewById<TextView>(R.id.clock_home_time).currentTextColor) < 0.2f)
    }

    /** Every home layout, sideways too, on a dark and a light photo: covered, readable, and nothing answers a touch. */
    @Test
    fun everyLayoutStandsStill() {
        for (style in 0..3) for (free in listOf(false, true)) for (dark in listOf(true, false)) for (side in listOf(false, true)) {
            RuntimeEnvironment.setQualifiers(if (side) "w891dp-h411dp-land-night-xhdpi" else "w411dp-h891dp-port-night-xhdpi")
            Settings(c).apply { save(Settings.KEY_HOME_STYLE, style); save(Settings.KEY_FREE_MODE, free) }
            val what = "style $style free $free dark $dark sideways $side"
            val ctl = Robolectric.buildActivity(HomeActivity::class.java, Intent(c, HomeActivity::class.java).putExtra(HomeActivity.EXTRA_WALLPAPER_PREVIEW, photo(dark))).setup()
            val a = ctl.get(); val root = a.window.decorView
            until(what) { all(root).any { it is PhotoTouch && it.place != null } }
            val cover = all(root).first { it is PhotoTouch } as PhotoTouch
            assertEquals(what, root.width to root.height, cover.width to cover.height)
            assertEquals(what, dark, Color.luminance(a.findViewById<TextView>(R.id.clock_home_time).currentTextColor) > 0.5f)
            for (x in listOf(0.1f, 0.5f, 0.9f)) for (y in listOf(0.3f, 0.6f, 0.95f)) {
                touch(root, MotionEvent.ACTION_DOWN, root.width * x, root.height * y, 0)
                touch(root, MotionEvent.ACTION_UP, root.width * x, root.height * y, 40)
                idle()
            }
            assertNull("$what opened something", Shadows.shadowOf(a).nextStartedActivity)
            assertTrue(what, a.findViewById<LensView>(R.id.lens_view_apps).let { !it.isAdjusting && !it.isFolderOpen })
            ctl.pause().stop().destroy()
        }
    }

    @Test
    fun theHomeButtonLeavesThePhoto() {
        val ctl = Robolectric.buildActivity(HomeActivity::class.java, Intent(c, HomeActivity::class.java).putExtra(HomeActivity.EXTRA_WALLPAPER_PREVIEW, photo(true))).setup()
        val root = ctl.get().window.decorView
        until("photo shown") { all(root).any { it is PhotoTouch && it.place != null } }
        ctl.newIntent(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
        idle()
        assertTrue(all(root).none { it is PhotoTouch })
    }

    @Test
    fun thePictureScrollsAwayWithThePage() {
        val home = Robolectric.buildActivity(HomeActivity::class.java).setup().get()
        until("home laid out") { home.window.decorView.width > 0 }
        val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        val root = a.window.decorView
        until("picture there") { all(root).any { it.id == R.id.home_picture_card && it.isShown } }
        idle(); draw(root, "settings1")
        val card = all(root).first { it.id == R.id.home_picture_card && it.isShown }
        val scroll = generateSequence(card.parent) { it.parent }.first { it is androidx.core.widget.NestedScrollView } as androidx.core.widget.NestedScrollView
        scroll.scrollTo(0, card.bottom + 200)
        idle(); draw(root, "settings2")
        assertFalse("gone after scrolling down", card.getGlobalVisibleRect(android.graphics.Rect()))
        scroll.scrollTo(0, 0); idle()
        assertTrue(card.getGlobalVisibleRect(android.graphics.Rect()))
    }

    @Test
    fun searchShowsWhatEachSettingIsOnAndLearnsYourWord() {
        Settings(c).save(Settings.KEY_USAGE_RINGS, false)
        val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        val root = a.window.decorView; idle()
        val field = a.findViewById<android.widget.EditText>(R.id.settings_search)
        val list = a.findViewById<android.widget.ListView>(R.id.settings_search_results)
        fun rows(q: String): List<List<String>> { field.setText(q); idle(); return (0 until list.adapter.count).map { i -> all(list.adapter.getView(i, null, list)).filterIsInstance<TextView>().filter { it.visibility == View.VISIBLE }.map { it.text.toString() } } }
        assertTrue("${rows("home layout")}", rows("home layout").first().last().startsWith("Tray"))
        rows("usage rings"); assertTrue("its own switch, off", all(list.adapter.getView(0, null, list)).filterIsInstance<android.widget.CompoundButton>().single { it.visibility == View.VISIBLE }.let { !it.isChecked })
        rows("ring"); draw(root, "search")
        assertEquals(listOf(listOf(c.getString(R.string.search_none))), rows("zorblax"))
        rows("home layout zorblax")
        list.performItemClick(null, 0, 0L); idle()
        assertTrue("${rows("zorblax")}", rows("zorblax").first()[1].startsWith("Home layout"))
        field.setText("")
    }

    private fun ringPixels(root: View, name: String): Int {
        val b = draw(root, name); var green = 0
        for (y in 0 until b.height) for (x in 0 until b.width) b.getPixel(x, y).let { if (Color.green(it) == 226 && Color.red(it) == 74) green++ }
        return green
    }

    /** One short ring: up, there for a few seconds, gone by itself; seen only if it had a moment. */
    @Test
    fun theRingComesOnceAndGoes() {
        val a = Robolectric.buildActivity(HomeActivity::class.java).setup().get(); idle()
        val root = a.window.decorView; val lens = a.findViewById<LensView>(R.id.lens_view_apps); var seen = 0
        lens.showSuggestion("p44", null) { seen++ }
        // up, twice off and on again, then it stays
        fun after(ms: Long): Int { // nearly its full green will do: a frame may fall a few milliseconds beside the peak
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms)); val b = draw(root, "ring-blink"); var n = 0
            for (y in 0 until b.height) for (x in 0 until b.width) b.getPixel(x, y).let { if (Math.abs(Color.green(it) - 226) < 25 && Math.abs(Color.red(it) - 74) < 15 && Math.abs(Color.blue(it) - 122) < 20) n++ }
            return n
        }
        assertTrue("up", after(220) > 300)
        repeat(2) { after(230).let { assertTrue("off $it", it < 60) }; after(230).let { assertTrue("on $it", it > 300) } }
        idle(); seen = 0; lens.endSuggestion(); seen = 0
        lens.showSuggestion("p44", null) { seen++ }
        idle(); idle()
        assertTrue(ringPixels(root, "ring-home") > 300)
        assertEquals(0, seen)
        repeat(13) { idle() }
        assertTrue("still there after 9 seconds", ringPixels(root, "ring-home") > 300)
        repeat(2) { idle() }
        assertEquals("gone by itself", 0, ringPixels(root, "ring-gone"))
        assertEquals(1, seen)
        // left at once: not seen, so it may come again
        lens.showSuggestion("p44", null) { seen++ }
        idle(); lens.endSuggestion()
        assertEquals(1, seen); assertEquals(0, ringPixels(root, "ring-gone"))
        // left after a moment: seen
        lens.showSuggestion("p44", null) { seen++ }
        idle(); idle(); idle(); lens.endSuggestion()
        assertEquals(2, seen)
    }

    /** A habit has its ring once a day, an app left out is not even recorded, and the most used can be left out together. */
    @Test
    fun onceADayAndLeftOutMeansLeftOut() {
        Shadows.shadowOf(c.getSystemService(android.app.AppOpsManager::class.java))
            .setMode(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), c.packageName, android.app.AppOpsManager.MODE_ALLOWED)
        Settings(c).save(Settings.KEY_SUGGESTIONS, true)
        Suggestions.forget(c); Thread.sleep(300)
        fun now(): String? { var got: String? = "?"; Suggestions.refresh(c, setOf("mail", "gym")) { got = it }; repeat(60) { idle(); if (got != "?") return got; Thread.sleep(20) }; return got }
        val m = java.util.Calendar.getInstance().let { it.get(java.util.Calendar.HOUR_OF_DAY) * 60 + it.get(java.util.Calendar.MINUTE) }
        val since4 = (m + 1200) % 1440
        org.junit.Assume.assumeTrue("too close to 4 am to teach an hour around now", since4 in 40..1390)
        fun around(p: String) = Suggestions.teach(c, p, 127, (m + 1440 - 30) % 1440, (m + 40) % 1440)
        around("mail")
        assertEquals("mail", now())
        assertEquals("still, until it was seen", "mail", now())
        val first = Suggestions.showing()!!
        around("gym") // something else comes up while the first ring is still there
        assertTrue(now() in setOf("mail", "gym"))
        Suggestions.shown(c, first); Thread.sleep(200)
        assertEquals("the one that was on screen is done, the other is not", "gym", now())
        Suggestions.skip(c, nickrout.lenslauncher.util.Habits.Skip("gym", nickrout.lenslauncher.util.Habits.Why.AFTER), true)
        Suggestions.setLeftOut(c, setOf("gym"))
        assertNull(now())
        @Suppress("UNCHECKED_CAST")
        val opens = Suggestions::class.java.getDeclaredField("opens").apply { isAccessible = true }.get(Suggestions) as MutableMap<String, MutableList<Long>>
        val add = Suggestions::class.java.getDeclaredMethod("addOpen", String::class.java, Long::class.java).apply { isAccessible = true }
        add.invoke(Suggestions, "gym", 5L); add.invoke(Suggestions, "mail", System.currentTimeMillis())
        assertEquals("nothing kept about gym", setOf("mail"), opens.keys)
        assertEquals(setOf("mail"), Suggestions.routine(c, setOf("mail", "gym")).top)
        Suggestions.forget(c); Thread.sleep(300)
        assertEquals("forgetting keeps what you left out", setOf("gym"), Suggestions.routine(c, setOf("mail", "gym")).never)
        Suggestions.setLeftOut(c, emptySet())
    }

    /** A newer version: a line in Settings and a dot on Melancholy's own icon, until it is waved away or switched off. */
    @Test
    fun aNewVersionIsSaidQuietly() {
        val up = nickrout.lenslauncher.util.Updates
        val p = c.getSharedPreferences("updates", 0)
        fun known(v: String?) { p.edit().clear().putString("latest", v).putLong("asked", System.currentTimeMillis()).putLong("tried", System.currentTimeMillis()).commit(); up.refresh(c) }
        val here = c.packageManager.getPackageInfo(c.packageName, 0).versionName!!
        fun note(): View? { val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get(); idle(); return all(a.window.decorView).firstOrNull { it.id == R.id.update_note_open && it.isShown } }
        known(here); assertNull("the same version", note())
        known("99.1.0")
        val line = note() as TextView
        assertTrue(line.text.startsWith("Version 99.1.0 is out")); draw(line.rootView, "update")
        val a = line.context.let { var x = it; while (x is android.content.ContextWrapper && x !is android.app.Activity) x = x.baseContext; x as android.app.Activity }
        line.performClick()
        assertEquals("the release page, whatever the answer said", up.PAGE, Shadows.shadowOf(a).nextStartedActivity.dataString)
        AppsSingleton.getInstance().apps[4].packageName = c.packageName
        val home = Robolectric.buildActivity(HomeActivity::class.java).setup().get(); idle()
        val lens = home.findViewById<LensView>(R.id.lens_view_apps)
        fun dot() = LensView::class.java.getDeclaredMethod("hasNotifDot", Int::class.java).apply { isAccessible = true }.invoke(lens, 4) as Boolean
        assertTrue(dot()); draw(home.window.decorView, "update-home")
        val pages = all(line.rootView).filter { it.id == R.id.update_note_open }
        assertEquals("on Home and on Controls", 2, pages.size)
        all(line.rootView).first { it.id == R.id.update_note_later }.performClick(); idle()
        assertTrue("gone from both", pages.all { (it.parent as View).visibility == View.GONE }); assertFalse(dot())
        // news while Settings is open reaches both
        p.edit().putString("latest", "99.1.5").commit(); up.refresh(c); idle()
        assertTrue(pages.all { (it.parent as View).visibility == View.VISIBLE && (it as TextView).text.contains("99.1.5") })
        up.notNow(c); idle()
        up.refresh(c); assertNull("not mentioned again", up.available(c))
        p.edit().putString("latest", "99.2.0").commit(); up.refresh(c); assertEquals("the next one is", "99.2.0", up.available(c))
        Settings(c).save(Settings.KEY_UPDATE_CHECK, false); up.refresh(c); assertNull("switched off", up.available(c))
        Settings(c).save(Settings.KEY_UPDATE_CHECK, true); known(null)
    }

    @Test
    fun alarmsAndLockScreenAppsAreNotOpens() {
        val usm = c.getSystemService(UsageStatsManager::class.java)
        Shadows.shadowOf(c.getSystemService(android.app.AppOpsManager::class.java))
            .setMode(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), c.packageName, android.app.AppOpsManager.MODE_ALLOWED)
        val s = Shadows.shadowOf(usm)
        fun ev(pkg: String, t: Long, type: Int) = s.addEvent(pkg, t, type)
        val day = 86_400_000L; val now = System.currentTimeMillis()
        for (d in 1..6) {
            val t = now - d * day
            ev("android", t, 16); ev("android", t + 1000, 17)                       // screen off, locked
            ev("clock", t + 60_000, UsageEvents.Event.ACTIVITY_RESUMED)             // the alarm rings
            ev(c.packageName, t + 90_000, UsageEvents.Event.ACTIVITY_RESUMED)       // home, still behind the lock
            ev("android", t + 61_000, 15)                                           // the alarm wakes the screen
            ev("android", t + 91_000, 18)                                           // unlocked
            ev("mail", t + 100_000, UsageEvents.Event.ACTIVITY_RESUMED)             // opened by hand
            ev(c.packageName, t + 200_000, UsageEvents.Event.ACTIVITY_RESUMED)
            ev("android", t + 300_000, 16); ev("android", t + 301_000, 15)          // off and on again before it locked
            ev("maps", t + 310_000, UsageEvents.Event.ACTIVITY_RESUMED)             // still opened by hand
            ev(c.packageName, t + 400_000, UsageEvents.Event.ACTIVITY_RESUMED)
        }
        Suggestions.forget(c); Thread.sleep(300)
        // Forget starts the record now: read the days before by hand
        val f = File(c.filesDir, "suggest_opens.json"); f.delete()
        Suggestions::class.java.getDeclaredField("loaded").apply { isAccessible = true }.setBoolean(Suggestions, false)
        Suggestions::class.java.getDeclaredField("synced").apply { isAccessible = true }.setLong(Suggestions, 0L)
        Suggestions::class.java.getDeclaredField("start").apply { isAccessible = true }.setLong(Suggestions, 0L)
        Suggestions.learned(c, setOf("mail", "clock"))
        @Suppress("UNCHECKED_CAST")
        val opens = Suggestions::class.java.getDeclaredField("opens").apply { isAccessible = true }.get(Suggestions) as Map<String, List<Long>>
        assertEquals(setOf("mail", "maps"), opens.keys)
        assertEquals(6, opens.getValue("maps").size)
        assertEquals(6, opens.getValue("mail").size)
    }
}
