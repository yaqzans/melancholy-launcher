package nickrout.lenslauncher.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import nickrout.lenslauncher.util.Settings

/**
 * Settings > Bottom bar: a small picture of the bottom of the home screen, drawn from the current settings, so every
 * switch shows what it does before you go home (Norman: feedback, gulf of evaluation). Call [refresh] after a change.
 */
class BottomBarPreview @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private val d = resources.displayMetrics.density
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(0, 0, 0) }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 1.2f * d; strokeCap = Paint.Cap.ROUND; color = Color.argb(150, 245, 245, 247)
    }
    private val faint = Paint(line).apply { color = Color.argb(70, 245, 245, 247) }
    private val dashed = Paint(line).apply {
        color = Color.argb(70, 245, 245, 247); pathEffect = DashPathEffect(floatArrayOf(3f * d, 4f * d), 0f)
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(245, 245, 247) }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(110, 245, 245, 247); textSize = 10f * d; textAlign = Paint.Align.CENTER
    }
    private val greyDot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(150, 245, 245, 247) }
    private val rect = RectF()

    private var split = false
    private var joystickOn = true
    private var joystickStyle = 0
    private var dot = false
    private var restDot = false
    private var padOn = true
    private var padStyle = 0
    private var middleLine = true
    private var leftHanded = false

    fun refresh() {
        val s = Settings(context)
        split = s.getInt(Settings.KEY_BOTTOM_LAYOUT, Settings.DEFAULT_BOTTOM_LAYOUT) == 1
        joystickOn = s.getBoolean(Settings.KEY_JOYSTICK)
        joystickStyle = s.getInt(Settings.KEY_JOYSTICK_STYLE, Settings.DEFAULT_JOYSTICK_STYLE)
        dot = s.getBoolean(Settings.KEY_MAGNIFIER_DOT)
        restDot = s.getBoolean(Settings.KEY_ZONE_DOT)
        padOn = s.getBoolean(Settings.KEY_GESTURE_PAD)
        padStyle = s.getInt(Settings.KEY_PAD_STYLE, Settings.DEFAULT_PAD_STYLE)
        middleLine = s.getBoolean(Settings.KEY_SPLIT_LINE)
        leftHanded = s.getBoolean(Settings.KEY_LEFT_HANDED)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, 18f * d, 18f * d, bg)
        // the real home spacing (dimen.xml, GesturePadView), shrunk by how much narrower this picture is than the
        // screen, so the gaps look the same as on the phone: the line stops well short of the middle line
        val k = w / resources.displayMetrics.widthPixels
        val edge = resources.getDimension(nickrout.lenslauncher.R.dimen.home_joystick_margin) * k
        val cy = h * 0.45f
        val joySize = resources.getDimension(nickrout.lenslauncher.R.dimen.home_joystick_size) * k
        val lineInset = 16f * d * k
        // where each part sits, mirrored for left-handed
        val joyLeft: Float
        val joyRight: Float
        val padLeft: Float
        val padRight: Float
        if (split) {
            val third = (w - 2 * edge) / 3f
            if (leftHanded) {
                joyLeft = edge; joyRight = edge + third; padLeft = edge + third; padRight = w - edge
            } else {
                padLeft = edge; padRight = w - edge - third; joyLeft = w - edge - third; joyRight = w - edge
            }
        } else {
            val gap = resources.getDimension(nickrout.lenslauncher.R.dimen.home_pad_gap) * k
            if (leftHanded) {
                joyLeft = edge; joyRight = edge + joySize
                padLeft = if (joystickOn) joyRight + gap else edge; padRight = w - edge
            } else {
                joyRight = w - edge; joyLeft = joyRight - joySize
                padLeft = edge; padRight = if (joystickOn) joyLeft - gap else w - edge
            }
        }
        if (padOn) drawPad(canvas, padLeft + lineInset, padRight - lineInset, cy)
        if (split) {
            if (middleLine) {
                val x = if (leftHanded) joyRight else joyLeft
                canvas.drawLine(x, cy - 14f * d, x, cy + 14f * d, line)
            }
            if (joystickOn && restDot) canvas.drawCircle((joyLeft + joyRight) / 2f, cy, 3f * d, greyDot)
            else if (joystickOn && dot) canvas.drawCircle((joyLeft + joyRight) / 2f, cy, 3.5f * d, fill)
        } else if (joystickOn) {
            drawJoystick(canvas, (joyLeft + joyRight) / 2f, cy)
        }
        canvas.drawText(caption(), w / 2f, h - 8f * d, text)
    }

    private fun caption(): String {
        val parts = ArrayList<String>()
        parts.add(if (padOn) "pad" else "no pad")
        parts.add(if (joystickOn) "joystick" else "no joystick")
        if (split) parts.add(if (middleLine) "line" else "no line")
        return parts.joinToString("  ·  ")
    }

    private fun drawPad(canvas: Canvas, left: Float, right: Float, cy: Float) {
        when (padStyle) {
            0 -> canvas.drawLine(left, cy, right, cy, line) // hairline
            1 -> { // boxed
                rect.set(left, cy - 14f * d, right, cy + 14f * d)
                canvas.drawRoundRect(rect, 10f * d, 10f * d, faint)
                arrows(canvas, (left + right) / 2f, cy, 7f * d)
            }
            2 -> arrows(canvas, (left + right) / 2f, cy, 10f * d) // arrows
            else -> { // invisible: outline only here, so the space still reads as "the pad"
                rect.set(left, cy - 14f * d, right, cy + 14f * d)
                canvas.drawRoundRect(rect, 10f * d, 10f * d, dashed)
            }
        }
    }

    private fun arrows(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        val a = 3f * d
        canvas.drawLine(cx - r, cy, cx - r + a, cy - a, line); canvas.drawLine(cx - r, cy, cx - r + a, cy + a, line)
        canvas.drawLine(cx + r, cy, cx + r - a, cy - a, line); canvas.drawLine(cx + r, cy, cx + r - a, cy + a, line)
        canvas.drawLine(cx, cy - r, cx - a, cy - r + a, line); canvas.drawLine(cx, cy - r, cx + a, cy - r + a, line)
        canvas.drawLine(cx, cy + r, cx - a, cy + r - a, line); canvas.drawLine(cx, cy + r, cx + a, cy + r - a, line)
    }

    private fun drawJoystick(canvas: Canvas, cx: Float, cy: Float) {
        when (JoystickView.styleFromIndex(joystickStyle)) {
            JoystickView.Style.HAIRLINE -> {
                val len = 13f * d; val gap = 4f * d
                canvas.drawLine(cx - len, cy, cx - gap, cy, faint); canvas.drawLine(cx + gap, cy, cx + len, cy, faint)
                canvas.drawLine(cx, cy - len, cx, cy - gap, faint); canvas.drawLine(cx, cy + gap, cx, cy + len, faint)
                canvas.drawCircle(cx, cy, 2.5f * d, fill)
            }
            JoystickView.Style.CLASSIC -> {
                canvas.drawCircle(cx, cy, 19f * d, faint); canvas.drawCircle(cx, cy, 9f * d, fill)
            }
            JoystickView.Style.THIN_RING -> {
                canvas.drawCircle(cx, cy, 15f * d, line); canvas.drawCircle(cx, cy, 3f * d, fill)
            }
            JoystickView.Style.DOT -> canvas.drawCircle(cx, cy, 3.5f * d, fill)
            else -> canvas.drawCircle(cx, cy, 7f * d, dashed) // travelling dot's home
        }
    }
}
