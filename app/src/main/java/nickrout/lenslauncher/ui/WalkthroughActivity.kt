package nickrout.lenslauncher.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Bundle
import android.util.AttributeSet
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import nickrout.lenslauncher.R
import nickrout.lenslauncher.util.Settings
import kotlin.math.hypot
import kotlin.math.max

/**
 * First-run walkthrough: eight short pages - magnifier, usage rings, joystick, gesture
 * line, pins, widgets, home, set it up. Each picture is a small phone showing the thumb, the move and the result. A small
 * info mark by the title shows where to change it (and what it needs) only when tapped; the last page lists every
 * permission with a tap-to-allow row and says once that everything can be changed in Settings. Skippable. Shown once when the launcher first opens as home;
 * Settings > Launcher > "Show the tour again" reopens it.
 */
class WalkthroughActivity : AppCompatActivity() {

    private var page = 0
    private lateinit var art: WalkthroughArtView
    private lateinit var title: TextView
    private lateinit var body: TextView
    private lateinit var next: TextView
    private lateinit var skip: TextView
    private lateinit var tip: TextView
    private lateinit var info: TextView
    private lateinit var setupScroll: View
    private lateinit var looks: View
    private lateinit var action: TextView
    private lateinit var setup: android.widget.LinearLayout
    private lateinit var dots: List<View>

    // page order; WalkthroughArtView.page uses the same numbers
    private val titles = intArrayOf(R.string.tour_title_lens, R.string.tour_title_joystick, R.string.tour_title_flick,
        R.string.tour_title_pad, R.string.tour_title_read, R.string.tour_title_looks, R.string.tour_title_learns,
        R.string.tour_title_home, R.string.tour_title_setup)
    private val bodies = intArrayOf(R.string.tour_body_lens, R.string.tour_body_joystick, R.string.tour_body_flick,
        R.string.tour_body_pad, R.string.tour_body_read, R.string.tour_body_looks, R.string.tour_body_learns,
        R.string.tour_body_home, R.string.tour_body_setup)
    // what the info mark says: where to change it, and what it needs (0 = no info mark)
    private val tips = intArrayOf(R.string.tour_tip_lens, R.string.tour_tip_joystick, R.string.tour_tip_flick,
        R.string.tour_tip_pad, R.string.tour_tip_read, R.string.tour_tip_looks, R.string.tour_tip_learns, R.string.tour_tip_home, 0)
    private val last get() = titles.size - 1

    override fun onCreate(savedInstanceState: Bundle?) {
        // the art and the hint text are drawn for a dark page: never let a light system theme turn the page light
        delegate.localNightMode = androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_YES
        super.onCreate(savedInstanceState)
        showing = true
        setContentView(R.layout.activity_walkthrough)
        art = findViewById(R.id.tour_art)
        title = findViewById(R.id.tour_title)
        body = findViewById(R.id.tour_body)
        next = findViewById(R.id.tour_next)
        skip = findViewById(R.id.tour_skip)
        tip = findViewById(R.id.tour_tip)
        info = findViewById(R.id.tour_info)
        info.setOnClickListener {
            tip.visibility = if (tip.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            if (tip.visibility == View.VISIBLE) { tip.alpha = 0f; tip.animate().alpha(1f).setDuration(160).start() }
        }
        setupScroll = findViewById(R.id.tour_setup_scroll)
        looks = findViewById(R.id.tour_looks_scroll)
        action = findViewById(R.id.tour_action)
        action.setOnClickListener {
            if (page == FLICK) startActivity(android.content.Intent(this, FlickActivity::class.java))
            else if (page == READ) {
                val s = Settings(this)
                val on = !(s.getBoolean(Settings.KEY_PEEK) && s.getBoolean(Settings.KEY_NOTIFICATION_DOTS))
                s.save(Settings.KEY_PEEK, on)
                if (on) s.save(Settings.KEY_NOTIFICATION_DOTS, true) // the dot says there is something to read
                nickrout.lenslauncher.util.PollexNotificationListener.peekChanged()
                showAction()
                if (on && !nickrout.lenslauncher.util.NotificationDots.hasAccess(this))
                    android.widget.Toast.makeText(this, R.string.tour_read_access, android.widget.Toast.LENGTH_LONG).show()
            }
        }
        // a tap uses the look at once: home already wears it when the tour closes. Your own mix stays on offer
        findViewById<LooksView>(R.id.tour_looks).apply {
            tallest = (resources.configuration.screenHeightDp * 0.36f * resources.displayMetrics.density).toInt()
            onPick = { nickrout.lenslauncher.util.Look.use(this@WalkthroughActivity, it.values) }
        }
        setup = findViewById(R.id.tour_setup)
        val dotRow = findViewById<android.widget.LinearLayout>(R.id.tour_dots)
        val d = resources.displayMetrics.density
        dots = titles.indices.map {
            View(this).apply { setBackgroundResource(R.drawable.tour_dot) }.also { v ->
                dotRow.addView(v, android.widget.LinearLayout.LayoutParams((5 * d).toInt(), (5 * d).toInt()).apply {
                    marginEnd = (6 * d).toInt()
                })
            }
        }
        // predictive back (targetSdk 36) never calls onBackPressed(): register a callback instead
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = done()
        })
        next.setOnClickListener { if (page < last) show(page + 1) else done() }
        skip.setOnClickListener { done() }
        show((savedInstanceState?.getInt("page", 0) ?: intent.getIntExtra(EXTRA_PAGE, 0)).coerceIn(0, last))
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("page", page) // keep the page on rotation
    }

    private fun show(p: Int) {
        page = p
        art.page = p
        title.setText(titles[p])
        body.setText(bodies[p])
        tip.visibility = View.GONE
        info.visibility = if (tips[p] != 0) View.VISIBLE else View.GONE
        if (tips[p] != 0) tip.setText(tips[p])
        art.visibility = if (p == last || p == LOOKS) View.INVISIBLE else View.VISIBLE
        looks.visibility = if (p == LOOKS) View.VISIBLE else View.GONE
        setupScroll.visibility = if (p == last) View.VISIBLE else View.GONE
        body.minLines = if (p == last) 1 else 4 // the permission list needs the room
        if (p == last) fillSetup()
        next.setText(if (p < last) R.string.tour_next else R.string.tour_start)
        skip.visibility = if (p < last) View.VISIBLE else View.INVISIBLE
        val d = resources.displayMetrics.density
        dots.forEachIndexed { i, v ->
            v.layoutParams = v.layoutParams.apply { width = ((if (i == p) 16 else 5) * d).toInt() }
            v.alpha = if (i == p) 1f else 0.3f
        }
        showAction()
        for (v in listOf(art, title, body, setupScroll, looks, action)) {
            v.alpha = 0f
            v.animate().alpha(1f).setDuration(260).start()
        }
    }

    private fun showAction() {
        action.visibility = if (page == FLICK || page == READ) View.VISIBLE else View.INVISIBLE
        val s = Settings(this)
        val on = if (page == FLICK) s.getBoolean(Settings.KEY_FLICK) else s.getBoolean(Settings.KEY_PEEK) && s.getBoolean(Settings.KEY_NOTIFICATION_DOTS)
        action.setText(if (page == FLICK) (if (on) R.string.tour_flick_on else R.string.tour_flick_off) else if (on) R.string.tour_read_on else R.string.tour_read_off)
    }

    // ---- last page: every permission, what it is for, and a tap that goes to the right place in Android

    override fun onResume() {
        super.onResume()
        if (::setup.isInitialized && page == last) fillSetup() // back from Android settings: show what changed
        if (::action.isInitialized) showAction() // back from Flick to open
    }

    private class Need(val title: Int, val why: Int, val granted: () -> Boolean, val ask: () -> Unit)

    private fun permissionRows(): List<Need> = listOf(
        Need(R.string.setup_home, R.string.setup_home_why,
            { nickrout.lenslauncher.util.LauncherUtil.isLauncherDefault(application) },
            { nickrout.lenslauncher.util.LauncherUtil.resetPreferredLauncherAndOpenChooser(this) }),
        Need(R.string.setup_usage, R.string.setup_usage_why,
            { nickrout.lenslauncher.util.SystemUsage.hasAccess(this) },
            { open(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS) }),
        Need(R.string.setup_notifications, R.string.setup_notifications_why,
            { nickrout.lenslauncher.util.NotificationDots.hasAccess(this) },
            { open(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) }),
        Need(R.string.setup_accessibility, R.string.setup_accessibility_why,
            { nickrout.lenslauncher.background.PollexAccessibilityService.isEnabled(this) },
            { open(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS) }),
        Need(R.string.setup_calendar, R.string.setup_calendar_why,
            { nickrout.lenslauncher.util.NextEvent.hasAccess(this) },
            { ask(android.Manifest.permission.READ_CALENDAR) }),
        Need(R.string.setup_location, R.string.setup_location_why,
            { nickrout.lenslauncher.util.Weather.hasLocation(this) },
            { ask(android.Manifest.permission.ACCESS_COARSE_LOCATION) }),
    )

    private fun open(action: String) {
        try {
            startActivity(android.content.Intent(action))
        } catch (e: Exception) {
            startActivity(android.content.Intent(android.provider.Settings.ACTION_SETTINGS))
        }
    }

    private fun ask(permission: String) {
        if (android.os.Build.VERSION.SDK_INT >= 23) requestPermissions(arrayOf(permission), REQUEST_PERMISSION)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_PERMISSION || permissions.isEmpty()) return
        val granted = grantResults.isNotEmpty() && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED
        val s = Settings(this)
        if (granted && permissions[0] == android.Manifest.permission.ACCESS_COARSE_LOCATION
            && s.getInt(Settings.KEY_WEATHER, Settings.DEFAULT_WEATHER) == 0) {
            s.save(Settings.KEY_WEATHER, 1) // allowed for the weather: show it, on the date line
        }
        if (!granted && android.os.Build.VERSION.SDK_INT >= 23 && !shouldShowRequestPermissionRationale(permissions[0])) {
            // Android will not ask again: the app's own page is the only place left to allow it
            startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                android.net.Uri.parse("package:$packageName")))
        }
        fillSetup()
    }

    private fun fillSetup() {
        setup.removeAllViews()
        val d = resources.displayMetrics.density
        val ink = androidx.core.content.ContextCompat.getColor(this, R.color.panelInk)
        val mute = androidx.core.content.ContextCompat.getColor(this, R.color.panelMute)
        val accent = 0xFFE0643A.toInt()
        for (n in permissionRows()) {
            val ok = n.granted()
            setup.addView(android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding((12 * d).toInt(), (8 * d).toInt(), (12 * d).toInt(), (8 * d).toInt())
                background = androidx.core.content.ContextCompat.getDrawable(this@WalkthroughActivity, R.drawable.app_row_bg)
                addView(android.widget.LinearLayout(this@WalkthroughActivity).apply {
                    orientation = android.widget.LinearLayout.VERTICAL
                    addView(TextView(this@WalkthroughActivity).apply {
                        setText(n.title); setTextColor(ink); textSize = 15.5f
                        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
                    })
                    addView(TextView(this@WalkthroughActivity).apply {
                        setText(n.why); setTextColor(mute); textSize = 13f; setLineSpacing(0f, 1.15f)
                    })
                }, android.widget.LinearLayout.LayoutParams(0, -2, 1f))
                addView(TextView(this@WalkthroughActivity).apply {
                    setText(if (ok) R.string.setup_done else R.string.setup_allow)
                    textSize = 13.5f
                    setTextColor(if (ok) mute else accent)
                    background = if (ok) null else androidx.core.content.ContextCompat.getDrawable(this@WalkthroughActivity, R.drawable.tour_chip)
                    setPadding((14 * d).toInt(), (7 * d).toInt(), (14 * d).toInt(), (7 * d).toInt())
                    if (ok) setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, 0, 0)
                }, android.widget.LinearLayout.LayoutParams(-2, -2).apply { marginStart = (12 * d).toInt() })
                isEnabled = !ok
                if (!ok) setOnClickListener { n.ask() }
                contentDescription = getString(n.title) + ". " + getString(n.why) + ". " + getString(if (ok) R.string.setup_done else R.string.setup_allow)
            }, android.widget.LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = (4 * d).toInt() })
        }
    }

    private fun done() {
        Settings(this).save(Settings.KEY_WALKTHROUGH_DONE, true)
        finish()
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
    }

    override fun onDestroy() {
        showing = false
        super.onDestroy()
    }

    companion object {
        private const val REQUEST_PERMISSION = 51
        /** Open at this page (the settings search, for "how do I"). */
        const val EXTRA_PAGE = "page"
        private const val FLICK = 2 // these two are off until you want them: a button to turn them on right here
        private const val READ = 4
        private const val LOOKS = 5 // the page with the ready-made looks
        private var showing = false

        @JvmStatic
        fun isShowing(): Boolean = showing
    }

}

/**
 * The picture for each tour page: a small phone showing your thumb, what you do and what happens, moving in a loop.
 * Drawn, not screenshots, so it never shows anyone's own apps. With animations off it stands still at the telling moment.
 */
class WalkthroughArtView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0,
) : View(context, attrs, defStyle) {

    var page = 0
        set(value) { field = value; from = android.os.SystemClock.uptimeMillis(); invalidate() }

    /** For pictures and tests: stand still at this second of the loop. */
    var still = -1f
        set(value) { field = value; invalidate() }

    private var from = android.os.SystemClock.uptimeMillis()
    private val moving = !nickrout.lenslauncher.util.Motion.reduced(context) &&
        android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f

    private val d = resources.displayMetrics.density
    private val ink = Color.rgb(245, 245, 247)
    private val mute = Color.rgb(142, 142, 147)
    private val accent = Color.rgb(224, 100, 58)
    private val green = Color.rgb(74, 226, 122)
    private val appColors = intArrayOf(
        0xFFE94B3C.toInt(), 0xFF3B82F6.toInt(), 0xFF22C55E.toInt(), 0xFFF59E0B.toInt(), 0xFFA855F7.toInt(),
        0xFFEC4899.toInt(), 0xFF14B8A6.toInt(), 0xFFEAB308.toInt(), 0xFFF97316.toInt(), 0xFF64748B.toInt(),
        0xFF0EA5E9.toInt(), 0xFFD946EF.toInt(),
    )
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val r = RectF()
    private val glass = Path()
    private val thin = android.graphics.Typeface.create("sans-serif-thin", android.graphics.Typeface.NORMAL)

    // the phone: 150 x 266 units, scaled to fit the view, centred
    private var s = 1f
    private var ox = 0f
    private var oy = 0f
    private fun X(v: Float) = ox + v * s
    private fun Y(v: Float) = oy + v * s

    // time: how far t is between a and b, 0 to 1, eased
    private fun seg(t: Float, a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)
    private fun ease(t: Float, a: Float, b: Float) = seg(t, a, b).let { it * it * (3 - 2 * it) }
    private fun mix(a: Float, b: Float, k: Float) = a + (b - a) * k

    private val loops = floatArrayOf(5.2f, 5.6f, 7.4f, 11f, 5.6f, 1f, 6f, 6.4f, 1f)
    private val telling = floatArrayOf(2.4f, 2.9f, 1.05f, 1.6f, 2.6f, 0f, 2.6f, 4.2f, 0f)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        s = minOf(width / 190f, height / 290f)
        ox = (width - 150 * s) / 2f
        oy = (height - 280 * s) / 2f
        if (page !in loops.indices || loops[page] <= 1f) return // the looks and the permissions have the screen
        val t = if (still >= 0f) still else if (!moving) telling[page] else ((android.os.SystemClock.uptimeMillis() - from) / 1000f) % loops[page]
        phone(canvas)
        canvas.save()
        glass.rewind()
        glass.addRoundRect(X(0f), Y(0f), X(150f), Y(266f), 20f * s, 20f * s, Path.Direction.CW)
        canvas.clipPath(glass)
        when (page) {
            0 -> lens(canvas, t)
            1 -> joystick(canvas, t)
            2 -> flick(canvas, t)
            3 -> line(canvas, t)
            4 -> read(canvas, t)
            6 -> learns(canvas, t)
            7 -> home(canvas, t)
        }
        canvas.restore()
        frame(canvas)
        if (moving && still < 0f && isShown) postInvalidateOnAnimation()
    }

    // ---- the pages

    private fun lens(c: Canvas, t: Float) {
        val on = ease(t, 0.5f, 0.85f) * (1 - ease(t, 3.4f, 3.6f))
        val k = ease(t, 0.9f, 1.9f); val m = ease(t, 2.1f, 3f)
        val fx = mix(mix(112f, 52f, k), 93f, m); val fy = mix(mix(196f, 116f, k), 146f, m)
        clock(c, 1 - on); grid(c, if (on > 0f) fx else -1f, fy, 1.1f * on); bar(c, 1 - on * 0.6f)
        thumb(c, fx + 7f, fy + 10f, -35f, seg(t, 0.2f, 0.5f) * (1 - seg(t, 3.3f, 3.5f)))
        if (t in 3.0f..4.4f) tag(c, 75f, 57f, R.string.tour_art_lift, seg(t, 3.0f, 3.2f) * (1 - seg(t, 4.1f, 4.4f)))
        opens(c, t, 3.5f, 4.8f, 31, 93f, 146f)
    }

    private fun joystick(c: Canvas, t: Float) {
        val on = ease(t, 0.5f, 0.85f) * (1 - ease(t, 3.7f, 3.9f)); val k = ease(t, 0.9f, 2.9f)
        val fx = mix(112f, 29f, k); val fy = mix(204f, 89f, k)
        clock(c, 1 - on); grid(c, if (on > 0f) fx else -1f, fy, 0.9f * on); bar(c, 1f)
        if (on > 0f) {
            stroke.color = Color.argb((90 * on).toInt(), 245, 245, 247); stroke.strokeWidth = 1.2f * d
            stroke.pathEffect = DashPathEffect(floatArrayOf(3f * d, 4f * d), 0f)
            c.drawLine(X(mix(129f, 122f, k)), Y(mix(238f, 226f, k)), X(fx + 8f), Y(fy + 9f), stroke); stroke.pathEffect = null
            cross(c, X(fx), Y(fy), on)
        }
        thumb(c, mix(131f, 117f, k), mix(246f, 227f, k), -20f, seg(t, 0.2f, 0.5f) * (1 - seg(t, 3.6f, 3.8f)))
        opens(c, t, 3.8f, 5.1f, 7, 29f, 89f)
    }

    private fun flick(c: Canvas, t: Float) {
        clock(c, 1f); grid(c, -1f, -1f, 0f); bar(c, 1f)
        val show = ease(t, 0.35f, 0.6f) * (1 - ease(t, 1.25f, 1.4f)); val go = ease(t, 1.0f, 1.2f)
        val apps = intArrayOf(4, 2, 5); val at = arrayOf(129f to 205f, 101f to 216f, 90f to 244f)
        for (i in 0..2) if (show > 0f) {
            val x = mix(129f, at[i].first, 0.75f + 0.25f * show); val y = mix(244f, at[i].second, 0.75f + 0.25f * show)
            fill.color = Color.rgb(16, 16, 18); fill.alpha = (220 * show).toInt(); c.drawCircle(X(x), Y(y), 11.5f * s, fill)
            fill.color = appColors[apps[i]]; fill.alpha = (255 * show).toInt(); c.drawCircle(X(x), Y(y), (if (i == 1) 9.5f else 8f) * s, fill); fill.alpha = 255
        }
        thumb(c, mix(131f, 104f, go), mix(247f, 221f, go), -15f, seg(t, 0.15f, 0.35f) * (1 - seg(t, 1.2f, 1.32f)))
        if (t < 1.5f) tag(c, 88f, 190f, R.string.tour_art_flick, show)
        opens(c, t, 1.25f, 3.0f, 2, 101f, 216f, app = 2)
        // back home, then a tap
        val tap = seg(t, 4.1f, 4.25f) * (1 - seg(t, 4.5f, 4.6f))
        ripple(c, 129f, 244f, seg(t, 4.3f, 4.85f)); thumb(c, 131f, 247f, -15f, tap)
        tag(c, 98f, 212f, R.string.tour_art_tap, ease(t, 3.8f, 4f) * (1 - seg(t, 4.55f, 4.7f)))
        opens(c, t, 4.6f, 6.7f, 0, 129f, 244f, app = 8)
    }

    private fun line(c: Canvas, t: Float) {
        // pulled left, pushed back a little, pulled out; then right; then down; then up
        val a = when { t < 0.8f -> 0f; t < 1.7f -> 0.5f * ease(t, 0.8f, 1.7f); t < 2.2f -> mix(0.5f, 0.3f, ease(t, 1.7f, 2.2f)); t < 2.9f -> mix(0.3f, 1f, ease(t, 2.2f, 2.9f)); else -> 1 - ease(t, 3.8f, 4.1f) }
        val w = ease(t, 4.7f, 5.5f) * (1 - ease(t, 6.6f, 6.9f))
        val shade = ease(t, 7.5f, 8f) * (1 - ease(t, 8.7f, 9f)); val lock = ease(t, 9.7f, 10.1f) * (1 - seg(t, 10.8f, 11f))
        val p = maxOf(a, w)
        c.save(); c.scale(1 - 0.06f * p, 1 - 0.06f * p, X(75f), Y(133f)); clock(c, 1 - 0.55f * p); grid(c, -1f, -1f, 0f, alpha = 1 - 0.55f * p); bar(c, 1 - 0.55f * p); c.restore()
        if (a > 0f) sheet(c, 150f * (1 - a), true)
        if (w > 0f) sheet(c, -150f * (1 - w), false)
        if (shade > 0f) {
            r.set(X(6f), Y(8f - 90f * (1 - shade)), X(144f), Y(88f - 90f * (1 - shade))); fill.color = Color.rgb(40, 40, 44); c.drawRoundRect(r, 12f * s, 12f * s, fill)
            for (i in 0..1) { r.set(X(14f), Y(18f + i * 34f - 90f * (1 - shade)), X(136f), Y(46f + i * 34f - 90f * (1 - shade))); fill.color = Color.rgb(62, 62, 67); c.drawRoundRect(r, 8f * s, 8f * s, fill) }
        }
        if (lock > 0f) { fill.color = Color.BLACK; fill.alpha = (235 * lock).toInt(); r.set(X(0f), Y(0f), X(150f), Y(266f)); c.drawRect(r, fill); fill.alpha = 255 }
        val y = 246f
        when {
            t < 3.1f -> { thumb(c, mix(92f, 92f - 78f * minOf(a, 0.75f) / 0.75f, 1f), y, 0f, seg(t, 0.4f, 0.7f) * (1 - seg(t, 2.8f, 3f))); label(c, 75f, 226f, R.string.pad_app_list, seg(t, 0.5f, 0.8f) * (1 - seg(t, 1.2f, 1.5f))) }
            t in 4.2f..6f -> { thumb(c, 34f + 62f * minOf(w, 0.8f) / 0.8f, y, 0f, seg(t, 4.3f, 4.6f) * (1 - seg(t, 5.4f, 5.6f))); label(c, 75f, 226f, R.string.pad_widgets, seg(t, 4.4f, 4.7f) * (1 - seg(t, 5f, 5.3f))) }
            t in 7f..8.6f -> { thumb(c, 63f, 238f + 22f * ease(t, 7.4f, 7.8f), 0f, seg(t, 7.1f, 7.35f) * (1 - seg(t, 8f, 8.2f))); label(c, 63f, 222f, R.string.pad_notifications, seg(t, 7.1f, 7.35f) * (1 - seg(t, 8.2f, 8.5f))) }
            t in 9.1f..10.4f -> { thumb(c, 63f, 246f - 38f * ease(t, 9.4f, 9.85f), 0f, seg(t, 9.15f, 9.4f) * (1 - seg(t, 9.9f, 10.05f))); label(c, 63f, 196f, R.string.pad_lock, seg(t, 9.15f, 9.4f) * (1 - seg(t, 9.95f, 10.1f))) }
        }
    }

    private fun read(c: Canvas, t: Float) {
        val on = ease(t, 0.5f, 0.85f) * (1 - ease(t, 4.5f, 4.8f)); val k = ease(t, 0.9f, 1.5f)
        val fx = mix(112f, 74.9f, k); val fy = mix(200f, 146f, k); val card = ease(t, 1.9f, 2.2f) * (1 - ease(t, 4.1f, 4.35f))
        clock(c, 1 - on); grid(c, if (on > 0f) fx else -1f, fy, 1.1f * on, dot = 31); bar(c, 1 - on * 0.6f)
        thumb(c, fx + 7f, fy + 10f - 60f * ease(t, 4f, 4.4f), -35f, seg(t, 0.2f, 0.5f) * (1 - seg(t, 4.35f, 4.5f)))
        if (card > 0f) {
            c.save(); c.scale(0.94f + 0.06f * card, 0.94f + 0.06f * card, X(75f), Y(34f))
            r.set(X(9f), Y(10f), X(141f), Y(58f)); fill.color = Color.rgb(44, 44, 49); fill.alpha = (255 * card).toInt(); c.drawRoundRect(r, 11f * s, 11f * s, fill); fill.alpha = 255
            text.textAlign = Paint.Align.LEFT
            text.color = ink; text.alpha = (255 * card).toInt(); text.textSize = 9.5f * s; text.isFakeBoldText = true; c.drawText(context.getString(R.string.tour_art_name), X(18f), Y(29f), text)
            text.isFakeBoldText = false; text.textSize = 9f * s; c.drawText(context.getString(R.string.tour_art_message), X(18f), Y(45f), text)
            text.alpha = 255; text.textAlign = Paint.Align.CENTER; c.restore()
        }
    }

    private fun learns(c: Canvas, t: Float) {
        clock(c, 1f, if (t < 1.4f) "6:03" else "6:04"); grid(c, -1f, -1f, 0f, rings = true); bar(c, 1f)
        val on = ease(t, 1.6f, 1.95f) * (1 - ease(t, 4.8f, 5.3f)); if (on <= 0f) return
        val x = 20f + 4 * 18.3f; val y = 70f + 4 * 19f; val wide = 9.5f + 3f * (1 - ease(t, 1.6f, 2.1f))
        stroke.color = green; stroke.alpha = (70 * on).toInt(); stroke.strokeWidth = 5f * s; c.drawCircle(X(x), Y(y), wide * s, stroke)
        stroke.alpha = (255 * on).toInt(); stroke.strokeWidth = 2.2f * s; c.drawCircle(X(x), Y(y), wide * s, stroke); stroke.alpha = 255
        tag(c, x - 18f, y - 18f, R.string.tour_art_around_now, ease(t, 2.1f, 2.4f) * (1 - ease(t, 4.5f, 4.8f)))
    }

    private fun home(c: Canvas, t: Float) {
        clock(c, 1f); grid(c, -1f, -1f, 0f); bar(c, 1f)
        ripple(c, 75f, 28f, seg(t, 0.9f, 1.45f)); thumb(c, 78f, 32f, -20f, seg(t, 0.5f, 0.75f) * (1 - seg(t, 1.1f, 1.25f)))
        tag(c, 75f, 57f, R.string.tour_art_alarms, seg(t, 1f, 1.2f) * (1 - seg(t, 2.4f, 2.7f)))
        val hold = seg(t, 3.6f, 4.3f)
        thumb(c, 78f, 32f, -20f, seg(t, 3.2f, 3.5f) * (1 - seg(t, 4.9f, 5.1f)))
        if (t in 3.6f..5f) { stroke.color = accent; stroke.strokeWidth = 1.8f * d; stroke.alpha = (255 * (1 - seg(t, 4.7f, 5f))).toInt(); r.set(X(75f) - 17f * s, Y(28f) - 17f * s, X(75f) + 17f * s, Y(28f) + 17f * s); c.drawArc(r, -90f, 360f * hold, false, stroke); stroke.alpha = 255 }
        tag(c, 75f, 57f, R.string.tour_art_hold, seg(t, 3.8f, 4f) * (1 - seg(t, 5.6f, 5.9f)))
    }

    // ---- the parts

    private fun phone(canvas: Canvas) {
        r.set(X(0f), Y(0f), X(150f), Y(266f))
        fill.color = Color.rgb(20, 20, 22); canvas.drawRoundRect(r, 20f * s, 20f * s, fill)
    }

    private fun frame(canvas: Canvas) {
        r.set(X(0f), Y(0f), X(150f), Y(266f))
        stroke.color = Color.rgb(46, 46, 51); stroke.strokeWidth = 2f * d; canvas.drawRoundRect(r, 20f * s, 20f * s, stroke)
    }

    private fun clock(canvas: Canvas, a: Float, time: String = "3:24") {
        if (a <= 0f) return
        text.color = ink; text.alpha = (255 * a).toInt(); text.textSize = 17f * s; text.typeface = thin
        canvas.drawText(time, X(75f), Y(34f), text)
        text.typeface = android.graphics.Typeface.DEFAULT
        text.color = Color.rgb(185, 185, 190); text.alpha = (255 * a).toInt(); text.textSize = 6.5f * s
        canvas.drawText(date, X(75f), Y(46f), text); text.alpha = 255
    }
    private val date = android.text.format.DateFormat.format("EEEE, d MMMM", System.currentTimeMillis()).toString()

    private fun bar(canvas: Canvas, a: Float) {
        stroke.color = Color.argb((110 * a).toInt(), 245, 245, 247); stroke.strokeWidth = 1f * d
        canvas.drawLine(X(14f), Y(244f), X(100f), Y(244f), stroke)
        for ((dx, dy) in arrayOf(1f to 0f, -1f to 0f, 0f to 1f, 0f to -1f)) canvas.drawLine(X(129f + dx * 4f), Y(244f + dy * 4f), X(129f + dx * 11f), Y(244f + dy * 11f), stroke)
        fill.color = ink; fill.alpha = (255 * a).toInt(); canvas.drawCircle(X(129f), Y(244f), 2f * s, fill); fill.alpha = 255
    }

    // 7 x 8 apps; (fx, fy) is the magnifier, or -1 for none. [dot] wears a notification dot
    private fun grid(canvas: Canvas, fx: Float, fy: Float, strength: Float, rings: Boolean = false, alpha: Float = 1f, dot: Int = -1) {
        val ringLevels = LEVELS // only the most used
        for (row in 0 until 8) for (col in 0 until 7) {
            var x = 20f + col * 18.3f
            var y = 70f + row * 19f
            var k = 1f
            if (fx >= 0) {
                val dx = x - fx
                val dy = y - fy
                val near = maxOf(0f, 1f - kotlin.math.hypot(dx, dy) / 62f)
                k = 1f + strength * 1.7f * near * near
                val pull = 1f - 0.3f * near * minOf(1f, strength)
                x = fx + dx * pull
                y = fy + dy * pull
            }
            val i = row * 7 + col
            fill.color = appColors[i % appColors.size]
            fill.alpha = (255 * alpha).toInt()
            canvas.drawCircle(X(x), Y(y), 5f * k * s, fill)
            fill.alpha = 255
            if (i == dot) { fill.color = accent; canvas.drawCircle(X(x + 4.4f * k), Y(y - 4.4f * k), 1.9f * minOf(k, 1.8f) * s, fill) }
            val level = if (rings) ringLevels[i] ?: 0f else 0f
            if (level > 0f) {
                stroke.color = ink; stroke.alpha = (255 * level).toInt(); stroke.strokeWidth = (0.8f + level * 1.4f) * s
                canvas.drawCircle(X(x), Y(y), (5f * k + 3f) * s, stroke)
                stroke.alpha = 255
            }
        }
    }

    // an app grows out of (x, y) at [a] and leaves again just before [b]
    private fun opens(canvas: Canvas, t: Float, a: Float, b: Float, icon: Int, x: Float, y: Float, app: Int = icon % appColors.size) {
        if (t < a || t > b) return
        val k = ease(t, a, a + 0.32f); val out = ease(t, b - 0.3f, b); val size = mix(0.08f, 1f, k) * (1 - 0.2f * out)
        val cx = mix(x, 75f, k); val cy = mix(y, 133f, k); val hw = 75f * size; val hh = 133f * size; val al = seg(t, a, a + 0.1f) * (1 - out)
        val save = canvas.saveLayerAlpha(X(cx - hw), Y(cy - hh), X(cx + hw), Y(cy + hh), (255 * al).toInt())
        r.set(X(cx - hw), Y(cy - hh), X(cx + hw), Y(cy + hh)); fill.color = Color.rgb(30, 29, 34); canvas.drawRoundRect(r, 20f * s * size, 20f * s * size, fill)
        r.set(X(cx - hw), Y(cy - hh), X(cx + hw), Y(cy - hh + 46f * size)); fill.color = appColors[app]; canvas.drawRoundRect(r, 20f * s * size, 20f * s * size, fill)
        r.top = Y(cy - hh + 24f * size); canvas.drawRect(r, fill)
        for (i in 0 until 5) {
            val mine = i % 3 == 1; val w = (50f + (i * 37 % 40)) * size; val top = cy - hh + (62f + i * 34f) * size; val l = if (mine) cx + hw - w - 10f * size else cx - hw + 10f * size
            r.set(X(l), Y(top), X(l + w), Y(top + 23f * size)); fill.color = if (mine) appColors[app] else Color.WHITE; fill.alpha = if (mine) 130 else 26; canvas.drawRoundRect(r, 9f * s * size, 9f * s * size, fill); fill.alpha = 255
        }
        canvas.restoreToCount(save)
    }

    // the app list or the widgets, its left edge at [x]
    private fun sheet(canvas: Canvas, x: Float, apps: Boolean) {
        r.set(X(x), Y(0f), X(x + 150f), Y(266f)); fill.color = Color.rgb(15, 15, 17); canvas.drawRect(r, fill)
        stroke.color = Color.argb(70, 245, 245, 247); stroke.strokeWidth = d; val edge = if (apps) x else x + 150f; canvas.drawLine(X(edge), Y(0f), X(edge), Y(266f), stroke)
        text.textAlign = Paint.Align.LEFT; text.color = ink; text.textSize = 14f * s
        canvas.drawText(context.getString(if (apps) R.string.tab_apps else R.string.widgets_title), X(x + 14f), Y(32f), text); text.textAlign = Paint.Align.CENTER
        if (apps) for (i in 0 until 8) {
            fill.color = appColors[i]; canvas.drawCircle(X(x + 22f), Y(54f + i * 24f), 8f * s, fill)
            fill.color = Color.rgb(98, 98, 103); r.set(X(x + 36f), Y(51f + i * 24f), X(x + 82f + (i % 3) * 14f), Y(57f + i * 24f)); canvas.drawRoundRect(r, 3f * s, 3f * s, fill)
        } else {
            fill.color = Color.rgb(30, 30, 33); r.set(X(x + 10f), Y(42f), X(x + 140f), Y(122f)); canvas.drawRoundRect(r, 11f * s, 11f * s, fill)
            r.set(X(x + 10f), Y(130f), X(x + 140f), Y(248f)); canvas.drawRoundRect(r, 11f * s, 11f * s, fill)
            text.textAlign = Paint.Align.LEFT; text.typeface = thin; text.textSize = 17f * s; canvas.drawText("2 h 14 m", X(x + 20f), Y(72f), text); text.typeface = android.graphics.Typeface.DEFAULT; text.textAlign = Paint.Align.CENTER
            for (i in 0 until 7) { fill.color = if (i == 6) accent else Color.rgb(58, 58, 62); r.set(X(x + 20f + i * 14f), Y(112f - BARS[i]), X(x + 29f + i * 14f), Y(112f)); canvas.drawRoundRect(r, 2f * s, 2f * s, fill) }
            for (i in 0 until 28) { fill.color = if (i == 11) accent else Color.rgb(87, 87, 92); canvas.drawCircle(X(x + 24f + (i % 7) * 17f), Y(154f + (i / 7) * 22f), (if (i == 11) 7f else 2.2f) * s, fill) }
        }
    }

    private fun ripple(canvas: Canvas, x: Float, y: Float, k: Float) {
        if (k <= 0f || k >= 1f) return
        stroke.color = ink; stroke.alpha = (200 * (1 - k)).toInt(); stroke.strokeWidth = 1.5f * d; canvas.drawCircle(X(x), Y(y), (3f + 17f * k) * s, stroke); stroke.alpha = 255
    }

    // a thumb coming in from below, its tip at (x, y)
    private fun thumb(canvas: Canvas, x: Float, y: Float, angle: Float, a: Float) {
        if (a <= 0f) return
        val save = canvas.saveLayerAlpha(0f, 0f, width.toFloat(), height.toFloat(), (255 * a).toInt())
        canvas.translate(0f, 14f * (1 - a) * s)
        canvas.rotate(angle, X(x), Y(y))
        val p = Path().apply {
            moveTo(X(x - 9f), Y(y + 80f)); lineTo(X(x - 9f), Y(y + 6f))
            cubicTo(X(x - 9f), Y(y - 6f), X(x + 9f), Y(y - 6f), X(x + 9f), Y(y + 6f)); lineTo(X(x + 9f), Y(y + 80f)); close()
        }
        fill.color = Color.rgb(217, 195, 173); canvas.drawPath(p, fill)
        stroke.color = Color.rgb(168, 142, 118); stroke.strokeWidth = 1f * d; canvas.drawPath(p, stroke)
        fill.color = Color.rgb(239, 224, 208); canvas.drawOval(X(x - 5f), Y(y - 3f), X(x + 5f), Y(y + 9f), fill)
        canvas.restoreToCount(save)
    }

    private fun tag(canvas: Canvas, x: Float, y: Float, res: Int, a: Float) {
        if (a <= 0f) return
        val t = context.getString(res)
        text.textSize = 8f * s; text.color = Color.WHITE; text.alpha = (255 * a).toInt()
        val w = text.measureText(t) + 12f * s
        r.set(X(x) - w / 2f, Y(y - 9f), X(x) + w / 2f, Y(y + 6f))
        fill.color = accent; fill.alpha = (255 * a).toInt(); canvas.drawRoundRect(r, 7.5f * s, 7.5f * s, fill); fill.alpha = 255
        canvas.drawText(t, X(x), Y(y + 2f), text); text.alpha = 255
    }

    private fun label(canvas: Canvas, x: Float, y: Float, res: Int, a: Float) {
        if (a <= 0f) return
        text.textSize = 8.5f * s; text.color = ink; text.alpha = (255 * a).toInt()
        val t = context.getString(res); val w = text.measureText(t) + 14f * s
        r.set(X(x) - w / 2f, Y(y - 9f), X(x) + w / 2f, Y(y + 6f)); fill.color = Color.rgb(52, 52, 57); fill.alpha = (235 * a).toInt(); canvas.drawRoundRect(r, 7.5f * s, 7.5f * s, fill); fill.alpha = 255
        canvas.drawText(t, X(x), Y(y + 1.5f), text); text.alpha = 255
    }

    private fun cross(canvas: Canvas, x: Float, y: Float, a: Float) {
        stroke.color = ink; stroke.alpha = (255 * a).toInt(); stroke.strokeWidth = 1.4f * d
        val l = 10f * s
        val g = 4f * s
        canvas.drawLine(x - l, y, x - g, y, stroke); canvas.drawLine(x + g, y, x + l, y, stroke)
        canvas.drawLine(x, y - l, x, y - g, stroke); canvas.drawLine(x, y + g, x, y + l, stroke); stroke.alpha = 255
    }

    private companion object {
        val LEVELS = mapOf(9 to 0.5f, 12 to 0.9f, 22 to 0.7f, 28 to 0.35f, 40 to 0.6f, 44 to 0.9f, 51 to 0.3f)
        val BARS = floatArrayOf(18f, 24f, 14f, 20f, 28f, 10f, 12f)
    }
}
