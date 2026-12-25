package nickrout.lenslauncher.ui

import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import nickrout.lenslauncher.AppsSingleton
import nickrout.lenslauncher.R
import nickrout.lenslauncher.model.App
import nickrout.lenslauncher.model.AppPersistent
import nickrout.lenslauncher.util.Flick
import nickrout.lenslauncher.util.FocusHours
import nickrout.lenslauncher.util.Settings
import nickrout.lenslauncher.util.SystemUsage
import nickrout.lenslauncher.util.UsageTracker

/**
 * Settings › Bottom bar › Flick to open: on or off, the three apps, and a try-out with your own thumb that measures how
 * quick your flicks are against your aiming, so the two are never mixed up (util/Flick.kt).
 */
class FlickActivity : AppCompatActivity() {

    private lateinit var settings: Settings
    private var practice: Practice? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        settings = Settings(this)
        delegate.localNightMode = settings.nightMode
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (practice != null) show() else finish() }
        })
        show()
    }

    private fun idOf(a: App) = AppPersistent.generateIdentifier(a.packageName.toString(), a.name.toString())
    private fun installed(): List<App> = AppsSingleton.getInstance().apps.orEmpty().filter { it.packageName.toString() != packageName }
    private fun iconOf(id: String): android.graphics.Bitmap? {
        val apps = AppsSingleton.getInstance().apps.orEmpty()
        val i = apps.indexOfFirst { idOf(it) == id }
        return AppsSingleton.getInstance().appIcons.orEmpty().getOrNull(i)
    }

    /** What to start with: the three apps opened most, without the ones you hold back. */
    internal fun usual(): List<String> {
        val held = FocusHours.apps(settings) + FocusHours.limits(settings).keys
        return installed().filter { it.packageName.toString() !in held }
            .map { idOf(it) to UsageTracker.opens(idOf(it)) + SystemUsage.intensity(it.packageName.toString()) }
            .filter { it.second > 0f }.sortedByDescending { it.second }.take(Flick.DIRECTIONS).map { it.first }
    }

    internal fun show() {
        practice?.stop()
        practice = null
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val page = PanelPage(this, R.string.flick_title)
        val on = settings.getBoolean(Settings.KEY_FLICK)
        // the first time: your most used apps are filled in already, still switched off
        if (settings.getString(Settings.KEY_FLICK_APPS).isEmpty()) usual().let { if (it.isNotEmpty()) Flick.setApps(settings, it) }
        val apps = Flick.apps(settings)
        page.note(getString(R.string.flick_note))
        page.row(page.card(), getString(R.string.flick_title), getString(R.string.flick_switch_line),
            state = getString(if (on) R.string.search_on else R.string.search_off), good = on) {
            if (!on && apps.all { it.isEmpty() }) Flick.setApps(settings, usual())
            settings.save(Settings.KEY_FLICK, !on)
            settings.save(Settings.KEY_FLICK_USES, 0) // the icons show again while you get used to it
            show()
        }
        page.heading(R.string.flick_apps)
        val card = page.card()
        for ((i, words) in directions(settings).withIndex()) {
            val app = installed().firstOrNull { idOf(it) == apps[i] }
            page.row(card, getString(words), app?.label ?: getString(R.string.flick_none),
                iconOf(apps[i])?.takeIf { app != null }?.let { BitmapDrawable(resources, it) }, getString(R.string.flick_change), true) { pick(i) }
        }
        page.buttons(R.string.flick_try to if (apps.any { it.isNotEmpty() } && settings.getBoolean(Settings.KEY_JOYSTICK)) ({ tryOut() }) else null)
        page.heading(R.string.flick_safe)
        val safe = page.card()
        val thumb = Flick.Thumb.of(settings.getString(Settings.KEY_FLICK_THUMB))
        page.row(safe, getString(R.string.flick_safe_quick, seconds(thumb.limitMs)), getString(R.string.flick_safe_quick_line))
        page.row(safe, getString(R.string.flick_safe_clear), getString(R.string.flick_safe_clear_line))
        page.row(safe, getString(R.string.flick_safe_speed), getString(R.string.flick_safe_speed_line)) {
            startActivity(android.content.Intent(this, SpeedActivity::class.java))
        }
    }

    private fun seconds(ms: Long) = getString(R.string.flick_seconds, ms / 1000f)

    // the same picker as the focus row's: every app with its icon, a search box, the letters
    private fun pick(direction: Int) {
        picking = true
        startActivity(android.content.Intent(this, FocusRowPickActivity::class.java).putExtra(FocusRowPickActivity.EXTRA_FLICK, direction))
    }
    private var picking = false

    override fun onResume() {
        super.onResume()
        if (picking) { picking = false; show() } // back from choosing
    }

    // ---- the try-out: the real grid, the real magnifier and the real joystick; nothing opens

    private fun tryOut() {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        practice = Practice().also { it.start() }
    }

    internal inner class Practice {
        private val d = resources.displayMetrics.density
        private val sides = Flick.apps(settings).indices.filter { Flick.apps(settings)[it].isNotEmpty() }
        // three flicks to each side with an aim after every third, so your thumb never gets into one rhythm
        internal val steps: List<Int> = (List(3) { sides }.flatMap { it.shuffled(java.util.Random(7L + it.hashCode())) }).chunked(3).flatMap { it + AIM }
        internal val flicks = ArrayList<Flick.Sample>()
        internal val aims = ArrayList<Long>()
        private var step = 0
        private lateinit var lens: LensView
        private lateinit var words: TextView
        private lateinit var more: TextView
        private lateinit var hints: FlickHints
        private val mirrored = settings.getBoolean(Settings.KEY_LEFT_HANDED)

        fun start() {
            val root = FrameLayout(this@FlickActivity).apply { setBackgroundColor(0xFF0D0D0F.toInt()) }
            lens = LensView(this@FlickActivity).apply {
                fitsSystemWindows = true
                setApps(AppsSingleton.getInstance().apps, AppsSingleton.getInstance().appIcons)
                setTray(settings.getInt(Settings.KEY_HOME_STYLE, Settings.DEFAULT_HOME_STYLE) == 1)
                setLightWallpaper(false)
                setPickListener { _, _, _, _ -> } // nothing opens here
            }
            root.addView(lens, FrameLayout.LayoutParams(-1, -1))
            hints = FlickHints(this@FlickActivity).apply {
                icons = Flick.apps(settings).map { iconOf(it) }
                leftHanded = mirrored
            }
            root.addView(hints, FrameLayout.LayoutParams(-1, -1))
            val joystick = JoystickView(this@FlickActivity).apply {
                lensView = lens
                style = JoystickView.styleFromIndex(settings.getInt(Settings.KEY_JOYSTICK_STYLE, Settings.DEFAULT_JOYSTICK_STYLE))
                val speed = settings.getInt(Settings.KEY_JOYSTICK_SPEED, Settings.DEFAULT_JOYSTICK_SPEED)
                gain = if (speed == 0) 2f else if (speed == 2) 4f else 3f
                quick = object : JoystickView.Quick {
                    // wide open while we find out what your thumb does
                    override fun thumb() = if (steps.getOrElse(step) { AIM } == AIM) null else Flick.Thumb(PROBE_MS)
                    override fun leftHanded(): Boolean = mirrored
                    override fun ready() = true
                    override fun onTouch(what: Int, angle: Float, ms: Long) = touched(what, angle, ms)
                }
            }
            val size = resources.getDimensionPixelSize(R.dimen.home_joystick_size)
            val margin = resources.getDimensionPixelSize(R.dimen.home_joystick_margin)
            val bottom = resources.getDimensionPixelSize(R.dimen.home_joystick_margin_bottom)
            root.addView(joystick, FrameLayout.LayoutParams(size, size, Gravity.BOTTOM or (if (mirrored) Gravity.START else Gravity.END)).apply { setMargins(margin, 0, margin, bottom) })
            fun line(size: Float, ink: Int) = TextView(this@FlickActivity).apply { textSize = size; setTextColor(ink); gravity = Gravity.CENTER }
            words = line(22f, 0xFFF5F5F7.toInt())
            more = line(14f, 0xFF9A989D.toInt())
            root.addView(android.widget.LinearLayout(this@FlickActivity).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                setPadding((24 * d).toInt(), (64 * d).toInt(), (24 * d).toInt(), 0)
                addView(words); addView(more, android.widget.LinearLayout.LayoutParams(-1, -2).apply { topMargin = (6 * d).toInt() })
            }, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))
            setContentView(root)
            HomePlace.keep(root, joystick, bottom)
            joystick.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                hints.cx = joystick.x + joystick.width / 2f; hints.cy = joystick.y + joystick.height / 2f
                lens.setGridTop(lens.height * 0.19f); lens.setGridBottomReserve(bottom + size + 16 * d)
            }
            hints.show(true)
            ask(null)
        }

        private fun nameOf(side: Int) = installed().firstOrNull { idOf(it) == Flick.apps(settings)[side] }?.label ?: getString(R.string.flick_none)

        private fun ask(remark: String?) {
            val now = steps[step]
            hints.ask = if (now == AIM) -1 else now
            hints.show(now != AIM)
            lens.setHighlightIndex(if (now == AIM) (step * 7 + 3) % maxOf(1, lens.appCount()) else -1)
            words.text = if (now == AIM) getString(R.string.flick_do_aim) else getString(R.string.flick_do, nameOf(now))
            more.text = remark ?: getString(R.string.flick_step, step + 1, steps.size)
        }

        internal fun touched(what: Int, angle: Float, ms: Long) {
            val now = steps.getOrNull(step) ?: return
            if (now == AIM) {
                if (what == Flick.TAP) return ask(getString(R.string.flick_aim_more))
                aims += ms
            } else {
                if (what == Flick.TAP) return ask(getString(R.string.flick_not_tap))
                if (what == Flick.AIM) return ask(getString(R.string.flick_quicker))
                flicks += Flick.Sample(now, ms, angle)
            }
            lens.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
            step++
            if (step >= steps.size) results() else ask(null)
        }

        private fun results() {
            val thumb = Flick.learn(flicks, aims)
            val right = flicks.count { it.ms <= thumb.limitMs && Flick.direction(it.angle, thumb) == it.direction }
            settings.save(Settings.KEY_FLICK_THUMB, thumb.save())
            settings.save(Settings.KEY_FLICK_USES, 0)
            stop()
            practice = null
            val page = PanelPage(this@FlickActivity, R.string.flick_title)
            page.note(getString(if (right >= flicks.size - 1) R.string.flick_done_good else R.string.flick_done_some))
            val card = page.card()
            page.row(card, getString(R.string.flick_done_right), getString(R.string.flick_done_right_line), state = getString(R.string.speed_of, right, flicks.size), good = true)
            page.row(card, getString(R.string.flick_done_flick), getString(R.string.flick_done_flick_line), state = seconds(flicks.map { it.ms }.sorted()[flicks.size / 2]))
            page.row(card, getString(R.string.flick_done_aim), getString(R.string.flick_done_aim_line), state = seconds(aims.min()))
            page.row(card, getString(R.string.flick_done_limit), getString(R.string.flick_done_limit_line), state = seconds(thumb.limitMs), good = true)
            page.buttons(R.string.flick_keep to { settings.save(Settings.KEY_FLICK, true); show() }, R.string.flick_again to { tryOut() })
        }

        fun stop() { if (::lens.isInitialized) lens.setPickListener(null); if (::hints.isInitialized) hints.show(false) }
    }

    override fun onDestroy() { practice?.stop(); super.onDestroy() }

    companion object {
        /** The three directions in words, for the hand that holds the phone. */
        fun directions(s: Settings) = listOf(R.string.flick_up, R.string.flick_between, if (s.getBoolean(Settings.KEY_LEFT_HANDED)) R.string.flick_right else R.string.flick_left)

        /** For the row in Settings: which app is where. */
        @JvmStatic
        fun appsInShort(c: android.content.Context): String {
            val s = Settings(c)
            val all = AppsSingleton.getInstance().apps.orEmpty()
            val names = Flick.apps(s).mapIndexedNotNull { i, id ->
                all.firstOrNull { AppPersistent.generateIdentifier(it.packageName.toString(), it.name.toString()) == id }?.let { c.getString(directions(s)[i]) + ": " + it.label }
            }
            return if (names.isEmpty()) c.getString(R.string.flick_apps_none) else names.joinToString("\n")
        }

        private const val AIM = -1
        private const val PROBE_MS = 320L
    }
}
