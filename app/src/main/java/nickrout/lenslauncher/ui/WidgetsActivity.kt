package nickrout.lenslauncher.ui

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.Gravity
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
 * Widgets panel (P3). Opened by swiping right on the gesture pad; slides in from the left.
 * Hosts real Android widgets (dual clock, calendar, anything) in one scrolling column.
 * "+ Add widget" opens Android's widget picker. The "⋯" above each widget: taller, shorter, move, remove.
 */
class WidgetsActivity : AppCompatActivity() {

    private lateinit var host: AppWidgetHost
    private lateinit var manager: AppWidgetManager
    private lateinit var column: LinearLayout
    private lateinit var empty: TextView
    private var pendingId = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        // panels follow Settings > Night mode (dark by default), like the settings screens
        delegate.localNightMode = nickrout.lenslauncher.util.Settings(this).nightMode
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_widgets)
        manager = AppWidgetManager.getInstance(this)
        host = object : AppWidgetHost(applicationContext, HOST_ID) {
            // every app widget can be held for its menu (resize, move, remove)
            override fun onCreateView(context: android.content.Context, appWidgetId: Int, appWidget: AppWidgetProviderInfo?) =
                HoldableWidgetHostView(context)
        }
        column = findViewById(R.id.widgets_column)
        empty = findViewById(R.id.widgets_empty)
        findViewById<View>(R.id.widgets_add).setOnClickListener { addSomething(it) }
        findViewById<View>(R.id.widgets_add_top).setOnClickListener { addSomething(it) }
        holdToRemove(findViewById(R.id.today_card), nickrout.lenslauncher.util.Settings.KEY_TODAY_CARD)
        holdToRemove(findViewById(R.id.calendar_card), nickrout.lenslauncher.util.Settings.KEY_CALENDAR_CARD)
        val root = findViewById<View>(R.id.widgets_root)
        PullToClose.attach(root as androidx.core.widget.NestedScrollView, root) {
            root.animate().translationY(root.height.toFloat()).alpha(0f).setDuration(180).withEndAction {
                super.finish()
                overridePendingTransition(R.anim.home_return, 0)
            }.start()
        }
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackProgressed(backEvent: androidx.activity.BackEventCompat) {
                root.translationX = -backEvent.progress * root.width * 0.25f // back towards the left
                root.alpha = 1f - backEvent.progress * 0.3f
            }

            override fun handleOnBackCancelled() {
                root.animate().translationX(0f).alpha(1f).setDuration(180).start()
            }

            override fun handleOnBackPressed() = finish()
        })
        pendingId = savedInstanceState?.getInt(KEY_PENDING, -1) ?: -1
        render()
    }

    override fun onResume() {
        super.onResume()
        // back from Android's permission screens: show the cards as they are now
        TodayCard.load(this, findViewById(R.id.today_card))
        CalendarCard.load(this, findViewById(R.id.calendar_card))
    }

    // ---- the built-in cards: hold to remove; the + brings them back

    private fun holdToRemove(card: View, key: String) {
        card.setOnLongClickListener { v ->
            val menu = PopupMenu(this, v)
            menu.menu.add(0, 1, 0, R.string.card_remove)
            menu.setOnMenuItemClickListener {
                nickrout.lenslauncher.util.Settings(this).save(key, false)
                v.animate().alpha(0f).setDuration(160).withEndAction { v.visibility = View.GONE; v.alpha = 1f }.start()
                android.widget.Toast.makeText(this, R.string.card_removed, android.widget.Toast.LENGTH_SHORT).show()
                true
            }
            menu.show()
            true
        }
    }

    private fun addSomething(anchor: View) {
        val s = nickrout.lenslauncher.util.Settings(this)
        val todayOff = !s.getBoolean(nickrout.lenslauncher.util.Settings.KEY_TODAY_CARD)
        val calendarOff = !s.getBoolean(nickrout.lenslauncher.util.Settings.KEY_CALENDAR_CARD)
        if (!todayOff && !calendarOff) {
            pickWidget()
            return
        }
        val menu = PopupMenu(this, anchor)
        if (todayOff) menu.menu.add(0, 1, 0, R.string.widgets_add_today)
        if (calendarOff) menu.menu.add(0, 2, 1, R.string.widgets_add_calendar)
        menu.menu.add(0, 3, 2, R.string.widgets_add_app)
        menu.setOnMenuItemClickListener {
            when (it.itemId) {
                1 -> { s.save(nickrout.lenslauncher.util.Settings.KEY_TODAY_CARD, true); TodayCard.load(this, findViewById(R.id.today_card)) }
                2 -> { s.save(nickrout.lenslauncher.util.Settings.KEY_CALENDAR_CARD, true); CalendarCard.load(this, findViewById(R.id.calendar_card)) }
                else -> pickWidget()
            }
            true
        }
        menu.show()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == CalendarCard.REQUEST_CALENDAR) CalendarCard.load(this, findViewById(R.id.calendar_card))
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_PENDING, pendingId)
    }

    override fun onStart() {
        super.onStart()
        host.startListening()
    }

    override fun onStop() {
        super.onStop()
        try { host.stopListening() } catch (e: Exception) { e.printStackTrace() }
    }

    // ---- adding

    private fun pickWidget() {
        if (pendingId != -1) return // a pick is already in progress (double tap)
        pendingId = host.allocateAppWidgetId()
        val pick = Intent(AppWidgetManager.ACTION_APPWIDGET_PICK)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingId)
        @Suppress("DEPRECATION")
        startActivityForResult(pick, REQ_PICK)
    }

    @Deprecated("startActivityForResult is enough here")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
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
            startActivityForResult(bind, REQ_BIND)
            return
        }
        if (info.configure != null) {
            try {
                host.startAppWidgetConfigureActivityForResult(this, id, 0, REQ_CONFIGURE, null)
                return
            } catch (e: Exception) {
                e.printStackTrace() // some configure screens refuse to start; add the widget as it is
            }
        }
        add(id)
    }

    private fun add(id: Int) {
        WidgetStore.add(this, id)
        pendingId = -1
        render()
    }

    // ---- showing

    private fun render() {
        column.removeAllViews()
        val ids = WidgetStore.ids(this)
        empty.visibility = if (ids.isEmpty()) View.VISIBLE else View.GONE
        val d = resources.displayMetrics.density
        for (id in ids) {
            // null also happens briefly while the widget's app updates or after boot: skip, never delete here
            val info: AppWidgetProviderInfo = manager.getAppWidgetInfo(id) ?: continue
            // small handle row: app name + "⋯" menu
            val handle = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding((4 * d).toInt(), (14 * d).toInt(), 0, (6 * d).toInt())
            }
            handle.addView(TextView(this).apply {
                text = info.loadLabel(packageManager)
                setTextColor(ContextCompat.getColor(this@WidgetsActivity, R.color.panelMute))
                textSize = 12f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            handle.addView(TextView(this).apply {
                text = "⋯"
                setTextColor(ContextCompat.getColor(this@WidgetsActivity, R.color.panelMute))
                textSize = 20f
                setPadding((14 * d).toInt(), 0, (10 * d).toInt(), 0)
                contentDescription = getString(R.string.widgets_options)
                setOnClickListener { showMenu(id, it) }
            })
            column.addView(handle)

            val heightDp = WidgetStore.height(this, id, defaultHeightDp(info))
            val view = host.createView(applicationContext, id, info).apply {
                setAppWidget(id, info)
            }
            (view as? HoldableWidgetHostView)?.onHold = { showMenu(id, view) }
            val frame = FrameLayout(this).apply {
                background = AppCompatResources.getDrawable(this@WidgetsActivity, R.drawable.widget_frame_bg)
                clipToOutline = true
                addView(view, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            }
            column.addView(frame, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (heightDp * d).toInt()))
            // tell the widget its size so it can pick a layout
            val widthDp = (resources.displayMetrics.widthPixels / d - 32).toInt()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN) {
                view.updateAppWidgetSize(null, widthDp, heightDp, widthDp, heightDp)
            }
        }
    }

    private fun defaultHeightDp(info: AppWidgetProviderInfo): Int {
        val d = resources.displayMetrics.density
        return maxOf(110, (info.minHeight / d).toInt() + 16)
    }

    private fun showMenu(id: Int, anchor: View) {
        val menu = PopupMenu(this, anchor)
        menu.menu.add(0, 1, 0, R.string.widgets_taller)
        menu.menu.add(0, 2, 1, R.string.widgets_shorter)
        menu.menu.add(0, 3, 2, R.string.widgets_move_up)
        menu.menu.add(0, 4, 3, R.string.widgets_move_down)
        menu.menu.add(0, 5, 4, R.string.widgets_remove)
        menu.setOnMenuItemClickListener {
            val info = manager.getAppWidgetInfo(id)
            val h = WidgetStore.height(this, id, if (info != null) defaultHeightDp(info) else 160)
            when (it.itemId) {
                1 -> WidgetStore.setHeight(this, id, minOf(h + 40, 640))
                2 -> WidgetStore.setHeight(this, id, maxOf(h - 40, 80))
                3 -> WidgetStore.move(this, id, -1)
                4 -> WidgetStore.move(this, id, +1)
                5 -> { WidgetStore.remove(this, id); host.deleteAppWidgetId(id) }
            }
            render()
            true
        }
        menu.show()
    }

    override fun finish() {
        super.finish()
        overridePendingTransition(R.anim.home_return, R.anim.panel_exit_to_left)
    }

    companion object {
        const val HOST_ID = 2026
        private const val REQ_PICK = 11
        private const val REQ_BIND = 12
        private const val REQ_CONFIGURE = 13
        private const val KEY_PENDING = "pending_widget_id"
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
