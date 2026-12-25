package nickrout.lenslauncher.util

import android.content.Context

/**
 * Where you were in Settings: the tab, and how far down each one was. Kept in its own small file (not the settings
 * themselves, so a backup or a reset never touches it) and read when Settings opens again, even after it was closed.
 */
object SettingsPlace {
    private fun prefs(c: Context) = c.getSharedPreferences("settings_place", Context.MODE_PRIVATE)

    @JvmStatic
    fun tab(c: Context, tabs: Int): Int = prefs(c).getInt("tab", 0).coerceIn(0, tabs - 1)

    @JvmStatic
    fun saveTab(c: Context, tab: Int) = prefs(c).edit().putInt("tab", tab).apply()

    @JvmStatic
    fun down(c: Context, page: Int): Int = prefs(c).getInt("down_$page", 0).coerceAtLeast(0)

    @JvmStatic
    fun saveDown(c: Context, page: Int, down: Int) = prefs(c).edit().putInt("down_$page", down).apply()

    /** Your own words for settings, by the setting's name: learned from what you pick after typing them. */
    @JvmStatic
    fun yourWords(c: Context, key: String): Set<String> = prefs(c).getString("words_$key", "").orEmpty().split(' ').filter { it.isNotEmpty() }.toSet()

    @JvmStatic
    fun rememberWords(c: Context, key: String, words: Set<String>) {
        if (words.isEmpty()) return
        prefs(c).edit().putString("words_$key", (words + yourWords(c, key)).take(12).joinToString(" ")).apply() // the newest 12
    }

    /** The rarely used settings under "More" in a section: folded away unless opened. */
    @JvmStatic
    fun moreOpen(c: Context, section: String): Boolean = prefs(c).getBoolean("more_$section", false)

    @JvmStatic
    fun saveMoreOpen(c: Context, section: String, open: Boolean) = prefs(c).edit().putBoolean("more_$section", open).apply()

    /** The picture of home at the top: shown unless folded away. */
    @JvmStatic
    fun pictureOpen(c: Context): Boolean = prefs(c).getBoolean("picture", true)

    @JvmStatic
    fun savePictureOpen(c: Context, open: Boolean) = prefs(c).edit().putBoolean("picture", open).apply()
}
