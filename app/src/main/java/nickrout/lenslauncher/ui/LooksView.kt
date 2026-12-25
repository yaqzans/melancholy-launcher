package nickrout.lenslauncher.ui

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import nickrout.lenslauncher.R
import nickrout.lenslauncher.util.Look
import nickrout.lenslauncher.util.Settings

/** The ready-made looks side by side, each one a picture of your own home. Tap one to pick it. */
class LooksView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : LinearLayout(context, attrs) {

    /** One to pick from: a ready-made look, or your own mix ([look] null). */
    class Choice(val look: Look?, val values: Map<String, Any>, val name: Int, val line: Int)

    private val d = resources.displayMetrics.density
    private val row = LinearLayout(context)
    private val line = TextView(context).apply {
        textSize = 14f; gravity = Gravity.CENTER_HORIZONTAL; minLines = 2
        setTextColor(ContextCompat.getColor(context, R.color.panelMute)); setLineSpacing(0f, 1.15f)
    }
    private val cells = ArrayList<Cell>()
    private var tries = 0
    private val draw = Runnable { drawNext() }

    lateinit var choices: List<Choice>
        private set
    /** -1 while home wears a ready-made look with a small change of yours: none of these is it. */
    var picked = -1
        private set
    /** After a tap, not for the one picked at the start. */
    var onPick: ((Choice) -> Unit)? = null
    /** The tallest a picture may be. */
    var tallest = (300 * d).toInt()

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        addView(row, LayoutParams(-1, -2))
        addView(line, LayoutParams(-1, -2).apply { topMargin = (10 * d).toInt(); marginStart = (12 * d).toInt(); marginEnd = (12 * d).toInt() })
        fill()
    }

    private fun fill() {
        val s = Settings(context)
        val yours = Look.yours(context)
        choices = listOfNotNull(yours?.let { Choice(null, it, R.string.look_yours, R.string.look_yours_line) }) + Look.values().map {
            when (it) {
                Look.QUIET -> Choice(it, it.values, R.string.look_quiet, R.string.look_quiet_line)
                Look.EVERYDAY -> Choice(it, it.values, R.string.look_everyday, R.string.look_everyday_line)
                // letters need apps in order by name, so do not promise them in free mode or in another order
                Look.EVERYTHING -> Choice(it, it.values, R.string.look_everything, if (nickrout.lenslauncher.util.SettingsRules.applies(
                        nickrout.lenslauncher.util.SettingsRules.Row.LETTERS, s.rulesState(false, false))) R.string.look_everything_line else R.string.look_everything_line_plain)
            }
        }
        val now = Look.now(s)
        picked = choices.indexOfFirst { it.values == now }
        row.removeAllViews()
        cells.clear()
        choices.forEachIndexed { i, c ->
            val cell = Cell(context)
            cells += cell
            row.addView(LinearLayout(context).apply {
                orientation = VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                isFocusable = true
                addView(cell, LayoutParams(-1, (150 * d).toInt()))
                addView(TextView(context).apply {
                    setText(c.name); textSize = 14f; gravity = Gravity.CENTER; maxLines = 1
                    setTextColor(ContextCompat.getColor(context, R.color.panelInk))
                    typeface = android.graphics.Typeface.create("sans-serif-medium", 0)
                }, LayoutParams(-1, -2).apply { topMargin = (8 * d).toInt() })
                contentDescription = context.getString(c.name) + ". " + context.getString(c.line)
                setOnClickListener { if (picked != i) { picked = i; mark(); onPick?.invoke(c) } }
            }, LayoutParams(0, -2, 1f).apply { marginStart = (4 * d).toInt(); marginEnd = (4 * d).toInt() })
        }
        mark()
    }

    private fun mark() {
        for ((i, c) in cells.withIndex()) {
            c.on = i == picked
            c.invalidate()
            (c.parent as View).isSelected = i == picked
        }
        line.setText(if (picked < 0) R.string.look_changed_line else choices[picked].line)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w != oldw) { cells.forEach { it.picture = null }; tries = 0; removeCallbacks(draw); post(draw) }
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(draw)
        super.onDetachedFromWindow()
    }

    // one picture at a time, so opening this never stutters. On a first start home may still be loading its apps: wait
    private fun drawNext() {
        val i = cells.indexOfFirst { it.picture == null }
        if (i < 0) return
        val cell = cells[i]
        val across = cell.width - (8 * d).toInt()
        val shape = HomeActivity.pictureWidth(1000) // how wide home is when it is 1000 tall
        if (across <= 0 || shape <= 0) {
            if (tries++ < 40) postDelayed(draw, 250)
            return
        }
        val high = minOf(across * 1000 / shape, tallest)
        val c = choices[i]
        // rings and gold only show on apps you use or keep as favourites: put an example of each in the picture
        val marks = c.values[Settings.KEY_USAGE_RINGS] == true
        cell.picture = HomeActivity.picture(c.values, if (marks) HomePicture.Spot.MARKS else HomePicture.Spot.WHOLE, high * shape / 1000, 1, high, null)?.phone
        if (cell.picture == null) { if (tries++ < 40) postDelayed(draw, 250); return }
        val tall = high + (8 * d).toInt()
        for (x in cells) if (x.layoutParams.height != tall) { x.layoutParams.height = tall; x.requestLayout() }
        cell.invalidate()
        post(draw)
    }

    private class Cell(context: Context) : View(context) {
        var picture: Bitmap? = null
        var on = false
        private val d = resources.displayMetrics.density
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val r = RectF()

        override fun onDraw(canvas: Canvas) {
            val p = picture
            val pw = p?.width?.toFloat() ?: (width - 8 * d)
            val ph = p?.height?.toFloat() ?: (height - 8 * d)
            val x = (width - pw) / 2f
            val y = (height - ph) / 2f
            r.set(x, y, x + pw, y + ph)
            if (p != null) {
                paint.shader = BitmapShader(p, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                    setLocalMatrix(android.graphics.Matrix().apply { setTranslate(x, y) })
                }
                canvas.drawRoundRect(r, 12 * d, 12 * d, paint)
            }
            edge.strokeWidth = (if (on) 2.5f else 1f) * d
            edge.color = if (on) ContextCompat.getColor(context, R.color.brandAccent)
                else (ContextCompat.getColor(context, R.color.panelMute) and 0xFFFFFF) or 0x66000000
            if (on) r.inset(-2.5f * d, -2.5f * d)
            canvas.drawRoundRect(r, (if (on) 14 else 12) * d, (if (on) 14 else 12) * d, edge)
        }
    }

    companion object {
        /** Settings › Home › Ready-made looks. [done] runs after one is used. */
        @JvmStatic
        fun choose(activity: Activity, done: Runnable): AlertDialog {
            val d = activity.resources.displayMetrics.density
            val looks = LooksView(activity)
            looks.tallest = (activity.resources.configuration.screenHeightDp * 0.45f * d).toInt()
            looks.setPadding((14 * d).toInt(), (16 * d).toInt(), (14 * d).toInt(), 0)
            return AlertDialog.Builder(activity)
                .setTitle(R.string.looks_title)
                .setView(android.widget.ScrollView(activity).apply { addView(looks) })
                .setPositiveButton(R.string.preview_use) { _, _ -> looks.choices.getOrNull(looks.picked)?.let { Look.use(activity, it.values); done.run() } }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }

        /** The name of the look home has now, for the row in Settings. */
        @JvmStatic
        fun nameOf(c: Context): String {
            fun name(l: Look?) = c.getString(when (l) {
                Look.QUIET -> R.string.look_quiet
                Look.EVERYDAY -> R.string.look_everyday
                Look.EVERYTHING -> R.string.look_everything
                null -> R.string.look_yours
            })
            return Look.changedFrom(c)?.let { c.getString(R.string.look_changed, name(it)) } ?: name(Look.current(Settings(c)))
        }
    }
}
