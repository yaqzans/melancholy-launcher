package nickrout.lenslauncher.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.SparseArray
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * A softly glowing ring. It looks like a circle drawn through a blur filter, but it is a plain colour gradient: Android
 * rendered every blurred ring into a picture of its own, a new one for each size, and the magnifier gives every ring a new
 * size every frame (over 3,000 of them, 50 MB of graphics memory, on the Redmi).
 */
class RingGlow {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val gradients = SparseArray<RadialGradient>() // by shape and colour; a few dozen at most

    /** A ring at [radius], [width] wide, blurred by [blur] (as BlurMaskFilter counts it), in [colour] at [alpha] of 255. */
    fun draw(canvas: Canvas, cx: Float, cy: Float, radius: Float, width: Float, blur: Float, colour: Int, alpha: Int) {
        val sigma = 0.57735f * blur + 0.5f
        val spread = sqrt(sigma * sigma + width * width / 12f)            // the blurred band, as a bell curve
        val strength = (width / (spread * SQRT_TAU)).coerceAtMost(1f)     // spread thinner, it is fainter
        val outer = radius + 3f * spread
        val at = (radius / outer * STEPS).roundToInt().coerceIn(1, STEPS - 1)
        val rgb = colour and 0xFFFFFF
        val key = rgb * 31 + at
        val gradient = gradients.get(key) ?: gradient(at / STEPS.toFloat(), rgb).also { gradients.put(key, it) }
        paint.shader = gradient
        paint.alpha = (alpha * strength).toInt().coerceIn(0, 255)
        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(outer, outer)
        canvas.drawCircle(0f, 0f, 1f, paint) // one unit ring, moved and scaled: nothing new to make per frame
        canvas.restore()
    }

    // the ring sits at [at] of the way out; three spreads fit between it and the edge
    private fun gradient(at: Float, rgb: Int): RadialGradient {
        val spread = (1f - at) / 3f
        val stops = ArrayList<Pair<Float, Int>>()
        for (k in -6..6) {
            val z = k / 2f
            val p = at + z * spread
            if (p <= 0f) continue
            val edge = exp(-4.5f) // so it ends at nothing, not at 1%
            stops += p.coerceAtMost(1f) to ((((exp(-z * z / 2f) - edge) / (1f - edge)).coerceAtLeast(0f) * 255).roundToInt() shl 24 or rgb)
        }
        if (stops.first().first > 0f) stops.add(0, 0f to (if (at - 3f * spread > 0f) rgb else stops.first().second))
        return RadialGradient(0f, 0f, 1f, stops.map { it.second }.toIntArray(), stops.map { it.first }.toFloatArray(), Shader.TileMode.CLAMP)
    }

    private companion object {
        const val STEPS = 64
        val SQRT_TAU = sqrt(2 * PI).toFloat()
    }
}
