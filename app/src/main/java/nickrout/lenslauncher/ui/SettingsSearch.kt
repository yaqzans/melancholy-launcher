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

/**
 * Settings search: every setting's title and explanation, read once from the settings pages' own layouts, so a new
 * setting is searchable without being listed anywhere. A hit knows its page, its section and its exact title text,
 * which is how [reveal] finds it again on the live page.
 */
object SettingsSearch {

    class Hit(val page: Int, val section: String, val title: String, val detail: String, val text: String)

    // Home and Controls are both fragment_settings; which tab a setting is on follows its section
    private var index: List<Hit>? = null

    private fun build(context: Context): List<Hit> {
        index?.let { return it }
        val out = ArrayList<Hit>()
        val inflater = LayoutInflater.from(context)
        val root = inflater.inflate(R.layout.fragment_settings, null, false)
        walk(context, root, arrayOf(context.getString(R.string.tab_home)), intArrayOf(SettingsFragment.PAGE_HOME), out)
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
        out.add(Hit(page[0], section[0], title, detail, text))
    }

    // section titles are the small caps labels sitting straight in the page column
    private fun isSectionHeader(v: TextView): Boolean =
        v.letterSpacing > 0.05f && v.textSize < 13f * v.resources.displayMetrics.scaledDensity

    fun search(context: Context, query: String): List<Hit> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        val words = q.split(' ').filter { it.isNotBlank() }
        return build(context)
            .filter { h -> words.all { w -> h.title.lowercase().contains(w) || h.detail.lowercase().contains(w) } }
            .sortedBy { h -> if (h.title.lowercase().startsWith(q)) 0 else if (h.title.lowercase().contains(q)) 1 else 2 }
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
    fun row(context: Context, hit: Hit, query: String, convert: View?): View {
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
        }
        (box.getChildAt(0) as TextView).text = hit.section
        (box.getChildAt(1) as TextView).text = highlight(context, hit.title, query)
        return box
    }
}
