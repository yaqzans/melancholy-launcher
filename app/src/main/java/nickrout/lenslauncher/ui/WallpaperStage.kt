package nickrout.lenslauncher.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View

/**
 * Where a photo sits behind home: [zoom] times the size that just covers the screen, with the point ([cx], [cy]) of the
 * photo (0 to 1) in the middle. It always covers the whole screen. Pure numbers, so it is tested.
 */
class PhotoPlace(val photoW: Int, val photoH: Int) {
    var zoom = 1f
        private set
    var cx = 0.5f
        private set
    var cy = 0.5f
        private set

    fun scale(w: Int, h: Int) = maxOf(w / photoW.toFloat(), h / photoH.toFloat()) * zoom

    fun put(zoom: Float, cx: Float, cy: Float, w: Int, h: Int) {
        this.zoom = zoom.coerceIn(1f, MAX_ZOOM)
        val s = scale(w, h)
        // half the screen, in photo widths and heights: the middle cannot come closer to an edge than that
        val hx = (w / 2f / (photoW * s)).coerceAtMost(0.5f)
        val hy = (h / 2f / (photoH * s)).coerceAtMost(0.5f)
        this.cx = cx.coerceIn(hx, 1f - hx)
        this.cy = cy.coerceIn(hy, 1f - hy)
    }

    /** The photo follows the finger. */
    fun drag(dx: Float, dy: Float, w: Int, h: Int) {
        val s = scale(w, h)
        put(zoom, cx - dx / (photoW * s), cy - dy / (photoH * s), w, h)
    }

    /** Bigger or smaller by [by], with the photo staying put under ([x], [y]). */
    fun pinch(by: Float, x: Float, y: Float, w: Int, h: Int) {
        val s0 = scale(w, h)
        val px = cx + (x - w / 2f) / (photoW * s0)
        val py = cy + (y - h / 2f) / (photoH * s0)
        val z = (zoom * by).coerceIn(1f, MAX_ZOOM)
        val s1 = s0 / zoom * z
        put(z, px - (x - w / 2f) / (photoW * s1), py - (y - h / 2f) / (photoH * s1), w, h)
    }

    fun matrix(w: Int, h: Int, out: Matrix = Matrix()): Matrix {
        val s = scale(w, h)
        out.setScale(s, s)
        out.postTranslate(w / 2f - cx * photoW * s, h / 2f - cy * photoH * s)
        return out
    }

    companion object { const val MAX_ZOOM = 5f }
}

/** The photo as home's background, wherever [place] has it. */
class PhotoDrawable(private val photo: Bitmap, private val place: PhotoPlace) : Drawable() {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val m = Matrix()
    override fun draw(canvas: Canvas) {
        canvas.drawColor(Color.BLACK) // behind a see-through picture
        canvas.save()
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        canvas.drawBitmap(photo, place.matrix(bounds.width(), bounds.height(), m), paint)
        canvas.restore()
    }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(filter: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.OPAQUE

    companion object {
        /** Exactly what is on screen, [w] x [h]. */
        @JvmStatic
        fun cut(photo: Bitmap, place: PhotoPlace, w: Int, h: Int): Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b ->
            PhotoDrawable(photo, place).apply { setBounds(0, 0, w, h) }.draw(Canvas(b))
        }
    }
}

/**
 * Lies over the whole home screen while a photo is tried, so home stands still and only the photo moves: one finger
 * drags it, two make it bigger or smaller, a double tap puts it back. [moved] = redraw, [settled] = the fingers are off.
 */
@SuppressLint("ViewConstructor")
class PhotoTouch(context: Context, private val moved: Runnable, private val settled: Runnable) : View(context) {
    var place: PhotoPlace? = null
    private val pinch = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean {
            place?.pinch(d.scaleFactor, d.focusX, d.focusY, width, height)
            moved.run()
            return true
        }
    }).apply { isQuickScaleEnabled = false } // a double tap is "put it back" here
    private val drag = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
            place?.drag(-dx, -dy, width, height)
            moved.run()
            return true
        }
        override fun onDoubleTap(e: MotionEvent): Boolean {
            place?.put(1f, 0.5f, 0.5f, width, height)
            moved.run()
            settled.run()
            return true
        }
    }).apply { setIsLongpressEnabled(false) }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        pinch.onTouchEvent(e)
        drag.onTouchEvent(e)
        if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) settled.run()
        return true // nothing under it is ever touched
    }
}
