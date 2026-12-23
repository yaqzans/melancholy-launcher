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

    // Home and Controls are both fragment_settings; which tab a setting is on follows its section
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
        for (h in out) {
            val choices = SettingsMatch.CHOICES[h.key]?.let { context.resources.getIdentifier(it, "array", context.packageName) } ?: 0
            h.entry = SettingsMatch.Entry(h.key, h.title,
                h.detail + if (choices != 0) context.resources.getStringArray(choices).joinToString(" ", " ") else "")
        }
        index = out
        return out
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
        if (v.id == R.id.text_view_light_page_note || v.id == R.id.text_view_letter_size_default) return // not settings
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
        val row = pageRoot?.let { find(it, hit.text) } ?: return ""
        if (row is android.widget.CompoundButton) return row.context.getString(if (row.isChecked) R.string.search_on else R.string.search_off)
        if (row.isClickable) return "" // something to open, not a choice
        val box = row.parent as? ViewGroup ?: return ""
        val value = (0 until box.childCount).map { box.getChildAt(it) }.firstOrNull { it is TextView && it !== row && it.id != View.NO_ID && it.id != R.id.text_view_letter_size_default } as? TextView
        return value?.text?.toString()?.trim().orEmpty()
    }

    /** The title with each matching word in the accent colour. */
    fun highlight(context: Context, s: String, query: String): CharSequence {
        val span = SpannableString(s)
        val lower = s.lowercase()
        val accent = ContextCompat.getColor(context, R.color.brandAccent)
        for (w in query.trim().lowercase().split(' ').filter { it.isNotBlank() }) {
            var i = lower.indexOf(w)
            while (i >= 0) {
                span.setSpan(ForegroundColorSpan(accent), i, i + w.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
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
        if (!target.isShown) return false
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
    fun row(context: Context, hit: Hit, query: String, value: String, convert: View?): View {
        val d = context.resources.displayMetrics.density
        val box = (convert as? LinearLayout) ?: LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((20 * d).toInt(), (12 * d).toInt(), (20 * d).toInt(), (12 * d).toInt())
            addView(TextView(context).apply {
                textSize = 11f; letterSpacing = 0.06f; isAllCaps = true
                setTextColor(ContextCompat.getColor(context, R.color.panelMute))
            })
            addView(TextView(context).apply {
                textSize = 15f
                setTextColor(ContextCompat.getColor(context, R.color.toolbarInk))
            })
            addView(TextView(context).apply {
                textSize = 13f; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
                setTextColor(ContextCompat.getColor(context, R.color.panelMute))
            })
        }
        (box.getChildAt(0) as TextView).text = hit.section
        (box.getChildAt(1) as TextView).text = highlight(context, hit.title, query)
        (box.getChildAt(2) as TextView).apply { text = value; visibility = if (value.isEmpty()) View.GONE else View.VISIBLE }
        return box
    }
}
