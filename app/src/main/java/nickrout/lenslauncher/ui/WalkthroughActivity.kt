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
 * First-run walkthrough (docs/mockups/tour-v3.png): eight short pages - magnifier, usage rings, joystick, gesture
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
    private lateinit var setup: android.widget.LinearLayout
    private lateinit var dots: List<View>

    // page order; WalkthroughArtView.page uses the same numbers
    private val titles = intArrayOf(R.string.tour_title_lens, R.string.tour_title_rings, R.string.tour_title_joystick,
        R.string.tour_title_pad, R.string.tour_title_pins, R.string.tour_title_panels, R.string.tour_title_home,
        R.string.tour_title_setup)
    private val bodies = intArrayOf(R.string.tour_body_lens, R.string.tour_body_rings, R.string.tour_body_joystick,
        R.string.tour_body_pad, R.string.tour_body_pins, R.string.tour_body_panels, R.string.tour_body_home,
        R.string.tour_body_setup)
    // what the info mark says: where to change it, and what it needs (0 = no info mark)
    private val tips = intArrayOf(R.string.tour_tip_lens, R.string.tour_tip_rings, R.string.tour_tip_joystick,
        R.string.tour_tip_pad, 0, R.string.tour_tip_panels, R.string.tour_tip_home, 0)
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
        tip.visibility = View.GONE
        info.visibility = if (tips[p] != 0) View.VISIBLE else View.GONE
        if (tips[p] != 0) tip.setText(tips[p])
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
        for (v in listOf(art, title, body, setupScroll)) {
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

/**
 * The picture for each tour page (docs/mockups/tour-v3.png): a small phone showing your thumb, what you do and what
 * happens. Drawn, not screenshots, so it never shows anyone's own apps.
 */
class WalkthroughArtView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0,
) : View(context, attrs, defStyle) {

    var page = 0
        set(value) { field = value; invalidate() }

    private val d = resources.displayMetrics.density
    private val ink = Color.rgb(245, 245, 247)
    private val mute = Color.rgb(142, 142, 147)
    private val accent = Color.rgb(224, 100, 58)
    private val appColors = intArrayOf(
        0xFFE94B3C.toInt(), 0xFF3B82F6.toInt(), 0xFF22C55E.toInt(), 0xFFF59E0B.toInt(), 0xFFA855F7.toInt(),
        0xFFEC4899.toInt(), 0xFF14B8A6.toInt(), 0xFFEAB308.toInt(), 0xFFF97316.toInt(), 0xFF64748B.toInt(),
        0xFF0EA5E9.toInt(), 0xFFD946EF.toInt(),
    )
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val r = RectF()

    // the phone: 150 x 266 units, scaled to fit the view, centred
    private var s = 1f
    private var ox = 0f
    private var oy = 0f
    private fun X(v: Float) = ox + v * s
    private fun Y(v: Float) = oy + v * s

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        s = minOf(width / 190f, height / 290f)
        ox = (width - 150 * s) / 2f
        oy = (height - 280 * s) / 2f // a little room under the phone for the "notifications" label
        when (page) {
            0 -> { phone(canvas, 1); grid(canvas, 75f, 138f, 1.1f); thumb(canvas, 82f, 148f, -35f); tag(canvas, 75f, 60f, R.string.tour_art_lift) }
            1 -> { phone(canvas, 1); grid(canvas, -1f, -1f, 0f, rings = true) }
            2 -> {
                phone(canvas, 1); grid(canvas, 30f, 88f, 1f)
                stroke.color = Color.argb(90, 245, 245, 247); stroke.strokeWidth = 1.4f * d
                stroke.pathEffect = DashPathEffect(floatArrayOf(3f * d, 4f * d), 0f)
                val p = Path().apply { moveTo(X(118f), Y(238f)); cubicTo(X(108f), Y(188f), X(70f), Y(138f), X(34f), Y(94f)) }
                canvas.drawPath(p, stroke); stroke.pathEffect = null
                cross(canvas, X(30f), Y(88f))
                thumb(canvas, 122f, 234f, -20f)
            }
            3 -> {
                phone(canvas, 1); grid(canvas, -1f, -1f, 0f, dim = true)
                arrow(canvas, 56f, 244f, 22f, 244f); arrow(canvas, 70f, 244f, 104f, 244f)
                arrow(canvas, 63f, 238f, 63f, 212f); arrow(canvas, 63f, 250f, 63f, 262f)
                label(canvas, 30f, 234f, R.string.pad_app_list); label(canvas, 98f, 234f, R.string.pad_widgets)
                label(canvas, 63f, 206f, R.string.pad_lock); label(canvas, 63f, 278f, R.string.pad_notifications)
                thumb(canvas, 60f, 242f, 0f)
            }
            4 -> pinsPhone(canvas)
            5 -> widgetsPhone(canvas)
            6 -> {
                phone(canvas, 1); grid(canvas, -1f, -1f, 0f)
                stroke.color = accent; stroke.strokeWidth = 1.4f * d
                stroke.pathEffect = DashPathEffect(floatArrayOf(3f * d, 3f * d), 0f)
                canvas.drawCircle(X(75f), Y(29f), 16f * s, stroke); stroke.pathEffect = null
                tag(canvas, 75f, 60f, R.string.tour_art_home_tap)
            }
        }
    }

    private fun phone(canvas: Canvas, kind: Int) {
        r.set(X(0f), Y(0f), X(150f), Y(266f))
        fill.color = Color.rgb(20, 20, 22); canvas.drawRoundRect(r, 20f * s, 20f * s, fill)
        stroke.color = Color.rgb(46, 46, 51); stroke.strokeWidth = 2f * d; canvas.drawRoundRect(r, 20f * s, 20f * s, stroke)
        if (kind == 1) {
            text.color = ink; text.textSize = 17f * s
            text.typeface = android.graphics.Typeface.create("sans-serif-thin", android.graphics.Typeface.NORMAL)
            canvas.drawText("3:24", X(75f), Y(34f), text)
            text.typeface = android.graphics.Typeface.DEFAULT
            text.color = Color.rgb(185, 185, 190); text.textSize = 6.5f * s
            canvas.drawText(android.text.format.DateFormat.format("EEEE, d MMMM", System.currentTimeMillis()).toString(), X(75f), Y(46f), text)
            stroke.color = Color.argb(90, 245, 245, 247); stroke.strokeWidth = 1f * d
            canvas.drawLine(X(14f), Y(244f), X(100f), Y(244f), stroke)
            canvas.drawLine(X(108f), Y(234f), X(108f), Y(254f), stroke)
        }
    }

    // 7 x 8 apps; (fx, fy) is the magnifier, or -1 for none
    private fun grid(canvas: Canvas, fx: Float, fy: Float, strength: Float, rings: Boolean = false, dim: Boolean = false) {
        val ringLevels = floatArrayOf(0.9f, 0f, 0f, 0.5f, 0f, 0f, 0.25f, 0f, 0.7f, 0f)
        for (row in 0 until 8) for (col in 0 until 7) {
            var x = 20f + col * 18.3f
            var y = 70f + row * 19f
            var k = 1f
            if (fx >= 0) {
                val dx = x - fx
                val dy = y - fy
                val dist = kotlin.math.hypot(dx, dy)
                val near = maxOf(0f, 1f - dist / 62f)
                k = 1f + strength * 1.7f * near * near
                val pull = 1f - 0.3f * near
                x = fx + dx * pull
                y = fy + dy * pull
            }
            val i = row * 7 + col
            fill.color = appColors[i % appColors.size]
            fill.alpha = if (dim) 70 else 255
            canvas.drawCircle(X(x), Y(y), 5f * k * s, fill)
            fill.alpha = 255
            val level = ringLevels[i % ringLevels.size]
            if (rings && level > 0f) {
                stroke.color = ink; stroke.alpha = (255 * level).toInt(); stroke.strokeWidth = (0.8f + level * 1.4f) * s
                canvas.drawCircle(X(x), Y(y), (5f * k + 3f) * s, stroke)
                stroke.alpha = 255
            }
        }
    }

    // a thumb coming in from below, its tip at (x, y)
    private fun thumb(canvas: Canvas, x: Float, y: Float, angle: Float) {
        canvas.save()
        canvas.rotate(angle, X(x), Y(y))
        val p = Path().apply {
            moveTo(X(x - 9f), Y(y + 60f)); lineTo(X(x - 9f), Y(y + 6f))
            cubicTo(X(x - 9f), Y(y - 6f), X(x + 9f), Y(y - 6f), X(x + 9f), Y(y + 6f)); lineTo(X(x + 9f), Y(y + 60f)); close()
        }
        fill.color = Color.rgb(217, 195, 173); canvas.drawPath(p, fill)
        stroke.color = Color.rgb(168, 142, 118); stroke.strokeWidth = 1f * d; canvas.drawPath(p, stroke)
        fill.color = Color.rgb(239, 224, 208); canvas.drawOval(X(x - 5f), Y(y - 3f), X(x + 5f), Y(y + 9f), fill)
        canvas.restore()
    }

    private fun tag(canvas: Canvas, x: Float, y: Float, res: Int) {
        val t = context.getString(res)
        text.textSize = 8f * s; text.color = Color.WHITE
        val w = text.measureText(t) + 12f * s
        r.set(X(x) - w / 2f, Y(y - 9f), X(x) + w / 2f, Y(y + 6f))
        fill.color = accent; canvas.drawRoundRect(r, 7.5f * s, 7.5f * s, fill)
        canvas.drawText(t, X(x), Y(y + 2f), text)
    }

    private fun label(canvas: Canvas, x: Float, y: Float, res: Int, small: Boolean = false) {
        text.textSize = (if (small) 7f else 8f) * s
        text.color = if (small) mute else ink
        canvas.drawText(context.getString(res), X(x), Y(y), text)
    }

    private fun arrow(canvas: Canvas, x1: Float, y1: Float, x2: Float, y2: Float) {
        stroke.color = accent; stroke.strokeWidth = 1.8f * d
        canvas.drawLine(X(x1), Y(y1), X(x2), Y(y2), stroke)
        val a = kotlin.math.atan2(y2 - y1, x2 - x1)
        val h = 6f
        canvas.drawLine(X(x2), Y(y2), X(x2 - h * kotlin.math.cos(a - 0.5f)), Y(y2 - h * kotlin.math.sin(a - 0.5f)), stroke)
        canvas.drawLine(X(x2), Y(y2), X(x2 - h * kotlin.math.cos(a + 0.5f)), Y(y2 - h * kotlin.math.sin(a + 0.5f)), stroke)
    }

    private fun cross(canvas: Canvas, x: Float, y: Float) {
        stroke.color = ink; stroke.strokeWidth = 1.4f * d
        val l = 10f * s
        val g = 4f * s
        canvas.drawLine(x - l, y, x - g, y, stroke); canvas.drawLine(x + g, y, x + l, y, stroke)
        canvas.drawLine(x, y - l, x, y - g, stroke); canvas.drawLine(x, y + g, x, y + l, stroke)
    }

    // the app list: a Pinned group on top and the menu you get by holding an app
    private fun pinsPhone(canvas: Canvas) {
        phone(canvas, 0)
        text.textAlign = Paint.Align.LEFT
        text.color = ink; text.textSize = 14f * s; canvas.drawText(context.getString(R.string.tab_apps), X(14f), Y(32f), text)
        text.color = mute; text.textSize = 6.5f * s; canvas.drawText(context.getString(R.string.tour_art_pinned), X(14f), Y(50f), text)
        for (i in 0 until 7) {
            fill.color = appColors[i]; canvas.drawCircle(X(22f), Y(64f + i * 24f), 8f * s, fill)
            fill.color = if (i < 2) ink else Color.rgb(87, 87, 92)
            r.set(X(36f), Y(61f + i * 24f), X(36f + 46f + (i % 3) * 12f), Y(67f + i * 24f))
            canvas.drawRoundRect(r, 3f * s, 3f * s, fill)
        }
        r.set(X(68f), Y(118f), X(144f), Y(188f))
        fill.color = Color.rgb(44, 44, 48); canvas.drawRoundRect(r, 10f * s, 10f * s, fill)
        text.textSize = 8.5f * s
        text.color = ink; canvas.drawText(context.getString(R.string.app_list_pin), X(78f), Y(136f), text)
        text.color = Color.rgb(185, 185, 190)
        canvas.drawText(context.getString(R.string.app_list_hide), X(78f), Y(156f), text)
        canvas.drawText(context.getString(R.string.app_list_info), X(78f), Y(176f), text)
        text.textAlign = Paint.Align.CENTER
        thumb(canvas, 50f, 138f, -10f)
    }

    // the widgets panel: Today with the week, the calendar, and the +
    private fun widgetsPhone(canvas: Canvas) {
        phone(canvas, 0)
        text.textAlign = Paint.Align.LEFT
        text.color = ink; text.textSize = 14f * s; canvas.drawText(context.getString(R.string.widgets_title), X(14f), Y(32f), text)
        text.textSize = 16f * s; canvas.drawText("+", X(130f), Y(33f), text)
        fill.color = Color.rgb(30, 30, 33)
        r.set(X(10f), Y(42f), X(140f), Y(122f)); canvas.drawRoundRect(r, 11f * s, 11f * s, fill)
        r.set(X(10f), Y(130f), X(140f), Y(248f)); canvas.drawRoundRect(r, 11f * s, 11f * s, fill)
        text.color = mute; text.textSize = 6.5f * s
        canvas.drawText(context.getString(R.string.today_label).uppercase(), X(20f), Y(58f), text)
        canvas.drawText(context.getString(R.string.calendar_label).uppercase(), X(20f), Y(146f), text)
        text.color = ink; text.textSize = 17f * s
        text.typeface = android.graphics.Typeface.create("sans-serif-thin", android.graphics.Typeface.NORMAL)
        canvas.drawText("2 h 14 m", X(20f), Y(78f), text)
        text.typeface = android.graphics.Typeface.DEFAULT
        text.textAlign = Paint.Align.CENTER
        val bars = floatArrayOf(18f, 24f, 14f, 20f, 28f, 10f, 12f)
        for (i in 0 until 7) {
            fill.color = if (i == 6) accent else Color.rgb(58, 58, 62)
            r.set(X(20f + i * 14f), Y(112f - bars[i]), X(29f + i * 14f), Y(112f))
            canvas.drawRoundRect(r, 2f * s, 2f * s, fill)
        }
        for (i in 0 until 28) {
            val today = i == 11
            fill.color = if (today) accent else Color.rgb(87, 87, 92)
            canvas.drawCircle(X(24f + (i % 7) * 17f), Y(160f + (i / 7) * 20f), (if (today) 7f else 2.2f) * s, fill)
        }
    }
}
