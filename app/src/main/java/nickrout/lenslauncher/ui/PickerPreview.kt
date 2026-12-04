package nickrout.lenslauncher.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.TextView
import androidx.core.content.ContextCompat
import nickrout.lenslauncher.R

/**
 * Settings pickers with a small picture of every choice (docs/mockups/picker-previews.png), so a look can be judged
 * before going home. Each row: the picture (when the picker has one), a bold name and a quieter explanation, a radio.
 * Item texts are "Name: explanation"; the part before the first colon becomes the bold name.
 */
object PickerPreview {

    enum class Kind { NONE, JOYSTICK, ZONE, PAD, CROSSHAIR, HOME, LAST_ROW }

    @JvmStatic
    fun kindFor(arrayRes: Int): Kind = when (arrayRes) {
        R.array.joystick_styles -> Kind.JOYSTICK
        R.array.joystick_split_styles -> Kind.ZONE
        R.array.pad_styles -> Kind.PAD
        R.array.crosshair_styles -> Kind.CROSSHAIR
        R.array.home_styles -> Kind.HOME
        R.array.last_rows -> Kind.LAST_ROW
        else -> Kind.NONE
    }

    /** The adapter for AlertDialog.Builder.setSingleChoiceItems(adapter, checked, listener). */
    @JvmStatic
    fun adapter(context: Context, items: Array<String>, checked: Int, kind: Kind): BaseAdapter = object : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
            row(context, items[position], position == checked, kind, position)
    }

    private fun row(context: Context, item: String, on: Boolean, kind: Kind, index: Int): View {
        val d = context.resources.displayMetrics.density
        val colon = item.indexOf(':')
        val name = if (colon > 0) item.substring(0, colon) else item
        val detail = if (colon > 0) item.substring(colon + 1).trim().replaceFirstChar { it.uppercase() } else ""
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((20 * d).toInt(), (8 * d).toInt(), (16 * d).toInt(), (8 * d).toInt())
            minimumHeight = (56 * d).toInt()
            if (kind != Kind.NONE) {
                addView(Picture(context, kind, index), LinearLayout.LayoutParams((84 * d).toInt(), (52 * d).toInt()).apply {
                    marginEnd = (14 * d).toInt()
                })
            }
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(context).apply {
                    text = name
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    setTextColor(ContextCompat.getColor(context, R.color.toolbarInk))
                })
                if (detail.isNotEmpty()) addView(TextView(context).apply {
                    text = detail
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                    setTextColor(ContextCompat.getColor(context, R.color.panelMute))
                })
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(RadioButton(context).apply {
                isChecked = on
                isClickable = false
                isFocusable = false
                buttonTintList = android.content.res.ColorStateList.valueOf(
                    if (on) ContextCompat.getColor(context, R.color.brandAccent) else ContextCompat.getColor(context, R.color.panelMute))
            })
        }
    }

    /** One choice drawn small, light ink on the black of the home screen. */
    private class Picture(context: Context, val kind: Kind, val index: Int) : View(context) {
        private val d = resources.displayMetrics.density
        private val ink = Color.rgb(245, 245, 247)
        private val accent = ContextCompat.getColor(context, R.color.brandAccent)
        private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 1.3f * d; strokeCap = Paint.Cap.BUTT; color = Color.argb(150, 245, 245, 247)
        }
        private val faint = Paint(line).apply { color = Color.argb(70, 245, 245, 247) }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink }
        private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(140, 245, 245, 247) }
        private val r = RectF()

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            r.set(0f, 0f, w, h)
            canvas.drawRoundRect(r, 12f * d, 12f * d, bg)
            val cx = w / 2f
            val cy = h / 2f
            when (kind) {
                Kind.JOYSTICK -> joystick(canvas, cx, cy)
                Kind.ZONE -> zone(canvas, w, h)
                Kind.PAD -> pad(canvas, w, cy)
                Kind.CROSSHAIR -> crosshair(canvas, cx, cy)
                Kind.HOME -> home(canvas, w, h)
                Kind.LAST_ROW -> lastRow(canvas, w, h)
                Kind.NONE -> Unit
            }
        }

        private fun joystick(c: Canvas, cx: Float, cy: Float) {
            when (JoystickView.styleFromIndex(index)) {
                JoystickView.Style.HAIRLINE -> {
                    val l = 14f * d; val g = 4f * d
                    c.drawLine(cx - l, cy, cx - g, cy, faint); c.drawLine(cx + g, cy, cx + l, cy, faint)
                    c.drawLine(cx, cy - l, cx, cy - g, faint); c.drawLine(cx, cy + g, cx, cy + l, faint)
                    c.drawCircle(cx, cy, 2.6f * d, fill)
                }
                JoystickView.Style.CLASSIC -> {
                    c.drawCircle(cx, cy, 17f * d, Paint(fill).apply { alpha = 16 }); c.drawCircle(cx, cy, 17f * d, faint)
                    c.drawCircle(cx, cy, 8f * d, fill)
                }
                JoystickView.Style.THIN_RING -> { c.drawCircle(cx, cy, 15f * d, line); c.drawCircle(cx, cy, 3f * d, fill) }
                JoystickView.Style.DOT -> c.drawCircle(cx, cy, 3.5f * d, fill)
                else -> c.drawCircle(cx, cy, 7f * d, Paint(faint).apply {
                    pathEffect = DashPathEffect(floatArrayOf(2f * d, 3f * d), 0f) })
            }
        }

        // split bar, joystick third: empty, resting dot, or the dot that follows the magnifier
        private fun zone(c: Canvas, w: Float, h: Float) {
            val x = w * 0.38f
            c.drawLine(x, h * 0.2f, x, h * 0.8f, faint)
            c.drawLine(8f * d, h / 2f, x - 6f * d, h / 2f, faint)
            val zx = (x + w) / 2f
            when (index) {
                1 -> c.drawCircle(zx, h / 2f, 3f * d, dot)
                2 -> { c.drawCircle(zx, h / 2f, 3.5f * d, fill); c.drawCircle(zx, h / 2f, 8f * d, faint) }
            }
        }

        private fun pad(c: Canvas, w: Float, cy: Float) {
            val l = 12f * d; val rgt = w - 12f * d
            when (index) {
                0 -> c.drawLine(l, cy, rgt, cy, line)
                1 -> { r.set(l, cy - 12f * d, rgt, cy + 12f * d); c.drawRoundRect(r, 9f * d, 9f * d, faint); arrows(c, w / 2f, cy, 6f * d) }
                2 -> arrows(c, w / 2f, cy, 10f * d)
                else -> { r.set(l, cy - 12f * d, rgt, cy + 12f * d)
                    c.drawRoundRect(r, 9f * d, 9f * d, Paint(faint).apply { pathEffect = DashPathEffect(floatArrayOf(3f * d, 4f * d), 0f) }) }
            }
        }

        private fun arrows(c: Canvas, cx: Float, cy: Float, s: Float) {
            val a = 3f * d
            c.drawLine(cx - s, cy, cx - s + a, cy - a, line); c.drawLine(cx - s, cy, cx - s + a, cy + a, line)
            c.drawLine(cx + s, cy, cx + s - a, cy - a, line); c.drawLine(cx + s, cy, cx + s - a, cy + a, line)
            c.drawLine(cx, cy - s, cx - a, cy - s + a, line); c.drawLine(cx, cy - s, cx + a, cy - s + a, line)
            c.drawLine(cx, cy + s, cx - a, cy + s - a, line); c.drawLine(cx, cy + s, cx + a, cy + s - a, line)
        }

        private fun crosshair(c: Canvas, cx: Float, cy: Float) {
            if (index == 3) return
            val p = Paint(line).apply { strokeWidth = 1.6f * d; color = Color.argb(180, 245, 245, 247) }
            val l = 12f * d
            if (index == 2) { c.drawLine(cx - l, cy, cx + l, cy, p); c.drawLine(cx, cy - l, cx, cy + l, p); return }
            val g = 4.5f * d
            c.drawLine(cx - l, cy, cx - g, cy, p); c.drawLine(cx + g, cy, cx + l, cy, p)
            c.drawLine(cx, cy - l, cx, cy - g, p); c.drawLine(cx, cy + g, cx, cy + l, p)
            if (index == 1) c.drawCircle(cx, cy, 2f * d, Paint(fill).apply { alpha = 180 })
        }

        private fun dotGrid(c: Canvas, left: Float, top: Float, right: Float, rows: Int, cols: Int = 8, count: Int = rows * cols, align: Int = 0) {
            val step = (right - left) / cols
            val rad = 1.5f * d
            for (i in 0 until count) {
                val row = i / cols
                val col = i % cols
                val inLast = count - (rows - 1) * cols
                val shift = if (row == rows - 1 && inLast < cols) (cols - inLast) * step * (align / 2f) else 0f
                c.drawCircle(left + step / 2f + col * step + shift, top + row * 6f * d, rad, dot)
            }
        }

        private fun home(c: Canvas, w: Float, h: Float) {
            val t = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ink; textSize = 8.5f * d; typeface = Typeface.create("sans-serif-thin", Typeface.NORMAL)
            }
            when (index) {
                0 -> { t.textAlign = Paint.Align.CENTER; c.drawText("2:35", w / 2f, 13f * d, t); dotGrid(c, 8f * d, 21f * d, w - 8f * d, 4) }
                1 -> {
                    t.textAlign = Paint.Align.CENTER; c.drawText("2:35", w / 2f, 12f * d, t)
                    r.set(7f * d, 16f * d, w - 7f * d, h - 6f * d)
                    c.drawRoundRect(r, 7f * d, 7f * d, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(26, 26, 29) })
                    c.drawRoundRect(r, 7f * d, 7f * d, faint)
                    dotGrid(c, 10f * d, 22f * d, w - 10f * d, 4)
                }
                2 -> {
                    t.textSize = 10f * d; c.drawText("2:35", 8f * d, 14f * d, t)
                    c.drawLine(8f * d, 18f * d, w - 8f * d, 18f * d, faint)
                    dotGrid(c, 8f * d, 24f * d, w - 8f * d, 4)
                }
                else -> {
                    t.textAlign = Paint.Align.CENTER; c.drawText("2:35", w / 2f, 12f * d, t)
                    dotGrid(c, 8f * d, 18f * d, w - 8f * d, 3)
                    val a = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
                    for (k in 0 until 4) c.drawCircle(w / 2f + (k - 1.5f) * 8f * d, h - 8f * d, 3f * d, a)
                }
            }
        }

        private fun lastRow(c: Canvas, w: Float, h: Float) {
            // six columns, the last row holds two: left, centre or right
            val cols = 6
            val step = (w - 20f * d) / cols
            val rad = 2.4f * d
            for (i in 0 until 14) {
                val row = i / cols
                val col = i % cols
                val shift = if (row == 2) (cols - 2) * step * (index / 2f) else 0f
                c.drawCircle(10f * d + step / 2f + col * step + shift, 12f * d + row * 13f * d, rad, if (row == 2) fill else dot)
            }
        }
    }
}
