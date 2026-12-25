package nickrout.lenslauncher.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.text.Spannable
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.widget.NestedScrollView
import nickrout.lenslauncher.R
import nickrout.lenslauncher.util.SettingsMatch

/**
 * Settings search: every setting's title and explanation, read once from the settings pages' own layouts, so a new
 * setting is searchable without being listed anywhere. A hit knows its page, its section and its exact title text,
 * which is how [reveal] finds it again on the live page.
 */
object SettingsSearch {

    class Hit(val page: Int, val section: String, val title: String, val detail: String, val text: String, val key: String) {
        internal lateinit var entry: SettingsMatch.Entry
    }

    const val PAGE_APPS = 2
    /** An answer, not a setting: tapping it opens the tour at the page that shows it. */
    const val PAGE_HELP = 3

    // Home and Controls are both fragment_settings; which tab a setting is on follows its section
    private val OPENERS = setOf(R.id.more_home_open, R.id.more_lens_open, R.id.more_bar_open)
    private var index: List<Hit>? = null
    private var names: Map<String, String> = emptyMap() // a title as shown to its string resource name

    // the app's own strings only: getPackageName is not the resources' package in a renamed build
    private fun string(context: Context, name: String): String? =
        context.resources.getIdentifier(name, "string", context.packageName).let { if (it == 0) null else context.getString(it) }

    private fun build(context: Context): List<Hit> {
        index?.let { return it }
        val out = ArrayList<Hit>()
        val inflater = LayoutInflater.from(context)
        val root = inflater.inflate(R.layout.fragment_settings, null, false)
        names = SettingsMatch.KEYS.mapNotNull { n -> string(context, n)?.let { it.trim() to n } }.toMap()
        walk(context, root, arrayOf(context.getString(R.string.tab_home)), intArrayOf(SettingsFragment.PAGE_HOME), out)
        // the Apps tab is a list, not settings rows, but people look for these two here
        for (id in intArrayOf(R.string.setting_sort_apps, R.string.apps_hide)) {
            val title = context.getString(id)
            out.add(Hit(PAGE_APPS, context.getString(R.string.tab_apps), title, "", title, names[title].orEmpty()))
        }
        for ((key, _) in SettingsMatch.HELP) {
            val text = string(context, key) ?: continue
            out.add(Hit(PAGE_HELP, context.getString(R.string.search_how_to), text.substringBefore('\n'), text.substringAfter('\n'), text, key))
        }
        for (h in out) {
            val choices = SettingsMatch.CHOICES[h.key]?.let { context.resources.getIdentifier(it, "array", context.packageName) } ?: 0
            h.entry = SettingsMatch.Entry(h.key, h.title,
                h.detail + if (choices != 0) context.resources.getStringArray(choices).joinToString(" ", " ") else "")
        }
        index = out
        return out
    }

    /** A setting (or an answer) found from outside Settings: read from its text alone, no page is made for it. */
    class Found(val key: String, val title: String, val line: String)
    private var plain: List<SettingsMatch.Entry>? = null

    /** [whole]: only words that are all there, for when apps fit too and half a word is more likely one of those. */
    fun found(context: Context, query: String, max: Int, whole: Boolean = false): List<Found> {
        val all = plain ?: (SettingsMatch.KEYS + SettingsMatch.HELP.keys).mapNotNull { k ->
            string(context, k)?.let { SettingsMatch.Entry(k, it.substringBefore('\n').trim(), it.substringAfter('\n', "").trim()) }
        }.also { plain = it }
        for (e in all) e.yours = nickrout.lenslauncher.util.SettingsPlace.yourWords(context, e.key)
        return SettingsMatch.sure(all, query, max, if (whole) 0.84 else 0.6).map { Found(it.key, it.title, it.detail) }
    }

    /** The settings with these names, in this order. */
    @JvmStatic
    fun named(context: Context, keys: Collection<String>): List<Hit> = build(context).associateBy { it.key }.let { all -> keys.mapNotNull { all[it] } }

    /** Does this setting do anything right now? (The ones that do not are hidden on the page.) */
    @JvmStatic
    fun applies(pageRoot: View?, hit: Hit): Boolean {
        val row = pageRoot?.let { find(it, hit.text) } ?: return pageRoot == null
        val folds = setOf(R.id.more_home, R.id.more_lens, R.id.more_bar)
        return generateSequence(row) { it.parent as? View }.takeWhile { it !== pageRoot }.none { it.visibility != View.VISIBLE && it.id !in folds }
    }

    /** The switch of this setting on its live page, when it has one that does something right now. */
    @JvmStatic
    fun switchOf(pageRoot: View?, hit: Hit): android.widget.CompoundButton? {
        val s = pageRoot?.let { find(it, hit.text) } as? android.widget.CompoundButton ?: return null
        return s.takeIf { applies(pageRoot, hit) }
    }

    private fun walk(context: Context, v: View, section: Array<String>, page: IntArray, out: MutableList<Hit>) {
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) walk(context, v.getChildAt(i), section, page, out)
            return
        }
        if (v !is TextView) return
        // values ("Normal: 3x") are empty in the layout file and filled in at run time, so only titles have text here
        val text = v.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return
        if (isSectionHeader(v)) {
            val controls = text.equals(context.getString(R.string.settings_group_lens), ignoreCase = true) ||
                text.equals(context.getString(R.string.settings_group_one_hand), ignoreCase = true)
            page[0] = if (controls) SettingsFragment.PAGE_CONTROLS else SettingsFragment.PAGE_HOME
            val pageName = context.getString(if (controls) R.string.tab_controls else R.string.tab_home)
            val name = text.lowercase().replaceFirstChar { it.uppercase() }
            section[0] = if (name.equals(pageName, ignoreCase = true)) pageName else "$pageName · $name"
            return
        }
        val title = text.substringBefore('\n')
        val detail = if ('\n' in text) text.substringAfter('\n') else ""
        if (v.id == R.id.text_view_light_page_note || v.id == R.id.text_view_letter_size_default || v.id in OPENERS) return // not settings
        out.add(Hit(page[0], section[0], title, detail, text, names[text].orEmpty()))
    }

    // section titles are the small caps labels sitting straight in the page column
    private fun isSectionHeader(v: TextView): Boolean =
        v.letterSpacing > 0.05f && v.textSize < 13f * v.resources.displayMetrics.scaledDensity

    fun search(context: Context, query: String): List<Hit> {
        val all = build(context)
        for (h in all) h.entry.yours = nickrout.lenslauncher.util.SettingsPlace.yourWords(context, h.key)
        val byEntry = all.associateBy { it.entry }
        return SettingsMatch.search(all.map { it.entry }, query).map { byEntry.getValue(it) }
    }

    /** You typed [query] and picked [hit]: those words mean this setting from now on. */
    @JvmStatic
    fun picked(context: Context, hit: Hit, query: String) {
        if (hit.key.isNotEmpty()) nickrout.lenslauncher.util.SettingsPlace.rememberWords(context, hit.key, SettingsMatch.toRemember(query, hit.entry))
    }

    /** What the setting is on now, read off its live row: "On", "Tray: clock on top". Empty when it has no value. */
    @JvmStatic
    fun valueOf(pageRoot: View?, hit: Hit): String {
        if (hit.page == PAGE_HELP) return hit.detail // the answer itself
        val row = pageRoot?.let { find(it, hit.text) } ?: return ""
        if (row is android.widget.CompoundButton) return row.context.getString(if (row.isChecked) R.string.search_on else R.string.search_off)
        if (row.isClickable) return "" // something to open, not a choice
        val box = row.parent as? ViewGroup ?: return ""
        val value = (0 until box.childCount).map { box.getChildAt(it) }.firstOrNull { it is TextView && it !== row && it.id != View.NO_ID && it.id != R.id.text_view_letter_size_default } as? TextView
        return value?.text?.toString()?.trim().orEmpty().replace("\n", "  ·  ") // two lines of room here
    }

    /** The title with each matching word in the accent colour. */
    fun highlight(context: Context, s: String, query: String): CharSequence {
        val span = SpannableString(s)
        val lower = s.lowercase()
        val accent = ContextCompat.getColor(context, R.color.brandAccent)
        val typed = query.trim().lowercase().split(' ').filter { it.isNotBlank() }
        // one letter lights up only while it is all there is, and never in the middle of a word
        for (w in typed.filter { typed.size == 1 || (it.length > 1 && !SettingsMatch.isFiller(it)) }) {
            var i = lower.indexOf(w)
            while (i >= 0) {
                if (i == 0 || !lower[i - 1].isLetterOrDigit()) span.setSpan(ForegroundColorSpan(accent), i, i + w.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                i = lower.indexOf(w, i + w.length)
            }
        }
        return span
    }

    /**
     * The setting is hidden because it would do nothing right now: show the one that brings it back instead.
     * Returns that one's title, or null if there is none on the page.
     */
    @JvmStatic
    fun revealOpener(context: Context, pageRoot: View, hit: Hit): String? {
        for (name in SettingsMatch.OPENS_WITH[hit.key].orEmpty()) {
            val text = string(context, name)?.trim() ?: continue
            if (reveal(pageRoot, Hit(hit.page, hit.section, text, "", text, name))) return text.substringBefore('\n')
        }
        return null
    }

    /** On the live page: scroll the setting into view and flash it once. False if it is hidden right now. */
    @JvmStatic
    fun reveal(pageRoot: View, hit: Hit): Boolean {
        val target = find(pageRoot, hit.text) ?: return false
        if (!target.isShown) {
            // folded away under More: open it, then go there
            val box = generateSequence(target.parent as? View) { it.parent as? View }.takeWhile { it !== pageRoot }
                .firstOrNull { it.id == R.id.more_home || it.id == R.id.more_lens || it.id == R.id.more_bar } ?: return false
            val inside = generateSequence(target) { it.parent as? View }.takeWhile { it !== box }
            val opener = (box.parent as ViewGroup).let { it.getChildAt(it.indexOfChild(box) - 1) }
            if (box.visibility == View.VISIBLE || !opener.isShown || inside.any { it.visibility != View.VISIBLE }) return false
            opener.performClick()
            pageRoot.post { reveal(pageRoot, hit) }
            return true
        }
        val scroll = pageRoot as? NestedScrollView ?: return false
        val r = Rect()
        target.getDrawingRect(r)
        scroll.offsetDescendantRectToMyCoords(target, r)
        val d = pageRoot.resources.displayMetrics.density
        scroll.smoothScrollTo(0, (r.top - 96 * d).toInt().coerceAtLeast(0))
        // flash the whole row (the clickable parent of a picker title), never the page
        var row: View = target
        if (!target.isClickable && (target.parent as? View)?.isClickable == true) row = target.parent as View
        val flash = ColorDrawable(ContextCompat.getColor(pageRoot.context, R.color.brandAccent))
        flash.setBounds(0, 0, row.width, row.height)
        row.overlay.add(flash)
        ValueAnimator.ofFloat(0f, 1f, 0f, 0.7f, 0f).apply {
            duration = 1400
            startDelay = 250
            addUpdateListener { flash.alpha = ((it.animatedValue as Float) * 56).toInt() }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    row.overlay.remove(flash)
                }
            })
            start()
        }
        return true
    }

    private fun find(v: View, text: String): View? {
        // titles have no id (switches and tappable rows like "Show the tour again" excepted); values like "Normal: 3x"
        // have an id and are not tappable themselves, so they never match by accident
        if (v is TextView && (v.id == View.NO_ID || v is android.widget.CompoundButton || v.isClickable)
            && v.text?.toString()?.trim() == text) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i), text)?.let { return it }
        return null
    }

    /** One result row: "Launcher · Bottom bar" above the title. */
    fun row(context: Context, hit: Hit, query: String, value: String, convert: View?): View = row(context, hit.section, highlight(context, hit.title, query), value, null, convert)

    /** The same with its own switch at the end, so a setting can be changed right where it was found. */
    fun row(context: Context, section: String, title: CharSequence, line: String, switch: android.widget.CompoundButton?, convert: View?, flipped: Runnable? = null): View {
        val d = context.resources.displayMetrics.density
        val box = (convert as? LinearLayout)?.takeIf { it.tag == ROW } ?: LinearLayout(context).apply {
            tag = ROW
            gravity = android.view.Gravity.CENTER_VERTICAL
            descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS // the row itself stays tappable in the list
            setPadding((20 * d).toInt(), (12 * d).toInt(), (20 * d).toInt(), (12 * d).toInt())
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(context).apply { textSize = 11f; letterSpacing = 0.06f; isAllCaps = true })
                addView(TextView(context).apply {
                    textSize = 15f
                    setTextColor(ContextCompat.getColor(context, R.color.toolbarInk))
                })
                addView(TextView(context).apply {
                    textSize = 13f; maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END
                    setTextColor(ContextCompat.getColor(context, R.color.panelMute))
                })
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(androidx.appcompat.widget.SwitchCompat(context), LinearLayout.LayoutParams(-2, -2).apply { marginStart = (12 * d).toInt() })
        }
        val words = box.getChildAt(0) as LinearLayout
        (words.getChildAt(0) as TextView).apply {
            text = section
            visibility = if (section.isEmpty()) View.GONE else View.VISIBLE
            setTextColor(ContextCompat.getColor(context, if (section == context.getString(R.string.search_do)) R.color.brandAccent else R.color.panelMute))
        }
        (words.getChildAt(1) as TextView).text = title
        (words.getChildAt(2) as TextView).apply { text = line; visibility = if (line.isEmpty()) View.GONE else View.VISIBLE }
        (box.getChildAt(1) as androidx.appcompat.widget.SwitchCompat).apply {
            setOnCheckedChangeListener(null)
            visibility = if (switch == null) View.GONE else View.VISIBLE
            if (switch != null) {
                isChecked = switch.isChecked
                contentDescription = title
                var itself = false // set back to what the real one says, not by you
                setOnCheckedChangeListener { v, _ ->
                    if (itself) return@setOnCheckedChangeListener
                    switch.isPressed = true // your tap, handed on: some only ask for their permission after a real one
                    switch.performClick() // the real one, with everything that hangs on it
                    switch.isPressed = false
                    v.post {
                        itself = true; v.isChecked = switch.isChecked; itself = false // it may have said no: a permission is missing
                        flipped?.run()
                    }
                }
            }
        }
        return box
    }

    private const val ROW = "result"
}
