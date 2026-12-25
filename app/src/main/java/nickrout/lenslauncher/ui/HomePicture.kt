package nickrout.lenslauncher.ui

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import nickrout.lenslauncher.R
import nickrout.lenslauncher.util.Settings

/**
 * Pictures of the real home screen inside Settings: home draws itself (HomeActivity.picture) with a look that is not
 * saved, so every look can be judged without leaving Settings. The whole phone on the left, a close-up of the part
 * the setting changes on the right.
 */
object HomePicture {

    /** What the close-up shows. */
    enum class Spot { WHOLE, CLOCK, MARKS, LETTERS, ICONS, LENS, JOYSTICK_LENS, COLOUR, LAST_ROW, FOCUS_ROW, BOTTOM }

    /** One picture: the phone, the close-up (null = the whole phone is all there is to see), what in it is made up. */
    class Shot(@JvmField val phone: Bitmap?, @JvmField val close: Bitmap?, @JvmField val note: Int)

    /** Something on home that was tapped in the picture: what it is, and the settings (by name) that change it. */
    class Thing(@JvmField val title: String, @JvmField val keys: List<String>)

    private val SPOTS: Map<String, Spot> = HashMap<String, Spot>().apply {
        for (k in listOf(Settings.KEY_HOME_STYLE, Settings.KEY_FREE_MODE, Settings.KEY_BACKGROUND, Settings.KEY_BACKGROUND_COLOR,
            Settings.KEY_NIGHT_MODE, Settings.KEY_SORT_TYPE)) put(k, Spot.WHOLE)
        for (k in listOf(Settings.KEY_SHOW_CLOCK, Settings.KEY_CLOCK_SUBTITLE, Settings.KEY_SECOND_ZONE, Settings.KEY_WEATHER)) put(k, Spot.CLOCK)
        for (k in listOf(Settings.KEY_USAGE_RINGS, Settings.KEY_HALO_STYLE, Settings.KEY_HALO_SOURCE, Settings.KEY_FAV_MARK,
            Settings.KEY_SHOW_NEW_APP_TAG, Settings.KEY_NOTIFICATION_DOTS, Settings.KEY_SUGGESTIONS, Settings.KEY_COOL_DOWN)) put(k, Spot.MARKS)
        for (k in listOf(Settings.KEY_TRAY_LETTERS, Settings.KEY_LETTER_PLACE, Settings.KEY_LETTER_STYLE, Settings.KEY_LETTER_COLOR,
            Settings.KEY_LETTER_SIZE)) put(k, Spot.LETTERS)
        for (k in listOf(Settings.KEY_ICON_STYLE, Settings.KEY_ICON_PACK_LABEL_NAME)) put(k, Spot.ICONS)
        for (k in listOf(Settings.KEY_ICON_SIZE, Settings.KEY_DISTORTION_FACTOR, Settings.KEY_SCALE_FACTOR,
            Settings.KEY_SHOW_NAME_APP_HOVER, Settings.KEY_SHOW_TOUCH_SELECTION)) put(k, Spot.LENS)
        put(Settings.KEY_CROSSHAIR, Spot.JOYSTICK_LENS)
        put(Settings.KEY_HIGHLIGHT_COLOR, Spot.COLOUR)
        put(Settings.KEY_LAST_ROW, Spot.LAST_ROW)
        for (k in listOf(Settings.KEY_FOCUS_ROW_SIZE, Settings.KEY_FOCUS_ROW_COUNT, Settings.KEY_FOCUS_ROW_APPS, Settings.KEY_FOCUS_ROW_MODE)) put(k, Spot.FOCUS_ROW)
        for (k in listOf(Settings.KEY_BOTTOM_LAYOUT, Settings.KEY_JOYSTICK, Settings.KEY_JOYSTICK_STYLE, Settings.KEY_GESTURE_PAD,
            Settings.KEY_PAD_STYLE, Settings.KEY_SPLIT_LINE, Settings.KEY_LEFT_HANDED)) put(k, Spot.BOTTOM)
    }

    /** Where this setting shows on home, or null when it has no look (speeds, vibration, limits). */
    @JvmStatic
    fun spotOf(key: String): Spot? = SPOTS[key]

    /** The part of a [w] x [h] home to show for a close-up shaped like [cw] x [ch]: [across] wide, around (cx, cy). */
    @JvmStatic
    fun window(cx: Float, cy: Float, across: Float, cw: Int, ch: Int, w: Int, h: Int): RectF {
        val ww = minOf(across, w.toFloat(), h.toFloat() * cw / ch)
        val hh = minOf(ww * ch / cw, h.toFloat()) // rounding can land a hair above h
        val l = (cx - ww / 2f).coerceIn(0f, w - ww)
        val t = (cy - hh / 2f).coerceIn(0f, h - hh)
        return RectF(l, t, l + ww, t + hh)
    }

    /** What tapping one of the choices would set. */
    fun interface Values { fun of(choice: Int): Map<String, Any> }

    fun interface Use { fun use(choice: Int) }

    /**
     * A list of choices with the picture on top. Tapping a choice only changes the picture; "Use this" keeps it.
     * The small drawn pictures ([kind]) stay in the rows, and are all there is when home is not running.
     */
    @JvmStatic
    fun choose(activity: Activity, title: String, items: Array<String>, current: Int, kind: PickerPreview.Kind,
               pictures: IntArray?, key: String, values: Values, use: Use): AlertDialog {
        val d = activity.resources.displayMetrics.density
        val picture = HomePictureView(activity)
        val adapter = PickerPreview.adapter(activity, items, current, kind, pictures)
        val head = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((20 * d).toInt(), (18 * d).toInt(), (20 * d).toInt(), (6 * d).toInt())
            addView(TextView(activity).apply {
                text = title
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
                setTextColor(ContextCompat.getColor(activity, R.color.toolbarInk))
                ViewCompatHeading.mark(this)
            })
            addView(picture, LinearLayout.LayoutParams(-1, -2).apply { topMargin = (12 * d).toInt() })
        }
        // short screens (landscape): the list matters more than the picture
        picture.pictureHeight = (minOf(210f, activity.resources.configuration.screenHeightDp * 0.28f) * d).toInt()
        val dialog = AlertDialog.Builder(activity)
            .setCustomTitle(head)
            .setSingleChoiceItems(adapter, current) { _, row ->
                adapter.checked = row
                picture.show(values.of(row), key)
            }
            .setPositiveButton(R.string.preview_use) { _, _ -> if (adapter.checked in items.indices) use.use(adapter.checked) }
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        dialog.setOnDismissListener { picture.stop() }
        dialog.show()
        picture.show(if (current in items.indices) values.of(current) else emptyMap(), key)
        return dialog
    }

    private object ViewCompatHeading {
        fun mark(v: View) = androidx.core.view.ViewCompat.setAccessibilityHeading(v, true)
    }
}

/** The picture itself: phone and close-up side by side, with one quiet line under it when something in it is made up. */
class HomePictureView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : LinearLayout(context, attrs) {

    private val d = resources.displayMetrics.density
    private val picture = Frames(context)
    private val note = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        setTextColor(ContextCompat.getColor(context, R.color.panelMute))
        gravity = Gravity.CENTER_HORIZONTAL
        visibility = GONE
    }
    var pictureHeight: Int = (170 * d).toInt()
        set(v) { field = v; picture.layoutParams.height = v; picture.requestLayout() }

    /** Keep the note's line free when there is none, so what is under the picture never jumps. */
    var steady = false

    /** True once home could draw itself; the view hides when it cannot (home is not running). */
    var available = true
        private set

    fun interface OnThing { fun tapped(thing: HomePicture.Thing) }

    /** Set it to make the picture tappable: a tap finds out what is there on home. */
    var onThing: OnThing? = null
        set(v) {
            field = v
            picture.setOnTouchListener(if (v == null) null else { _, e ->
                if (e.actionMasked == android.view.MotionEvent.ACTION_DOWN) { downX = e.x; downY = e.y }
                val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop
                if (e.actionMasked == android.view.MotionEvent.ACTION_UP && Math.abs(e.x - downX) < slop && Math.abs(e.y - downY) < slop) tap(e.x, e.y)
                true
            })
        }
    private var downX = 0f
    private var downY = 0f

    private fun tap(x: Float, y: Float) {
        val spot = HomePicture.spotOf(key) ?: return
        val phone = picture.phone; val close = picture.close
        val gap = 10f * d
        val total = (phone?.width ?: 0) + (close?.width ?: 0) + if (phone != null && close != null) gap else 0f
        val left = (picture.width - total) / 2f
        val inPhone = phone != null && x < left + phone.width + gap / 2
        val b = (if (inPhone) phone else close) ?: return
        val from = if (inPhone || phone == null) left else left + phone.width + gap
        val thing = HomeActivity.whatIsAt(((x - from) / b.width).coerceIn(0f, 1f), (y / b.height).coerceIn(0f, 1f), if (inPhone) null else spot, close?.width ?: 0, b.height) ?: return
        performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
        onThing?.tapped(thing)
    }

    private var tried: Map<String, Any> = emptyMap()
    private var key = Settings.KEY_HOME_STYLE
    private var iconJob = 0
    private val iconsFor = HashMap<String, Map<Int, Bitmap>>()
    private val draw = Runnable { render() }

    init {
        orientation = VERTICAL
        addView(picture, LayoutParams(-1, pictureHeight))
        addView(note, LayoutParams(-1, -2).apply { topMargin = (6 * d).toInt() })
        contentDescription = context.getString(R.string.preview_description)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    /** Draw home with these values instead of the saved ones (none = as it is), looking at what [key] changes. */
    @JvmOverloads
    fun show(tried: Map<String, Any>, key: String, delay: Long = 40L) {
        this.tried = tried
        this.key = key
        removeCallbacks(draw)
        postDelayed(draw, delay) // after the tap's own drawing; several changes in a row make one picture
    }

    fun stop() {
        removeCallbacks(draw)
        iconJob++
    }

    private fun render() {
        val h = pictureHeight
        val w = picture.width
        if (w <= 0) {
            if (isShown) postDelayed(draw, 40L)
            return
        }
        val spot = HomePicture.spotOf(key) ?: return
        val phoneW = HomeActivity.pictureWidth(h)
        val closeW = w - phoneW - (10 * d).toInt()
        if (phoneW <= 0 || closeW <= 0) return missing()
        val pack = tried[Settings.KEY_ICON_PACK_LABEL_NAME] as? String
        val style = tried[Settings.KEY_ICON_STYLE] as? Int
        if (pack == null && style == null) return put(HomeActivity.picture(tried, spot, phoneW, closeW, h, null))
        // icons are drawn when they load: load the few in the close-up in the look being tried, off the main thread
        val name = "$pack|$style"
        iconsFor[name]?.let { return put(HomeActivity.picture(tried, spot, phoneW, closeW, h, it)) }
        val job = ++iconJob
        val apps = HomeActivity.appsInCloseUp(spot, closeW, h) ?: return missing()
        val app = context.applicationContext as android.app.Application
        val wasTried = tried
        Thread({
            val icons = nickrout.lenslauncher.util.AppUtil.iconsInLook(app, apps, pack, style)
            post {
                iconsFor[name] = icons
                if (job == iconJob && wasTried == tried) put(HomeActivity.picture(tried, spot, phoneW, closeW, h, icons))
            }
        }, "icons-tried").start()
    }

    private fun missing() {
        available = false
        visibility = GONE
    }

    private fun put(shot: HomePicture.Shot?) {
        if (shot == null) return missing()
        available = true
        visibility = VISIBLE
        picture.phone = shot.phone
        picture.close = shot.close
        picture.invalidate()
        note.visibility = if (shot.note != 0) VISIBLE else if (steady) INVISIBLE else GONE
        if (shot.note != 0) note.setText(shot.note)
    }

    /** Draws the bitmaps with rounded corners and a hairline edge. */
    private class Frames(context: Context) : View(context) {
        var phone: Bitmap? = null
        var close: Bitmap? = null
        private val d = resources.displayMetrics.density
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 1f * d
            color = (ContextCompat.getColor(context, R.color.panelMute) and 0xFFFFFF) or 0x66000000
        }
        private val r = RectF()

        override fun onDraw(canvas: Canvas) {
            val gap = 10f * d
            val p = phone
            val c = close
            val total = (p?.width ?: 0) + (c?.width ?: 0) + if (p != null && c != null) gap else 0f
            var x = (width - total.toFloat()) / 2f
            for (b in listOfNotNull(p, c)) {
                paint.shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                    setLocalMatrix(Matrix().apply { setTranslate(x, 0f) })
                }
                r.set(x, 0f, x + b.width, b.height.toFloat())
                canvas.drawRoundRect(r, 14f * d, 14f * d, paint)
                r.inset(edge.strokeWidth / 2f, edge.strokeWidth / 2f)
                canvas.drawRoundRect(r, 14f * d, 14f * d, edge)
                x += b.width + gap
            }
        }
    }
}
