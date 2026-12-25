package nickrout.lenslauncher.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.net.Uri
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
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import nickrout.lenslauncher.AppsSingleton
import nickrout.lenslauncher.R
import nickrout.lenslauncher.model.App
import nickrout.lenslauncher.model.AppPersistent
import nickrout.lenslauncher.util.AppUtil
import nickrout.lenslauncher.util.AppWords
import nickrout.lenslauncher.util.NotificationDots
import nickrout.lenslauncher.util.Settings
import nickrout.lenslauncher.util.UsageTracker

/**
 * App list panel. Comes out from the right with the thumb on the gesture pad (HomePanels), as part of home.
 * Search at the bottom (thumb reach, setting), smart matching (prefix, initials, contains, typos), auto-open on a
 * single match (setting), web / Play Store rows when nothing matches, Recents and Pinned on top, A-Z sections and a
 * wave letter scroller. Long-press an app: pin / unpin, app info, uninstall.
 */
class AppListPanel(private val home: AppCompatActivity, private val context: Context, private val leave: LeavePanel) : HomePanel {

    private sealed class Row {
        data class Header(val title: String) : Row()
        data class Item(val app: App, val icon: Bitmap, val key: String) : Row()
        data class Action(val label: String, val intent: Intent) : Row()
        class Do(val deed: Deeds.Deed) : Row()
        class Go(val hit: SettingsSearch.Found) : Row()
    }

    override val view: View = LayoutInflater.from(context).inflate(R.layout.activity_app_list, null, false)
    private val list: RecyclerView = view.findViewById(R.id.app_list_recycler)
    private val search: EditText = view.findViewById(R.id.app_list_search)
    private val strip: AlphabetStripView = view.findViewById(R.id.app_list_strip)
    private val settings = Settings(home)
    private val adapter = Adapter()
    private var all: List<Row.Item> = emptyList()
    private var rows: List<Row> = emptyList()
    private val handler = Handler(Looper.getMainLooper())
    private var autoOpen: Runnable? = null
    private var autoOpenKey: String? = null
    private var made: List<Any?>? = null // what the list was made from
    private fun hidden(apps: List<App>) = apps.filter { !AppPersistent.getAppVisibility(it.packageName.toString(), it.name.toString()) }.map { it.packageName.toString() to it.name.toString() }
    /** An app was opened from here: the list goes as soon as that covers it. */
    var leaving = false
        private set
    private var went = false // a search was taken to the web or the store
    private var fresh = true // nothing typed or scrolled yet since it came out

    init {
        list.layoutManager = LinearLayoutManager(context)
        list.adapter = adapter
        list.itemAnimator = null // it is rebuilt, not edited: rows never cross-fade while it slides
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) = rebuild()
        })
        search.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_GO) {
                when (val first = rows.firstOrNull { it is Row.Item || it is Row.Do }) {
                    is Row.Item -> launch(first, list)
                    is Row.Do -> perform(first.deed)
                    else -> {}
                }
                true
            } else false
        }
        strip.listener = { letter -> jumpTo(letter) }
        // with the keyboard up there is no room for 27 letters: they would sit on top of each other
        strip.addOnLayoutChangeListener { v, _, top, _, bottom, _, _, _, _ -> v.alpha = if (bottom - top < 27 * 9 * v.resources.displayMetrics.density) 0f else 1f }
        PullToClose.attach(list, view) { closeDown() }
    }

    override fun opening() {
        // search box at the bottom (default, thumb reach) or the top
        val column = view.findViewById<LinearLayout>(R.id.app_list_column)
        val top = !settings.getBoolean(Settings.KEY_SEARCH_BOTTOM)
        if (top != (column.indexOfChild(search) == 1)) {
            column.removeView(search)
            if (top) column.addView(search, 1) else column.addView(search)
        }
        val apps = AppsSingleton.getInstance().apps ?: return
        // made ready while home sat quiet; when a pull starts, only do it again if something in it changed
        val now = listOf(apps.map { System.identityHashCode(it) }, AppsSingleton.getInstance().appIcons.size, UsageTracker.recentIdentifiers(12), PinStore.pinned(context),
            settings.getBoolean(Settings.KEY_NEW_APPS), settings.getBoolean(Settings.KEY_RECENTS), hidden(apps), System.currentTimeMillis() / 3_600_000L)
        if (now != made) {
            made = now
            loadApps()
            search.hint = context.getString(R.string.app_list_search_hint, all.size)
            rebuild()
        } else adapter.dots()
        if (fresh) list.scrollToPosition(0)
        fresh = false
        strip.refreshColour()
    }

    override fun opened(search: Boolean) {
        if (!search) return
        this.search.requestFocus()
        this.search.post { imm().showSoftInput(this.search, InputMethodManager.SHOW_IMPLICIT) }
    }

    override fun closed() {
        cancelAutoOpen()
        hideKeyboard()
        search.clearFocus()
        if (search.text.isNotEmpty()) {
            // nothing at all, and you did not go to the web or the store with it: the app opened next was meant
            if (!went && rows.isNotEmpty() && rows.all { it is Row.Action }) AppWords.nothingFor(search.text.toString())
            search.setText("")
        }
        went = false
        leaving = false
        view.translationY = 0f
        view.alpha = 1f
        fresh = true
    }

    /** What is typed in the search; put back after home was made again, without opening anything by itself. */
    var typed: String
        get() = search.text.toString()
        set(value) { search.setText(value); search.setSelection(value.length); cancelAutoOpen() }

    /** Home is no longer in front, or the list is on its way out: a single match must not open by itself now. */
    fun pause() = cancelAutoOpen()

    private fun imm() = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager

    // pulled down past the threshold: the panel falls away downwards
    private fun closeDown() {
        hideKeyboard()
        leave.down()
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
            val picked = AppWords.pickedFor(context, query)
            // by what it is for: after the names that fit, before the guesses. What you opened after typing this comes first
            val able = AppWords.packagesFor(context, query, packages)
            val scored = all.mapNotNull { item ->
                val by = SearchMatch.score(item.app.label.toString(), query)
                (if (item.key == picked) -1 else if (by != null && by <= 2) by * 10 else if (item.app.packageName.toString() in able) 25 else by?.times(10))?.let { item to it }
            }.sortedWith(compareBy({ it.second }, { if (it.second == 25) -UsageTracker.opens(it.first.key) else 0 }, { it.first.app.label.toString().lowercase() }))
            // each letter typed comes through here: a wish has a space in it, a sum or a time a digit or a space
            val more = ' ' in query
            val deeds = (if (more) Deeds.read(home, query) else emptyList()) + listOfNotNull(if (more || query.any { it.isDigit() }) Deeds.answer(home, query) else null).ifEmpty { if (scored.isEmpty()) listOfNotNull(Deeds.hidden(home, query)) else emptyList() }
            val found = if (query.length < 3) emptyList() else SettingsSearch.found(context, query, if (scored.isEmpty()) 4 else 2, whole = scored.isNotEmpty())
            newRows.addAll(deeds.map { Row.Do(it) })
            // the loose guesses (its letters somewhere in the name) only when nothing really fits
            newRows.addAll(scored.filter { it.second < 30 || scored[0].second >= 30 }.map { it.first })
            if (found.isNotEmpty()) {
                newRows.add(Row.Header(context.getString(R.string.app_list_in_settings)))
                newRows.addAll(found.map { Row.Go(it) })
            }
            if (scored.isEmpty() && deeds.isEmpty()) {
                val q = search.text.toString().trim()
                newRows.add(Row.Action(context.getString(R.string.app_list_search_web, q),
                    Intent(Intent.ACTION_WEB_SEARCH).putExtra(android.app.SearchManager.QUERY, q)))
                newRows.add(Row.Action(context.getString(R.string.app_list_search_store, q),
                    Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=" + Uri.encode(q)))))
            } else if (scored.size == 1 && scored[0].second in -1..10 && deeds.isEmpty() && settings.getBoolean(Settings.KEY_AUTO_OPEN)) {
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
                    newRows.add(Row.Header(context.getString(R.string.app_list_new)))
                    newRows.addAll(fresh)
                }
            }
            if (settings.getBoolean(Settings.KEY_RECENTS)) {
                val recents = UsageTracker.recentIdentifiers(12)
                    .filter { !it.startsWith("${home.packageName}-") }
                    .mapNotNull { byKey[it] }
                    .take(4)
                if (recents.isNotEmpty()) {
                    newRows.add(Row.Header(context.getString(R.string.app_list_recents)))
                    newRows.addAll(recents)
                }
            }
            val pinned = PinStore.pinned(context)
            val pinnedRows = all.filter { it.key in pinned }
            if (pinnedRows.isNotEmpty()) {
                newRows.add(Row.Header(context.getString(R.string.app_list_pinned)))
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

    private val packages: Set<String> get() = all.mapTo(HashSet()) { it.app.packageName.toString() }

    private fun perform(deed: Deeds.Deed) {
        val done = deed.run()
        made = null
        loadApps()
        leave.changed()
        if (done == null) return // Android's own screen, or the clock app, is in front now
        hideKeyboard()
        search.setText("")
        val bar = com.google.android.material.snackbar.Snackbar.make(view, done.words, UNDO_MS)
        done.undo?.let { u -> bar.setAction(R.string.app_list_undo) { u(); made = null; loadApps(); rebuild(); leave.changed() }.setActionTextColor(androidx.core.content.ContextCompat.getColor(context, R.color.panelInk)) }
        bar.show()
    }

    private fun goTo(found: SettingsSearch.Found) {
        val help = nickrout.lenslauncher.util.SettingsMatch.HELP[found.key]
        home.startActivity(if (help != null) Intent(home, WalkthroughActivity::class.java).putExtra(WalkthroughActivity.EXTRA_PAGE, help.page)
            else Intent(home, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_FIND, found.key))
        leaveForApp()
    }

    private fun launch(item: Row.Item, view: View) {
        cancelAutoOpen()
        search.text.toString().let { if (it.isNotBlank()) AppWords.picked(context, it, item.key) }
        val r = Rect()
        view.getGlobalVisibleRect(r)
        AppUtil.launchComponent(home, item.app.packageName.toString(), item.app.name.toString(), view, r)
        leaveForApp()
    }

    // an app opens on top of us: the panel goes once the app covers it, so home never flashes in between
    private fun leaveForApp() {
        hideKeyboard()
        leaving = true
        handler.postDelayed({ leave.now() }, 400)
    }

    private fun showMenu(item: Row.Item, anchor: View) {
        val pinned = item.key in PinStore.pinned(context)
        val pkg = item.app.packageName.toString()
        val menu = PopupMenu(context, anchor)
        // the app's own shortcuts first (a chat, "new tab"...): launchers are allowed to show and start them
        val shortcuts = AppShortcuts.forPackage(home, pkg)
        shortcuts.forEachIndexed { i, s -> menu.menu.add(1, 100 + i, i, s.shortLabel ?: s.id) }
        menu.menu.add(2, 1, 10, if (pinned) R.string.app_list_unpin else R.string.app_list_pin)
        if (settings.getBoolean(Settings.KEY_FREE_MODE)) menu.menu.add(2, 5, 10, R.string.app_list_add_to_group)
        menu.menu.add(2, 4, 11, R.string.app_list_hide)
        menu.menu.add(2, 2, 12, R.string.app_list_info)
        menu.menu.add(2, 3, 13, R.string.app_list_uninstall)
        menu.setOnMenuItemClickListener {
            when (it.itemId) {
                1 -> { PinStore.setPinned(context, item.key, !pinned); rebuild(); leave.changed() }
                2 -> home.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))
                3 -> home.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg"))) // Android asks to confirm
                4 -> hideWithUndo(item)
                5 -> addToGroup(item.key)
                else -> shortcuts.getOrNull(it.itemId - 100)?.let { s ->
                    if (AppShortcuts.start(home, s)) leaveForApp()
                }
            }
            true
        }
        menu.show()
    }

    // free mode: put the app in one of the groups, or in a new one
    private fun addToGroup(key: String) {
        val s = nickrout.lenslauncher.util.FreeLayout.load(context)
        val names = s.groups.map { it.name } + context.getString(R.string.free_new_group)
        androidx.appcompat.app.AlertDialog.Builder(home)
            .setTitle(R.string.app_list_add_to_group)
            .setItems(names.toTypedArray()) { _, which ->
                if (which < s.groups.size) {
                    nickrout.lenslauncher.util.FreeLayout.addTo(s, s.groups[which].id, key)
                    nickrout.lenslauncher.util.FreeLayout.save(context, s)
                    leave.changed()
                } else {
                    FreeUi.askNameColour(home, context.getString(R.string.free_new_group),
                        context.getString(R.string.free_group_default, s.groups.size + 1),
                        nickrout.lenslauncher.util.FreeLayout.nextColour(s)) { n, c ->
                        nickrout.lenslauncher.util.FreeLayout.newGroup(s, n, c, listOf(key))
                        nickrout.lenslauncher.util.FreeLayout.save(context, s)
                        leave.changed()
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
            .make(view, context.getString(R.string.app_list_hidden, item.app.label), UNDO_MS)
            .setAction(R.string.app_list_undo) { setVisible(pkg, name, true) }
            .setActionTextColor(androidx.core.content.ContextCompat.getColor(context, R.color.panelInk))
            .show()
    }

    private fun setVisible(pkg: String, name: String, visible: Boolean) {
        AppPersistent.setAppVisibility(pkg, name, visible)
        made = null
        home.sendBroadcast(Intent(home, nickrout.lenslauncher.background.BroadcastReceivers.AppsVisibilityChangedReceiver::class.java))
        loadApps()
        rebuild()
    }

    private fun hideKeyboard() {
        imm().hideSoftInputFromWindow(search.windowToken, 0)
    }

    private inner class Adapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        /** Only the notification dots of the rows on screen: they change all the time, the rest does not. */
        fun dots() {
            for (i in 0 until list.childCount) {
                val v = list.getChildAt(i)
                val item = rows.getOrNull(list.getChildAdapterPosition(v)) as? Row.Item ?: continue
                v.findViewById<View>(R.id.app_row_dot)?.visibility = if (NotificationDots.has(item.app.packageName.toString())) View.VISIBLE else View.GONE
            }
        }

        override fun getItemCount() = rows.size
        override fun getItemViewType(position: Int) = when (rows[position]) {
            is Row.Header -> 0
            is Row.Item -> 1
            is Row.Action -> 2
            is Row.Do, is Row.Go -> 3
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            val layout = when (viewType) {
                0 -> R.layout.item_app_list_header
                2 -> R.layout.item_app_list_action
                3 -> R.layout.item_app_list_answer
                else -> R.layout.item_app_list_row
            }
            return object : RecyclerView.ViewHolder(inflater.inflate(layout, parent, false)) {}
        }

        private fun answer(v: View, title: String, line: String) {
            v.findViewById<TextView>(R.id.answer_title).text = title
            v.findViewById<TextView>(R.id.answer_line).apply { text = line; visibility = if (line.isEmpty()) View.GONE else View.VISIBLE }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (val row = rows[position]) {
                is Row.Header -> (holder.itemView as TextView).text = row.title
                is Row.Action -> {
                    (holder.itemView as TextView).text = row.label
                    holder.itemView.setOnClickListener {
                        went = true
                        try { home.startActivity(row.intent) } catch (e: Exception) { e.printStackTrace() }
                    }
                }
                is Row.Do -> {
                    answer(holder.itemView, row.deed.title, row.deed.line)
                    val icon = holder.itemView.findViewById<ImageView>(R.id.answer_icon)
                    if (row.deed.icon != null) icon.setImageBitmap(row.deed.icon) else icon.setImageResource(R.drawable.answer_spark)
                    holder.itemView.setOnClickListener { perform(row.deed) }
                }
                is Row.Go -> {
                    answer(holder.itemView, row.hit.title, row.hit.line)
                    holder.itemView.findViewById<ImageView>(R.id.answer_icon).setImageResource(R.drawable.answer_setting)
                    holder.itemView.setOnClickListener { goTo(row.hit) }
                }
                is Row.Item -> {
                    holder.itemView.findViewById<ImageView>(R.id.app_row_icon).setImageBitmap(row.icon)
                    holder.itemView.findViewById<TextView>(R.id.app_row_name).text = row.app.label
                    holder.itemView.findViewById<View>(R.id.app_row_dot).visibility =
                        if (NotificationDots.has(row.app.packageName.toString())) View.VISIBLE else View.GONE
                    holder.itemView.isActivated = row.key == autoOpenKey // highlighted: about to auto-open
                    holder.itemView.setOnClickListener { launch(row, it) }
                    holder.itemView.setOnLongClickListener {
                        it.parent?.requestDisallowInterceptTouchEvent(true) // the finger that opened the menu must not scroll the list under it
                        showMenu(row, it)
                        true
                    }
                }
            }
        }
    }

    companion object {
        private const val AUTO_OPEN_DELAY_MS = 450L
        private const val UNDO_MS = 6000 // long enough to read it, think and reach for it
    }
}

/** Search ranking: lower is better, null = no match. Prefix, word initials, contains, letters in order, one typo. */
object SearchMatch {
    /** The ones that fit, best first. Loose guesses (its letters somewhere in the name, a typo) only when nothing really fits. */
    fun <T> best(all: List<T>, q: String, name: (T) -> String): List<T> {
        val found = all.mapNotNull { a -> score(name(a), q)?.let { a to it } }.sortedWith(compareBy({ it.second }, { name(it.first).lowercase() }))
        return found.filter { it.second <= 2 || found[0].second > 2 }.map { it.first }
    }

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
