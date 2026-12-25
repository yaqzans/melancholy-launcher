package nickrout.lenslauncher.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import nickrout.lenslauncher.util.Settings

/** A calm loading state: one small dot in the accent colour, slowly breathing. Replaces the old spinner. */
class BreathingDotView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0,
) : View(context, attrs, defStyle) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = try { Color.parseColor(Settings(context).getString(Settings.KEY_HIGHLIGHT_COLOR)) }
        catch (e: Exception) { Color.rgb(224, 100, 58) }
    }
    private var phase = 0f
    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1400
        repeatMode = ValueAnimator.REVERSE
        repeatCount = ValueAnimator.INFINITE
        interpolator = AccelerateDecelerateInterpolator()
        addUpdateListener { phase = it.animatedValue as Float; invalidate() }
    }

    // Only while it can be seen. Being told that something above it became visible is not enough: this view may be hidden
    // itself, and then it used to ask for 120 frames a second for nothing, all the time home was open (until 3.2.5)
    private fun breatheIfSeen() {
        val seen = isAttachedToWindow && windowVisibility == VISIBLE && isShown
        if (seen && !animator.isStarted) animator.start() else if (!seen) animator.cancel()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        breatheIfSeen()
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        breatheIfSeen()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE) breatheIfSeen() else animator.cancel()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val r = minOf(width, height) / 2f * (0.55f + 0.45f * phase)
        paint.alpha = (110 + 145 * phase).toInt()
        canvas.drawCircle(width / 2f, height / 2f, r, paint)
    }
}
