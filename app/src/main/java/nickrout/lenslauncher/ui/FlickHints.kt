package nickrout.lenslauncher.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import kotlin.math.cos
import kotlin.math.sin

/** The apps you can flick to, drawn round the joystick while your thumb is still learning where they are. Never touched. */
class FlickHints @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private val d = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val back = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.4f * d }
    private val r = RectF()

    /** The icon for each direction, null where there is none. */
    var icons: List<Bitmap?> = emptyList()
    var centres = floatArrayOf(90f, 135f, 180f)
    var leftHanded = false
    /** The joystick's middle, in this view. */
    var cx = 0f
    var cy = 0f
    /** The direction to point out (the try-out), or -1. */
    var ask = -1
        set(value) { field = value; invalidate() }
    private var shown = 0f
    private var fade: android.animation.ValueAnimator? = null

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    @JvmOverloads
    fun show(on: Boolean, after: Long = 0L) {
        fade?.cancel()
        if ((if (on) 1f else 0f) == shown) return
        fade = android.animation.ValueAnimator.ofFloat(shown, if (on) 1f else 0f).apply {
            duration = if (on) 160L else 120L
            startDelay = after
            addUpdateListener { shown = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onDetachedFromWindow() { fade?.cancel(); super.onDetachedFromWindow() }

    override fun onDraw(canvas: Canvas) {
        if (shown <= 0f) return
        for ((i, icon) in icons.withIndex()) {
            if (icon == null) continue
            val a = Math.toRadians(centres[i].toDouble())
            val far = (54f + 14f * shown) * d
            val x = cx + (cos(a) * far).toFloat() * (if (leftHanded) -1 else 1)
            val y = cy - (sin(a) * far).toFloat()
            val asked = i == ask
            val half = (if (asked) 21f else 17f) * d * (0.7f + 0.3f * shown)
            val strength = if (ask >= 0 && !asked) 0.35f else 1f
            back.color = 0xFF101012.toInt(); back.alpha = (210 * shown * strength).toInt()
            canvas.drawCircle(x, y, half + 4f * d, back)
            r.set(x - half, y - half, x + half, y + half)
            paint.alpha = (255 * shown * strength).toInt()
            canvas.drawBitmap(icon, null, r, paint)
            if (asked) {
                ring.color = 0xFF4AE27A.toInt(); ring.alpha = (255 * shown).toInt()
                canvas.drawCircle(x, y, half + 5f * d, ring)
            }
        }
    }
}
