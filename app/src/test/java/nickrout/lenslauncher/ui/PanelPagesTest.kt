package nickrout.lenslauncher.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import nickrout.lenslauncher.R
import nickrout.lenslauncher.util.Habits
import nickrout.lenslauncher.util.Suggestions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-night-xhdpi", application = android.app.Application::class)
class PanelPagesTest {

    @org.junit.Before
    fun nothingAllowedYet() {
        val c = org.robolectric.RuntimeEnvironment.getApplication()
        Shadows.shadowOf(c.getSystemService(android.app.AppOpsManager::class.java))
            .setMode(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), c.packageName, android.app.AppOpsManager.MODE_IGNORED)
    }

    private fun words(v: View): List<String> = if (v is ViewGroup) (0 until v.childCount).flatMap { words(v.getChildAt(it)) } else listOfNotNull((v as? TextView)?.text?.toString())

    private fun draw(v: View, name: String) {
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        File("build/pictures").apply { mkdirs() }.resolve("$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun tap(root: View, text: String) {
        fun find(v: View): View? = if (v is TextView && v.text.toString() == text) v else if (v is ViewGroup) (0 until v.childCount).firstNotNullOfOrNull { find(v.getChildAt(it)) } else null
        var v: View? = find(root)
        assertNotNull("no $text", v)
        while (v != null && !v.hasOnClickListeners()) v = v.parent as? View
        v!!.performClick()
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    @Test
    fun permissionsListEveryOneAndTheButtonsWalkThroughThem() {
        val c = Robolectric.buildActivity(PermissionsActivity::class.java).setup()
        val a = c.get()
        val root = a.window.decorView
        draw(root, "permissions")
        val all = words(root)
        for (id in listOf(R.string.setup_usage, R.string.setup_notifications, R.string.setup_accessibility, R.string.setup_calendar, R.string.setup_location)) assertTrue(a.getString(id), a.getString(id) in all)
        assertEquals(5, all.count { it == a.getString(R.string.perm_off) })
        val shadow = Shadows.shadowOf(a)
        // allow all: usage, then notifications, then accessibility, each when the one before is left, then Android's own question
        tap(root, a.getString(R.string.perm_allow_all))
        assertEquals(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS, shadow.nextStartedActivity.action)
        fun back() { c.pause().resume(); Shadows.shadowOf(android.os.Looper.getMainLooper()).idle() }
        back()
        assertEquals(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS, shadow.nextStartedActivity.action)
        c.recreate() // turned, or Android dropped it meanwhile: it still knows where it was
        val b = c.get()
        assertEquals(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS, Shadows.shadowOf(b).nextStartedActivity.action)
        c.pause().resume()
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(setOf(android.Manifest.permission.READ_CALENDAR, android.Manifest.permission.ACCESS_COARSE_LOCATION),
            Shadows.shadowOf(b).lastRequestedPermission.requestedPermissions.toSet())
    }

    @Test
    fun oneThatIsOnOpensItsOwnSwitchToTurnItOff() {
        Shadows.shadowOf(org.robolectric.RuntimeEnvironment.getApplication()).grantPermissions(android.Manifest.permission.READ_CALENDAR)
        val a = Robolectric.buildActivity(PermissionsActivity::class.java).setup().get()
        assertEquals(1, words(a.window.decorView).count { it == a.getString(R.string.perm_on) })
        tap(a.window.decorView, a.getString(R.string.setup_calendar))
        assertEquals(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Shadows.shadowOf(a).nextStartedActivity.action)
    }

    @Test
    fun routineSaysEverythingInPlainWords() {
        Locale.setDefault(Locale.US)
        val a = Robolectric.buildActivity(RoutineActivity::class.java).setup().get()
        fun slot(p: String, days: Int, at: Int, from: Int, to: Int, h: Int, n: Int) = Habits.Slot(p, at, 20, days, h, n, 0.8, from, to)
        val sunThu = 0b1001111; val mixed = 0b1001010
        val learned = Habits.Learned(listOf(slot("Workout", mixed, 540, 430, 640, 8, 9), slot("Uber", sunThu, 1110, 1100, 1120, 13, 15)),
            listOf(Habits.Follow("Spotify", "Maps", 6, 7, 0.8)), listOf(Habits.Follow("Fitbit", Habits.FIRST, 10, 12, 0.8)), listOf(slot("FotMob", 0b1000001, 350, 340, 386, 3, 4)))
        val r = Suggestions.Routine(learned, listOf(slot("TikTok", Habits.EVERY_DAY, 1380, 1375, 1390, 9, 10) to R.string.routine_left_limit), 23, 2140, "Uber",
            never = setOf("Uber"), skips = listOf(Habits.Skip("Facebook", Habits.Why.TIME, sunThu, 780)), top = setOf("Instagram", "Facebook"),
            rings = listOf(Habits.Rings.Ring("Uber@BACK", 1_798_700_000_000L) to Habits.Answer.TAKEN, Habits.Rings.Ring("Foodpanda@AFTER", 1_798_690_000_000L) to Habits.Answer.PASSED, Habits.Rings.Ring("Uber@1110", 1_798_600_000_000L) to Habits.Answer.LATER))
        a.show(r, setOf("Uber"), listOf(Habits.Tested("Uber", 5, 5), Habits.Tested("Workout", 3, 2)))
        val root = a.window.decorView
        root.measure(View.MeasureSpec.makeMeasureSpec(root.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(root.width * 9 / 2, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        draw(root, "routine")
        val w = words(root).joinToString("\n").replace('\u202f', ' ')
        for (x in listOf("Sunday to Thursday, around 6:30 PM", "Sun, Tue, Thu, between 7:10 AM and 10:40 AM", "First thing when you pick up", "Right after Maps", "Right 7 of 8 times", "Sunday and Monday, around", "Not a firm habit yet", "Rings lately", "You keep coming back to it", "What usually comes next", "You did not open it", "You opened it a while later", "Has a daily limit", "Skipped habits", "Sunday to Thursday, around 1:00 PM", "right now: Instagram, Facebook"))
            assertTrue("$x missing in\n$w", x in w)
        draw(root, "routine")
        tap(root, a.getString(R.string.routine_show))
        val i = Shadows.shadowOf(a).nextStartedActivity
        assertEquals("Uber", i.getStringExtra(HomeActivity.EXTRA_SHOW_GLOW))
    }

    @Test
    fun confirmingSomeDaysAsksWhichOnes() {
        Locale.setDefault(Locale.US)
        val a = Robolectric.buildActivity(RoutineActivity::class.java).setup().get()
        val l = Habits.Learned(emptyList(), emptyList(), watching = listOf(Habits.Slot("Uber", 1200, 30, Habits.EVERY_DAY, 6, 21, 0.3, 1190, 1215)))
        a.show(Suggestions.Routine(l, emptyList(), 21, 900, null), setOf("Uber"), null)
        assertTrue(words(a.window.decorView).any { it.startsWith("Some days, around") && "6 of the last 21 days" in it })
        tap(a.window.decorView, "Uber")
        (org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog).getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick()
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        val d = org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog
        assertEquals(7, d.listView.count); assertEquals("none ticked for you", 0, d.listView.checkedItemCount)
        assertTrue(!d.getButton(android.content.DialogInterface.BUTTON_POSITIVE).isEnabled)
    }

    @Test
    fun aPhotoAlwaysCoversTheScreenHoweverItIsMoved() {
        val r = java.util.Random(5)
        for ((pw, ph) in listOf(4000 to 3000, 3000 to 4000, 1080 to 2400, 9000 to 1200, 300 to 300)) for ((w, h) in listOf(1080 to 2400, 2400 to 1080)) {
            val p = PhotoPlace(pw, ph)
            p.put(1f, 0.5f, 0.5f, w, h)
            repeat(400) {
                if (r.nextBoolean()) p.drag((r.nextFloat() - 0.5f) * 3000, (r.nextFloat() - 0.5f) * 3000, w, h)
                else p.pinch(0.5f + r.nextFloat() * 1.2f, r.nextFloat() * w, r.nextFloat() * h, w, h)
                val b = android.graphics.RectF(0f, 0f, pw.toFloat(), ph.toFloat())
                p.matrix(w, h).mapRect(b)
                assertTrue("$b on $w x $h", b.left <= 1f && b.top <= 1f && b.right >= w - 1f && b.bottom >= h - 1f && p.zoom in 1f..PhotoPlace.MAX_ZOOM)
            }
        }
    }

    @Test
    fun theSpotUnderTheFingersStaysThereWhilePinching() {
        val p = PhotoPlace(3000, 4000)
        p.put(2f, 0.5f, 0.5f, 1080, 2400)
        val at = floatArrayOf(400f, 900f)
        val inv = android.graphics.Matrix().also { p.matrix(1080, 2400).invert(it) }
        val spot = at.copyOf().also { inv.mapPoints(it) }
        p.pinch(1.4f, at[0], at[1], 1080, 2400)
        p.matrix(1080, 2400).mapPoints(spot)
        assertEquals(at[0], spot[0], 0.5f); assertEquals(at[1], spot[1], 0.5f)
    }

    @Test
    fun whatIsSetIsWhatWasOnScreen() {
        val photo = Bitmap.createBitmap(600, 400, Bitmap.Config.ARGB_8888)
        for (x in 0 until 600) for (y in 0 until 400) photo.setPixel(x, y, android.graphics.Color.rgb(x * 255 / 600, y * 255 / 400, 90))
        val place = PhotoPlace(600, 400)
        place.put(1.7f, 0.2f, 0.7f, 270, 600)
        val screen = Bitmap.createBitmap(270, 600, Bitmap.Config.ARGB_8888)
        PhotoDrawable(photo, place).apply { setBounds(0, 0, 270, 600) }.draw(Canvas(screen))
        assertTrue(screen.sameAs(PhotoDrawable.cut(photo, place, 270, 600)))
    }

    @Test
    fun youCanConfirmTeachAndRefuse() {
        val c = org.robolectric.RuntimeEnvironment.getApplication()
        Shadows.shadowOf(c.getSystemService(android.app.AppOpsManager::class.java))
            .setMode(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), c.packageName, android.app.AppOpsManager.MODE_ALLOWED)
        Suggestions.forget(c); Thread.sleep(300)
        val apps = setOf("gym", "mail")
        Suggestions.teach(c, "gym", 0b1001010, 420, 600)
        assertEquals(listOf("gym"), Suggestions.routine(c, apps).learned.slots.map { it.pkg })
        // kept after a restart
        Suggestions::class.java.getDeclaredField("loaded").apply { isAccessible = true }.setBoolean(Suggestions, false)
        for (f in listOf("told", "never")) (Suggestions::class.java.getDeclaredField(f).apply { isAccessible = true }.get(Suggestions) as MutableCollection<*>).clear()
        Suggestions::class.java.getDeclaredField("learned").apply { isAccessible = true }.set(Suggestions, null)
        val back = Suggestions.routine(c, apps).learned.slots.single()
        assertEquals(listOf(420, 600, 0b1001010), listOf(back.from, back.to, back.days))
        assertTrue(back.told)
        // taught a favourite: your word wins. Never: gone, and listed
        c.getSharedPreferences("pollex_pins", 0).edit().putStringSet("pinned", setOf("gym-a")).commit()
        Suggestions.routine(c, apps).let { assertEquals(1, it.learned.slots.size); assertTrue("ringed and left out at once", it.left.isEmpty()) }
        nickrout.lenslauncher.util.Settings(c).save(nickrout.lenslauncher.util.Settings.KEY_FOCUS_APPS, "mail")
        assertEquals(setOf("mail"), Suggestions.notTeachable(c))
        nickrout.lenslauncher.util.Settings(c).save(nickrout.lenslauncher.util.Settings.KEY_FOCUS_APPS, "")
        // just this one: gone, listed, and back again
        val skip = Habits.Skip("gym", Habits.Why.TIME, 0b1001010, 510)
        Suggestions.skip(c, skip, true)
        assertEquals("taught by hand is not skipped by accident", 1, Suggestions.routine(c, apps).learned.slots.size)
        assertEquals(listOf(skip), Suggestions.routine(c, apps).skips)
        Suggestions.skip(c, skip, false)
        assertTrue(Suggestions.routine(c, apps).skips.isEmpty())
        Suggestions.setLeaveTop(c, true)
        assertTrue(Suggestions.routine(c, apps).leaveTop)
        Suggestions.setLeaveTop(c, false)
        Suggestions.setNever(c, "gym", true)
        Suggestions.routine(c, apps).let { assertEquals(0, it.learned.slots.size); assertEquals(setOf("gym"), it.never) }
        Suggestions.setNever(c, "gym", false)
        assertEquals(emptySet<String>(), Suggestions.routine(c, apps).never)
        Suggestions.forget(c); Thread.sleep(300)
    }

    @Test
    fun teachingAnImpossibleTimeSaysSo() {
        val a = Robolectric.buildActivity(RoutineActivity::class.java).setup().get()
        a.taught("gym", 1, 600, 540)
        assertEquals(a.getString(R.string.routine_teach_order), org.robolectric.shadows.ShadowToast.getTextOfLatestToast())
    }
}
