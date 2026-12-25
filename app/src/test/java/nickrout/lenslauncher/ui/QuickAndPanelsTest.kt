package nickrout.lenslauncher.ui

import android.app.Notification
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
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

/** The real home: flicks and taps on the joystick, a message under the magnifier, and panels that follow the finger. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-night-xhdpi", application = PlainApp::class)
class QuickAndPanelsTest {
    private val c get() = RuntimeEnvironment.getApplication()
    private val s get() = Settings(c)
    private fun idle(ms: Long = 600) = Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun until(what: String, ok: () -> Boolean) { repeat(100) { idle(60); if (ok()) return; Thread.sleep(15) }; fail("never: $what") }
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
        s.apply { save(Settings.KEY_WALKTHROUGH_DONE, true); save(Settings.KEY_NIGHT_MODE, 2) }
    }

    private lateinit var ctl: org.robolectric.android.controller.ActivityController<HomeActivity>
    private fun home(): HomeActivity { ctl = Robolectric.buildActivity(HomeActivity::class.java).setup(); val a = ctl.get(); until("home") { a.window.decorView.width > 0 }; idle(); opened(); return a }
    private fun opened(): String? { var last: String? = null; while (true) last = Shadows.shadowOf(c).nextStartedActivity?.component?.packageName ?: return last }
    private val d get() = c.resources.displayMetrics.density

    /** A real touch on [v]: from its middle by ([dx], [dy]) dp, taking [ms]. */
    private fun touch(v: View, dx: Float, dy: Float, ms: Long, steps: Int = 6, hold: Boolean = false): (() -> Unit) {
        val at = IntArray(2); v.getLocationOnScreen(at); val x = v.width / 2f; val y = v.height / 2f; val t0 = SystemClock.uptimeMillis()
        fun e(a: Int, k: Float, t: Long) { val m = MotionEvent.obtain(t0, t, a, x + dx * d * k, y + dy * d * k, 0); m.offsetLocation(at[0].toFloat(), at[1].toFloat()); m.setLocation(x + dx * d * k, y + dy * d * k); v.dispatchTouchEvent(m); m.recycle() }
        e(MotionEvent.ACTION_DOWN, 0f, t0)
        val pic = Bitmap.createBitmap(v.rootView.width, v.rootView.height, Bitmap.Config.ARGB_8888) // frames, as on a phone: what is lit is decided while drawing
        for (i in 1..steps) { idle(ms / steps); v.rootView.draw(Canvas(pic)); e(MotionEvent.ACTION_MOVE, i / steps.toFloat(), t0 + ms * i / steps) }
        val up = { v.rootView.draw(Canvas(pic)); e(MotionEvent.ACTION_UP, 1f, t0 + ms); idle(400) }
        if (!hold) up()
        return up
    }

    /** What Android tells home's window: the bars, and [keys] pixels of a keyboard, counted in as a window that makes room for one gets them. */
    private fun told(a: HomeActivity, keys: Int, bars: Boolean = true) {
        val w = android.view.WindowInsets.Builder()
            .setInsets(android.view.WindowInsets.Type.statusBars(), android.graphics.Insets.of(0, if (bars) 60 else 0, 0, 0))
            .setInsets(android.view.WindowInsets.Type.navigationBars(), android.graphics.Insets.of(0, 0, 0, if (bars) 48 else 0))
            .setInsets(android.view.WindowInsets.Type.ime(), android.graphics.Insets.of(0, 0, 0, keys)).build()
        android.view.WindowInsets::class.java.getDeclaredField("mCompatInsetsTypes").apply { isAccessible = true }
            .setInt(w, android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout() or android.view.WindowInsets.Type.ime())
        a.window.decorView.dispatchApplyWindowInsets(w)
    }

    @Test
    fun aKeyboardLeftOpenInAnotherAppDoesNotSqueezeHome() {
        for (style in 0..3) {
            s.save(Settings.KEY_HOME_STYLE, style)
            val a = home(); val lens = a.findViewById<LensView>(R.id.lens_view_apps); val pic = Bitmap.createBitmap(a.window.decorView.width, a.window.decorView.height, Bitmap.Config.ARGB_8888)
            fun area() = android.graphics.RectF().also { a.window.decorView.draw(Canvas(pic)); it.set(org.robolectric.util.ReflectionHelpers.getField<android.graphics.RectF>(lens, "mGridArea")) }
            fun where() = all(a.window.decorView).filter { it.isShown }.map { v -> IntArray(2).let { v.getLocationInWindow(it); "${v.javaClass.simpleName} ${it[0]},${it[1]} ${v.width}x${v.height} ${v.paddingBottom}" } }
            told(a, 0); idle(); val before = area(); val places = where(); assertTrue("style $style has a grid", before.height() > 200)
            told(a, 900); idle()
            assertEquals("style $style, nothing on home moved", places, where())
            assertEquals("style $style, the other app's keyboard still up", before, area())
            told(a, 0); idle()
            assertEquals("style $style, the keyboard gone", before, area())
            ctl.pause().stop().destroy()
        }
    }

    @Test
    fun homeDrawsAgainWhenTheBarsComeBack() {
        val a = home(); val seen = Shadows.shadowOf(a.findViewById<LensView>(R.id.lens_view_apps)); told(a, 0); idle()
        seen.clearWasInvalidated(); told(a, 0); assertFalse("the same again: nothing to draw", seen.wasInvalidated())
        told(a, 0, bars = false); assertTrue("a game had hidden the bars", seen.wasInvalidated()); idle()
        seen.clearWasInvalidated(); told(a, 0); assertTrue("they came back", seen.wasInvalidated())
    }

    @Test
    fun theAppListStillMakesRoomForItsOwnKeyboard() {
        s.save(Settings.KEY_PAD_HAPTICS, true); val a = home(); val pad = a.findViewById<View>(R.id.pad_home); touch(pad, -200f, 0f, 200); idle(900)
        assertEquals("felt on letting go", android.view.HapticFeedbackConstants.CONTEXT_CLICK, Shadows.shadowOf(pad).lastHapticFeedbackPerformed())
        val page = all(a.window.decorView).first { it.id == R.id.app_list_search }
        fun bottom(): Int { var v: View? = page; var n = 0; while (v != null) { n = maxOf(n, v.paddingBottom); v = v.parent as? View }; return n }
        told(a, 900); idle(); assertEquals(900, bottom())
        told(a, 0); idle(); assertEquals(48, bottom())
    }

    @Test
    fun flicksOpenTheirAppAndNothingElseDoes() {
        s.save(Settings.KEY_FLICK, true); Flick.setApps(s, listOf("p3-a", "p17-a", "p40-a"))
        val a = home(); val joy = a.findViewById<View>(R.id.joystick_home)
        for ((dx, dy, want) in listOf(Triple(0f, -45f, "p3"), Triple(-32f, -32f, "p17"), Triple(-45f, 0f, "p40"))) { touch(joy, dx, dy, 90); assertEquals("$dx $dy", want, opened()) }
        touch(joy, -20f, -45f, 90); assertNull("between two: nothing", opened()); draw(a.window.decorView, "flick-hints")
        touch(joy, 30f, 30f, 90); assertNull("the wrong way", opened()); touch(joy, 0f, -14f, 60); assertNull("too short", opened())
        assertFalse(a.findViewById<LensView>(R.id.lens_view_apps).isBusy)
        // slow: the crosshair, whatever way it goes, and it opens what it is on
        for ((dx, dy) in listOf(0f to -45f, -32f to -32f, -45f to 0f, -60f to -90f)) { touch(joy, dx, dy, 420, 14); val got = opened(); assertNotNull("aiming still opens", got) }
        // the other hand: the same directions, mirrored
        s.save(Settings.KEY_LEFT_HANDED, true); touch(joy, 45f, 0f, 90); assertEquals("p40", opened()); s.save(Settings.KEY_LEFT_HANDED, false)
        // off: a quick move is the crosshair again
        s.save(Settings.KEY_FLICK, false); touch(joy, 0f, -45f, 90); assertNotEquals("p3", opened())
        // nobody there: that way opens nothing
        s.save(Settings.KEY_FLICK, true); Flick.setApps(s, listOf("", "p17-a", "gone-a")); touch(joy, 0f, -45f, 90); assertNull(opened()); touch(joy, -45f, 0f, 90); assertNull(opened())
    }

    @Test
    fun aTapNeverOpensWhateverIsUnderIt() {
        val a = home(); val joy = a.findViewById<View>(R.id.joystick_home)
        s.save(Settings.KEY_TAP_LAST, false); touch(joy, 0f, 0f, 70); assertNull(opened())
        s.save(Settings.KEY_TAP_LAST, true)
        LastApps::class.java.getDeclaredField("trail").apply { isAccessible = true }.set(null, LastApps.Trail(listOf(LastApps.Was("p5"), LastApps.Was("p9")), System.currentTimeMillis()))
        touch(joy, 1f, 2f, 70); repeat(5) { Thread.sleep(20); idle(50) }; assertEquals("just out of p5: p9", "p9", opened())
        LastApps::class.java.getDeclaredField("trail").apply { isAccessible = true }.set(null, LastApps.Trail(emptyList(), 0L))
        touch(joy, 0f, 0f, 70); repeat(5) { Thread.sleep(20); idle(50) }; assertNull(opened())
    }

    @Test
    fun theTryOutLearnsFromYourThumb() {
        s.save(Settings.KEY_FLICK, false)
        val a = Robolectric.buildActivity(FlickActivity::class.java).setup().get(); idle(); draw(a.window.decorView, "flick-page0")
        Flick.setApps(s, listOf("p3-a", "p17-a", "p40-a")); a.show(); idle(); draw(a.window.decorView, "flick-page")
        fun tap(id: Int) { val t = all(a.window.decorView).first { it is TextView && it.text.toString() == c.getString(id) }; t.performClick(); repeat(3) { idle() } }
        tap(R.string.flick_try); draw(a.window.decorView, "flick-try")
        val joy = all(a.window.decorView).first { it is JoystickView }
        val p = FlickActivity::class.java.getDeclaredField("practice").apply { isAccessible = true }.get(a) as FlickActivity.Practice
        assertEquals(12, p.steps.size); assertEquals(3, p.steps.count { it == -1 })
        val way = listOf(4f to -44f, -29f to -34f, -44f to 3f)
        touch(joy, 0f, 0f, 60); assertEquals("a tap teaches nothing", 0, p.flicks.size)
        for (st in p.steps) { if (st == -1) { draw(a.window.decorView, "flick-try-aim"); touch(joy, -40f, -70f, 600, 14) } else touch(joy, way[st].first, way[st].second, 85) }
        assertEquals(9, p.flicks.size); assertEquals(3, p.aims.size); idle(); draw(a.window.decorView, "flick-result")
        val t = Flick.Thumb.of(s.getString(Settings.KEY_FLICK_THUMB)); assertTrue("${t.limitMs}", t.limitMs == 200L); assertNull("nothing opened", opened())
        assertFalse(s.getBoolean(Settings.KEY_FLICK)); tap(R.string.flick_keep); assertTrue(s.getBoolean(Settings.KEY_FLICK))
    }

    private fun sbn(pkg: String, title: String?, text: String?, at: Long, secret: Boolean = false, chat: Boolean = false): android.service.notification.StatusBarNotification {
        val b = androidx.core.app.NotificationCompat.Builder(c, "x").setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle(title).setContentText(text)
        if (secret) b.setVisibility(Notification.VISIBILITY_SECRET)
        if (chat) b.setStyle(androidx.core.app.NotificationCompat.MessagingStyle(androidx.core.app.Person.Builder().setName("Me").build()).setConversationTitle("Lab group").setGroupConversation(true)
            .addMessage("first", 1L, androidx.core.app.Person.Builder().setName("Nadia").build()).addMessage("Bring the\n charger", 2L, androidx.core.app.Person.Builder().setName("Rafi").build()))
        return android.service.notification.StatusBarNotification(pkg, pkg, at.toInt(), null, 1, 1, 0, b.build(), android.os.Process.myUserHandle(), at)
    }

    @Test
    fun aMessageShowsUnderTheMagnifierOnlyWhenYouWantIt() {
        s.save(Settings.KEY_NOTIFICATION_DOTS, true); NotificationDots.enabled = true
        val mail = arrayOf(sbn("p20", "Rafi", "Are you coming at 7?", 5), sbn("p20", "Nadia", "Later one", 9), sbn("p21", "Bank", "Code 1234", 5, secret = true), sbn("p22", null, null, 5, chat = true))
        NotificationDots.update(mail, false); assertNull("off: never read", NotificationDots.note("p20")); assertTrue(NotificationDots.has("p20"))
        NotificationDots.update(mail, true)
        NotificationDots.note("p20")!!.let { assertEquals("the newest", "Nadia", it.title); assertEquals("Later one", it.text); assertEquals(2, it.count) }
        NotificationDots.enabled = false; assertNull("no dots, nothing to read", NotificationDots.note("p20")); NotificationDots.enabled = true
        assertNull("secret stays secret", NotificationDots.note("p21")); NotificationDots.note("p22")!!.let { assertEquals("Lab group", it.title); assertEquals("Rafi: Bring the charger", it.text) }
        for (on in listOf(false, true)) {
            s.save(Settings.KEY_PEEK, on); val a = home(); val lens = a.findViewById<LensView>(R.id.lens_view_apps); val root = a.window.decorView; val pic = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            fun rest(i: Int) { val r = android.graphics.RectF(); lens.appBounds(i, r); for ((f, v) in listOf("mTouchX" to r.centerX(), "mTouchY" to r.centerY())) LensView::class.java.getDeclaredField(f).apply { isAccessible = true }.setFloat(lens, v); root.draw(Canvas(pic)); idle(500); root.draw(Canvas(pic)) }
            fun says() = all(root).filterIsInstance<TextView>().filter { it.isShown }.map { it.text.toString() }
            lens.joystickBegin(900f, 1700f, 3f); idle(300); rest(20)
            assertEquals("setting $on", on, says().contains("Later one")); if (on) draw(root, "peek")
            rest(5); idle(300); assertFalse("moved on", says().contains("Later one"))
            if (on) { rest(20); assertTrue(says().contains("Later one")); s.save(Settings.KEY_FOCUS, true); FocusHours.clearAllPasses(); lens.resetLens(); idle(300); assertFalse("closed: gone", says().contains("Later one")); s.save(Settings.KEY_FOCUS, false) }
        }
        NotificationDots.update(null); assertNull(NotificationDots.note("p20")); NotificationDots.enabled = false
    }

    @Test
    fun panelsFollowTheFinger() {
        val a = home(); val pad = a.findViewById<View>(R.id.pad_home); val w = a.window.decorView.width.toFloat(); val content = a.findViewById<ViewGroup>(android.R.id.content); val behind = content.getChildAt(0)
        fun sheet() = content.getChildAt(content.childCount - 1)
        // pulled 120 dp and still holding: exactly that far, less the first 14 dp that choose the direction
        val up = touch(pad, -120f, 2f, 300, hold = true)
        assertEquals(w - (120 - 14) * d, sheet().translationX, 1.5f); assertTrue(behind.scaleX < 1f); draw(a.window.decorView, "panel-half")
        up(); until("open") { sheet().translationX == 0f }; idle(); draw(a.window.decorView, "panel-open")
        assertEquals("home is not drawn behind it", View.INVISIBLE, behind.visibility)
        assertTrue("the apps are there", all(sheet()).filterIsInstance<TextView>().any { it.text.toString() == "A app 0" })
        // Back closes it
        a.onBackPressedDispatcher.onBackPressed(); assertEquals("home shows from the first moment", View.VISIBLE, behind.visibility); until("closed") { !sheet().isShown }; assertEquals(1f, behind.scaleX); assertEquals(1f, behind.alpha); assertEquals(View.VISIBLE, behind.visibility)
        // a short quick pull opens, as it always has; pulled out and pushed back does not
        touch(pad, -45f, 0f, 90); until("open again") { sheet().translationX == 0f }
        ctl.newIntent(android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_HOME)); until("the home button closes it") { !sheet().isShown }
        touch(pad, -10f, 0f, 200); idle(); assertTrue("a nudge does nothing", behind.alpha == 1f)
        // the widgets, the other way
        touch(pad, 60f, 0f, 150); until("widgets") { sheet().isShown && sheet().translationX == 0f }; draw(a.window.decorView, "panel-widgets")
        assertTrue(all(sheet()).filterIsInstance<TextView>().any { it.text.toString() == c.getString(R.string.widgets_title) })
        // the joystick and the magnifier are asleep under an open panel; nothing of the other panel is left
        assertFalse(a.findViewById<View>(R.id.lens_view_apps).isShown)
        a.onBackPressedDispatcher.onBackPressed(); until("closed") { !sheet().isShown }
        // opening an app from the list leaves home as it was
        touch(pad, -60f, 0f, 150); until("open") { sheet().translationX == 0f }; idle()
        opened(); all(sheet()).first { it is ViewGroup && it.isClickable && it.isShown && it.findViewById<TextView>(R.id.app_row_name)?.text == "B app 2" }.performClick(); assertEquals("p2", opened())
        idle(1000); assertFalse(sheet().isShown); assertEquals(1f, behind.alpha)
        // a slow pull that stops halfway is having a look: no keyboard, no search
        val look = touch(pad, -110f, 0f, 700, 12, hold = true); idle(900); val keys = Shadows.shadowOf(c.getSystemService(android.view.inputmethod.InputMethodManager::class.java)); assertFalse("no keyboard", keys.isSoftInputVisible); assertTrue("still halfway", sheet().translationX > 0f); look(); until("open") { sheet().translationX == 0f }
        a.onBackPressedDispatcher.onBackPressed(); until("closed") { !sheet().isShown }
        // hold: ready to type
        val up2 = touch(pad, -60f, 0f, 150, hold = true); idle(600); up2(); until("open") { sheet().translationX == 0f }; idle(); assertTrue(all(sheet()).first { it.id == R.id.app_list_search }.hasFocus())
    }

    /** Nothing may ask for frames on a home nobody touches: that is battery, all day (a hidden dot did, from 3.0.3 to 3.2.4). */
    @Test
    fun aQuietHomeIsQuiet() {
        val a = home(); val pad = a.findViewById<View>(R.id.pad_home); val content = a.findViewById<ViewGroup>(android.R.id.content)
        fun running(): Int { val h = Class.forName("android.animation.AnimationHandler"); return h.getMethod("getAnimationCount").invoke(null) as Int }
        fun rest(what: String) { idle(1500); assertEquals("$what: animations still running", 0, running()) }
        rest("just opened")
        content.getChildAt(0).visibility = View.INVISIBLE; content.getChildAt(0).visibility = View.VISIBLE; rest("covered and shown again")
        touch(pad, -60f, 0f, 120); idle(1500); rest("app list open"); a.onBackPressedDispatcher.onBackPressed(); idle(1500); rest("app list closed")
        touch(a.findViewById(R.id.joystick_home), -30f, -60f, 400, 10); rest("after the joystick")
        ctl.pause().stop(); rest("in the background"); ctl.start().resume(); rest("back again")
    }
}
