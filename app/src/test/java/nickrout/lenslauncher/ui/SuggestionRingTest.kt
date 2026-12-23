package nickrout.lenslauncher.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import nickrout.lenslauncher.model.App
import nickrout.lenslauncher.util.NotificationDots
import nickrout.lenslauncher.util.Settings
import nickrout.lenslauncher.util.SettingsRules
import nickrout.lenslauncher.util.UsageTracker
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * docs/RULES.md: the green ring with everything else at once. It takes the usage ring's place on its app: easy to see, never
 * past where that ring ends, never on a letter, an icon or a dot, and nothing else on home moves because of it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h731dp-210dpi", application = android.app.Application::class)
abstract class SuggestionRing(private val n: Int, private val tray: Boolean, private val light: Boolean) {

    private val c get() = RuntimeEnvironment.getApplication()
    private val w = 540   // half the density of his phones, same layout
    private val h = 750
    private fun field(name: String) = LensView::class.java.getDeclaredField(name).apply { isAccessible = true }

    private fun view(): LensView {
        val v = LensView(android.view.ContextThemeWrapper(c, nickrout.lenslauncher.R.style.AppTheme))
        val apps = ArrayList<App>(); val icons = ArrayList<Bitmap>()
        for (i in 0 until n) {
            apps += App().apply { label = "${'A' + i * 26 / n} app $i"; packageName = "p$i"; name = "a"; installDate = 0L; id = i }
            icons += Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888).also { Canvas(it).drawCircle(48f, 48f, 48f, Paint(1).apply { color = Color.rgb(70, 90 + i % 5 * 20, 150) }) }
        }
        v.setTray(tray); v.setLightWallpaper(light); v.setReducedMotion(true); v.setGridTop(30f); v.setGridBottomReserve(10f); v.setApps(apps, icons)
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
        return v
    }

    private val shot by lazy { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) }
    private fun draw(v: LensView): IntArray {
        shot.eraseColor(if (light) Color.rgb(244, 242, 238) else Color.rgb(13, 13, 15))
        v.draw(Canvas(shot))
        return IntArray(w * h).also { shot.getPixels(it, 0, w, 0, 0, w, h) }
    }

    // green like the ring, unlike anything else on this home
    private fun green(p: Int) = Color.green(p) > Color.red(p) + 70 && Color.green(p) > Color.blue(p) + 50

    @Test
    fun theRingWithEverythingElse() {
        val v = view(); val prefs = android.preference.PreferenceManager.getDefaultSharedPreferences(c); val wrong = ArrayList<String>(); var seen = 0
        val ids = field("mIdentifiers").get(v) as Array<*>
        fun f(name: String) = UsageTracker::class.java.getDeclaredField(name).apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST") (f("counts").get(null) as HashMap<String, Int>).also { m -> ids.forEach { m[it as String] = 9 } }
        f("maxCount").setInt(null, 9)
        field("mFavourite").set(v, BooleanArray(n) { true })
        NotificationDots.enabled = true
        NotificationDots::class.java.getDeclaredField("packages").apply { isAccessible = true }.set(null, (0 until n).map { "p$it" }.toSet())
        val app = n / 2 - (n / 2) % 2 // the first of its letter on a crowded row
        val start = (field("mLetterStart").get(v) as BooleanArray).let { s -> (app until n).first { s[it] } }
        for (ring in listOf(-1, 0, 1, 2, 3)) for (gold in 0..4) for (place in -1..3) for (style in if (place < 0) intArrayOf(0) else SettingsRules.letterStyles(place)) {
            f("lastRecompute").setLong(null, System.currentTimeMillis())
            prefs.edit().putBoolean(Settings.KEY_USAGE_RINGS, ring >= 0).putInt(Settings.KEY_HALO_STYLE, maxOf(0, ring)).putInt(Settings.KEY_FAV_MARK, gold)
                .putBoolean(Settings.KEY_TRAY_LETTERS, place >= 0).putInt(Settings.KEY_LETTER_PLACE, maxOf(0, place)).putInt(Settings.KEY_LETTER_STYLE, style)
                .putInt(Settings.KEY_LETTER_SIZE, 5).putBoolean(Settings.KEY_SHOW_NEW_APP_TAG, true).commit()
            v.endSuggestion(); val without = draw(v)
            for (which in listOf(start, start + 1)) {
            val what = "ring $ring gold $gold letters $place/$style app $which"
            v.showSuggestion("p$which", null, null); val with = draw(v); v.endSuggestion()
            seen++
            val rest = RectF(); v.appBounds(which, rest)
            val size = rest.width(); val d = c.resources.displayMetrics.density
            val reach = if (ring == 3) size * 0.61f + maxOf(d, size * 0.04f) else size * 0.65f + 1.2f * d
            var ink = 0; var outside = 0; var onIcons = 0
            for (y in 0 until h) for (x in 0 until w) {
                val i = y * w + x
                if (!green(with[i]) || green(without[i])) continue
                ink++
                val far = Math.hypot(x + 0.5 - rest.centerX(), y + 0.5 - rest.centerY())
                if (far > reach + 1.0) outside++
                if (far < size / 2 - 1) onIcons++
            }
            // seen: a good part of the full band (a letter's line, the dots and their edges may take a bite)
            val stroke = maxOf(2.2f * c.resources.displayMetrics.density, size * 0.1f)
            val band = 2 * Math.PI * (reach - stroke / 2) * stroke
            if (ink < band * 0.7) wrong += "hard to see, $ink of ${band.toInt()}: $what"
            if (outside > 0) wrong += "$outside past the usage ring's place: $what"
            if (onIcons > 0) wrong += "$onIcons on the icon: $what"
            // everything beyond this app's own ring and gold is exactly as it was, when the app wore no wider mark before
            if (gold == 4 && ring >= 0) {
                val far = (0 until w * h).count { i -> with[i] != without[i] && Math.hypot(i % w + 0.5 - rest.centerX(), i / w + 0.5 - rest.centerY()) > reach + (if (ring == 2 || ring == 0) size * 0.4 else size * 0.12) } // a glow's soft light goes with it
                if (far > 0) wrong += "$far pixels moved elsewhere: $what"
            }
            if (System.getenv("PICTURES") != null && place == 0 && style == 0 && which == start && gold != 4 && ring == 1 && gold == 0)
                File("build/pictures").apply { mkdirs() }.resolve("ring-$n-$tray-$light.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } }
        println("RINGS $seen mixes, $n apps")
        assertTrue("${wrong.size} of $seen wrong\n" + wrong.take(20).joinToString("\n"), wrong.isEmpty())
    }
}

class SuggestionRing60TrayTest : SuggestionRing(60, true, false)
class SuggestionRing90LightTest : SuggestionRing(90, false, true)
class SuggestionRing160Test : SuggestionRing(160, true, false)
class SuggestionRing35LightTest : SuggestionRing(35, true, true)
