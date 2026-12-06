package nickrout.lenslauncher.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import nickrout.lenslauncher.AppsSingleton
import nickrout.lenslauncher.R
import nickrout.lenslauncher.model.App
import nickrout.lenslauncher.model.AppPersistent
import nickrout.lenslauncher.util.AppUtil
import nickrout.lenslauncher.util.NotificationDots
import nickrout.lenslauncher.util.Settings
import nickrout.lenslauncher.util.UsageTracker

/**
 * App list panel. Opened by swiping left on the gesture pad; slides in from the right.
 * Search at the bottom (thumb reach, setting), smart matching (prefix, initials, contains, typos), auto-open on a
 * single match (setting), web / Play Store rows when nothing matches, Recents and Pinned on top, A-Z sections and a
 * wave letter scroller. Long-press an app: pin / unpin, app info, uninstall. Back follows the gesture.
 */
class AppListActivity : AppCompatActivity() {

    private sealed class Row {
        data class Header(val title: String) : Row()
        data class Item(val app: App, val icon: Bitmap, val key: String) : Row()
        data class Action(val label: String, val intent: Intent) : Row()
    }

    private lateinit var list: RecyclerView
    private lateinit var search: EditText
    private lateinit var strip: AlphabetStripView
    private lateinit var root: View
    private lateinit var settings: Settings
    private val adapter = Adapter()
    private var all: List<Row.Item> = emptyList()
    private var rows: List<Row> = emptyList()
    private val handler = Handler(Looper.getMainLooper())
    private var autoOpen: Runnable? = null
    private var autoOpenKey: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        // panels follow Settings > Night mode (dark by default), like the settings screens
        delegate.localNightMode = nickrout.lenslauncher.util.Settings(this).nightMode
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_app_list)
        settings = Settings(this)
        root = findViewById(R.id.app_list_root)
        list = findViewById(R.id.app_list_recycler)
        search = findViewById(R.id.app_list_search)
        strip = findViewById(R.id.app_list_strip)

        // search box at the bottom (default, thumb reach) or the top
        if (!settings.getBoolean(Settings.KEY_SEARCH_BOTTOM)) {
            val column = findViewById<LinearLayout>(R.id.app_list_column)
            column.removeView(search)
            column.addView(search, 1)
        }

        list.layoutManager = LinearLayoutManager(this)
        list.adapter = adapter
        list.layoutAnimation = android.view.animation.LayoutAnimationController(
            android.view.animation.AnimationUtils.loadAnimation(this, R.anim.row_rise_in), 0.05f)

        loadApps()
        search.hint = getString(R.string.app_list_search_hint, all.size)
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) = rebuild()
        })
        search.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_GO) {
                (rows.firstOrNull { it is Row.Item } as? Row.Item)?.let { launch(it, list) }
                true
            } else false
        }
        strip.listener = { letter -> jumpTo(letter) }

        // Back: the panel follows the gesture back to the right, then closes
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackProgressed(backEvent: BackEventCompat) {
                root.translationX = backEvent.progress * root.width * 0.25f
                root.alpha = 1f - backEvent.progress * 0.3f
            }

            override fun handleOnBackCancelled() {
                root.animate().translationX(0f).alpha(1f).setDuration(180).start()
            }

            override fun handleOnBackPressed() {
                hideKeyboard()
                finish()
            }
        })
        rebuild()
        if (intent.getBooleanExtra(EXTRA_SEARCH, false)) {
            search.requestFocus()
            search.post {
                (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                    .showSoftInput(search, InputMethodManager.SHOW_IMPLICIT)
            }
        }
        PullToClose.attach(list, root) { closeDown() }
    }

    // pulled down past the threshold: the panel falls away downwards
    private fun closeDown() {
        hideKeyboard()
        root.animate().translationY(root.height.toFloat()).alpha(0f).setDuration(180)
            .withEndAction {
                super.finish()
                overridePendingTransition(R.anim.home_return, 0)
            }.start()
    }

    override fun onRestart() {
        super.onRestart()
        loadApps()
        rebuild()
    }

    override fun onPause() {
        super.onPause()
        cancelAutoOpen()
    }

    private fun loadApps() {
        val apps = AppsSingleton.getInstance().apps
        val icons = AppsSingleton.getInstance().appIcons
        val out = ArrayList<Row.Item>()
        for (i in apps.indices) {
            if (i >= icons.size) break
            val app = apps[i]
            val pkg = app.packageName.toString()
            val name = app.name.toString()
            if (!AppPersistent.getAppVisibility(pkg, name)) continue
            out.add(Row.Item(app, icons[i], AppPersistent.generateIdentifier(pkg, name)))
        }
        // A to Z first, then names starting with a digit or symbol ("#"), same order as the strip
        all = out.sortedWith(compareBy<Row.Item>({ if (sectionOf(it.app.label.toString()) == "#") 1 else 0 },
            { it.app.label.toString().lowercase() }))
        strip.available = all.map { sectionOf(it.app.label.toString()) }.toSet()
    }

    private fun rebuild() {
        cancelAutoOpen()
        val query = search.text.toString().trim().lowercase()
        val newRows = ArrayList<Row>()
        if (query.isNotEmpty()) {
            val scored = all.mapNotNull { item -> SearchMatch.score(item.app.label.toString(), query)?.let { item to it } }
                .sortedWith(compareBy({ it.second }, { it.first.app.label.toString().lowercase() }))
            newRows.addAll(scored.map { it.first })
            if (scored.isEmpty()) {
                val q = search.text.toString().trim()
                newRows.add(Row.Action(getString(R.string.app_list_search_web, q),
                    Intent(Intent.ACTION_WEB_SEARCH).putExtra(android.app.SearchManager.QUERY, q)))
                newRows.add(Row.Action(getString(R.string.app_list_search_store, q),
                    Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=" + Uri.encode(q)))))
            } else if (scored.size == 1 && scored[0].second <= 1 && settings.getBoolean(Settings.KEY_AUTO_OPEN)) {
                // only a confident match (name or initials) opens by itself, never a fuzzy guess
                scheduleAutoOpen(scored[0].first)
            }
            strip.visibility = View.GONE
        } else {
            val byKey = all.associateBy { it.key }
            if (settings.getBoolean(Settings.KEY_NEW_APPS)) {
                // installed in the last 24 hours, newest first; each stays a full day, opened or not
                val now = System.currentTimeMillis()
                val fresh = all.filter { now - it.app.installDate in 0 until Settings.NEW_APPS_WINDOW }
                    .sortedByDescending { it.app.installDate }
                if (fresh.isNotEmpty()) {
                    newRows.add(Row.Header(getString(R.string.app_list_new)))
                    newRows.addAll(fresh)
                }
            }
            if (settings.getBoolean(Settings.KEY_RECENTS)) {
                val recents = UsageTracker.recentIdentifiers(12)
                    .filter { !it.startsWith("$packageName-") }
                    .mapNotNull { byKey[it] }
                    .take(4)
                if (recents.isNotEmpty()) {
                    newRows.add(Row.Header(getString(R.string.app_list_recents)))
                    newRows.addAll(recents)
                }
            }
            val pinned = PinStore.pinned(this)
            val pinnedRows = all.filter { it.key in pinned }
            if (pinnedRows.isNotEmpty()) {
                newRows.add(Row.Header(getString(R.string.app_list_pinned)))
                newRows.addAll(pinnedRows)
            }
            var current = ""
            for (item in all) {
                val letter = sectionOf(item.app.label.toString())
                if (letter != current) {
                    newRows.add(Row.Header(letter))
                    current = letter
                }
                newRows.add(item)
            }
            strip.visibility = View.VISIBLE
        }
        rows = newRows
        adapter.notifyDataSetChanged()
    }

    // one match: open it after a short pause (typing more cancels); the row shows that it is about to open
    private fun scheduleAutoOpen(item: Row.Item) {
        autoOpenKey = item.key
        val r = Runnable {
            if (autoOpenKey == item.key) launch(item, list)
        }
        autoOpen = r
        handler.postDelayed(r, AUTO_OPEN_DELAY_MS)
    }

    private fun cancelAutoOpen() {
        autoOpen?.let { handler.removeCallbacks(it) }
        autoOpen = null
        autoOpenKey = null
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
        // exact section, or the next one that exists
        val letters = AlphabetStripView.LETTERS
        val start = letters.indexOf(letter)
        for (l in letters.drop(maxOf(0, start))) {
            val pos = rows.indexOfFirst { it is Row.Header && it.title == l }
            if (pos >= 0) {
                lm.scrollToPositionWithOffset(pos, 0)
                return
            }
        }
    }

    private fun launch(item: Row.Item, view: View) {
        cancelAutoOpen()
        val r = Rect()
        view.getGlobalVisibleRect(r)
        AppUtil.launchComponent(this, item.app.packageName.toString(), item.app.name.toString(), view, r)
        hideKeyboard()
        super.finish()
        overridePendingTransition(0, 0)
    }

    private fun showMenu(item: Row.Item, anchor: View) {
        val pinned = item.key in PinStore.pinned(this)
        val pkg = item.app.packageName.toString()
        val menu = PopupMenu(this, anchor)
        // the app's own shortcuts first (a chat, "new tab"...): launchers are allowed to show and start them
        val shortcuts = AppShortcuts.forPackage(this, pkg)
        shortcuts.forEachIndexed { i, s -> menu.menu.add(1, 100 + i, i, s.shortLabel ?: s.id) }
        menu.menu.add(2, 1, 10, if (pinned) R.string.app_list_unpin else R.string.app_list_pin)
        if (settings.getBoolean(Settings.KEY_FREE_MODE)) menu.menu.add(2, 5, 10, R.string.app_list_add_to_group)
        menu.menu.add(2, 4, 11, R.string.app_list_hide)
        menu.menu.add(2, 2, 12, R.string.app_list_info)
        menu.menu.add(2, 3, 13, R.string.app_list_uninstall)
        menu.setOnMenuItemClickListener {
            when (it.itemId) {
                1 -> { PinStore.setPinned(this, item.key, !pinned); rebuild() }
                2 -> startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))
                3 -> startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg"))) // Android asks to confirm
                4 -> hideWithUndo(item)
                5 -> addToGroup(item.key)
                else -> shortcuts.getOrNull(it.itemId - 100)?.let { s ->
                    if (AppShortcuts.start(this, s)) { hideKeyboard(); super.finish(); overridePendingTransition(0, 0) }
                }
            }
            true
        }
        menu.show()
    }

    // free mode: put the app in one of the groups, or in a new one
    private fun addToGroup(key: String) {
        val s = nickrout.lenslauncher.util.FreeLayout.load(this)
        val names = s.groups.map { it.name } + getString(R.string.free_new_group)
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.app_list_add_to_group)
            .setItems(names.toTypedArray()) { _, which ->
                if (which < s.groups.size) {
                    nickrout.lenslauncher.util.FreeLayout.addTo(s, s.groups[which].id, key)
                    nickrout.lenslauncher.util.FreeLayout.save(this, s)
                } else {
                    FreeUi.askNameColour(this, getString(R.string.free_new_group),
                        getString(R.string.free_group_default, s.groups.size + 1),
                        nickrout.lenslauncher.util.FreeLayout.nextColour(s)) { n, c ->
                        nickrout.lenslauncher.util.FreeLayout.newGroup(s, n, c, listOf(key))
                        nickrout.lenslauncher.util.FreeLayout.save(this, s)
                    }
                }
            }.show()
    }

    // hiding is easy to do by accident: do it at once, offer Undo for a few seconds
    private fun hideWithUndo(item: Row.Item) {
        val pkg = item.app.packageName.toString()
        val name = item.app.name.toString()
        setVisible(pkg, name, false)
        com.google.android.material.snackbar.Snackbar
            .make(root, getString(R.string.app_list_hidden, item.app.label), com.google.android.material.snackbar.Snackbar.LENGTH_LONG)
            .setAction(R.string.app_list_undo) { setVisible(pkg, name, true) }
            .setActionTextColor(androidx.core.content.ContextCompat.getColor(this, R.color.panelInk))
            .show()
    }

    private fun setVisible(pkg: String, name: String, visible: Boolean) {
        AppPersistent.setAppVisibility(pkg, name, visible)
        sendBroadcast(Intent(this, nickrout.lenslauncher.background.BroadcastReceivers.AppsVisibilityChangedReceiver::class.java))
        loadApps()
        rebuild()
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(search.windowToken, 0)
    }

    override fun finish() {
        cancelAutoOpen()
        super.finish()
        overridePendingTransition(R.anim.home_return, R.anim.panel_exit_to_right)
    }

    private inner class Adapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = rows.size
        override fun getItemViewType(position: Int) = when (rows[position]) {
            is Row.Header -> 0
            is Row.Item -> 1
            is Row.Action -> 2
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            val layout = when (viewType) {
                0 -> R.layout.item_app_list_header
                2 -> R.layout.item_app_list_action
                else -> R.layout.item_app_list_row
            }
            return object : RecyclerView.ViewHolder(inflater.inflate(layout, parent, false)) {}
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (val row = rows[position]) {
                is Row.Header -> (holder.itemView as TextView).text = row.title
                is Row.Action -> {
                    (holder.itemView as TextView).text = row.label
                    holder.itemView.setOnClickListener {
                        try { startActivity(row.intent) } catch (e: Exception) { e.printStackTrace() }
                    }
                }
                is Row.Item -> {
                    holder.itemView.findViewById<ImageView>(R.id.app_row_icon).setImageBitmap(row.icon)
                    holder.itemView.findViewById<TextView>(R.id.app_row_name).text = row.app.label
                    holder.itemView.findViewById<View>(R.id.app_row_dot).visibility =
                        if (NotificationDots.has(row.app.packageName.toString())) View.VISIBLE else View.GONE
                    holder.itemView.isActivated = row.key == autoOpenKey // highlighted: about to auto-open
                    holder.itemView.setOnClickListener { launch(row, it) }
                    holder.itemView.setOnLongClickListener { showMenu(row, it); true }
                }
            }
        }
    }

    companion object {
        private const val AUTO_OPEN_DELAY_MS = 450L
        const val EXTRA_SEARCH = "search"
    }
}

/** Search ranking: lower is better, null = no match. Prefix, word initials, contains, letters in order, one typo. */
object SearchMatch {
    @JvmStatic
    fun score(label: String, q: String): Int? {
        val l = label.lowercase()
        if (l.startsWith(q)) return 0
        val words = l.split(' ', '-', '_', '.').filter { it.isNotEmpty() }
        if (words.any { it.startsWith(q) }) return 1
        if (q.length >= 2 && words.joinToString("") { it.take(1) }.startsWith(q)) return 1 // "gm" = Google Maps
        if (l.contains(q)) return 2
        if (q.length >= 3 && isSubsequence(q, l.replace(" ", ""))) return 3
        if (q.length >= 4 && words.any { w -> w.length >= q.length - 1 && editDistance(w.take(q.length), q) <= 1 }) return 4
        return null
    }

    private fun isSubsequence(q: String, s: String): Boolean {
        var i = 0
        for (c in s) if (i < q.length && c == q[i]) i++
        return i == q.length
    }

    private fun editDistance(a: String, b: String): Int {
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]
            dp[0] = i
            for (j in 1..b.length) {
                val tmp = dp[j]
                dp[j] = minOf(dp[j] + 1, dp[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1)
                prev = tmp
            }
        }
        return dp[b.length]
    }
}

/** Apps pinned to the top of the app list. Stored as identifiers ("package-activity"). */
object PinStore {
    private const val PREFS = "pollex_pins"
    private const val KEY = "pinned"

    @JvmStatic
    fun pinned(context: Context): Set<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(KEY, emptySet())!!.toSet()

    @JvmStatic
    fun setPinned(context: Context, key: String, pin: Boolean) {
        val now = pinned(context).toMutableSet()
        if (pin) now.add(key) else now.remove(key)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet(KEY, now).apply()
    }
}
