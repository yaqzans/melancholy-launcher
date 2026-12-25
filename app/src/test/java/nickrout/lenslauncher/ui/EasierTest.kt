package nickrout.lenslauncher.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import nickrout.lenslauncher.AppsSingleton
import nickrout.lenslauncher.R
import nickrout.lenslauncher.model.App
import nickrout.lenslauncher.util.*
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

/** The joystick's help between icons, your speed, the ready-made looks, the tour, and the settings folded under More. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-night-xhdpi", application = PlainApp::class)
class EasierTest {
    private val c get() = RuntimeEnvironment.getApplication()
    private fun idle(ms: Long = 600) = Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun until(what: String, ok: () -> Boolean) { repeat(500) { idle(100); if (ok()) return; Thread.sleep(20) }; fail("never: $what") }
    private fun all(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList()
    private fun draw(v: View, name: String) {
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); val k = Canvas(b); k.drawColor(Color.rgb(13, 13, 14)); v.draw(k)
        File("build/pictures").apply { mkdirs() }.resolve("$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Before
    fun someApps() {
        val apps = ArrayList<App>(); val icons = ArrayList<Bitmap>()
        for (i in 0 until 48) {
            apps += App().apply { label = "${'A' + i * 26 / 48} app $i"; packageName = "p$i"; name = "a"; installDate = 0L; id = i }
            icons += Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888).also { b -> Canvas(b).drawCircle(48f, 48f, 46f, android.graphics.Paint(1).apply { color = Color.HSVToColor(floatArrayOf(i * 37f % 360, 0.6f, 0.9f)) }) }
        }
        AppsSingleton.getInstance().apps = apps; AppsSingleton.getInstance().appIcons = icons
        Settings(c).apply { save(Settings.KEY_WALKTHROUGH_DONE, true); save(Settings.KEY_NIGHT_MODE, 2) }
        used(emptyMap())
    }

    private fun used(opens: Map<String, Int>) {
        fun f(n: String) = UsageTracker::class.java.getDeclaredField(n).apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST") (f("counts").get(null) as HashMap<String, Int>).apply { clear(); putAll(opens) }
        f("maxCount").setInt(null, opens.values.maxOrNull() ?: 0); f("total").setInt(null, opens.values.sum()); f("lastRecompute").setLong(null, System.currentTimeMillis())
    }

    private fun set(v: Any, n: String, x: Any?) = LensView::class.java.getDeclaredField(n).apply { isAccessible = true }.set(v, x)
    private fun get(v: Any, n: String): Any? = LensView::class.java.getDeclaredField(n).apply { isAccessible = true }.get(v)
    private fun home() = Robolectric.buildActivity(HomeActivity::class.java).setup().get().also { a -> until("home") { a.window.decorView.width > 0 }; idle() }

    /** Where the crosshair is, which app is lit: every place around the most used app, icon after icon. */
    @Test
    fun onlyTheEmptySpaceLeans() {
        val a = home(); val lens = a.findViewById<LensView>(R.id.lens_view_apps); val shot = Bitmap.createBitmap(lens.width, lens.height, Bitmap.Config.ARGB_8888)
        val rests = (0 until 48).map { RectF().also { r -> assertTrue(lens.appBounds(it, r)) } }
        val cell = rests[1].centerX() - rests[0].centerX(); val down = rests.first { it.top > rests[0].bottom }.centerY() - rests[0].centerY()
        val star = 20
        fun lit(leaning: Boolean, x: Float, y: Float): Triple<Int, Boolean, RectF?> {
            set(lens, "mSelectIndex", -1); set(lens, "mTouchX", x); set(lens, "mTouchY", y); lens.draw(Canvas(shot))
            return Triple(get(lens, "mSelectIndex") as Int, get(lens, "mLeaned") as Boolean, get(lens, "mRectToSelect") as RectF?)
        }
        val seen = HashMap<Boolean, List<Triple<Int, Boolean, RectF?>>>()
        val spots = (-16..16).flatMap { i -> (-16..16).map { j -> rests[star].centerX() + i * cell / 16 to rests[star].centerY() + j * down / 16 } }
        for (on in listOf(false, true)) {
            Settings(c).save(Settings.KEY_FAVOUR_USED, on); used(mapOf("p$star-a" to 60, "p5-a" to 20, "p7-a" to 20))
            lens.joystickBegin(900f, 1700f, 3f); idle()
            seen[on] = spots.map { (x, y) -> lit(on, x, y) }
            lens.resetLens(); idle()
        }
        val off = seen.getValue(false); val on = seen.getValue(true); var moved = 0
        for ((k, s) in spots.withIndex()) {
            assertFalse("off means nearest", off[k].second)
            assertTrue(on[k].first >= 0)
            val onIcon = off[k].third!!.contains(s.first, s.second)
            if (onIcon) assertEquals("the icon under the crosshair always wins", off[k].first, on[k].first)
            if (off[k].first != on[k].first) { moved++; assertEquals("only towards the one you use", star, on[k].first); assertTrue(on[k].second)
                val d = maxOf(Math.abs(s.first - rests[star].centerX()) / cell, Math.abs(s.second - rests[star].centerY()) / down); assertTrue("never far: $d", d < 0.69f) }
        }
        val before = off.count { it.first == star }; println("LEAN spots lit for the most used app: $before -> ${before + moved} of ${spots.size}")
        assertTrue("it does something", moved > before / 10); assertTrue("but gently", moved < before * 0.6f)
        // moving across the borders without letting go: with the help off it never claims to have helped
        for (on in listOf(false, true)) {
            Settings(c).save(Settings.KEY_FAVOUR_USED, on); lens.joystickBegin(900f, 1700f, 3f); idle(); var helped = 0; var kept = 0
            set(lens, "mSelectIndex", -1)
            for ((x, y) in spots) { val was = get(lens, "mSelectIndex"); set(lens, "mTouchX", x); set(lens, "mTouchY", y); lens.draw(Canvas(shot)); if (get(lens, "mLeaned") as Boolean) helped++; if (was == get(lens, "mSelectIndex")) kept++ }
            assertTrue(kept > 0); assertEquals(on, helped > 0); lens.resetLens(); idle()
        }
        // an app uninstalled mid-reach: the head start stays with its app
        lens.joystickBegin(900f, 1700f, 3f); idle()
        val before2 = AppsSingleton.getInstance().apps; val icons2 = AppsSingleton.getInstance().appIcons
        lens.setApps(ArrayList(before2.drop(1)), ArrayList(icons2.drop(1)))
        val starts = get(lens, "mHeadStart") as FloatArray; assertEquals(47, starts.size); assertEquals(Lean.headStart(60, 100), starts[star - 1]); assertEquals(0f, starts[star])
        lens.setApps(before2, icons2); lens.resetLens(); idle()
        // an app you are holding back gets no help
        set(lens, "mCooling", setOf("p$star")); lens.joystickBegin(900f, 1700f, 3f); idle()
        assertEquals(off.map { it.first }, spots.map { (x, y) -> lit(true, x, y).first })
        lens.resetLens()
    }

    @Test
    fun aWrongAppIsNoticedAndNoNameIsKept() {
        fun reach(at: Long) = Aim.letGo(c, Aim.Try(at, Aim.How.JOYSTICK, 700, Aim.End.OPENED, false, 0f, 0f))
        fun read(): List<Aim.Try> { var r: List<Aim.Try>? = null; Aim.read(c) { r = it }; until("read") { r != null }; return r!! }
        Aim.clear(c); val t = 1_798_000_000_000L
        reach(t); Aim.opened(c, "one-a", t + 5); Aim.backHome(t + 2_000); reach(t + 4_000); Aim.opened(c, "two-a", t + 4_005) // wrong
        Aim.backHome(t + 6_000); reach(t + 7_000); Aim.opened(c, "two-a", t + 7_005) // the same one again: not wrong
        Aim.backHome(t + 60_000); reach(t + 61_000); Aim.opened(c, "three-a", t + 61_005) // stayed a minute
        Aim.backHome(t + 62_000); Aim.opened(c, "four-a", t + 90_000) // back at once, but no other app until later
        Aim.backHome(t + 91_000); Aim.opened(c, "five-a", t + 92_000) // four came from the app list, not the magnifier
        assertEquals(listOf(true, false, false, false), read().map { it.wrong })
        val kept = File(c.filesDir, "aim.csv").readText()
        for (n in listOf("one", "two", "three")) assertFalse(kept.contains(n))
        repeat(Aim.KEEP + 20) { reach(t + 100_000 + it) }
        assertEquals(Aim.KEEP, read().size)
        Aim.clear(c); assertEquals(0, read().size)
    }

    @Test
    fun yourSpeedInPlainWords() {
        val a = Robolectric.buildActivity(SpeedActivity::class.java).setup().get()
        fun words() = all(a.window.decorView).filterIsInstance<TextView>().map { it.text.toString() }
        a.show(emptyList()); assertTrue(words().any { it.startsWith("Open 10 apps") })
        a.show((0 until 60).map { Aim.Try(it.toLong(), if (it % 3 == 0) Aim.How.FINGER else Aim.How.JOYSTICK, 600L + it * 10, if (it == 7) Aim.End.NOTHING else Aim.End.OPENED, it % 10 == 1, 0f, 0f, it == 11) })
        idle(); draw(a.window.decorView, "speed"); println("SPEED ${words()}")
        assertTrue(words().contains("1 of 39")); assertTrue(words().contains("1 time")); assertTrue(words().any { it.endsWith("1 of them was wrong") })
    }

    @Test
    fun everyLookIsItsOwnAndYoursIsNeverLost() {
        val s = Settings(c)
        assertEquals("a new phone wears Everyday", Look.EVERYDAY, Look.current(s)); assertNull(Look.yours(c))
        assertEquals(3, Look.values().map { it.values }.toSet().size)
        Look.use(c, Look.QUIET.values); assertEquals(Look.QUIET, Look.current(s)); assertNull("never had a mix", Look.yours(c))
        s.save(Settings.KEY_FAV_MARK, 2); val mine = Look.now(s); assertNull(Look.current(s)); assertEquals(mine, Look.yours(c))
        for (l in Look.values()) { Look.use(c, l.values); assertEquals(l, Look.current(s)); assertEquals("kept through $l", mine, Look.yours(c)) }
        // one switch flipped on a ready-made look is not a new mix of your own: the real one stays
        Look.use(c, Look.QUIET.values); s.save(Settings.KEY_TRAY_LETTERS, true)
        assertEquals(mine, Look.yours(c)); assertEquals("Quiet, changed a little", LooksView.nameOf(c)); assertEquals(-1, LooksView(c).picked)
        Look.use(c, Look.EVERYDAY.values); assertEquals(mine, Look.yours(c)); assertEquals("Everyday", LooksView.nameOf(c))
        Look.use(c, Look.yours(c)!!); assertNull(Look.current(s)); assertEquals(mine, Look.now(s)); assertEquals("Yours", LooksView.nameOf(c)); assertEquals(0, LooksView(c).picked)
        // your own mix changed further is the one to keep, however small the step
        s.save(Settings.KEY_CLOCK_SUBTITLE, 1); val newer = Look.now(s); Look.use(c, Look.QUIET.values); assertEquals(newer, Look.yours(c))
        // a ready-made look changed a lot is a mix of your own
        s.save(Settings.KEY_TRAY_LETTERS, true); s.save(Settings.KEY_HOME_STYLE, 0); s.save(Settings.KEY_USAGE_RINGS, true); val third = Look.now(s)
        Look.use(c, Look.EVERYDAY.values); assertEquals(third, Look.yours(c))
        assertTrue("goes with Back up settings", android.preference.PreferenceManager.getDefaultSharedPreferences(c).contains(Settings.KEY_OWN_LOOK))
    }

    /** A look picked in the tour, opened from Settings: the switches must not still show the old one. */
    @Test
    fun settingsShowTheLookPickedInTheTour() {
        home(); val ctl = Robolectric.buildActivity(SettingsActivity::class.java).setup(); val a = ctl.get(); repeat(2) { idle() }
        val rings = all(a.window.decorView).first { it.id == R.id.switch_usage_rings } as android.widget.CompoundButton
        assertTrue(rings.isChecked)
        ctl.pause(); Look.use(c, Look.QUIET.values); ctl.resume(); idle()
        assertFalse(rings.isChecked); assertFalse(Settings(c).getBoolean(Settings.KEY_USAGE_RINGS))
        assertEquals("Quiet", (all(a.window.decorView).first { it.id == R.id.text_view_looks } as TextView).text.toString())
    }

    @Test
    fun theTourShowsEveryPageAndPicksALook() {
        // a brand new phone: nothing opened, nothing marked. The row holds what this phone uses for calls, messages, web, camera
        val pm = Shadows.shadowOf(c.packageManager)
        for ((i, n) in listOf(android.content.Intent(android.content.Intent.ACTION_DIAL), android.content.Intent(android.content.Intent.ACTION_SENDTO, android.net.Uri.parse("smsto:")),
            android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://example.com")), android.content.Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE)).withIndex())
            pm.addResolveInfoForIntent(n, android.content.pm.ResolveInfo().apply { activityInfo = android.content.pm.ActivityInfo().apply { packageName = "p${i * 7}"; name = "x" } })
        home()
        val a = Robolectric.buildActivity(WalkthroughActivity::class.java).setup().get(); val root = a.window.decorView
        val looks = a.findViewById<LooksView>(R.id.tour_looks); assertEquals(3, looks.choices.size)
        val art = a.findViewById<WalkthroughArtView>(R.id.tour_art); val action = a.findViewById<TextView>(R.id.tour_action)
        val moments = mapOf(0 to listOf(1.6f, 3.2f, 3.7f), 1 to listOf(1.6f, 2.9f), 2 to listOf(0.9f, 1.4f, 4.4f), 3 to listOf(1.6f, 5.2f, 7.8f, 9.8f), 4 to listOf(2.8f), 6 to listOf(2.8f), 7 to listOf(1.3f, 4.2f))
        for (p in 0..8) {
            idle(); if (p == 5) until("pictures") { all(looks).none { v -> v.javaClass.simpleName == "Cell" && v.javaClass.getDeclaredField("picture").apply { isAccessible = true }.get(v) == null } }
            idle(); assertEquals(p == 5, looks.isShown); assertEquals(p == 2 || p == 4, action.isShown)
            for ((i, m) in (moments[p] ?: listOf(0f)).withIndex()) { art.still = m; draw(root, "tour$p-$i") }
            if (p == 4) { // off until you want it, on with one tap, off with another
                assertFalse(Settings(c).getBoolean(Settings.KEY_PEEK)); action.performClick(); assertTrue(Settings(c).getBoolean(Settings.KEY_PEEK)); assertTrue(Settings(c).getBoolean(Settings.KEY_NOTIFICATION_DOTS))
                action.performClick(); assertFalse(Settings(c).getBoolean(Settings.KEY_PEEK)); Settings(c).save(Settings.KEY_NOTIFICATION_DOTS, false)
            }
            if (p == 5) {
                val quiet = all(looks).first { it.contentDescription?.startsWith("Quiet") == true }; quiet.performClick(); idle(); draw(root, "tour5b")
                assertEquals(Look.QUIET, Look.current(Settings(c))); val row = home().findViewById<ViewGroup>(R.id.focus_row); assertTrue(row.isShown); assertEquals(4, row.childCount)
            }
            a.findViewById<View>(R.id.tour_next).performClick()
        }
        assertTrue(a.isFinishing)
    }

    /** Nothing folded away is out of reach: search opens More by itself, and it stays the way you left it. */
    @Test
    fun searchReachesWhatIsFoldedAway() {
        home()
        val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get(); repeat(3) { idle() }
        val pages = a.supportFragmentManager.fragments.filterIsInstance<SettingsFragment>().associate { it.page to it.requireView() }
        fun box(p: Int, id: Int) = pages.getValue(p).findViewById<View>(id)
        for ((p, id) in listOf(0 to R.id.more_home, 1 to R.id.more_lens, 1 to R.id.more_bar)) assertEquals("folded at first", View.GONE, box(p, id).visibility)
        draw(a.window.decorView, "settings-folded")
        val hits = SettingsSearch.search(c, "last row") + SettingsSearch.search(c, "flick to cancel") + SettingsSearch.search(c, "help between icons") + SettingsSearch.search(c, "gesture haptics")
        for ((key, id) in listOf("setting_last_row" to R.id.more_home, "setting_flick_cancel" to R.id.more_lens, "setting_favour_used" to R.id.more_bar)) {
            val hit = hits.first { it.key == key }
            assertTrue(key, SettingsSearch.reveal(pages.getValue(hit.page), hit)); idle(); assertEquals(key, View.VISIBLE, box(hit.page, id).visibility)
            assertTrue("remembered", SettingsPlace.moreOpen(c, c.resources.getResourceEntryName(id).removePrefix("more_")))
        }
        assertTrue(SettingsSearch.search(c, "show less more").none { it.title == "More" })
        // every setting there is: shown, or hidden by a rule and then something says what to change first
        for (h in SettingsMatch.KEYS.flatMap { k -> SettingsSearch.search(c, k.removePrefix("setting_").replace('_', ' ')) }.distinct().filter { it.page < SettingsSearch.PAGE_APPS && it.key.isNotEmpty() })
            assertTrue(h.key, SettingsSearch.reveal(pages.getValue(h.page), h) || h.key in SettingsMatch.OPENS_WITH)
        // joystick, pad and line all gone: nothing left under More, so no More
        Settings(c).apply { save(Settings.KEY_JOYSTICK, false); save(Settings.KEY_GESTURE_PAD, false); save(Settings.KEY_BOTTOM_LAYOUT, 0) }
        a.supportFragmentManager.fragments.filterIsInstance<SettingsFragment>().forEach { it.showWhatApplies() }
        assertEquals(View.GONE, box(1, R.id.more_bar_open).visibility); assertEquals(View.GONE, box(1, R.id.more_bar).visibility)
    }

    /** Android keeps a font for every letter size it ever drew: a sweep of the magnifier must not make thousands. */
    @Test
    fun lettersUseFewSizes() {
        Settings(c).save(Settings.KEY_TRAY_LETTERS, true)
        for (style in 0..3) for (place in 0..3) {
            Settings(c).apply { save(Settings.KEY_LETTER_STYLE, style); save(Settings.KEY_LETTER_PLACE, place) }
            val lens = home().findViewById<LensView>(R.id.lens_view_apps); val paint = get(lens, "mPaintLetter") as android.graphics.Paint
            lens.joystickBegin(900f, 1700f, 3f); idle(); val sizes = HashSet<Float>(); val r = RectF()
            val measure = LensView::class.java.getDeclaredMethod("measureLetter", RectF::class.java, Int::class.java).apply { isAccessible = true }
            for (w in 300..2400) { r.set(500f, 900f, 500f + w / 10f, 900f + w / 10f); measure.invoke(lens, r, 20); sizes += paint.textSize }
            assertTrue("style $style place $place: ${sizes.size} sizes", sizes.size in 2..400); assertEquals(android.graphics.Paint.HINTING_OFF, paint.hinting)
            lens.resetLens()
        }
    }

    /** A box with one app is as wide as its name and the Edit button need. */
    @Test
    fun aSmallGroupKeepsItsNameClearOfEdit() {
        val a = home(); val lens = a.findViewById<LensView>(R.id.lens_view_apps)
        lens.setOnArrange { }
        val open = LensView::class.java.declaredMethods.first { it.name == "openFolder" }.apply { isAccessible = true }
        for ((n, name) in listOf(1 to "Work", 1 to "University things", 2 to "A name far too long to ever fit across one phone screen, really", 4 to "Four")) {
            val g = FreeLayout.Group(1, name, Color.rgb(224, 100, 58), (0 until n).map { "p$it-a" }.toMutableList())
            open.invoke(lens, g, false); lens.draw(Canvas(Bitmap.createBitmap(lens.width, lens.height, Bitmap.Config.ARGB_8888)))
            val panel = get(lens, "mFolderPanel") as RectF; val edit = get(lens, "mFolderEdit") as RectF
            assertTrue(panel.left >= 0 && panel.right <= lens.width); assertTrue(edit.left > panel.left)
            draw(a.window.decorView, "group-$n-${name.length}"); lens.closeFolder()
        }
    }
}
