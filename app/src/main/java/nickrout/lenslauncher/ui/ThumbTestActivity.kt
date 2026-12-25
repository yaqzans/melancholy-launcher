package nickrout.lenslauncher.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import nickrout.lenslauncher.AppsSingleton
import nickrout.lenslauncher.R
import nickrout.lenslauncher.util.Settings
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Settings > Controls > Tune it to my thumb.
 *
 * The test runs on the real launcher grid, with your apps, the real magnifier and a real joystick; opening an app is
 * intercepted, so nothing opens. Thirty target apps are spread over a 3 x 3 map of the screen. For each one it records
 * where the magnifier was when you let go (relative to the target's centre), whether you got the right app, how long
 * it took, and whether you used the joystick.
 *
 * From that: your hit rate; your pointing spread, the standard deviation of the landing points (ISO 9241-9 calls
 * 4.133 x that spread the "effective width", the target size you can hit about 96% of the time); and the time each
 * part of the screen takes (Fitts's law: far and small is slow). The suggestions follow simple rules from those
 * numbers, and the results screen shows the numbers and the map so they can be checked.
 */
class ThumbTestActivity : AppCompatActivity() {
    private companion object { const val TARGETS = 24 }


    private lateinit var root: FrameLayout
    private lateinit var settings: Settings
    private val d get() = resources.displayMetrics.density

    class Trial(val target: Int, val picked: Int, val dxDp: Float, val dyDp: Float, val ms: Long, val region: Int, val joystick: Boolean)

    override fun onCreate(savedInstanceState: Bundle?) {
        delegate.localNightMode = androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_YES
        super.onCreate(savedInstanceState)
        settings = Settings(this)
        root = FrameLayout(this).apply { setBackgroundColor(0xFF0D0D0F.toInt()) }
        setContentView(root)
        showIntro()
    }

    private fun text(s: String, sp: Float, color: Int, medium: Boolean = false) = TextView(this).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        setTextColor(color)
        setLineSpacing(0f, 1.25f)
        if (medium) typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
    }

    private fun button(s: String, primary: Boolean, onTap: () -> Unit) = TextView(this).apply {
        text = s
        gravity = Gravity.CENTER
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        setTextColor(if (primary) 0xFF111111.toInt() else 0xFFF5F5F7.toInt())
        background = ContextCompat.getDrawable(this@ThumbTestActivity, if (primary) R.drawable.pad_label_bg else R.drawable.chip_off)
        setPadding(0, (13 * d).toInt(), 0, (13 * d).toInt())
        setOnClickListener { onTap() }
    }

    private fun column(top: Float = 56f) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        // fitsSystemWindows here would replace this padding with the bar insets and push the text to the edge
        setPadding((26 * d).toInt(), (top * d).toInt(), (26 * d).toInt(), (40 * d).toInt())
    }

    private fun showIntro() {
        root.removeAllViews()
        val c = column()
        c.addView(text(getString(R.string.thumb_title), 28f, 0xFFF5F5F7.toInt(), true))
        c.addView(text(getString(R.string.thumb_intro), 16f, 0xFFB9B9BE.toInt()),
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = (14 * d).toInt() })
        c.addView(text(getString(R.string.thumb_how), 13.5f, 0xFF8E8E93.toInt()),
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = (14 * d).toInt() })
        c.addView(View(this), LinearLayout.LayoutParams(-1, 0, 1f))
        c.addView(button(getString(R.string.thumb_start), true) { startTest() }, LinearLayout.LayoutParams(-1, -2))
        c.addView(button(getString(R.string.thumb_default), false) { backToDefault() },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = (10 * d).toInt() })
        c.addView(text(getString(R.string.thumb_not_now), 14f, 0xFF8E8E93.toInt()).apply {
            gravity = Gravity.CENTER
            setPadding(0, (14 * d).toInt(), 0, 0)
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(-1, -2))
        root.addView(c, FrameLayout.LayoutParams(-1, -1))
    }

    private fun backToDefault() {
        settings.save(Settings.KEY_ICON_SIZE, Settings.DEFAULT_ICON_SIZE)
        settings.save(Settings.KEY_DISTORTION_FACTOR, Settings.DEFAULT_DISTORTION_FACTOR)
        settings.save(Settings.KEY_JOYSTICK_SPEED, Settings.DEFAULT_JOYSTICK_SPEED)
        android.widget.Toast.makeText(this, R.string.adjust_back_to_default, android.widget.Toast.LENGTH_SHORT).show()
        finish()
    }

    // ---- the test: the real grid, the real magnifier, a real joystick, 24 targets

    private lateinit var lens: LensView
    private lateinit var progress: TextView
    private val trials = ArrayList<Trial>()
    private val targets = ArrayList<Int>()
    private var shownAt = 0L

    // the apps home shows (hidden ones left out), so the test grid is the same as the real one
    private var testApps: List<nickrout.lenslauncher.model.App> = emptyList()

    private fun startTest() {
        val all = AppsSingleton.getInstance().apps
        val allIcons = AppsSingleton.getInstance().appIcons
        val keep = if (all == null || allIcons == null) emptyList() else all.indices.filter {
            it < allIcons.size && nickrout.lenslauncher.model.AppPersistent.getAppVisibility(
                all[it].packageName.toString(), all[it].name.toString())
        }
        val apps = ArrayList(keep.map { all!![it] })
        val icons = ArrayList(keep.map { allIcons!![it] })
        testApps = apps
        if (apps.size < 9) {
            android.widget.Toast.makeText(this, R.string.thumb_no_apps, android.widget.Toast.LENGTH_LONG).show()
            return
        }
        root.removeAllViews()
        trials.clear()
        targets.clear()
        lens = LensView(this).apply {
            fitsSystemWindows = true
            setApps(apps, icons)
            setTray(settings.getInt(Settings.KEY_HOME_STYLE, Settings.DEFAULT_HOME_STYLE) == 1)
            setLightWallpaper(false)
        }
        root.addView(lens, FrameLayout.LayoutParams(-1, -1))

        val left = settings.getBoolean(Settings.KEY_LEFT_HANDED)
        val joystick = JoystickView(this).apply {
            lensView = lens
            style = JoystickView.Style.HAIRLINE
            val speed = settings.getInt(Settings.KEY_JOYSTICK_SPEED, Settings.DEFAULT_JOYSTICK_SPEED)
            gain = if (speed == 0) 2f else if (speed == 2) 4f else 3f
        }
        val size = resources.getDimensionPixelSize(R.dimen.home_joystick_size)
        val margin = resources.getDimensionPixelSize(R.dimen.home_joystick_margin)
        val bottom = resources.getDimensionPixelSize(R.dimen.home_joystick_margin_bottom)
        root.addView(joystick, FrameLayout.LayoutParams(size, size, Gravity.BOTTOM or (if (left) Gravity.START else Gravity.END)).apply {
            setMargins(margin, 0, margin, bottom)
        })
        HomePlace.keep(root, joystick, bottom)

        progress = text("", 15f, 0xFFF5F5F7.toInt()).apply { gravity = Gravity.CENTER; fitsSystemWindows = true }
        root.addView(progress, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { topMargin = (40 * d).toInt() })

        lens.post {
            lens.setGridTop(lens.height * 0.16f)
            lens.setGridBottomReserve((bottom + size + 16 * d))
            lens.post { pickTargets(); next() }
        }
        lens.setPickListener(object : LensView.PickListener {
            override fun onPick(index: Int, touchX: Float, touchY: Float, joystick: Boolean) {
                record(index, touchX, touchY, joystick)
            }
        })
    }

    // a 3 x 3 map of the grid: three apps in each part of the top and middle rows (far from the thumb, where misses
    // and slow reaches happen) and two in the bottom row, in a mixed order. 24 targets: the spread estimate is about
    // as good as with 30 (+-15% instead of +-13%), and it takes about 30 to 40 seconds, so people finish it
    private fun pickTargets() {
        val apps = testApps
        val area = lens.getGridArea()
        val byRegion = Array(9) { ArrayList<Int>() }
        val r = RectF()
        for (i in apps.indices) {
            if (!lens.getRestRect(i, r)) continue
            byRegion[region(area, r.centerX(), r.centerY())].add(i)
        }
        val rnd = java.util.Random(11)
        val picked = ArrayList<Int>()
        for (reg in 0 until 9) {
            val list = byRegion[reg]
            list.shuffle(rnd)
            picked.addAll(list.take(if (reg < 6) 3 else 2)) // the bottom row, next to the thumb, needs fewer
        }
        // a region with few apps leaves gaps: fill up to TARGETS from the rest of the grid
        val rest = apps.indices.filter { it !in picked }.shuffled(rnd)
        picked.addAll(rest.take(max(0, TARGETS - picked.size)))
        picked.shuffle(rnd)
        targets.addAll(picked.take(TARGETS))
    }

    private fun region(area: RectF, x: Float, y: Float): Int {
        val col = ((x - area.left) / area.width() * 3).toInt().coerceIn(0, 2)
        val row = ((y - area.top) / area.height() * 3).toInt().coerceIn(0, 2)
        return row * 3 + col
    }

    private fun next() {
        val step = trials.size
        if (step >= targets.size) {
            lens.setPickListener(null)
            showResults()
            return
        }
        lens.setHighlightIndex(targets[step])
        progress.text = getString(R.string.thumb_progress_open, step + 1, targets.size)
        shownAt = SystemClock.uptimeMillis()
    }

    private fun record(picked: Int, x: Float, y: Float, joystick: Boolean) {
        val step = trials.size
        if (step >= targets.size) return
        val target = targets[step]
        val r = RectF()
        lens.getRestRect(target, r)
        val area = lens.getGridArea()
        trials.add(Trial(target, picked, (x - r.centerX()) / d, (y - r.centerY()) / d,
            SystemClock.uptimeMillis() - shownAt, region(area, r.centerX(), r.centerY()), joystick))
        lens.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
        lens.postDelayed({ next() }, 250)
    }

    // ---- results: the numbers, the map, the suggestions, and Keep / Try again / Keep old / Back to default

    private fun showResults() {
        val n = trials.size
        val hits = trials.count { it.picked == it.target }
        val hitRate = hits.toFloat() / max(1, n)
        // pointing spread: standard deviation of the landing points around each target's centre (dp)
        val mx = trials.map { it.dxDp }.average().toFloat()
        val my = trials.map { it.dyDp }.average().toFloat()
        val sx = sqrt(trials.map { (it.dxDp - mx) * (it.dxDp - mx) }.average()).toFloat()
        val sy = sqrt(trials.map { (it.dyDp - my) * (it.dyDp - my) }.average()).toFloat()
        val spread = sqrt((sx * sx + sy * sy) / 2f)
        val effectiveMm = 4.133f * spread * 0.1588f // dp to mm
        // the first target's time includes the screen coming up: leave it out of the timing
        val timed = trials.drop(1)
        val time = DoubleArray(9) { reg -> timed.filter { it.region == reg }.map { it.ms }.average().takeIf { !it.isNaN() } ?: 0.0 }
        val misses = IntArray(9) { reg -> trials.count { it.region == reg && it.picked != it.target } }
        val median = timed.map { it.ms }.sorted().let { if (it.isEmpty()) 0L else it[it.size / 2] }
        val left = settings.getBoolean(Settings.KEY_LEFT_HANDED)
        val far = if (left) 2 else 0 // the top corner away from the thumb
        val farSlow = median > 0 && time[far] > median * 1.6

        val size = settings.getFloat(Settings.KEY_ICON_SIZE)
        val strength = settings.getFloat(Settings.KEY_DISTORTION_FACTOR)
        val speed = settings.getInt(Settings.KEY_JOYSTICK_SPEED, Settings.DEFAULT_JOYSTICK_SPEED)
        val maxStrength = Settings.MIN_DISTORTION_FACTOR + Settings.MAX_DISTORTION_FACTOR / 2f
        val newStrength = when {
            hitRate < 0.85f -> strength + 1f
            hitRate < 0.94f -> strength + 0.5f
            hitRate >= 1f && spread < 3f -> strength - 0.5f
            else -> strength
        }.coerceIn(1.5f, maxStrength)
        val newSize = when {
            hitRate < 0.85f -> size + 2
            hitRate >= 1f && spread < 3f -> size - 2
            else -> size
        }.coerceIn(14f, Settings.MIN_ICON_SIZE + Settings.MAX_ICON_SIZE)
        val newSpeed = if (farSlow) min(2, speed + 1) else speed

        val why = ArrayList<String>()
        why.add(getString(R.string.thumb_why_hits, hits, n, (hitRate * 100).roundToInt()))
        why.add(getString(R.string.thumb_why_spread, String.format(java.util.Locale.US, "%.1f", effectiveMm)))
        when {
            hitRate < 0.94f -> why.add(getString(R.string.thumb_why_more))
            newStrength < strength -> why.add(getString(R.string.thumb_why_less))
            else -> why.add(getString(R.string.thumb_why_fine))
        }
        if (newSpeed != speed) why.add(getString(R.string.thumb_why_far2, String.format(java.util.Locale.US, "%.1f", time[far] / 1000.0)))

        root.removeAllViews()
        val scroll = android.widget.ScrollView(this)
        val c = column(40f)
        c.addView(text(getString(R.string.thumb_result_title), 26f, 0xFFF5F5F7.toInt(), true))
        c.addView(MapView(this, time, misses, median.toDouble()),
            LinearLayout.LayoutParams(-1, (250 * d).toInt()).apply { topMargin = (14 * d).toInt() })
        c.addView(text(getString(R.string.thumb_map_key), 12f, 0xFF8E8E93.toInt()).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = (6 * d).toInt() })
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = ContextCompat.getDrawable(this@ThumbTestActivity, R.drawable.settings_card_bg)
            setPadding((16 * d).toInt(), (4 * d).toInt(), (16 * d).toInt(), (4 * d).toInt())
        }
        val speeds = resources.getStringArray(R.array.joystick_speeds).map { it.substringBefore(':') }
        fun row(name: String, from: String, to: String) {
            card.addView(LinearLayout(this).apply {
                setPadding(0, (11 * d).toInt(), 0, (11 * d).toInt())
                addView(text(name, 15f, 0xFFF5F5F7.toInt()), LinearLayout.LayoutParams(0, -2, 1f))
                addView(text(if (from == to) from else "$from  →  $to", 15f,
                    if (from == to) 0xFF8E8E93.toInt() else ContextCompat.getColor(this@ThumbTestActivity, R.color.brandAccent)))
            })
        }
        row(getString(R.string.setting_min_icon_size), size.roundToInt().toString(), newSize.roundToInt().toString())
        row(getString(R.string.setting_distortion_factor), strength.toString(), newStrength.toString())
        row(getString(R.string.setting_joystick_speed), speeds[speed], speeds[newSpeed])
        c.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = (14 * d).toInt() })
        c.addView(text(why.joinToString(" "), 14f, 0xFFB9B9BE.toInt()),
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = (12 * d).toInt() })
        c.addView(button(getString(R.string.thumb_keep), true) {
            settings.save(Settings.KEY_ICON_SIZE, newSize)
            settings.save(Settings.KEY_DISTORTION_FACTOR, newStrength)
            settings.save(Settings.KEY_JOYSTICK_SPEED, newSpeed)
            android.widget.Toast.makeText(this, R.string.adjust_saved, android.widget.Toast.LENGTH_SHORT).show()
            finish()
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = (18 * d).toInt() })
        c.addView(button(getString(R.string.thumb_again), false) { startTest() },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = (10 * d).toInt() })
        c.addView(button(getString(R.string.thumb_default), false) { backToDefault() },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = (10 * d).toInt() })
        c.addView(text(getString(R.string.thumb_keep_old), 14f, 0xFF8E8E93.toInt()).apply {
            gravity = Gravity.CENTER
            setPadding(0, (14 * d).toInt(), 0, (4 * d).toInt())
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(-1, -2))
        scroll.addView(c)
        root.addView(scroll, FrameLayout.LayoutParams(-1, -1))
    }

    /** The screen as a 3 x 3 map: darker terracotta = slower there, a cross for each miss, the time in seconds. */
    private class MapView(context: Context, val time: DoubleArray, val misses: IntArray, val median: Double) : View(context) {
        private val d = resources.displayMetrics.density
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; color = 0xFFF5F5F7.toInt() }
        private val cross = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF5F5F7.toInt(); strokeWidth = 1.6f; style = Paint.Style.STROKE }
        private val r = RectF()

        override fun onDraw(canvas: Canvas) {
            val h = height.toFloat()
            val w = h * 0.62f // a phone-shaped map
            val x0 = (width - w) / 2f
            r.set(x0, 0f, x0 + w, h)
            fill.color = 0xFF1E1E21.toInt(); canvas.drawRoundRect(r, 16 * d, 16 * d, fill)
            val cw = (w - 16 * d) / 3f
            val ch = (h - 16 * d) / 3f
            val slowest = time.maxOrNull() ?: 1.0
            for (i in 0 until 9) {
                val cx = x0 + 8 * d + (i % 3) * cw
                val cy = 8 * d + (i / 3) * ch
                r.set(cx + 2 * d, cy + 2 * d, cx + cw - 2 * d, cy + ch - 2 * d)
                val t = if (slowest > 0) (time[i] / slowest).toFloat() else 0f
                fill.color = 0xFFE0643A.toInt(); fill.alpha = (30 + 180 * t * t).toInt()
                canvas.drawRoundRect(r, 8 * d, 8 * d, fill)
                text.textSize = 12 * d
                canvas.drawText(String.format(java.util.Locale.US, "%.1f s", time[i] / 1000.0), r.centerX(), r.centerY(), text)
                // up to three crosses, then a count, so they always fit the cell
                cross.strokeWidth = 1.6f * d
                val shown = min(misses[i], 3)
                val startX = r.centerX() - (shown - 1) * 6 * d
                val my = r.centerY() + 16 * d
                for (m in 0 until shown) {
                    val mx = startX + m * 12 * d
                    canvas.drawLine(mx - 3 * d, my - 3 * d, mx + 3 * d, my + 3 * d, cross)
                    canvas.drawLine(mx - 3 * d, my + 3 * d, mx + 3 * d, my - 3 * d, cross)
                }
                if (misses[i] > 3) {
                    text.textSize = 9 * d
                    canvas.drawText("+" + (misses[i] - 3), r.centerX() + 30 * d, my + 3 * d, text)
                }
            }
        }
    }
}
