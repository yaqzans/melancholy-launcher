package nickrout.lenslauncher.ui

import android.app.Activity
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import nickrout.lenslauncher.R
import nickrout.lenslauncher.util.FreeLayout

/** Free mode dialogs: a new group's name and colour, and editing a group (name, colour, shape, delete). */
object FreeUi {

    private fun dp(a: Activity, v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, a.resources.displayMetrics).toInt()

    /** A name field and the colour dots; [onSave] gets the name (never empty) and the colour. */
    fun askNameColour(a: Activity, title: String, name: String, colour: Int, onDelete: (() -> Unit)? = null,
                      onSave: (String, Int) -> Unit) {
        val box = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(a, 22f), dp(a, 6f), dp(a, 22f), 0) }
        val field = EditText(a).apply { setSingleLine(true); setText(name); setSelectAllOnFocus(true) }
        box.addView(field)
        var chosen = colour
        box.addView(colourDots(a, field.currentTextColor, { chosen }) { chosen = it })
        AlertDialog.Builder(a)
                .setTitle(title)
                .setView(box)
                .setPositiveButton(R.string.free_save) { _, _ -> onSave(field.text.toString().trim().ifEmpty { name }, chosen) }
                .setNegativeButton(android.R.string.cancel, null)
                .apply { if (onDelete != null) setNeutralButton(R.string.free_ungroup) { _, _ -> onDelete() } }
                .show()
    }

    /** Everything about one group: name, colour, shape on home, and delete (its apps stay). */
    fun editGroup(a: Activity, g: FreeLayout.Group, onDelete: () -> Unit, onSaved: () -> Unit) {
        val box = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(a, 22f), dp(a, 6f), dp(a, 22f), 0) }
        val field = EditText(a).apply { setSingleLine(true); setText(g.name); setSelectAllOnFocus(true) }
        box.addView(field)
        val ink = field.currentTextColor
        var colour = g.colour
        box.addView(label(a, R.string.free_colour_label))
        box.addView(colourDots(a, ink, { colour }) { colour = it })
        box.addView(label(a, R.string.free_shape_label))
        val shapes = intArrayOf(FreeLayout.AUTO, FreeLayout.ROW, 2, 3, 4)
        val names = a.resources.getStringArray(R.array.free_shapes)
        var shape = g.shape
        val chips = GridLayout(a).apply { columnCount = 3 }
        val views = ArrayList<TextView>()
        fun paint() = views.forEachIndexed { i, v ->
            val on = shapes[i] == shape
            v.background = GradientDrawable().apply {
                cornerRadius = dp(a, 16f).toFloat()
                if (on) setColor(ink) else setStroke(dp(a, 1f), (ink and 0x00FFFFFF) or 0x66000000)
            }
            v.setTextColor(if (on) (ink.inv() and 0x00FFFFFF) or 0xFF000000.toInt() else ink)
        }
        shapes.forEachIndexed { i, sh ->
            val v = TextView(a).apply {
                text = names[i]; textSize = 13f; gravity = Gravity.CENTER
                setPadding(dp(a, 12f), dp(a, 7f), dp(a, 12f), dp(a, 7f))
                setOnClickListener { shape = sh; paint() }
            }
            views.add(v)
            chips.addView(v, GridLayout.LayoutParams().apply { setMargins(0, dp(a, 6f), dp(a, 8f), 0) })
        }
        paint()
        box.addView(chips)
        box.addView(TextView(a).apply {
            text = a.getString(R.string.free_shape_hint); textSize = 12f
            setTextColor((ink and 0x00FFFFFF) or 0x99000000.toInt())
            setPadding(0, dp(a, 8f), 0, 0)
        })
        AlertDialog.Builder(a)
                .setTitle(R.string.free_edit_group)
                .setView(box)
                .setPositiveButton(R.string.free_save) { _, _ ->
                    g.name = field.text.toString().trim().ifEmpty { g.name }
                    g.colour = colour
                    g.shape = shape
                    onSaved()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .setNeutralButton(R.string.free_ungroup) { _, _ -> onDelete() }
                .show()
    }

    private fun label(a: Activity, res: Int) = TextView(a).apply {
        text = a.getString(res); textSize = 12f; letterSpacing = 0.06f
        setPadding(0, dp(a, 16f), 0, 0)
    }

    private fun colourDots(a: Activity, ink: Int, current: () -> Int, pick: (Int) -> Unit): View {
        val grid = GridLayout(a).apply { columnCount = 5; setPadding(0, dp(a, 8f), 0, dp(a, 2f)) }
        val views = ArrayList<View>()
        fun paint() = FreeLayout.COLOURS.forEachIndexed { i, c ->
            views[i].background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(c)
                if (c == current()) setStroke(dp(a, 3f), (ink and 0x00FFFFFF) or 0xFF000000.toInt())
            }
        }
        FreeLayout.COLOURS.forEach { c ->
            val v = View(a)
            v.setOnClickListener { pick(c); paint() }
            views.add(v)
            grid.addView(v, GridLayout.LayoutParams().apply {
                width = dp(a, 32f); height = dp(a, 32f); setMargins(0, dp(a, 6f), dp(a, 14f), dp(a, 6f))
            })
        }
        paint()
        return grid
    }
}
