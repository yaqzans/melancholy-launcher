package nickrout.lenslauncher.ui

import android.graphics.Bitmap
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import nickrout.lenslauncher.AppsSingleton
import nickrout.lenslauncher.R
import nickrout.lenslauncher.model.AppPersistent
import nickrout.lenslauncher.util.FreeLayout

/**
 * Free mode, arranging (Settings > Home > Arrange apps): the home grid made big (ArrangeView). Hold and drag to move
 * apps and groups, drop an app on another to make a group, drag into or out of a box. Saved as you go.
 */
class ArrangeActivity : AppCompatActivity() {

    private lateinit var view: ArrangeView

    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val ink = ContextCompat.getColor(this, R.color.panelInk)
        val muted = (ink and 0x00FFFFFF) or 0x99000000.toInt()
        // the apps as home shows them: visible ones, A to Z
        val apps = AppsSingleton.getInstance().apps
        val bitmaps = AppsSingleton.getInstance().appIcons
        val labels = HashMap<String, String>()
        val icons = HashMap<String, Bitmap>()
        val list = ArrayList<Pair<String, String>>()
        for (i in apps.indices) {
            if (i >= bitmaps.size) break
            val a = apps[i]
            val pkg = a.packageName.toString()
            val name = a.name.toString()
            if (!AppPersistent.getAppVisibility(pkg, name)) continue // the same apps as home, so the layout matches
            val id = AppPersistent.generateIdentifier(pkg, name)
            labels[id] = a.label.toString(); icons[id] = bitmaps[i]; list.add(id to a.label.toString())
        }
        val ids = list.sortedBy { it.second.lowercase() }.map { it.first }.toTypedArray()
        val state = FreeLayout.load(this)
        FreeLayout.sync(state, ids)
        FreeLayout.save(this, state)

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20f), dp(14f), dp(14f), dp(4f))
        }
        top.addView(TextView(this).apply {
            text = getString(R.string.arrange_title); textSize = 24f; setTextColor(ink)
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(TextView(this).apply {
            text = getString(R.string.free_done); textSize = 14f; gravity = Gravity.CENTER
            setPadding(dp(20f), dp(9f), dp(20f), dp(9f))
            setTextColor((ink.inv() and 0x00FFFFFF) or 0xFF000000.toInt())
            background = GradientDrawable().apply { cornerRadius = dp(20f).toFloat(); setColor(ink) }
            setOnClickListener { finish() }
        })
        root.addView(top)
        root.addView(TextView(this).apply {
            text = getString(R.string.arrange_hint); textSize = 13f; setTextColor(muted)
            maxLines = 3
            setPadding(dp(20f), 0, dp(20f), dp(10f))
        })
        view = ArrangeView(this, ids, labels, icons, ink, FreeLayout.homeGrid(this))
        view.setState(state)
        view.listener = object : ArrangeView.Listener {
            override fun onChanged(s: FreeLayout.State) = FreeLayout.save(this@ArrangeActivity, s)
            override fun newGroupName(s: FreeLayout.State) = getString(R.string.free_group_default, s.groups.size + 1)
            override fun onGroupTap(groupId: Int) {
                val g = view.state.group(groupId) ?: return
                FreeUi.editGroup(this@ArrangeActivity, g, onDelete = {
                    FreeLayout.ungroup(view.state, groupId)
                    FreeLayout.save(this@ArrangeActivity, view.state)
                    view.refresh()
                }) {
                    FreeLayout.save(this@ArrangeActivity, view.state)
                    view.refresh()
                }
            }
        }
        root.addView(view, LinearLayout.LayoutParams(-1, 0, 1f))
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(0, bars.top, 0, bars.bottom)
            insets
        }
        setContentView(root)
    }
}
