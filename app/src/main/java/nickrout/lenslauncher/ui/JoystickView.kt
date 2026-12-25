package nickrout.lenslauncher.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot

/**
 * One-handed joystick (roadmap step 8). Drag the knob and the lens travels across the whole grid like a laptop
 * trackpad (relative, amplified), so the far top-left is reachable with a thumb in the bottom-right corner.
 * Let go to open the app under the lens. Push the lens up into the clock area to cancel.
 *
 * Styles (Settings > Joystick style), all interchangeable with any gesture pad style:
 * HAIRLINE (default) thin cross + tiny dot, CLASSIC ring + big knob, THIN_RING hairline ring + small dot,
 * DOT a small grey dot that follows the thumb, EMPTY nothing drawn. The same looks in both bottom bars.
 */
class JoystickView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0,
) : View(context, attrs, defStyle) {

    /** Settings > Joystick look, the same list for both bottom bars (docs/mockups/joystick-looks-unified.png). */
    enum class Style { HAIRLINE, CLASSIC, THIN_RING, DOT, EMPTY }

    /** Split bottom bar: this view is the joystick's third of the bar; the look sits in its middle. */
    var zone = false
        set(value) { field = value; invalidate() }

    /** Split bottom bar: which side of this zone gets the hairline divider (towards the gesture pad). */
    var dividerOnRight = false
        set(value) { field = value; invalidate() }

    /** Split bar: draw the middle line between pad and joystick (Settings > Middle line). */
    var showDivider = true
        set(value) { field = value; invalidate() }

    /** Split bar with the joystick switched off: the zone keeps its place (and the line) but ignores touches. */
    var inert = false

    /** Lens to drive. Set by HomeActivity. */
    var lensView: LensView? = null

    var style: Style = Style.HAIRLINE
        set(value) { field = value; invalidate() }

    /** Lens pixels moved per thumb pixel (Settings > Joystick speed). */
    var gain = 3.0f

    /** Quick touches: a tap, and flicks to an app (util/Flick.kt). Home and the try-out listen; without a listener nothing changes. */
    interface Quick {
        /** Your thumb's limits while flicking is on, null while it is off. */
        fun thumb(): nickrout.lenslauncher.util.Flick.Thumb?
        fun leftHanded(): Boolean
        /** False while something else has the screen (adjusting, an open box): then every touch aims. */
        fun ready(): Boolean
        /** [what]: a direction (0 to 2), Flick.TAP, Flick.UNCLEAR or, when it was aiming, Flick.AIM. [angle] and [ms] are for the try-out. */
        fun onTouch(what: Int, angle: Float, ms: Long)
        fun onDown() {}
        fun onAiming() {}
    }
    var quick: Quick? = null
    private var downX = 0f
    private var downY = 0f
    private var downT = 0L
    private var path = 0f
    private var furthest = 0f
    private var aiming = false

    private fun trace(x: Float, y: Float, fromX: Float, fromY: Float) {
        path += hypot(x - fromX, y - fromY) / d
        furthest = maxOf(furthest, hypot(x - downX, y - downY) / d)
    }

    /** True while the thumb is on the joystick (HomeActivity keeps it visible then). */
    var isActive = false
        private set

    private val d = resources.displayMetrics.density
    private val ink = Color.rgb(245, 245, 247)

    private val hairPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 1.2f * d; strokeCap = Paint.Cap.ROUND
        color = Color.argb(61, 245, 245, 247)
    }
    private val classicRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 1.2f * d; color = Color.argb(46, 255, 255, 255)
    }
    private val classicFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(14, 255, 255, 255) }
    private val thinRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 1.2f * d; color = Color.argb(72, 245, 245, 247)
    }
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 1f * d; color = Color.argb(46, 245, 245, 247)
    }
    private val dashedRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 1f * d; color = Color.argb(90, 245, 245, 247)
        pathEffect = DashPathEffect(floatArrayOf(2f * d, 3f * d), 0f)
    }
    private val restDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(100, 245, 245, 247) }
    private val knobPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ink
        setShadowLayer(4f * d, 0f, 1f * d, Color.argb(110, 0, 0, 0))
    }

    /** Off-white on dark wallpapers, graphite on light ones (HomeActivity sets it). */
    fun setInk(ink: Int) {
        nickrout.lenslauncher.util.Ink.recolor(ink, hairPaint, classicRing, classicFill, thinRing, haloPaint, dashedRing, knobPaint, restDotPaint)
        invalidate()
    }

    // idle moment: one soft ripple out of the knob (HomeActivity's idle director plays it now and then)
    private var ripple = -1f
    private val ripplePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    fun canRipple(): Boolean = style != Style.EMPTY && !isActive && !inert && visibility == VISIBLE && width > 0

    fun playRipple() {
        if (!canRipple()) return
        android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1100
            interpolator = android.view.animation.DecelerateInterpolator()
            addUpdateListener { ripple = it.animatedValue as Float; invalidate() }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) { ripple = -1f; invalidate() }
            })
            start()
        }
    }

    private var knobX = 0f
    private var knobY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var lastT = 0L

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        // near the edge of the screen: a move that starts on the joystick is for the joystick, not Android's Back swipe
        if (changed && android.os.Build.VERSION.SDK_INT >= 29) systemGestureExclusionRects = listOf(android.graphics.Rect(0, 0, r - l, b - t))
    }

    init {
        // the knob's shadow needs software drawing only before Android 9; after that the GPU draws it, so every
        // joystick move is not redrawn on the CPU
        if (android.os.Build.VERSION.SDK_INT < 28) setLayerType(LAYER_TYPE_SOFTWARE, null)
        contentDescription = "Joystick. Drag to move the magnifier, let go to open the app."
    }

    private fun knobRadius(): Float = when (style) {
        Style.CLASSIC -> 15f * d
        Style.HAIRLINE -> 4f * d
        Style.THIN_RING -> 5f * d
        Style.DOT -> 3f * d // the small grey dot
        Style.EMPTY -> 0f
    }

    // the round control's size: the whole view in Separate; in Split a 76 dp square in the middle of the third
    private fun control(): Float = if (zone) minOf(height.toFloat(), 76f * d, width.toFloat()) else width.toFloat()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        if (zone && showDivider) {
            // split bottom bar: the middle line between pad and joystick (Settings > Middle line)
            val x = if (dividerOnRight) width - 1f * d else 1f * d
            canvas.drawLine(x, height * 0.18f, x, height * 0.82f, hairPaint)
        }
        when (style) {
            Style.CLASSIC -> {
                val r = control() / 2f - classicRing.strokeWidth
                canvas.drawCircle(cx, cy, r, classicFill)
                canvas.drawCircle(cx, cy, r, classicRing)
            }
            Style.HAIRLINE -> {
                val len = 22f * d
                val gap = 7f * d
                canvas.drawLine(cx - len, cy, cx - gap, cy, hairPaint)
                canvas.drawLine(cx + gap, cy, cx + len, cy, hairPaint)
                canvas.drawLine(cx, cy - len, cx, cy - gap, hairPaint)
                canvas.drawLine(cx, cy + gap, cx, cy + len, hairPaint)
            }
            Style.THIN_RING -> canvas.drawCircle(cx, cy, 26f * d, thinRing)
            Style.DOT -> {
                canvas.drawCircle(cx + knobX, cy + knobY, knobRadius(), restDotPaint)
                drawRipple(canvas, cx, cy)
                return
            }
            Style.EMPTY -> return // nothing drawn; the joystick still works
        }
        canvas.drawCircle(cx + knobX, cy + knobY, knobRadius(), knobPaint)
        drawRipple(canvas, cx, cy)
    }

    private fun drawRipple(canvas: Canvas, cx: Float, cy: Float) {
        if (ripple < 0f) return
        val from = maxOf(knobRadius(), 4f * d)
        val to = minOf(control() / 2f, 38f * d)
        ripplePaint.color = knobPaint.color
        ripplePaint.strokeWidth = 1.5f * d
        ripplePaint.alpha = (200 * (1f - ripple)).toInt()
        canvas.drawCircle(cx, cy, from + (to - from) * ripple, ripplePaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val lens = lensView ?: return false
        if (inert) return true // an empty third is dead space: swallow the touch so it never starts the magnifier
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                isActive = true
                downX = event.rawX; downY = event.rawY; downT = event.eventTime
                path = 0f; furthest = 0f; aiming = false
                quick?.onDown()
                lastX = event.rawX
                lastY = event.rawY
                lastT = event.eventTime
                moveKnob(event)
                lens.joystickBegin(event.rawX, event.rawY, gain)
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                // pointer acceleration, like a mouse: slow thumb moves are precise, quick ones travel further
                val rx = event.rawX - lastX
                val ry = event.rawY - lastY
                trace(event.rawX, event.rawY, lastX, lastY)
                if (!aiming && event.eventTime - downT > nickrout.lenslauncher.util.Flick.TAP_MS && furthest > nickrout.lenslauncher.util.Flick.TAP_DP) {
                    aiming = true
                    quick?.onAiming()
                }
                val dt = (event.eventTime - lastT).coerceAtLeast(1L).toFloat()
                val speed = hypot(rx, ry) / d / dt // dp per ms
                val g = gain * accel(speed)
                val dx = rx * g
                val dy = ry * g
                lastX = event.rawX
                lastY = event.rawY
                lastT = event.eventTime
                moveKnob(event)
                lens.joystickMove(dx, dy, speed)
                return true
            }
            MotionEvent.ACTION_UP -> {
                trace(event.rawX, event.rawY, lastX, lastY)
                finish()
                val q = quick?.takeIf { it.ready() }
                if (q == null) quick?.onAiming() // a box opened under the thumb, say: the icons round the joystick go
                val ms = event.eventTime - downT
                val dx = (event.rawX - downX) / d
                val dy = (event.rawY - downY) / d
                val left = q?.leftHanded() ?: false
                val what = if (q == null) nickrout.lenslauncher.util.Flick.AIM
                    else nickrout.lenslauncher.util.Flick.read(ms, path, furthest, dx, dy, left, q.thumb())
                if (what == nickrout.lenslauncher.util.Flick.AIM) lens.joystickEnd() else lens.joystickLeave()
                q?.onTouch(what, nickrout.lenslauncher.util.Flick.angle(dx, dy, left), ms)
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                finish()
                quick?.onAiming()
                lens.resetLens()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun moveKnob(event: MotionEvent) {
        // knob follows the thumb but stays inside the control
        var x = event.x - width / 2f
        var y = event.y - height / 2f
        val max = when (style) {
            Style.HAIRLINE -> 18f * d
            else -> control() / 2f - knobRadius() - 2f * d
        }
        val dist = hypot(x, y)
        if (dist > max) {
            x = x / dist * max
            y = y / dist * max
        }
        knobX = x
        knobY = y
        invalidate()
    }

    private fun finish() {
        isActive = false
        knobX = 0f
        knobY = 0f
        invalidate()
    }

    companion object {
        /** Slowest factor: the joystick start point assumes this, so every icon stays reachable even moving slowly. */
        const val ACCEL_MIN = 0.8f
        private const val ACCEL_MAX = 1.6f

        /** 0.8x below about 0.1 dp/ms (fine aiming), rising to 1.6x by about 1 dp/ms (a quick flick). */
        @JvmStatic
        fun accel(dpPerMs: Float): Float = (ACCEL_MIN + (dpPerMs - 0.1f) * 0.9f).coerceIn(ACCEL_MIN, ACCEL_MAX)

        @JvmStatic
        fun styleFromIndex(i: Int): Style = Style.values().getOrElse(i) { Style.HAIRLINE }
    }
}
