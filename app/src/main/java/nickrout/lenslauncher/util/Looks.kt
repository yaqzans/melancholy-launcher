package nickrout.lenslauncher.util

import android.content.Context

/**
 * Ready-made looks: a whole home screen in one tap, for a first start (the tour) and for later (Settings › Home). A look
 * only sets how home looks, never what it may use, how it is driven, your apps' order or your focus hours.
 */
enum class Look(private val style: Int, private val rings: Boolean, private val ring: Int, private val gold: Boolean,
                private val newDot: Boolean, private val letters: Boolean, private val underDate: Int) {
    /** A few apps in a row above the line, nothing around the icons. */
    QUIET(3, false, Settings.DEFAULT_HALO_STYLE, false, false, false, 0),
    /** Exactly what a new install has. */
    EVERYDAY(Settings.DEFAULT_HOME_STYLE, Settings.DEFAULT_USAGE_RINGS, Settings.DEFAULT_HALO_STYLE, true,
        Settings.DEFAULT_SHOW_NEW_APP_TAG, Settings.DEFAULT_TRAY_LETTERS, Settings.DEFAULT_CLOCK_SUBTITLE),
    /** The big clock, glowing rings, gold favourites, letters, battery. */
    EVERYTHING(2, true, 0, true, true, true, 2);

    val values: Map<String, Any> get() = linkedMapOf(
        Settings.KEY_SHOW_CLOCK to true, Settings.KEY_HOME_STYLE to style, Settings.KEY_USAGE_RINGS to rings,
        Settings.KEY_HALO_STYLE to ring, Settings.KEY_FAV_MARK to if (gold) Settings.DEFAULT_FAV_MARK else Settings.FAV_MARK_OFF,
        Settings.KEY_SHOW_NEW_APP_TAG to newDot, Settings.KEY_TRAY_LETTERS to letters, Settings.KEY_CLOCK_SUBTITLE to underDate)

    companion object {
        /** What these settings are on now. */
        fun now(s: Settings): Map<String, Any> = EVERYDAY.values.mapValues { (k, v) -> if (v is Boolean) s.getBoolean(k) else s.getInt(k, v as Int) }

        /** The look home has, or null when it is your own mix. */
        @JvmStatic
        fun current(s: Settings): Look? = now(s).let { n -> values().firstOrNull { it.values == n } }

        /** How many of these settings may differ for it to still be that look with a small change, not a mix of your own. */
        private const val A_SMALL_CHANGE = 2

        /** Your own mix, as it is or as it was before you tried a ready-made look; null when there never was one. */
        @JvmStatic
        fun yours(c: Context): Map<String, Any>? {
            val s = Settings(c)
            val kept = kept(s)
            if (current(s) == null && (kept == null || !barelyChanged(s))) return now(s)
            return kept
        }

        private fun kept(s: Settings): Map<String, Any>? {
            val kept = s.getString(Settings.KEY_OWN_LOOK).split(';').associate { it.substringBefore('=') to it.substringAfter('=') }
            return EVERYDAY.values.mapValues { (k, v) ->
                val x = kept[k] ?: return null
                if (v is Boolean) x == "true" else x.toIntOrNull() ?: return null
            }
        }

        /** A ready-made look with a switch or two flipped since: that must not push out the mix you made yourself. */
        private fun barelyChanged(s: Settings): Boolean {
            val worn = values().firstOrNull { it.name == s.getString(Settings.KEY_WORN_LOOK) } ?: return false
            val now = now(s)
            return worn.values.count { (k, v) -> now[k] != v } <= A_SMALL_CHANGE
        }

        /** The ready-made look home wears with a small change, while your own mix is kept aside; otherwise null. */
        @JvmStatic
        fun changedFrom(c: Context): Look? {
            val s = Settings(c)
            return if (current(s) == null && kept(s) != null && barelyChanged(s)) values().first { it.name == s.getString(Settings.KEY_WORN_LOOK) } else null
        }

        /** Use a look, or your own mix again. Your own mix is kept, so trying one never loses it. */
        @JvmStatic
        fun use(c: Context, values: Map<String, Any>) {
            val s = Settings(c)
            if (current(s) == null && (kept(s) == null || !barelyChanged(s)))
                s.save(Settings.KEY_OWN_LOOK, now(s).entries.joinToString(";") { "${it.key}=${it.value}" })
            for ((k, v) in values) if (v is Boolean) s.save(k, v) else s.save(k, v as Int)
            s.save(Settings.KEY_WORN_LOOK, values().firstOrNull { it.values == values }?.name.orEmpty())
        }
    }
}
