package nickrout.lenslauncher.ui

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.content.ContextCompat
import androidx.appcompat.widget.PopupMenu
import nickrout.lenslauncher.R

/**
 * Widgets panel (P3). Comes out from the left with the thumb on the gesture pad (HomePanels), as part of home.
 * Hosts real Android widgets (dual clock, calendar, anything) in one scrolling column.
 * "+ Add widget" opens Android's widget picker. The "⋯" above each widget: taller, shorter, move, remove.
 */
class WidgetsPanel(private val home: AppCompatActivity, private val context: Context, private val leave: LeavePanel) : HomePanel {

    override val view: View = LayoutInflater.from(context).inflate(R.layout.activity_widgets, null, false)
    private val manager = AppWidgetManager.getInstance(home)
    private val host = object : AppWidgetHost(home.applicationContext, HOST_ID) {
        // every app widget can be held for its menu (resize, move, remove)
        override fun onCreateView(context: Context, appWidgetId: Int, appWidget: AppWidgetProviderInfo?) = HoldableWidgetHostView(context)
    }
    private val column: LinearLayout = view.findViewById(R.id.widgets_column)
    private val empty: TextView = view.findViewById(R.id.widgets_empty)
    private var listening = false
    private var shown: List<Int>? = null // the widgets whose views are here now
    var pendingId = -1

    init {
        view.findViewById<View>(R.id.widgets_add).setOnClickListener { addSomething(it) }
        view.findViewById<View>(R.id.widgets_add_top).setOnClickListener { addSomething(it) }
        holdToRemove(view.findViewById(R.id.today_card), nickrout.lenslauncher.util.Settings.KEY_TODAY_CARD)
        holdToRemove(view.findViewById(R.id.calendar_card), nickrout.lenslauncher.util.Settings.KEY_CALENDAR_CARD)
        val scroll = view as androidx.core.widget.NestedScrollView
        PullToClose.attach(scroll, view) { leave.down() }
    }

    private val missing = ArrayList<Int>() // its app was busy or is gone

    override fun opening() {
        if (!listening) {
            listening = true
            try { host.startListening() } catch (e: Exception) { e.printStackTrace() }
        }
        if (shown != WidgetStore.ids(home) || missing.any { manager.getAppWidgetInfo(it) != null }) render()
        // also back from Android's permission screens: the cards as they are now
        TodayCard.load(home, view.findViewById(R.id.today_card))
        CalendarCard.load(home, view.findViewById(R.id.calendar_card))
    }

    override fun opened(search: Boolean) = Unit

    override fun closed() {
        stop()
        view.translationY = 0f
        view.alpha = 1f
        (view as androidx.core.widget.NestedScrollView).scrollTo(0, 0)
    }

    /** Off the screen: no widget updates. */
    fun stop() {
        if (!listening) return
        listening = false
        try { host.stopListening() } catch (e: Exception) { e.printStackTrace() }
    }

    // ---- the built-in cards: hold to remove; the + brings them back

    private fun holdToRemove(card: View, key: String) {
        card.setOnLongClickListener { v ->
            val menu = PopupMenu(context, v)
            menu.menu.add(0, 1, 0, R.string.card_remove)
            menu.setOnMenuItemClickListener {
                nickrout.lenslauncher.util.Settings(home).save(key, false)
                v.animate().alpha(0f).setDuration(160).withEndAction { v.visibility = View.GONE; v.alpha = 1f }.start()
                android.widget.Toast.makeText(home, R.string.card_removed, android.widget.Toast.LENGTH_SHORT).show()
                true
            }
            menu.show()
            true
        }
    }

    private fun addSomething(anchor: View) {
        val s = nickrout.lenslauncher.util.Settings(home)
        val todayOff = !s.getBoolean(nickrout.lenslauncher.util.Settings.KEY_TODAY_CARD)
        val calendarOff = !s.getBoolean(nickrout.lenslauncher.util.Settings.KEY_CALENDAR_CARD)
        if (!todayOff && !calendarOff) {
            pickWidget()
            return
        }
        val menu = PopupMenu(context, anchor)
        if (todayOff) menu.menu.add(0, 1, 0, R.string.widgets_add_today)
        if (calendarOff) menu.menu.add(0, 2, 1, R.string.widgets_add_calendar)
        menu.menu.add(0, 3, 2, R.string.widgets_add_app)
        menu.setOnMenuItemClickListener {
            when (it.itemId) {
                1 -> { s.save(nickrout.lenslauncher.util.Settings.KEY_TODAY_CARD, true); TodayCard.load(home, view.findViewById(R.id.today_card)) }
                2 -> { s.save(nickrout.lenslauncher.util.Settings.KEY_CALENDAR_CARD, true); CalendarCard.load(home, view.findViewById(R.id.calendar_card)) }
                else -> pickWidget()
            }
            true
        }
        menu.show()
    }

    fun onPermission(requestCode: Int) {
        if (requestCode == CalendarCard.REQUEST_CALENDAR) CalendarCard.load(home, view.findViewById(R.id.calendar_card))
    }

    // ---- adding

    private fun pickWidget() {
        if (pendingId != -1) return // a pick is already in progress (double tap)
        pendingId = host.allocateAppWidgetId()
        val pick = Intent(AppWidgetManager.ACTION_APPWIDGET_PICK)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingId)
        try {
            @Suppress("DEPRECATION")
            home.startActivityForResult(pick, REQ_PICK)
        } catch (e: Exception) { // no picker on this phone
            host.deleteAppWidgetId(pendingId)
            pendingId = -1
        }
    }

    fun onResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode != REQ_PICK && requestCode != REQ_BIND && requestCode != REQ_CONFIGURE) return
        val id = data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingId) ?: pendingId
        if (resultCode != Activity.RESULT_OK || id == -1) {
            if (id != -1) host.deleteAppWidgetId(id) // cancelled: free the slot
            pendingId = -1
            return
        }
        when (requestCode) {
            REQ_PICK, REQ_BIND -> configureOrAdd(id)
            REQ_CONFIGURE -> add(id)
        }
    }

    private fun configureOrAdd(id: Int) {
        val info = manager.getAppWidgetInfo(id)
        if (info == null) {
            // not bound yet: ask Android (the user confirms in a system dialog)
            val bind = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            @Suppress("DEPRECATION")
            home.startActivityForResult(bind, REQ_BIND)
            return
        }
        if (info.configure != null) {
            try {
                host.startAppWidgetConfigureActivityForResult(home, id, 0, REQ_CONFIGURE, null)
                return
            } catch (e: Exception) {
                e.printStackTrace() // some configure screens refuse to start; add the widget as it is
            }
        }
        add(id)
    }

    private fun add(id: Int) {
        WidgetStore.add(home, id)
        pendingId = -1
        render()
    }

    // ---- showing

    private fun render() {
        column.removeAllViews()
        val ids = WidgetStore.ids(home)
        shown = ids
        missing.clear()
        empty.visibility = if (ids.isEmpty()) View.VISIBLE else View.GONE
        val d = context.resources.displayMetrics.density
        for (id in ids) {
            // null also happens briefly while the widget's app updates or after boot: skip, never delete here
            val info: AppWidgetProviderInfo = manager.getAppWidgetInfo(id) ?: run { missing += id; null } ?: continue // looked for again each time this opens
            // small handle row: app name + "⋯" menu
            val handle = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding((4 * d).toInt(), (14 * d).toInt(), 0, (6 * d).toInt())
            }
            handle.addView(TextView(context).apply {
                text = info.loadLabel(home.packageManager)
                setTextColor(ContextCompat.getColor(context, R.color.panelMute))
                textSize = 12f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            handle.addView(TextView(context).apply {
                text = "⋯"
                setTextColor(ContextCompat.getColor(context, R.color.panelMute))
                textSize = 20f
                setPadding((14 * d).toInt(), 0, (10 * d).toInt(), 0)
                contentDescription = context.getString(R.string.widgets_options)
                setOnClickListener { showMenu(id, it) }
            })
            column.addView(handle)

            val heightDp = WidgetStore.height(home, id, defaultHeightDp(info))
            val view = host.createView(home.applicationContext, id, info).apply {
                setAppWidget(id, info)
            }
            (view as? HoldableWidgetHostView)?.onHold = { showMenu(id, view) }
            val frame = FrameLayout(context).apply {
                background = AppCompatResources.getDrawable(context, R.drawable.widget_frame_bg)
                clipToOutline = true
                addView(view, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            }
            column.addView(frame, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (heightDp * d).toInt()))
            // tell the widget its size so it can pick a layout
            val widthDp = (context.resources.displayMetrics.widthPixels / d - 32).toInt()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN) {
                view.updateAppWidgetSize(null, widthDp, heightDp, widthDp, heightDp)
            }
        }
    }

    private fun defaultHeightDp(info: AppWidgetProviderInfo): Int {
        val d = context.resources.displayMetrics.density
        return maxOf(110, (info.minHeight / d).toInt() + 16)
    }

    private fun showMenu(id: Int, anchor: View) {
        val menu = PopupMenu(context, anchor)
        menu.menu.add(0, 1, 0, R.string.widgets_taller)
        menu.menu.add(0, 2, 1, R.string.widgets_shorter)
        menu.menu.add(0, 3, 2, R.string.widgets_move_up)
        menu.menu.add(0, 4, 3, R.string.widgets_move_down)
        menu.menu.add(0, 5, 4, R.string.widgets_remove)
        menu.setOnMenuItemClickListener {
            val info = manager.getAppWidgetInfo(id)
            val h = WidgetStore.height(home, id, if (info != null) defaultHeightDp(info) else 160)
            when (it.itemId) {
                1 -> WidgetStore.setHeight(home, id, minOf(h + 40, 640))
                2 -> WidgetStore.setHeight(home, id, maxOf(h - 40, 80))
                3 -> WidgetStore.move(home, id, -1)
                4 -> WidgetStore.move(home, id, +1)
                5 -> { WidgetStore.remove(home, id); host.deleteAppWidgetId(id) }
            }
            render()
            true
        }
        menu.show()
    }

    companion object {
        const val HOST_ID = 2026
        private const val REQ_PICK = 11
        private const val REQ_BIND = 12
        private const val REQ_CONFIGURE = 13
    }
}

/** Which widgets are on the panel, in order, and how tall each one is (dp). */
object WidgetStore {
    private const val PREFS = "pollex_widgets"

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @JvmStatic
    fun ids(c: Context): List<Int> =
        prefs(c).getString("order", "")!!.split(',').filter { it.isNotBlank() }.mapNotNull { it.toIntOrNull() }

    private fun save(c: Context, ids: List<Int>) = prefs(c).edit().putString("order", ids.joinToString(",")).apply()

    fun add(c: Context, id: Int) = save(c, ids(c) + id)

    fun remove(c: Context, id: Int) {
        save(c, ids(c) - id)
        prefs(c).edit().remove("h_$id").apply()
    }

    fun move(c: Context, id: Int, by: Int) {
        val list = ids(c).toMutableList()
        val i = list.indexOf(id)
        val j = i + by
        if (i < 0 || j < 0 || j >= list.size) return
        list[i] = list[j]
        list[j] = id
        save(c, list)
    }

    fun height(c: Context, id: Int, default: Int): Int = prefs(c).getInt("h_$id", default)

    fun setHeight(c: Context, id: Int, dp: Int) = prefs(c).edit().putInt("h_$id", dp).apply()
}
