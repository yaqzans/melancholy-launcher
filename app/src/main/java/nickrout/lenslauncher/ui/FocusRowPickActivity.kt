package nickrout.lenslauncher.ui

import android.content.Context
import android.graphics.Bitmap
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import nickrout.lenslauncher.AppsSingleton
import nickrout.lenslauncher.LensLauncherApplication
import nickrout.lenslauncher.R
import nickrout.lenslauncher.model.AppPersistent
import nickrout.lenslauncher.util.Flick
import nickrout.lenslauncher.util.Settings

/**
 * Settings > Home > Focus row > Choose apps: the app drawer with a tick box on every app, and the row itself on top,
 * one place per app it holds. When every place is taken the other apps go grey until one is taken out. The order you
 * tick is the order in the row. Every tick is kept at once, so leaving any way is fine.
 *
 * Also Flick to open > Change ([EXTRA_FLICK]): three places, one for each direction. The place you came for is marked; the
 * app you tap goes there, whatever was in it before. Tap the marked place to empty it.
 */
class FocusRowPickActivity : AppCompatActivity() {

    private sealed class Row {
        data class Header(val title: String) : Row()
        data class Item(val label: String, val icon: Bitmap, val key: String) : Row()
    }

    private lateinit var settings: Settings
    private lateinit var list: RecyclerView
    private lateinit var search: EditText
    private lateinit var strip: AlphabetStripView
    private lateinit var count: TextView
    private lateinit var places: LinearLayout
    private val adapter = Adapter()
    private var all: List<Row.Item> = emptyList()
    private var rows: List<Row> = emptyList()
    private var picked = ArrayList<String>()
    private var max = 4
    private var flick = false
    private var active = 0 // flick: the direction being chosen
    private var flickOn = false // as it was when you came: taking the last app out and putting another in leaves it so

    override fun onCreate(savedInstanceState: Bundle?) {
        delegate.localNightMode = Settings(this).nightMode
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_focus_row_pick)
        settings = Settings(this)
        flick = intent.hasExtra(EXTRA_FLICK)
        active = (savedInstanceState?.getInt(EXTRA_FLICK) ?: intent.getIntExtra(EXTRA_FLICK, 0)).coerceIn(0, Flick.DIRECTIONS - 1)
        if (flick) {
            findViewById<TextView>(R.id.focus_pick_title).setText(R.string.flick_apps)
            flickOn = savedInstanceState?.getBoolean(WAS_ON) ?: settings.getBoolean(Settings.KEY_FLICK)
            picked = ArrayList(Flick.apps(settings)) // three places, also while the apps are still loading
        }
        list = findViewById(R.id.focus_pick_list)
        search = findViewById(R.id.focus_pick_search)
        strip = findViewById(R.id.focus_pick_strip)
        count = findViewById(R.id.focus_pick_count)
        places = findViewById(R.id.focus_pick_places)
        findViewById<View>(R.id.focus_pick_done).setOnClickListener { finish() }
        max = if (flick) Flick.DIRECTIONS else settings.focusRowSize()

        list.layoutManager = LinearLayoutManager(this)
        list.itemAnimator = null
        list.adapter = adapter
        load()
        search.hint = getString(R.string.app_list_search_hint, all.size)
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) = rebuild()
        })
        strip.listener = { letter -> jumpTo(letter) }
        rebuild()
        showPicked()
    }

    private fun load() {
        val apps = AppsSingleton.getInstance().apps
        val icons = AppsSingleton.getInstance().appIcons
        if (apps.isNullOrEmpty() || icons.isNullOrEmpty()) { // the app was restarted in the background: come back later
            (application as? LensLauncherApplication)?.reloadIfEmpty()
            finish()
            return
        }
        val out = ArrayList<Row.Item>()
        for (i in apps.indices) {
            if (i >= icons.size) break
            val pkg = apps[i].packageName.toString()
            val name = apps[i].name.toString()
            if (pkg == packageName || (!flick && !AppPersistent.getAppVisibility(pkg, name))) continue // home never shows these; a flick can open a hidden one
            out.add(Row.Item(apps[i].label.toString(), icons[i], AppPersistent.generateIdentifier(pkg, name)))
        }
        all = out.sortedWith(compareBy<Row.Item>({ if (sectionOf(it.label) == "#") 1 else 0 }, { it.label.lowercase() }))
        strip.available = all.map { sectionOf(it.label) }.toSet()
        // apps since removed or hidden do not hold a place, and a row made smaller keeps its first apps
        val known = all.map { it.key }.toSet()
        picked = ArrayList(if (flick) Flick.apps(settings).map { if (it in known) it else "" } else settings.focusRowPicked().filter { it in known }.take(max))
    }

    private fun rebuild() {
        val q = search.text.toString().trim().lowercase()
        val out = ArrayList<Row>()
        if (q.isNotEmpty()) {
            out.addAll(SearchMatch.best(all, q) { it.label })
            if (out.isEmpty()) out.add(Row.Header(getString(R.string.focus_pick_no_match)))
        } else {
            var letter = ""
            for (a in all) {
                val l = sectionOf(a.label)
                if (l != letter) {
                    out.add(Row.Header(l))
                    letter = l
                }
                out.add(a)
            }
        }
        strip.visibility = if (q.isEmpty()) View.VISIBLE else View.GONE
        rows = out
        adapter.notifyDataSetChanged()
        list.scrollToPosition(0)
    }

    // flick: the tapped app goes to the marked direction. Already on another one? They swap. Tapped on its own: taken out
    private fun place(key: String) {
        val had = picked.indexOf(key)
        if (had == active) picked[active] = "" else {
            if (had >= 0) picked[had] = picked[active]
            picked[active] = key
            val empty = picked.indexOf("")
            if (empty >= 0) active = empty // straight on to the next one without an app
        }
        Flick.setApps(settings, picked)
        settings.save(Settings.KEY_FLICK, flickOn && picked.any { it.isNotEmpty() }) // off with nothing left to flick to
        adapter.notifyItemRangeChanged(0, rows.size, CHANGED)
        showPicked()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(EXTRA_FLICK, active)
        outState.putBoolean(WAS_ON, flickOn)
    }

    private fun showDirections() {
        count.text = getString(R.string.flick_choosing, getString(FlickActivity.directions(settings)[active]))
        count.setTextColor(androidx.core.content.ContextCompat.getColor(this, R.color.brandAccent))
        places.removeAllViews()
        val d = resources.displayMetrics.density
        for ((i, words) in FlickActivity.directions(settings).withIndex()) {
            val item = all.firstOrNull { it.key == picked[i] }
            val cell = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = android.view.Gravity.CENTER_HORIZONTAL; isFocusable = true }
            cell.addView(ImageView(this).apply {
                if (item != null) setImageBitmap(item.icon) else setImageResource(R.drawable.focus_place_empty)
                val edge = (4 * d).toInt(); setPadding(edge, edge, edge, edge)
                if (i == active) background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    setStroke((2.2f * d).toInt(), androidx.core.content.ContextCompat.getColor(context, R.color.brandAccent))
                }
            }, LinearLayout.LayoutParams((54 * d).toInt(), (54 * d).toInt()))
            cell.addView(TextView(this).apply {
                setText(words); textSize = 12.5f; gravity = android.view.Gravity.CENTER
                setTextColor(androidx.core.content.ContextCompat.getColor(context, if (i == active) R.color.brandAccent else R.color.panelMute))
            }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = (4 * d).toInt() })
            cell.contentDescription = getString(words) + ", " + (item?.label ?: getString(R.string.flick_none))
            cell.isSelected = i == active
            cell.setOnClickListener {
                if (i == active && item != null) place(item.key) else { active = i; adapter.notifyItemRangeChanged(0, rows.size, CHANGED); showPicked() }
            }
            places.addView(cell, LinearLayout.LayoutParams((92 * d).toInt(), -2))
        }
    }

    private fun toggle(key: String) {
        if (flick) return place(key)
        when {
            key in picked -> picked.remove(key)
            picked.size < max -> picked.add(key)
            else -> {
                nudgeCount() // full: the grey apps do nothing but point at why
                return
            }
        }
        settings.save(Settings.KEY_FOCUS_ROW_APPS, picked.joinToString(","))
        settings.save(Settings.KEY_FOCUS_ROW_MODE, 1) // still "Apps I pick", even with none left
        adapter.notifyItemRangeChanged(0, rows.size, CHANGED)
        showPicked()
    }

    private fun nudgeCount() {
        count.animate().cancel()
        count.translationX = 0f
        val d = resources.displayMetrics.density
        android.animation.ObjectAnimator.ofFloat(count, "translationX", 0f, 6 * d, -5 * d, 3 * d, 0f).setDuration(280).start()
    }

    private fun showPicked() {
        if (flick) return showDirections()
        val full = picked.size >= max
        count.text = getString(if (full) R.string.focus_pick_full else R.string.focus_pick_count, picked.size, max)
        count.setTextColor(androidx.core.content.ContextCompat.getColor(this, if (full) R.color.brandAccent else R.color.panelMute))
        places.removeAllViews()
        val d = resources.displayMetrics.density
        for (i in 0 until max) {
            val item = picked.getOrNull(i)?.let { k -> all.firstOrNull { it.key == k } }
            val v = ImageView(this)
            if (item != null) {
                v.setImageBitmap(item.icon)
                v.contentDescription = getString(R.string.focus_pick_take_out, item.label)
                v.setOnClickListener { toggle(item.key) }
            } else {
                v.setImageResource(R.drawable.focus_place_empty)
                v.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            places.addView(v, LinearLayout.LayoutParams((44 * d).toInt(), (44 * d).toInt()).apply { marginEnd = (10 * d).toInt() })
        }
    }

    private fun sectionOf(label: String): String {
        val c = label.trim().firstOrNull()?.uppercaseChar() ?: '#'
        return if (c in 'A'..'Z') c.toString() else "#"
    }

    private fun jumpTo(letter: String) {
        val lm = list.layoutManager as LinearLayoutManager
        if (letter == AlphabetStripView.STAR) {
            lm.scrollToPositionWithOffset(0, 0)
            return
        }
        val letters = AlphabetStripView.LETTERS
        for (l in letters.drop(maxOf(0, letters.indexOf(letter)))) {
            val at = rows.indexOfFirst { it is Row.Header && it.title == l }
            if (at >= 0) {
                lm.scrollToPositionWithOffset(at, 0)
                return
            }
        }
    }

    override fun finish() {
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(search.windowToken, 0)
        super.finish()
    }

    private inner class Adapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = rows.size
        override fun getItemViewType(position: Int) = if (rows[position] is Row.Header) 0 else 1

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val layout = if (viewType == 0) R.layout.item_app_list_header else R.layout.item_focus_pick_row
            return object : RecyclerView.ViewHolder(LayoutInflater.from(parent.context).inflate(layout, parent, false)) {}
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) = bind(holder, position, false)

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int, payloads: MutableList<Any>) =
            bind(holder, position, payloads.isNotEmpty())

        private fun bind(holder: RecyclerView.ViewHolder, position: Int, animate: Boolean) {
            val v = holder.itemView
            when (val row = rows[position]) {
                is Row.Header -> (v as TextView).text = row.title
                is Row.Item -> {
                    val on = row.key in picked
                    val grey = !flick && !on && picked.size >= max // a flick direction can always be given another app
                    v.findViewById<ImageView>(R.id.focus_row_icon).setImageBitmap(row.icon)
                    v.findViewById<TextView>(R.id.focus_row_name).text = row.label
                    v.findViewById<CheckBox>(R.id.focus_row_check).apply {
                        isChecked = on
                        isEnabled = !grey
                    }
                    val alpha = if (grey) 0.32f else 1f
                    v.animate().cancel()
                    if (animate) v.animate().alpha(alpha).setDuration(180).start() else v.alpha = alpha
                    v.contentDescription = row.label + ", " + getString(when {
                        on -> R.string.focus_pick_state_on
                        grey -> R.string.focus_pick_state_full
                        else -> R.string.focus_pick_state_off
                    })
                    v.setOnClickListener { toggle(row.key) }
                }
            }
        }
    }

    companion object {
        private const val CHANGED = "changed"
        private const val WAS_ON = "was_on"
        /** Choose the flick apps instead, starting with this direction. */
        const val EXTRA_FLICK = "flick"
    }
}
