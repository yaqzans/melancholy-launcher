package nickrout.lenslauncher.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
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
 * First-run walkthrough (docs/mockups/tour-v2.png): nine short pages - magnifier, usage rings, joystick, gesture pad,
 * pins, widgets, home, customising - each ending with where to change it and which permission it needs; the last page
 * lists every permission with a tap-to-allow row (and the default home app). Skippable. Shown once when the launcher first opens as home;
 * Settings > Launcher > "Show the tour again" reopens it.
 */
class WalkthroughActivity : AppCompatActivity() {

    private var page = 0
    private lateinit var art: WalkthroughArtView
    private lateinit var title: TextView
    private lateinit var body: TextView
    private lateinit var next: TextView
    private lateinit var skip: TextView
    private lateinit var change: TextView
    private lateinit var needs: TextView
    private lateinit var setupScroll: View
    private lateinit var setup: android.widget.LinearLayout
    private lateinit var dots: List<View>

    // page order; WalkthroughArtView.page uses the same numbers
    private val titles = intArrayOf(R.string.tour_title_lens, R.string.tour_title_rings, R.string.tour_title_joystick,
        R.string.tour_title_pad, R.string.tour_title_pins, R.string.tour_title_panels, R.string.tour_title_home,
        R.string.tour_title_yours, R.string.tour_title_setup)
    private val bodies = intArrayOf(R.string.tour_body_lens, R.string.tour_body_rings, R.string.tour_body_joystick,
        R.string.tour_body_pad, R.string.tour_body_pins, R.string.tour_body_panels, R.string.tour_body_home,
        R.string.tour_body_yours, R.string.tour_body_setup)
    private val changes = intArrayOf(R.string.tour_change_lens, R.string.tour_change_rings, R.string.tour_change_joystick,
        R.string.tour_change_pad, R.string.tour_change_pins, R.string.tour_change_panels, R.string.tour_change_home,
        R.string.tour_change_yours, R.string.tour_change_setup)
    private val needsText = intArrayOf(0, R.string.tour_needs_rings, 0, R.string.tour_needs_pad, 0, R.string.tour_needs_panels,
        R.string.tour_needs_home, 0, 0)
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
        change = findViewById(R.id.tour_change)
        needs = findViewById(R.id.tour_needs)
        setupScroll = findViewById(R.id.tour_setup_scroll)
        setup = findViewById(R.id.tour_setup)
        val dotRow = findViewById<android.widget.LinearLayout>(R.id.tour_dots)
        val d = resources.displayMetrics.density
        dots = titles.indices.map {
            View(this).apply { setBackgroundResource(R.drawable.tour_dot) }.also { v ->
                dotRow.addView(v, android.widget.LinearLayout.LayoutParams((6 * d).toInt(), (6 * d).toInt()).apply {
                    marginEnd = (7 * d).toInt()
                })
            }
        }
        // predictive back (targetSdk 36) never calls onBackPressed(): register a callback instead
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = done()
        })
        next.setOnClickListener { if (page < last) show(page + 1) else done() }
        skip.setOnClickListener { done() }
        show((savedInstanceState?.getInt("page", 0) ?: 0).coerceIn(0, last))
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
        change.setText(changes[p])
        needs.visibility = if (needsText[p] != 0) View.VISIBLE else View.GONE
        if (needsText[p] != 0) needs.setText(needsText[p])
        art.visibility = if (p == last) View.INVISIBLE else View.VISIBLE
        setupScroll.visibility = if (p == last) View.VISIBLE else View.GONE
        body.minLines = if (p == last) 1 else 4 // the permission list needs the room
        if (p == last) fillSetup()
        next.setText(if (p < last) R.string.tour_next else R.string.tour_start)
        skip.visibility = if (p < last) View.VISIBLE else View.INVISIBLE
        val d = resources.displayMetrics.density
        dots.forEachIndexed { i, v ->
            v.layoutParams = v.layoutParams.apply { width = ((if (i == p) 18 else 6) * d).toInt() }
            v.alpha = if (i == p) 1f else 0.3f
        }
        for (v in listOf(art, title, body, change, needs, setupScroll)) {
            v.alpha = 0f
            v.animate().alpha(1f).setDuration(260).start()
        }
    }

    // ---- last page: every permission, what it is for, and a tap that goes to the right place in Android

    override fun onResume() {
        super.onResume()
        if (::setup.isInitialized && page == last) fillSetup() // back from Android settings: show what changed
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
        private var showing = false

        @JvmStatic
        fun isShowing(): Boolean = showing
    }

}

/** The illustration for each walkthrough page, drawn in the Pollex hairline style. */
class WalkthroughArtView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0,
) : View(context, attrs, defStyle) {

    var page = 0
        set(value) { field = value; invalidate() }

    private val d = resources.displayMetrics.density
    private val ink = Color.rgb(245, 245, 247)
    private val accent = Color.rgb(224, 100, 58)
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 1.3f * d; strokeCap = Paint.Cap.ROUND
        color = Color.argb(70, 245, 245, 247)
    }
    private val arrow = Paint(line).apply { color = Color.argb(150, 245, 245, 247) }
    private val dashed = Paint(line).apply { pathEffect = DashPathEffect(floatArrayOf(3f * d, 5f * d), 0f) }
    private val ring = Paint(line).apply { color = Color.argb(130, 245, 245, 247) }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(185, 185, 190); textSize = 13f * d; textAlign = Paint.Align.CENTER
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        when (page) {
            0 -> {
                lensGrid(canvas, width / 2f, height / 2f, 1f)
                canvas.drawCircle(width / 2f, height / 2f, 22f * d, ring)
            }
            1 -> ringsArt(canvas)
            2 -> {
                // focus exactly on a grid point (column 1, row 0) so the dot sits on the magnified app
                val step = minOf(width, height) / 8f
                val fx = width / 2f - 2 * step
                val fy = height / 2f - 3 * step
                val jx = width * 0.82f
                val jy = height * 0.88f
                lensGrid(canvas, fx, fy, 0.55f)
                val p = Path().apply { moveTo(jx, jy); cubicTo(jx - 30 * d, jy - 60 * d, fx + 80 * d, fy + 90 * d, fx, fy) }
                canvas.drawPath(p, dashed)
                cross(canvas, jx, jy)
                dotPaint.color = ink
                canvas.drawCircle(fx, fy, 6f * d, dotPaint)
            }
            4 -> pinsArt(canvas)
            5 -> panels(canvas)
            6 -> homeArt(canvas)
            7 -> settingsArt(canvas)
            else -> {
                val cx = width / 2f
                val cy = height / 2f
                val half = 112f * d
                canvas.drawLine(cx - half, cy, cx + half, cy, line)
                arrowTo(canvas, cx, cy - 20 * d, cx, cy - 60 * d)
                arrowTo(canvas, cx, cy + 20 * d, cx, cy + 60 * d)
                arrowTo(canvas, cx - 32 * d, cy, cx - 66 * d, cy)
                arrowTo(canvas, cx + 32 * d, cy, cx + 66 * d, cy)
                canvas.drawText(context.getString(R.string.pad_lock), cx, cy - 76 * d, label)
                canvas.drawText(context.getString(R.string.pad_notifications), cx, cy + 90 * d, label)
                canvas.drawText(context.getString(R.string.pad_app_list), cx - 112 * d, cy - 18 * d, label)
                canvas.drawText(context.getString(R.string.pad_widgets), cx + 112 * d, cy - 18 * d, label)
            }
        }
    }

    private val card = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(30, 30, 33) }
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(87, 83, 79) }
    private val rect = android.graphics.RectF()

    // a few app icons, the most used with the brightest ring (usage rings)
    private fun ringsArt(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val step = 58f * d
        val strength = floatArrayOf(0f, 0.9f, 0.2f, 0.5f, 0f, 1f, 0f, 0.35f, 0.7f)
        val icon = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(87, 83, 79) }
        for (i in 0 until 9) {
            val x = cx + (i % 3 - 1) * step
            val y = cy + (i / 3 - 1) * step
            canvas.drawCircle(x, y, 17f * d, icon)
            if (strength[i] > 0f) {
                val halo = Paint(ring).apply {
                    strokeWidth = (1.2f + 1.6f * strength[i]) * d
                    color = Color.argb((60 + 195 * strength[i]).toInt(), 245, 245, 247)
                }
                canvas.drawCircle(x, y, 23f * d, halo)
            }
        }
    }

    // the app list: a "Pinned" group on top, and the menu you get by holding an app
    private fun pinsArt(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val left = cx - 120f * d
        val small = Paint(label).apply { textAlign = Paint.Align.LEFT; textSize = 11f * d; letterSpacing = 0.08f }
        canvas.drawText(context.getString(R.string.tour_art_pinned), left, cy - 84f * d, small)
        val icon = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until 5) {
            val y = cy - 58f * d + i * 34f * d
            icon.color = if (i < 2) accent else Color.rgb(87, 83, 79)
            canvas.drawCircle(left + 12f * d, y, 11f * d, icon)
            rect.set(left + 34f * d, y - 3f * d, left + (110 - (i % 3) * 14) * d, y + 3f * d)
            canvas.drawRoundRect(rect, 3f * d, 3f * d, bar)
        }
        // the menu, beside the held app
        rect.set(cx + 10f * d, cy - 40f * d, cx + 130f * d, cy + 56f * d)
        canvas.drawRoundRect(rect, 12f * d, 12f * d, Paint(card).apply { color = Color.rgb(44, 44, 48) })
        val item = Paint(label).apply { textAlign = Paint.Align.LEFT; textSize = 12.5f * d; color = ink }
        canvas.drawText(context.getString(R.string.app_list_pin), cx + 24f * d, cy - 14f * d, item)
        canvas.drawText(context.getString(R.string.app_list_hide), cx + 24f * d, cy + 12f * d, Paint(item).apply { color = Color.rgb(185, 185, 190) })
        canvas.drawText(context.getString(R.string.app_list_info), cx + 24f * d, cy + 38f * d, Paint(item).apply { color = Color.rgb(185, 185, 190) })
    }

    // the app list on the left, the widgets panel on the right, a + in its corner
    private fun panels(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val w = 104f * d
        val h = 200f * d
        rect.set(cx - w - 10 * d, cy - h / 2, cx - 10 * d, cy + h / 2)
        canvas.drawRoundRect(rect, 14f * d, 14f * d, card)
        rect.set(cx - w + 4 * d, cy - h / 2 + 16 * d, cx - 24 * d, cy - h / 2 + 28 * d)
        canvas.drawRoundRect(rect, 6f * d, 6f * d, bar)
        for (i in 0 until 6) {
            rect.set(cx - w + 4 * d, cy - h / 2 + (44 + i * 24) * d, cx - w + (48 + (i % 3) * 12) * d, cy - h / 2 + (51 + i * 24) * d)
            canvas.drawRoundRect(rect, 4f * d, 4f * d, bar)
        }
        rect.set(cx + 10 * d, cy - h / 2, cx + w + 10 * d, cy + h / 2)
        canvas.drawRoundRect(rect, 14f * d, 14f * d, card)
        val inner = Paint(card).apply { color = Color.rgb(42, 42, 46) }
        rect.set(cx + 22 * d, cy - h / 2 + 30 * d, cx + w - 2 * d, cy - h / 2 + 92 * d)
        canvas.drawRoundRect(rect, 10f * d, 10f * d, inner)
        rect.set(cx + 22 * d, cy - h / 2 + 104 * d, cx + w - 2 * d, cy + h / 2 - 14 * d)
        canvas.drawRoundRect(rect, 10f * d, 10f * d, inner)
        val plus = Paint(label).apply { textSize = 20f * d; color = ink }
        canvas.drawText("+", cx + w - 4 * d, cy - h / 2 + 22 * d, plus)
    }

    // the clock, the date line, and what tapping each part does
    private fun homeArt(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val clock = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink; textSize = 72f * d; textAlign = Paint.Align.CENTER
            typeface = android.graphics.Typeface.create("sans-serif-thin", android.graphics.Typeface.NORMAL)
        }
        canvas.drawText(android.text.format.DateFormat.format(
            if (android.text.format.DateFormat.is24HourFormat(context)) "H:mm" else "h:mm", System.currentTimeMillis()).toString(),
            cx, cy - 20 * d, clock)
        canvas.drawText(android.text.format.DateFormat.format("EEEE, d MMMM", System.currentTimeMillis()).toString(),
            cx, cy + 14 * d, label)
        val hint = Paint(label).apply { color = accent; textSize = 12.5f * d }
        canvas.drawText(context.getString(R.string.tour_art_home_1), cx, cy + 58 * d, hint)
        canvas.drawText(context.getString(R.string.tour_art_home_2), cx, cy + 78 * d, hint)
    }

    // the settings header: search, then the three sections
    private fun settingsArt(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val w = 132f * d
        rect.set(cx - w, cy - 60 * d, cx + w, cy - 16 * d)
        canvas.drawRoundRect(rect, 14f * d, 14f * d, card)
        val ring = Paint(line).apply { color = Color.rgb(142, 142, 147); strokeWidth = 1.8f * d }
        canvas.drawCircle(cx - w + 24 * d, cy - 38 * d, 7f * d, ring)
        val left = Paint(label).apply { textAlign = Paint.Align.LEFT; color = Color.rgb(142, 142, 147) }
        canvas.drawText(context.getString(R.string.settings_search_hint), cx - w + 42 * d, cy - 33 * d, left)
        rect.set(cx - w, cy - 2 * d, cx + w, cy + 42 * d)
        canvas.drawRoundRect(rect, 14f * d, 14f * d, card)
        rect.set(cx - w + 4 * d, cy + 2 * d, cx - w / 3 - 4 * d, cy + 38 * d)
        canvas.drawRoundRect(rect, 11f * d, 11f * d, Paint(card).apply { color = Color.rgb(58, 58, 62) })
        val tab = Paint(label).apply { textSize = 12.5f * d }
        val third = 2 * w / 3
        canvas.drawText(context.getString(R.string.tab_lens), cx - w + third / 2, cy + 25 * d, tab)
        canvas.drawText(context.getString(R.string.tab_apps), cx, cy + 25 * d, tab)
        canvas.drawText(context.getString(R.string.tab_settings), cx + w - third / 2, cy + 25 * d, tab)
    }

    // 7x7 grid of dots magnified around (fx, fy); alpha dims the far ones
    private fun lensGrid(canvas: Canvas, fx: Float, fy: Float, alpha: Float) {
        val step = minOf(width, height) / 8f
        val ox = width / 2f - 3 * step
        val oy = height / 2f - 3 * step
        for (y in 0 until 7) for (x in 0 until 7) {
            val px = ox + x * step
            val py = oy + y * step
            val dist = hypot(px - fx, py - fy)
            val k = max(0.35f, 1.9f - dist / (step * 1.6f))
            val r = max(2.5f * d, 4.5f * d * k)
            val pull = 0.75f + 0.25f * minOf(1f, dist / (step * 3.5f))
            val near = dist < step * 0.4f
            dotPaint.color = if (near) accent else Color.rgb(87, 83, 79)
            dotPaint.alpha = if (near) 255 else (255 * alpha).toInt()
            canvas.drawCircle(fx + (px - fx) * pull, fy + (py - fy) * pull, r, dotPaint)
        }
    }

    private fun cross(canvas: Canvas, cx: Float, cy: Float) {
        val l = 22f * d
        val g = 7f * d
        canvas.drawLine(cx - l, cy, cx - g, cy, line); canvas.drawLine(cx + g, cy, cx + l, cy, line)
        canvas.drawLine(cx, cy - l, cx, cy - g, line); canvas.drawLine(cx, cy + g, cx, cy + l, line)
        dotPaint.color = ink
        canvas.drawCircle(cx, cy, 4.5f * d, dotPaint)
    }

    private fun arrowTo(canvas: Canvas, x0: Float, y0: Float, x1: Float, y1: Float) {
        canvas.drawLine(x0, y0, x1, y1, arrow)
        val ux = (x1 - x0) / hypot(x1 - x0, y1 - y0)
        val uy = (y1 - y0) / hypot(x1 - x0, y1 - y0)
        val s = 5f * d
        canvas.drawLine(x1, y1, x1 - ux * s - uy * s, y1 - uy * s + ux * s, arrow)
        canvas.drawLine(x1, y1, x1 - ux * s + uy * s, y1 - uy * s - ux * s, arrow)
    }
}
