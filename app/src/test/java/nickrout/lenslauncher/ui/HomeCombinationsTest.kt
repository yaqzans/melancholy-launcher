package nickrout.lenslauncher.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import nickrout.lenslauncher.model.App
import nickrout.lenslauncher.util.NotificationDots
import nickrout.lenslauncher.util.Settings
import nickrout.lenslauncher.util.SettingsRules
import nickrout.lenslauncher.util.UsageTracker
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * docs/RULES.md: every combination. Draws the real home view (LensView) on the PC with everything switched on at once
 * and looks at the pixels: what a letter paints must not land on what a ring, gold mark or dot paints.
 * A part's own pixels are found by drawing twice, with and without it. Set PICTURES=folder to also save sheets.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h731dp-210dpi", application = android.app.Application::class)
abstract class HomeCombinations(private val full: Int, private val tray: Boolean, private val light: Boolean, private val golds: List<Int>) {

    private val context get() = RuntimeEnvironment.getApplication()
    private lateinit var settings: Settings
    private val w = 540   // half the width of his phones, at half their density: same layout, a quarter of the pixels
    private val rows = 2  // rows repeat: two at the real spacing have every kind of neighbour (above, below, left, corner)
    private var h = 960

    @Before
    fun fresh() { settings = Settings(context) }

    private fun apps(n: Int): Pair<ArrayList<App>, ArrayList<Bitmap>> {
        val apps = ArrayList<App>(); val icons = ArrayList<Bitmap>()
        for (i in 0 until n) {
            // two apps to a letter, and some single ones, like a real phone
            val letter = 'A' + (i * 26 / n)
            apps += App().apply { label = "$letter app $i"; packageName = "p$i"; name = "a"; installDate = 0L; id = i }
            icons += Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888).also {
                Canvas(it).drawCircle(48f, 48f, 48f, Paint(1).apply { color = Color.rgb(70, 90 + i % 5 * 20, 150) })
            }
        }
        return apps to icons
    }

    private fun set(v: Any, field: String, value: Any?) = LensView::class.java.getDeclaredField(field).apply { isAccessible = true }.set(v, value)

    private fun view(n: Int, tray: Boolean, light: Boolean): LensView {
        val v = LensView(android.view.ContextThemeWrapper(context, nickrout.lenslauncher.R.style.AppTheme))
        val (a, i) = apps(n)
        v.setTray(tray); v.setLightWallpaper(light); v.setReducedMotion(true); v.setGridTop(30f); v.setGridBottomReserve(10f)
        v.setApps(a, i)
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
        return v
    }

    private val shot by lazy { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) }

    private fun draw(v: LensView, page: Int): IntArray {
        saveChosen()
        shot.eraseColor(page)
        v.draw(Canvas(shot))
        return IntArray(w * h).also { shot.getPixels(it, 0, w, 0, 0, w, h) }
    }

    private fun changed(a: Int, b: Int) = maxOf(Math.abs((a shr 16 and 255) - (b shr 16 and 255)),
        Math.abs((a shr 8 and 255) - (b shr 8 and 255)), Math.abs((a and 255) - (b and 255))) > 60

    private val chosen = HashMap<String, Any>()
    private val unsaved = HashMap<String, Any>()

    // writing the settings file is by far the slowest part: only what changed, and once per picture
    private fun put(key: String, value: Any) { if (chosen.put(key, value) != value) unsaved[key] = value }

    private fun saveChosen() {
        if (unsaved.isEmpty()) return
        val e = android.preference.PreferenceManager.getDefaultSharedPreferences(context).edit()
        for ((k, v) in unsaved) if (v is Int) e.putInt(k, v) else e.putBoolean(k, v as Boolean)
        e.commit()
        unsaved.clear()
    }

    /** Every app at once: most used, favourite, a notification waiting, just installed. The worst case there is. */
    private fun wear(v: LensView, n: Int, ring: Int, gold: Int, waiting: Boolean, isNew: Boolean) {
        put(Settings.KEY_USAGE_RINGS, ring >= 0)
        if (ring >= 0) put(Settings.KEY_HALO_STYLE, ring)
        put(Settings.KEY_FAV_MARK, gold)
        put(Settings.KEY_SHOW_NEW_APP_TAG, isNew)
        set(v, "mFavourite", BooleanArray(n) { true })
        val ids = LensView::class.java.getDeclaredField("mIdentifiers").apply { isAccessible = true }.get(v) as Array<*>
        fun f(name: String) = UsageTracker::class.java.getDeclaredField(name).apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST") (f("counts").get(null) as HashMap<String, Int>).also { m -> ids.forEach { m[it as String] = 9 } }
        f("maxCount").setInt(null, 9)
        f("lastRecompute").setLong(null, System.currentTimeMillis())
        NotificationDots.enabled = waiting
        NotificationDots::class.java.getDeclaredField("packages").apply { isAccessible = true }.set(null, (0 until n).map { "p$it" }.toSet())
    }

    private fun letters(place: Int, style: Int, size: Int) {
        put(Settings.KEY_TRAY_LETTERS, place >= 0)
        if (place < 0) return
        put(Settings.KEY_LETTER_PLACE, place); put(Settings.KEY_LETTER_STYLE, style); put(Settings.KEY_LETTER_SIZE, size)
        put(Settings.KEY_LETTER_COLOR, 0)
    }

    private fun field(v: LensView, name: String): Any? = LensView::class.java.getDeclaredField(name).apply { isAccessible = true }.get(v)

    /** How far the first app's rings and gold mark reach from its middle. */
    private fun reachOf(v: LensView): Float {
        val rest = android.graphics.RectF(); v.appBounds(0, rest)
        return LensView::class.java.getDeclaredMethod("outerReach", android.graphics.RectF::class.java, Int::class.java).apply { isAccessible = true }.invoke(v, rest, 0) as Float
    }

    /** The first letter's size in hundredths of a pixel. */
    private fun sizeOf(v: LensView): Int {
        val rest = android.graphics.RectF(); v.appBounds(0, rest)
        LensView::class.java.getDeclaredMethod("measureLetter", android.graphics.RectF::class.java, Int::class.java).apply { isAccessible = true }.invoke(v, rest, 0)
        return ((field(v, "mLetterHalf") as Float) * 100).toInt()
    }

    /** Letters whose circle is not inside the tray's rounded rectangle. */
    private fun cutByTray(v: LensView): Int {
        if (!tray) return 0
        val t = field(v, "mTrayRect") as android.graphics.RectF
        val measure = LensView::class.java.getDeclaredMethod("measureLetter", android.graphics.RectF::class.java, Int::class.java).apply { isAccessible = true }
        val starts = field(v, "mLetterStart") as BooleanArray
        val rest = android.graphics.RectF()
        val round = 30 * context.resources.displayMetrics.density
        return starts.indices.count { i ->
            if (!starts[i] || !v.appBounds(i, rest)) return@count false
            measure.invoke(v, rest, i)
            val x = field(v, "mLx") as Float; val y = field(v, "mLy") as Float; val r = field(v, "mLetterHalf") as Float
            val inside = x - r >= t.left && x + r <= t.right && y - r >= t.top && y + r <= t.bottom
            val cx = x.coerceIn(t.left + round, t.right - round); val cy = y.coerceIn(t.top + round, t.bottom - round)
            !inside || (cx != x && cy != y && Math.hypot((x - cx).toDouble(), (y - cy).toDouble()) + r > round + 0.5)
        }
    }

    /** Between apps on a very full home: the soft edges of two gold glows meet, and the line runs down where they do. */
    private fun withoutLines(v: LensView, ink: BooleanArray): BooleanArray {
        val measure = LensView::class.java.getDeclaredMethod("measureLetter", android.graphics.RectF::class.java, Int::class.java).apply { isAccessible = true }
        val starts = field(v, "mLetterStart") as BooleanArray
        val out = ink.copyOf(); val rest = android.graphics.RectF()
        for (i in starts.indices) {
            if (!starts[i] || !v.appBounds(i, rest)) continue
            measure.invoke(v, rest, i)
            val x = (field(v, "mLineX1") as Float).toInt()
            for (y in (field(v, "mLineY1") as Float).toInt() - 3..(field(v, "mLineY2") as Float).toInt() + 3)
                for (dx in -4..4) if (y in 0 until h && x + dx in 0 until w) out[y * w + x + dx] = false
        }
        return out
    }

    /** How many pixels of [part] the letters land on, as a share of the letters' own pixels. */
    private fun hits(letter: BooleanArray, part: BooleanArray): Int = letter.indices.count { letter[it] && part[it] }

    @Test
    fun letterCombinations() {
        val out = StringBuilder()
        var cut = 0
        val wrong = ArrayList<String>()
        fun check(what: String, ok: Boolean) { if (!ok) wrong += what }
        val pics = System.getenv("PICTURES")?.let { File(it).apply { mkdirs() } }
        // the grid a full home has (960 tall, the clock and the bottom bar taken off), cut to two rows
        val grid = nickrout.lenslauncher.util.LensCalculator.calculateGrid(context, w, 700, full)
        val n = grid.itemCountHorizontal * rows - 1
        h = 40 + 700 * rows / grid.itemCountVertical
        run {
            val page = if (light) Color.rgb(244, 242, 238) else Color.rgb(13, 13, 15)
            val v = view(n, tray, light)
            letters(-1, 0, 5)
            wear(v, n, -1, Settings.FAV_MARK_OFF, false, false)
            // the icons' own places: against a view with no icons drawn there is only the tray
            val bare = draw(v, page)
            // measured on the view itself: it lays out these rows its own way
            val one = android.graphics.RectF(); val beside = android.graphics.RectF(); val below = android.graphics.RectF()
            v.appBounds(0, one); v.appBounds(1, beside); v.appBounds(grid.itemCountHorizontal, below)
            assertTrue("the check itself: app ${grid.itemCountHorizontal} is under the first", below.left == one.left && below.top > one.top)
            val size0 = one.width(); val across = beside.left - one.left; val down = below.top - one.top
            val icon = BooleanArray(w * h).also { m -> bare.forEachIndexed { i, c -> m[i] = Color.red(c) in 60..80 && Color.blue(c) in 140..160 } }
            // gold circles on every app can leave no free spot at all: only then may a letter sit on one
            fun full(gold: Int, place: Int): Boolean {
                val reach = reachOf(v) + size0 * 0.02f // the mark itself, as the app works it out, and a sliver of air
                return if (place == 1 || place == 2) (down - (if (gold == 1) reach + size0 * 0.75f else 2 * reach)) / 2 < size0 * 0.15f
                else Math.hypot(across.toDouble(), down.toDouble()) / 2 - reach < size0 * 0.18f
            }
            // ring 0 is 1 with a glow, and the glow is 2: nothing new to see
            for (ring in listOf(-1, 1, 2, 3)) for (gold in golds) {
                letters(-1, 0, 5); wear(v, n, ring, gold, false, false)
                val worn = draw(v, page)
                val marks = BooleanArray(w * h) { changed(worn[it], bare[it]) }
                assertTrue("the check itself: rings and marks must be seen", (ring >= 0 || gold != Settings.FAV_MARK_OFF) == (marks.count { it } > 100))
                wear(v, n, ring, gold, true, true)
                val dotted = draw(v, page)
                val dots = BooleanArray(w * h) { changed(dotted[it], worn[it]) }
                wear(v, n, ring, gold, true, false)
                val waiting = draw(v, page) // the new-app dot steps aside for a letter under its app: only the other dot stays put
                val waitingDots = BooleanArray(w * h) { changed(waiting[it], worn[it]) }
                for (place in 0..3) for (style in SettingsRules.letterStyles(place)) { var smaller = 0; for (size in listOf(1, 5, 10)) {
                    letters(place, style, size)
                    wear(v, n, ring, gold, true, place != 1)
                    val with = draw(v, page)
                    val under = if (place == 1) waiting else dotted
                    val ink = BooleanArray(w * h) { changed(with[it], under[it]) }
                    val total = ink.count { it }
                    val glowsMeet = place == 3 && gold == 3 && across / 2 < reachOf(v)
                    val onMarks = hits(if (glowsMeet) withoutLines(v, ink) else ink, marks)
                    cut = cutByTray(v)
                    out.append("$full/$n ${if (tray) "tray" else "bare"} ${if (light) "light" else "dark"}\t$ring\t$gold\t$place\t$style\t$size\t$total\t${hits(ink, icon)}\t${hits(ink, marks)}\t${hits(ink, if (place == 1) waitingDots else dots)}\n")
                    val what = "$full apps, ring $ring, gold $gold, place $place, style $style, size $size"
                    check("no letters: $what", total > 8)
                    val measured = sizeOf(v)
                    val y = Math.abs((field(v, "mLy") as Float) - one.centerY()) // the first letter, before anything else is drawn
                    check("this size looks like the one before: $what", measured > smaller) // no step that does nothing
                    smaller = measured
                    check("letters on an icon ${hits(ink, icon)}, mark $onMarks, dot ${hits(ink, waitingDots)}: $what", hits(ink, icon) + hits(ink, if (place == 1) waitingDots else dots) + (if (full(gold, place)) 0 else onMarks) <= 6)
                    if (place == 1) { // and where it steps to, it covers neither the letter nor anything else
                        wear(v, n, ring, gold, true, true)
                        val both = draw(v, page)
                        val moved = BooleanArray(w * h) { changed(both[it], with[it]) }
                        val over = hits(moved, ink) + hits(moved, icon) + (if (full(gold, place)) 0 else hits(moved, marks)) + hits(moved, waitingDots)
                        check("the new-app dot beside the letter covers $over pixels: $what", over <= 6)
                    }
                    if (gold == Settings.FAV_MARK_OFF && ring == -1 && (place == 1 || place == 2)) {
                        // nothing worn: the letter is closer to its own app than to the next row's
                        check("the letter reads as the next row's app (${y / down} of the way): $what", y < down / 2)
                    }
                    check("cut by the tray: $what", cut == 0)
                    if (pics != null && size == 5 && (ring + gold) % 3 == 0)
                        FileOutputStream(File(pics, "n$full-r$ring-g$gold-p$place-s$style.png")).use { shot.compress(Bitmap.CompressFormat.PNG, 90, it) }
                } }
            }
        }
        File("build/letter-combinations-$full-$tray-$light-${golds[0]}.tsv").writeText(out.toString())
        assertTrue("${wrong.size} wrong:\n" + wrong.take(25).joinToString("\n"), wrong.isEmpty())
    }
}

// split by how the favourites look too, so the parts run side by side
class HomeCombinations60TrayDarkTest : HomeCombinations(60, true, false, listOf(0, 1, 2))
class HomeCombinations60TrayDarkGlowTest : HomeCombinations(60, true, false, listOf(3, 4))
class HomeCombinations60LightTest : HomeCombinations(60, false, true, listOf(0, 1, 2))
class HomeCombinations60LightGlowTest : HomeCombinations(60, false, true, listOf(3, 4))
class HomeCombinations90TrayLightTest : HomeCombinations(90, true, true, listOf(0, 1, 2))
class HomeCombinations90TrayLightGlowTest : HomeCombinations(90, true, true, listOf(3, 4))
class HomeCombinations35DarkRingTest : HomeCombinations(35, false, false, listOf(0))
class HomeCombinations35DarkArcDotTest : HomeCombinations(35, false, false, listOf(1, 2))
class HomeCombinations35DarkGlowTest : HomeCombinations(35, false, false, listOf(3))
class HomeCombinations35DarkNoGoldTest : HomeCombinations(35, false, false, listOf(4))
class HomeCombinations160DarkRingTest : HomeCombinations(160, false, false, listOf(0))
class HomeCombinations160DarkArcDotTest : HomeCombinations(160, false, false, listOf(1, 2))
class HomeCombinations160DarkGlowTest : HomeCombinations(160, false, false, listOf(3))
class HomeCombinations160DarkNoGoldTest : HomeCombinations(160, false, false, listOf(4))
