package nickrout.lenslauncher.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs

/**
 * Gesture pad (roadmap step 9): the strip left of the joystick.
 * Swipe left = app list, right = widgets, down = notifications, up = lock (long swipe past the dashed line).
 *
 * Norman checks: the pad and its arrows are the signifier; the action name shows while you swipe (feedback);
 * a haptic tick fires when the action is armed; letting go before that does nothing (constraint);
 * lock needs a longer swipe than the rest.
 */
class GesturePadView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0,
) : View(context, attrs, defStyle) {

    enum class Action { APP_LIST, WIDGETS, NOTIFICATIONS, LOCK }

    /** Settings > Gesture pad style. Any style works with any joystick style. */
    enum class Style { HAIRLINE, BOXED, ARROWS, INVISIBLE }

    interface Listener {
        /** Called on every move: which action the swipe points at (null = none yet) and whether it is armed. */
        fun onGestureProgress(action: Action?, armed: Boolean)

        /** Called on release when an armed action should run. */
        fun onGesture(action: Action)

        /** The app list or the widgets follow the thumb: [pulled] pixels so far. */
        fun onPull(action: Action, pulled: Float) {}

        /** Let go at [pulled] pixels, moving at [speed] pixels a second (positive = still pulling). */
        fun onPullEnd(action: Action, pulled: Float, speed: Float) {}

        /** Swipe left, then keep holding: open the app list ready to type. */
        fun onAppListHold() {}
    }

    var listener: Listener? = null
    var style: Style = Style.HAIRLINE
        set(value) { field = value; invalidate() }
    var hapticsEnabled = true

    private val density = resources.displayMetrics.density
    private val armDistance = 36f * density      // left / right / down
    private val lockDistance = 84f * density     // up (lock): deliberately longer
    private val directionLock = 14f * density    // movement before a direction is chosen

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(10, 255, 255, 255) }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        color = Color.argb(28, 255, 255, 255)
    }
    private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.argb(110, 255, 255, 255)
    }
    private val hairPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * density
        strokeCap = Paint.Cap.ROUND
        color = Color.argb(56, 245, 245, 247)
    }
    private val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(60, 255, 255, 255) }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        color = Color.argb(140, 255, 255, 255)
        pathEffect = DashPathEffect(floatArrayOf(5f * density, 4f * density), 0f)
    }

    /** Off-white on dark wallpapers, graphite on light ones (HomeActivity sets it). */
    fun setInk(ink: Int) {
        nickrout.lenslauncher.util.Ink.recolor(ink, bgPaint, borderPaint, arrowPaint, hairPaint, trailPaint, linePaint)
        invalidate()
    }

    private val rect = RectF()

    // first-use hint: a soft light runs along the line once
    private var hintPos = -1f
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.6f * density
        strokeCap = Paint.Cap.ROUND
    }

    fun canHint(): Boolean = style != Style.INVISIBLE && width > 0 && visibility == VISIBLE && !tracking

    @JvmOverloads
    fun playHint(delay: Long = 700) {
        if (style == Style.INVISIBLE || width == 0) return
        android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1300
            startDelay = delay
            interpolator = android.view.animation.AccelerateDecelerateInterpolator()
            addUpdateListener { hintPos = it.animatedValue as Float; invalidate() }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) { hintPos = -1f; invalidate() }
            })
            start()
        }
    }
    private var velocity: android.view.VelocityTracker? = null
    private fun pulled(a: Action, dx: Float) = ((if (a == Action.APP_LIST) -dx else dx) - directionLock).coerceAtLeast(0f) // from where it starts, no jump
    private var downX = 0f
    private var downY = 0f
    private var curX = 0f
    private var curY = 0f
    private var tracking = false
    private var action: Action? = null
    private var armed = false

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val r = 24f * density
        rect.set(borderPaint.strokeWidth, borderPaint.strokeWidth, width - borderPaint.strokeWidth, height - borderPaint.strokeWidth)
        if (style == Style.BOXED) {
            canvas.drawRoundRect(rect, r, r, bgPaint)
            canvas.drawRoundRect(rect, r, r, borderPaint)
        }

        if (tracking && action == Action.LOCK) {
            // the line the thumb must cross to lock
            val lineY = downY - lockDistance
            canvas.drawLine(rect.left + r / 2, lineY, rect.right - r / 2, lineY, linePaint)
        }
        if (tracking && action != null) {
            // soft trail from where the thumb went down to where it is now
            val w = 9f * density
            when (action) {
                Action.APP_LIST, Action.WIDGETS -> canvas.drawRoundRect(
                    minOf(downX, curX) - w, downY - w, maxOf(downX, curX) + w, downY + w, w, w, trailPaint)
                else -> canvas.drawRoundRect(
                    downX - w, minOf(downY, curY) - w, downX + w, maxOf(downY, curY) + w, w, w, trailPaint)
            }
        }
        if (hintPos >= 0f && !tracking) {
            // a bright short segment travelling left to right along the middle of the pad
            val y = height / 2f
            val x0 = 16f * density
            val x1 = width - 16f * density
            val cx = x0 + (x1 - x0) * hintPos
            val half = 36f * density
            hintPaint.shader = android.graphics.LinearGradient(cx - half, y, cx + half, y,
                intArrayOf(hairPaint.color and 0x00FFFFFF, (hairPaint.color and 0x00FFFFFF) or (0xDD shl 24), hairPaint.color and 0x00FFFFFF),
                null, android.graphics.Shader.TileMode.CLAMP)
            canvas.drawLine(maxOf(x0, cx - half), y, minOf(x1, cx + half), y, hintPaint)
        }
        if (!tracking) {
            when (style) {
                Style.BOXED -> drawArrows(canvas)
                Style.ARROWS -> drawArrows(canvas)
                Style.HAIRLINE -> drawHairline(canvas)
                Style.INVISIBLE -> {}
            }
        }
    }

    private fun drawArrows(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val s = 4.5f * density
        val dx = width / 2f - 20f * density
        val dy = height / 2f - 14f * density
        chevron(canvas, cx - dx, cy, -1f, 0f, s)   // left
        chevron(canvas, cx + dx, cy, 1f, 0f, s)    // right
        chevron(canvas, cx, cy - dy, 0f, -1f, s)   // up
        chevron(canvas, cx, cy + dy, 0f, 1f, s)    // down
    }

    // One thin line: "swipe here", nothing more.
    private fun drawHairline(canvas: Canvas) {
        val y = height / 2f // level with the joystick centre
        val x0 = 16f * density
        val x1 = width - 16f * density
        canvas.drawLine(x0, y, x1, y, hairPaint) // just a thin line, no end dots
    }

    private fun chevron(canvas: Canvas, x: Float, y: Float, ux: Float, uy: Float, s: Float) {
        // tip at (x,y) pointing along (ux,uy)
        val px = -uy
        val py = ux
        val path = Path()
        path.moveTo(x - ux * s + px * s, y - uy * s + py * s)
        path.lineTo(x, y)
        path.lineTo(x - ux * s - px * s, y - uy * s - py * s)
        canvas.drawPath(path, arrowPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                velocity?.recycle()
                velocity = android.view.VelocityTracker.obtain().also { it.addMovement(event) }
                downX = event.x
                downY = event.y
                curX = downX
                curY = downY
                tracking = true
                action = null
                armed = false
                downAt = event.eventTime
                holdPossible = false
                parent?.requestDisallowInterceptTouchEvent(true)
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!tracking) return true
                velocity?.addMovement(event)
                curX = event.x
                curY = event.y
                val dx = curX - downX
                val dy = curY - downY
                if (action == null && maxOf(abs(dx), abs(dy)) > directionLock) {
                    action = if (abs(dx) > abs(dy)) {
                        if (dx < 0) Action.APP_LIST else Action.WIDGETS
                    } else {
                        if (dy > 0) Action.NOTIFICATIONS else Action.LOCK
                    }
                }
                val a = action
                if (a != null) {
                    val distance = when (a) {
                        Action.APP_LIST -> -dx
                        Action.WIDGETS -> dx
                        Action.NOTIFICATIONS -> dy
                        Action.LOCK -> -dy
                    }
                    val nowArmed = distance >= if (a == Action.LOCK) lockDistance else armDistance
                    if (nowArmed && !armed && hapticsEnabled) {
                        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    }
                    if (nowArmed && !armed && distance < 2.2f * armDistance) holdPossible = event.eventTime - downAt <= 160L
                    armed = nowArmed
                    if (a == Action.APP_LIST || a == Action.WIDGETS) listener?.onPull(a, pulled(a, dx))
                    if (a == Action.APP_LIST && armed && holdPossible) scheduleHold(event.x, event.y) else cancelHold()
                }
                listener?.onGestureProgress(action, armed)
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP -> {
                val a = action
                val fire = tracking && armed && a != null
                val was = tracking
                velocity?.addMovement(event)
                velocity?.computeCurrentVelocity(1000)
                val vx = velocity?.xVelocity ?: 0f
                val far = event.x - downX
                reset()
                if (was && (a == Action.APP_LIST || a == Action.WIDGETS)) listener?.onPullEnd(a, pulled(a, far), if (a == Action.APP_LIST) -vx else vx)
                else if (fire && a != null) listener?.onGesture(a)
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                val a = action
                val was = tracking
                reset()
                if (was && (a == Action.APP_LIST || a == Action.WIDGETS)) listener?.onPullEnd(a, 0f, -1f)
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    // hold detection: armed on "app list" and the thumb rests for a moment
    private val holdMs = 450L
    private var downAt = 0L

    /** A quick pull that then rests is asking for the search. A slow one is having a look: never throw the keyboard at it. */
    var holdPossible = false
        private set
    private var holdX = 0f
    private var holdY = 0f
    private var holdPending = false
    private val holdRunnable = Runnable {
        holdPending = false
        if (tracking && action == Action.APP_LIST && armed) {
            if (hapticsEnabled) performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            tracking = false // the release must not fire the normal action too
            listener?.onAppListHold()
            reset()
        }
    }

    private fun scheduleHold(x: Float, y: Float) {
        val moved = kotlin.math.hypot(x - holdX, y - holdY) > 10f * density
        if (!holdPending || moved) {
            removeCallbacks(holdRunnable)
            holdX = x
            holdY = y
            holdPending = true
            postDelayed(holdRunnable, holdMs)
        }
    }

    private fun cancelHold() {
        if (holdPending) {
            removeCallbacks(holdRunnable)
            holdPending = false
        }
    }

    private fun reset() {
        cancelHold()
        tracking = false
        action = null
        armed = false
        listener?.onGestureProgress(null, false)
        invalidate()
    }
}
