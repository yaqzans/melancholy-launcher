package nickrout.lenslauncher.ui

import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import nickrout.lenslauncher.R

/** A plain page in the panels' look: a big title, headings, cards of rows. Used by Your routine and Permissions. */
class PanelPage(private val activity: AppCompatActivity, title: Int) {
    private val d = activity.resources.displayMetrics.density
    private fun dp(v: Int) = (v * d).toInt()
    private fun colour(id: Int) = ContextCompat.getColor(activity, id)
    private val column = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(28), 0, dp(32)) }
    private val title = activity.getString(title)

    init {
        activity.setContentView(ScrollView(activity).apply {
            setBackgroundColor(colour(R.color.settingsBg))
            fitsSystemWindows = true
            isFillViewport = true
            addView(column, ViewGroup.LayoutParams(-1, -2))
        })
        clear()
    }

    fun clear() {
        column.removeAllViews()
        column.addView(text(title, 30f, R.color.panelInk).apply {
            typeface = android.graphics.Typeface.create("sans-serif-light", 0)
            androidx.core.view.ViewCompat.setAccessibilityHeading(this, true)
        }, side(24, 0, 24, 6))
    }

    fun note(words: CharSequence, top: Int = 0) { column.addView(text(words, 14f, R.color.panelMute).apply { setLineSpacing(0f, 1.15f) }, side(24, top, 24, 8)) }

    /** A line in the accent colour that appears when there is something to say. */
    fun live(): TextView = text("", 14.5f, R.color.brandAccent).apply { setLineSpacing(0f, 1.15f); visibility = View.GONE }.also { column.addView(it, side(24, 4, 24, 6)) }

    fun heading(id: Int) {
        column.addView(text(activity.getString(id), 11f, R.color.panelMute).apply {
            typeface = android.graphics.Typeface.create("sans-serif-medium", 0)
            isAllCaps = true
            letterSpacing = 0.08f
            androidx.core.view.ViewCompat.setAccessibilityHeading(this, true)
        }, side(32, 22, 24, 8))
    }

    fun card(): LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundResource(R.drawable.settings_card_bg)
        clipToOutline = true
    }.also { column.addView(it, side(16, 0, 16, 0)) }

    /** A row in a [card]: picture, words, and [state] at the end (accent when [good]). Returns the row. */
    fun row(card: LinearLayout, name: CharSequence, line: CharSequence, icon: Drawable? = null, state: CharSequence? = null, good: Boolean = false, click: (() -> Unit)? = null): View {
        if (card.childCount > 0) card.addView(View(activity).apply { setBackgroundColor(colour(R.color.colorDivider)) },
            LinearLayout.LayoutParams(-1, maxOf(1, dp(1))).apply { marginStart = dp(16) })
        val row = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), dp(14), dp(16), dp(14)) }
        if (icon != null) row.addView(ImageView(activity).apply { setImageDrawable(icon) }, LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(14) })
        row.addView(LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            addView(text(name, 15f, R.color.panelInk))
            if (line.isNotEmpty()) addView(text(line, 13f, R.color.panelMute).apply { setLineSpacing(0f, 1.1f) })
        }, LinearLayout.LayoutParams(0, -2, 1f))
        if (state != null) row.addView(text(state, 13f, if (good) R.color.brandAccent else R.color.panelMute).apply {
            typeface = android.graphics.Typeface.create("sans-serif-medium", 0)
        }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(12) })
        if (click != null) {
            val out = android.util.TypedValue()
            activity.theme.resolveAttribute(android.R.attr.selectableItemBackground, out, true)
            row.setBackgroundResource(out.resourceId)
            row.setOnClickListener { click() }
            row.isFocusable = true
        }
        card.addView(row, LinearLayout.LayoutParams(-1, -2))
        return row
    }

    /** Two buttons side by side; the first one filled. A null click greys it out. */
    fun buttons(vararg b: Pair<Int, (() -> Unit)?>) {
        val row = LinearLayout(activity)
        for ((i, x) in b.withIndex()) {
            val on = x.second != null
            row.addView(text(activity.getString(x.first), 14f, R.color.panelInk).apply {
                gravity = Gravity.CENTER
                typeface = android.graphics.Typeface.create("sans-serif-medium", 0)
                background = GradientDrawable().apply {
                    cornerRadius = 24 * d
                    if (i == 0) setColor(colour(R.color.brandAccent)) else setStroke(maxOf(1, dp(1)), colour(R.color.panelMute))
                }
                if (i == 0) setTextColor(0xFFFFFFFF.toInt())
                alpha = if (on) 1f else 0.35f
                isEnabled = on
                x.second?.let { c -> setOnClickListener { c() } }
            }, LinearLayout.LayoutParams(0, dp(48), 1f).apply { if (i > 0) marginStart = dp(10) })
        }
        column.addView(row, side(16, 12, 16, 4))
    }

    private fun text(words: CharSequence, size: Float, ink: Int) = TextView(activity).apply { text = words; textSize = size; setTextColor(colour(ink)) }
    private fun side(l: Int, t: Int, r: Int, b: Int) = LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(l), dp(t), dp(r), dp(b)) }
}
