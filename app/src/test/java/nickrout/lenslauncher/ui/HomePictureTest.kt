package nickrout.lenslauncher.ui

import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.view.View
import nickrout.lenslauncher.model.App
import nickrout.lenslauncher.util.Settings
import nickrout.lenslauncher.util.SettingsPlace
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Pictures of home inside Settings: they cover every look, never save anything, and leave home exactly as it was. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h731dp-210dpi", application = android.app.Application::class)
class HomePictureTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val prefs: SharedPreferences get() = android.preference.PreferenceManager.getDefaultSharedPreferences(context)

    // nothing to see on home: how it moves, buzzes or blocks, other screens (app list, cards), and old keys no screen shows
    private val noLook = setOf("KEY_ANIMATION_TIME", "KEY_VIBRATE_APP_HOVER", "KEY_VIBRATE_APP_LAUNCH", "KEY_PAD_HAPTICS",
        "KEY_JOYSTICK_SPEED", "KEY_WALKTHROUGH_DONE", "KEY_MAGNET", "KEY_MAGNET_STRENGTH", "KEY_FAVOUR_USED", "KEY_PEEK", "KEY_FLICK", "KEY_LEARN_PLACES", "KEY_FLICK_APPS", "KEY_FLICK_THUMB", "KEY_FLICK_USES", "KEY_TAP_LAST", "KEY_OWN_LOOK", "KEY_WORN_LOOK", "KEY_FLICK_CANCEL",
        "KEY_FOCUS", "KEY_FOCUS_START", "KEY_FOCUS_END", "KEY_FOCUS_APPS", "KEY_FOCUS_STRENGTH", "KEY_FOCUS_HIDE", "KEY_FOCUS_CODE",
        "KEY_FOCUS_BREAK_LEN", "KEY_FOCUS_BREAKS", "KEY_DAILY_LIMITS",
        "KEY_SEARCH_BOTTOM", "KEY_AUTO_OPEN", "KEY_RECENTS", "KEY_NEW_APPS", "KEY_UPDATE_CHECK", "KEY_TODAY_CARD", "KEY_CALENDAR_CARD",
        "KEY_PAD_ARROWS", "KEY_APP_NAMES", "KEY_MAGNIFIER_DOT", "KEY_ZONE_DOT")

    /** A new setting fails here until someone decides: it has a picture, or there is nothing to see. */
    @Test
    fun everySettingHasAPictureOrNothingToSee() {
        val keys = Settings::class.java.fields.filter { it.name.startsWith("KEY_") }
        assertTrue(keys.size > 50)
        for (f in keys) {
            val pictured = HomePicture.spotOf(f.get(null) as String) != null
            assertTrue("${f.name}: give it a picture (HomePicture.SPOTS) or say it has no look", pictured != (f.name in noLook))
        }
    }

    @Test
    fun pretendValuesAreReadButNeverSaved() {
        val s = Settings(context)
        s.save(Settings.KEY_HOME_STYLE, 1)
        val before = prefs.all
        var elsewhere = -1
        Settings.startTrying(mapOf(Settings.KEY_HOME_STYLE to 3, Settings.KEY_SHOW_CLOCK to false, Settings.KEY_HIGHLIGHT_COLOR to "#FF010203"))
        try {
            assertEquals(3, s.homeStyle())
            assertFalse(s.getBoolean(Settings.KEY_SHOW_CLOCK))
            assertEquals("#FF010203", s.getString(Settings.KEY_HIGHLIGHT_COLOR))
            assertEquals(3, Settings(context).homeStyle()) // any other part of home reads the same
            s.save(Settings.KEY_LAST_ROW, 2); s.save(Settings.KEY_SHOW_CLOCK, true); s.remove(Settings.KEY_HOME_STYLE)
            Thread { elsewhere = Settings(context).homeStyle() }.apply { start(); join() }
        } finally {
            Settings.stopTrying()
        }
        assertEquals("work in the background must see the real setting", 1, elsewhere)
        assertEquals(1, s.homeStyle())
        assertEquals(before, prefs.all)
    }

    @Test
    fun closeUpsStayOnThePhoneAndKeepTheirShape() {
        for ((w, h) in listOf(1080 to 2400, 1080 to 1920, 720 to 1280, 2400 to 1080))
            for ((cw, ch) in listOf(700 to 440, 400 to 560, 900 to 200, 100 to 600))
                for (across in listOf(150f, 777f, w.toFloat(), w * 3f))
                    for (cx in listOf(-50f, 0f, w / 2f, w + 90f)) for (cy in listOf(-900f, 0f, h / 3f, h + 500f)) {
                        val r = HomePicture.window(cx, cy, across, cw, ch, w, h)
                        assertTrue("$r on $w x $h", r.left >= -0.01f && r.top >= -0.01f && r.right <= w + 0.5f && r.bottom <= h + 0.5f)
                        assertEquals(cw / ch.toFloat(), r.width() / r.height(), 0.01f)
                    }
    }

    /** Rounding can make a close-up a hair taller than a sideways phone: that must not crash. */
    @Test
    fun closeUpsWorkAtEveryWidthOnASidewaysPhone() {
        for ((w, h) in listOf(2392 to 1080, 2400 to 1080, 1920 to 1200, 1080 to 2392))
            for (ch in listOf(210, 302, 385, 440)) for (cw in 60..1200) {
                val r = HomePicture.window(w / 2f, h / 2f, w * 3f, cw, ch, w, h)
                assertTrue("$r on $w x $h", r.top >= 0f && r.bottom <= h && r.left >= 0f && r.right <= w + 0.5f)
            }
    }

    private fun grid(n: Int, tray: Boolean): LensView {
        val v = LensView(android.view.ContextThemeWrapper(context, nickrout.lenslauncher.R.style.AppTheme))
        val apps = ArrayList<App>(); val icons = ArrayList<Bitmap>()
        for (i in 0 until n) {
            apps += App().apply { label = "${'A' + i * 26 / n} app $i"; packageName = "p$i"; name = "a"; installDate = 0L; id = i }
            icons += Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(60, 90 + i % 5 * 25, 150)) }
        }
        v.setTray(tray); v.setReducedMotion(true); v.setGridTop(200f); v.setGridBottomReserve(90f); v.setApps(apps, icons)
        v.measure(View.MeasureSpec.makeMeasureSpec(540, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(960, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, 540, 960)
        return v
    }

    private fun draw(v: View): IntArray {
        val b = Bitmap.createBitmap(540, 960, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        return IntArray(540 * 960).also { b.getPixels(it, 0, 540, 0, 0, 540, 960) }
    }

    /** Magnifier open, joystick, every example mark: the picture shows it, and the grid afterwards is pixel for pixel the same. */
    @Test
    fun theGridIsUntouchedByAPicture() {
        val s = Settings(context)
        s.save(Settings.KEY_COOL_DOWN, true); s.save(Settings.KEY_SUGGESTIONS, true); s.save(Settings.KEY_SHOW_TOUCH_SELECTION, true)
        nickrout.lenslauncher.util.NotificationDots.enabled = true
        for (tray in listOf(false, true)) for (n in listOf(12, 60, 160)) {
            val v = grid(n, tray)
            val before = draw(v)
            for (what in 0..3) {
                v.startPicture()
                val mid = v.nearestApp(270f, 500f)
                if (what == 0 || what == 3) v.examplesForPicture(mid)
                if (what > 0) v.openForPicture(mid, what == 2)
                assertFalse("nothing to see: $n apps, tray $tray, $what", before.contentEquals(draw(v)))
                v.endPicture()
                assertArrayEquals("left something behind: $n apps, tray $tray, $what", before, draw(v))
                assertFalse(v.isBusy())
            }
        }
    }

    /** Each mark that is on shows on an example app, and switching it off takes it out of the picture. */
    @Test
    fun everyMarkShowsAnExample() {
        val s = Settings(context)
        val v = grid(60, false)
        fun marks(): IntArray {
            v.startPicture(); v.examplesForPicture(v.nearestApp(270f, 500f))
            return draw(v).also { v.endPicture() }
        }
        val on: List<Pair<String, (Boolean) -> Unit>> = listOf(
            "rings" to { b -> s.save(Settings.KEY_USAGE_RINGS, b) },
            "gold" to { b -> s.save(Settings.KEY_FAV_MARK, if (b) 0 else Settings.FAV_MARK_OFF) },
            "new app" to { b -> s.save(Settings.KEY_SHOW_NEW_APP_TAG, b) },
            "notification" to { b -> nickrout.lenslauncher.util.NotificationDots.enabled = b },
            "suggestion" to { b -> s.save(Settings.KEY_SUGGESTIONS, b) },
            "cool-down" to { b -> s.save(Settings.KEY_COOL_DOWN, b) })
        for ((_, set) in on) set(true)
        val all = marks()
        for ((name, set) in on) {
            set(false)
            assertFalse("$name: the picture looks the same with it off", all.contentEquals(marks()))
            set(true)
        }
        fun differ(key: String, choices: IntRange) {
            val seen = choices.map { s.save(key, it); marks().toList().hashCode() }
            assertEquals("$key: two choices look the same", seen.size, seen.toSet().size)
        }
        differ(Settings.KEY_HALO_STYLE, 1..3) // 0 = Gap and glow is drawn as Gap with animations off, as here
        differ(Settings.KEY_FAV_MARK, 0..4)
    }

    @Test
    fun lettersAreInTheirPicture() {
        val v = grid(160, false)
        val i = v.mostLettersNear(120f, 90f)
        val r = RectF()
        assertTrue(v.appBounds(i, r))
        val near = (0 until 160).count { j ->
            val q = RectF(); v.appBounds(j, q)
            (j == 0 || j * 26 / 160 != (j - 1) * 26 / 160) && Math.abs(q.centerX() - r.centerX()) < 120f && Math.abs(q.centerY() - r.centerY()) < 90f
        }
        assertTrue("$near letters in the close-up", near >= 2)
    }

    @Test
    fun settingsRemembersThePlace() {
        assertEquals(0, SettingsPlace.tab(context, 3))
        SettingsPlace.saveTab(context, 1); SettingsPlace.saveDown(context, 0, 840); SettingsPlace.saveDown(context, 1, 120)
        assertEquals(1, SettingsPlace.tab(context, 3))
        assertEquals(840, SettingsPlace.down(context, 0)); assertEquals(120, SettingsPlace.down(context, 1)); assertEquals(0, SettingsPlace.down(context, 2))
        assertEquals("a tab that no longer exists", 0, SettingsPlace.tab(context, 1))
        assertFalse("not a setting: never in a backup or a reset", prefs.contains("tab"))
    }
}
