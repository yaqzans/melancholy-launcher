package nickrout.lenslauncher.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import kotlin.math.exp

/**
 * Wave letter scroller on the right of the app list. At rest: a thin column of letters. While the thumb is on it,
 * the letters near the thumb bow out to the left in a smooth wave and grow, and a terracotta bubble shows the
 * current letter. A tick on each new letter. Letters with no apps are dimmed. The star jumps to the top.
 *
 * The view is wider than the letter column (room for the wave and bubble), but only touches that start on the
 * column itself are taken, so taps on the list rows underneath still work.
 */
class AlphabetStripView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0,
) : View(context, attrs, defStyle) {

    var listener: ((String) -> Unit)? = null

    /** Letters that have at least one app (others are drawn dimmed). */
    var available: Set<String> = LETTERS.toSet()
        set(value) { field = value; invalidate() }

    private val d = resources.displayMetrics.density
    private val columnWidth = 30f * d
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val bubblePaint = Paint(Paint.ANTI_ALIAS_FLAG)

    init { refreshColour() }

    /** The list outlives a visit to Settings, where the accent colour can change. */
    fun refreshColour() {
        bubblePaint.color = try {
            Color.parseColor(nickrout.lenslauncher.util.Settings(context).getString(nickrout.lenslauncher.util.Settings.KEY_HIGHLIGHT_COLOR))
        } catch (e: Exception) { Color.rgb(224, 100, 58) }
    }
    private val bubbleText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        textSize = 30f * d
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    // panel ink: near-white on graphite, near-black on the light panel
    private val ink = androidx.core.content.ContextCompat.getColor(context, nickrout.lenslauncher.R.color.panelInk)
    private val mute = androidx.core.content.ContextCompat.getColor(context, nickrout.lenslauncher.R.color.panelMute)

    private var touchY = -1f
    private var wave = 0f // 0 = flat, 1 = fully bowed (animated)
    private var active = -1
    private var waveAnimator: android.animation.ValueAnimator? = null

    private fun step(): Float = height.toFloat() / LETTERS.size

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val step = step()
        val baseX = width - columnWidth / 2f
        val sigma = step * 3.2f
        val bow = 64f * d
        for (i in LETTERS.indices) {
            val cy = step * i + step / 2f
            val near = if (touchY >= 0) exp(-((cy - touchY) * (cy - touchY)) / (2 * sigma * sigma)) else 0f
            val k = near * wave
            val x = baseX - bow * k
            val size = (10.5f + 6f * k) * d
            paint.textSize = size
            val isActive = i == active && wave > 0.01f
            val has = LETTERS[i] in available || LETTERS[i] == STAR
            val a = if (isActive) 255 else if (has) (150 + 105 * k).toInt() else 60
            paint.color = if (isActive) ink else Color.argb(a, Color.red(mute), Color.green(mute), Color.blue(mute))
            canvas.drawText(LETTERS[i], x, cy - (paint.descent() + paint.ascent()) / 2f, paint)
        }
        if (active >= 0 && wave > 0.01f) {
            val r = 30f * d * wave
            val bx = baseX - bow - 52f * d
            val by = touchY.coerceIn(r, height - r)
            canvas.drawCircle(bx, by, r, bubblePaint)
            bubbleText.alpha = (255 * wave).toInt()
            bubbleText.textSize = 28f * d * wave.coerceAtLeast(0.3f)
            canvas.drawText(LETTERS[active], bx, by - (bubbleText.descent() + bubbleText.ascent()) / 2f, bubbleText)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (alpha == 0f || event.x < width - columnWidth - 8f * d) return false // not on the letters, or no room for them now: let the list have it
                parent?.requestDisallowInterceptTouchEvent(true)
                animateWave(1f)
                track(event.y)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                track(event.y)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                animateWave(0f)
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun track(y: Float) {
        touchY = y.coerceIn(0f, height.toFloat())
        val i = (touchY / step()).toInt().coerceIn(0, LETTERS.size - 1)
        if (i != active) {
            active = i
            performHapticFeedback(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) HapticFeedbackConstants.CLOCK_TICK
                else HapticFeedbackConstants.VIRTUAL_KEY
            )
            listener?.invoke(LETTERS[i])
        }
        invalidate()
    }

    override fun onDetachedFromWindow() {
        waveAnimator?.cancel()
        super.onDetachedFromWindow()
    }

    private fun animateWave(to: Float) {
        waveAnimator?.cancel()
        waveAnimator = android.animation.ValueAnimator.ofFloat(wave, to).apply {
            duration = if (to > 0f) 180 else 260
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { wave = it.animatedValue as Float; invalidate() }
            if (to == 0f) {
                addListener(object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        if (wave < 0.01f) { active = -1; touchY = -1f; invalidate() }
                    }
                })
            }
            start()
        }
    }

    companion object {
        const val STAR = "☆"
        val LETTERS = listOf(STAR) + ('A'..'Z').map { it.toString() } + "#"
    }
}
