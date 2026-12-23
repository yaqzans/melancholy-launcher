package nickrout.lenslauncher.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.sin

/**
 * The small animations of the home screen's own views (focus row, date, editorial line). The grid's are in LensView.
 * Each returns a started Animator; cancelling it puts everything back exactly as it was.
 */
object HomeTouches {

    /** Focus row: the apps hop one after another, left to right. */
    @JvmStatic
    fun rowWave(row: ViewGroup): Animator? = perIcon(row, { it }) { v ->
        val up = -9f * v.resources.displayMetrics.density
        ObjectAnimator.ofPropertyValuesHolder(v, PropertyValuesHolder.ofFloat(View.TRANSLATION_Y, 0f, up, 0f)).setDuration(460)
    }

    /** Focus row: a breath from the middle outwards. */
    @JvmStatic
    fun rowBreath(row: ViewGroup): Animator? = perIcon(row, { (abs(it - (row.childCount - 1) / 2f) * 1.6f).toInt() }) { v ->
        ObjectAnimator.ofPropertyValuesHolder(v, PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.14f, 1f),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.14f, 1f)).setDuration(620)
    }

    /** Focus row, coming home: the apps settle up into place. */
    @JvmStatic
    fun rowArrive(row: ViewGroup): Animator? {
        val set = perIcon(row, { it }, 35L) { v ->
            v.alpha = 0f
            ObjectAnimator.ofPropertyValuesHolder(v, PropertyValuesHolder.ofFloat(View.ALPHA, 0f, 1f),
                PropertyValuesHolder.ofFloat(View.TRANSLATION_Y, 14f * v.resources.displayMetrics.density, 0f)).setDuration(260)
        }
        return set
    }

    private fun perIcon(row: ViewGroup, order: (Int) -> Int, step: Long = 90L, make: (View) -> ObjectAnimator): Animator? {
        if (!row.isShown || row.childCount == 0) return null
        val icons = (0 until row.childCount).map { row.getChildAt(it) }
        val set = AnimatorSet()
        set.playTogether(icons.mapIndexed { i, v ->
            make(v).apply { startDelay = order(i) * step; interpolator = AccelerateDecelerateInterpolator() }
        })
        return begin(set) {
            for (v in icons) { v.translationY = 0f; v.scaleX = 1f; v.scaleY = 1f; v.alpha = 1f }
        }
    }

    /** The date (and the weather after it): a glint of [colour] crosses the words. */
    @JvmStatic
    fun glint(text: TextView, colour: Int): Animator? {
        if (!text.isShown || text.width == 0) return null
        val base = text.currentTextColor
        val band = maxOf(text.width * 0.35f, 1f)
        val shader = LinearGradient(0f, 0f, band, 0f, intArrayOf(base, colour, base), null, Shader.TileMode.CLAMP)
        val m = Matrix()
        val a = ValueAnimator.ofFloat(-band, text.width.toFloat()).setDuration(1500)
        a.interpolator = AccelerateDecelerateInterpolator()
        a.addUpdateListener {
            m.setTranslate(it.animatedValue as Float, 0f)
            shader.setLocalMatrix(m)
            text.paint.shader = shader
            text.invalidate()
        }
        return begin(a) { text.paint.shader = null; text.invalidate() }
    }

    /** Editorial: a light runs along the line under the header. */
    @JvmStatic
    fun lineLight(line: View, base: Int, colour: Int): Animator? {
        if (!line.isShown || line.width == 0) return null
        val before = line.background
        val light = LineLight(base, colour)
        line.background = light
        line.pivotY = 0f
        val a = ValueAnimator.ofFloat(0f, 1f).setDuration(1700)
        a.interpolator = AccelerateDecelerateInterpolator()
        a.addUpdateListener {
            light.at = it.animatedValue as Float
            line.scaleY = 1f + sin(Math.PI * light.at).toFloat() // a hairline cannot carry a light: a touch thicker as it passes
            light.invalidateSelf()
        }
        return begin(a) { line.background = before; line.scaleY = 1f }
    }

    /** Editorial, coming home: the line draws itself from the left. */
    @JvmStatic
    fun lineArrive(line: View): Animator? {
        if (!line.isShown) return null
        line.pivotX = 0f
        val a = ObjectAnimator.ofFloat(line, View.SCALE_X, 0f, 1f).setDuration(420)
        a.interpolator = DecelerateInterpolator(1.6f)
        return begin(a) { line.scaleX = 1f }
    }

    private fun begin(a: Animator, putBack: () -> Unit): Animator {
        a.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) = putBack() // also after cancel
        })
        a.start()
        return a
    }

    private class LineLight(private val base: Int, private val colour: Int) : Drawable() {
        var at = 0f
        private val paint = Paint()
        private val m = Matrix()
        private var shader: LinearGradient? = null
        private var forWidth = 0

        override fun draw(canvas: Canvas) {
            val w = bounds.width()
            if (w == 0) return
            paint.shader = null
            paint.color = base
            canvas.drawRect(bounds, paint) // not drawColor: home does not clip its views, so that greyed the whole screen
            paint.color = -0x1000000 // full strength for the light
            val band = w * 0.3f
            if (shader == null || forWidth != w) {
                shader = LinearGradient(0f, 0f, band, 0f, intArrayOf(colour and 0x00FFFFFF, colour, colour and 0x00FFFFFF), null, Shader.TileMode.CLAMP)
                forWidth = w
            }
            m.setTranslate(-band + (w + band) * at, 0f)
            shader!!.setLocalMatrix(m)
            paint.shader = shader
            canvas.drawRect(bounds, paint)
        }

        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: ColorFilter?) {}
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }
}
