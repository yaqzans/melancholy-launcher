package nickrout.lenslauncher.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

/** Searching the real settings (read from the app's own files) the way someone who does not know their names would. */
class SettingsMatchTest {

    private fun xml(path: String) = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        .parse(listOf(File("src/main/res/$path"), File("app/src/main/res/$path")).first { it.exists() }).documentElement

    private val strings: Map<String, String>
    private val arrays: Map<String, String>
    private val entries: List<SettingsMatch.Entry>

    init {
        val s = xml("values/strings.xml")
        val st = s.getElementsByTagName("string")
        strings = (0 until st.length).map { st.item(it) as Element }.associate { it.getAttribute("name") to it.textContent.replace("\\n", "\n").replace("\\'", "'") }
        val ar = s.getElementsByTagName("string-array")
        arrays = (0 until ar.length).map { ar.item(it) as Element }.associate { it.getAttribute("name") to it.textContent }
        val seen = LinkedHashSet<String>()
        fun walk(e: Element) {
            val t = e.getAttribute("android:text")
            if (t.startsWith("@string/")) seen += t.removePrefix("@string/")
            for (i in 0 until e.childNodes.length) (e.childNodes.item(i) as? Element)?.let { walk(it) }
        }
        walk(xml("layout/fragment_settings.xml"))
        val notSettings = setOf("setting_light_page_note", "setting_letter_size_default", "setting_default_icon_pack", "limits_explain", "more_home", "more_lens", "more_bar")
        val keys = seen.filter { !it.startsWith("settings_group") && it !in notSettings } + listOf("setting_sort_apps", "apps_hide") + SettingsMatch.HELP.keys
        entries = keys.map { k ->
            val text = strings.getValue(k)
            SettingsMatch.Entry(k, text.substringBefore('\n'), text.substringAfter('\n', "") + " " + SettingsMatch.CHOICES[k]?.let { arrays.getValue(it) }.orEmpty())
        }
    }

    private fun find(q: String) = SettingsMatch.search(entries, q).map { it.key }

    @Test
    fun everySettingHasEverydayWords() {
        val missing = entries.map { it.key }.filter { it !in SettingsMatch.KEYS && it !in SettingsMatch.HELP }
        assertEquals("settings nobody described in SettingsMatch.SAID", emptyList<String>(), missing)
        assertEquals("described but gone", emptyList<String>(), SettingsMatch.KEYS.filter { k -> entries.none { it.key == k } })
    }

    @Test
    fun everySettingIsFoundByItsOwnName() {
        for (e in entries) assertEquals(e.title, e.key, find(e.title).firstOrNull())
    }

    @Test
    fun hiddenSettingsPointAtRealOnes() {
        for ((k, first) in SettingsMatch.OPENS_WITH) for (n in first + k) assertTrue(n, strings.containsKey(n))
    }

    /** Written as someone would type them; the setting has to be in the first three. */
    private val asked = listOf(
        "make icons bigger" to "setting_fine_tune|setting_adjust_home", "alphabet" to "setting_tray_letters",
        "stop the buzzing" to "setting_vibrate_app_hover", "wallpapr" to "setting_try_wallpaper",
        "change background picture" to "setting_try_wallpaper", "dark mode" to "setting_night_mode",
        "i am left handed" to "setting_left_handed", "lefty" to "setting_left_handed", "hide an app" to "apps_hide",
        "gold circle around my favourites" to "setting_fav_mark", "favorite ring" to "setting_fav_mark",
        "white circles" to "setting_usage_rings|setting_halo_style", "what are the rings" to "setting_usage_rings",
        "green glow" to "setting_suggestions", "recommend apps" to "setting_suggestions", "smart" to "setting_suggestions",
        "scrolling too much" to "setting_cool_down|setting_focus", "block instagram" to "setting_focus|setting_focus_apps",
        "study mode" to "setting_focus", "unread badges" to "setting_notification_dots", "orange dot" to "setting_notification_dots|setting_show_new_app_tag",
        "sort apps" to "setting_sort_apps", "most used first" to "setting_sort_apps", "move to new phone" to "setting_backup",
        "import my settings" to "setting_restore", "world clock" to "setting_second_zone", "temprature" to "setting_weather",
        "battery percentage" to "setting_clock_subtitle", "joystik" to "setting_joystick", "stick sensitivity" to "setting_joystick_speed",
        "thumbstick look" to "setting_joystick_style", "aim" to "setting_crosshair|setting_magnet", "snap to app" to "setting_magnet",
        "folders" to "setting_free_mode", "group my apps" to "setting_free_mode|setting_free_arrange", "dock" to "setting_focus_row_apps|setting_focus_row_count|setting_focus_row_size|setting_focus_row_pick",
        "bottom row apps" to "setting_focus_row_apps|setting_focus_row_pick|setting_focus_row_count", "black and white icons" to "setting_icon_style",
        "app names" to "setting_show_name_app_hover", "opens the wrong app" to "setting_flick_cancel",
        "accent colour" to "setting_highlight_color", "orange color" to "setting_highlight_color", "default launcher" to "setting_home_launcher",
        "tutorial" to "tour_again", "where is the intro" to "tour_again", "how do i choose the flick apps" to "setting_flick_apps", "add phone to flick" to "setting_flick_apps|setting_flick", "change joystick apps" to "setting_flick_apps|setting_flick",
        "app drawer order" to "setting_sort_apps", "hide all apps" to "apps_hide|setting_focus_hide", "where are all my apps" to "help_apps", "app drawer" to "help_apps", "how to lock the phone" to "help_lock", "where are my widgets" to "help_widgets",
        "read whatsapp without opening" to "setting_peek", "go back to last app" to "setting_tap_last", "uninstall" to "help_uninstall", "how do i use this" to "tour_again", "letter color" to "setting_letter_color",
        "line between apps" to "setting_letter_place", "letters too small" to "setting_letter_size", "swipe vibration" to "setting_pad_haptics",
        "search bar at the top" to "setting_search_bottom", "recently used" to "setting_recents", "screen time" to "setting_today_card|setting_halo_source",
        "calendar widget" to "setting_calendar_card", "password" to "setting_focus_code", "delete my data" to "setting_clear_usage|setting_suggestions_learned",
        "clok" to "setting_show_clock", "remove the clock" to "setting_show_clock", "home layout" to "setting_home_style", "crosshiar" to "setting_crosshair",
        "darkmode" to "setting_night_mode", "hidejoystick" to "setting_joystick|setting_joystick_style", "wállpaper" to "setting_try_wallpaper", "zoom" to "setting_adjust_home|setting_fine_tune|setting_thumb_test", "one handed" to "setting_joystick", "icon theme" to "setting_icon_pack",
    )

    @Test
    fun plainWordsFindTheSetting() {
        val missed = asked.filter { (q, want) -> find(q).take(3).none { it in want.split('|') } }
        println("in the first 3: ${asked.size - missed.size} of ${asked.size}; first: ${asked.count { (q, w) -> find(q).firstOrNull() in w.split('|') }}")
        assertTrue(missed.joinToString("\n") { "${it.first} -> ${find(it.first).take(4)}" }, missed.isEmpty())
    }

    /** The answer about all your apps never pushes in front of a search for something to do with them. */
    @Test
    fun allAppsOnlyWhenThatIsTheQuestion() {
        for (q in listOf("app drawer order", "sort app list", "hide all apps", "distracting apps list")) assertTrue("$q -> ${find(q).take(3)}", find(q).first() != "help_apps")
        for (q in listOf("where are all my apps", "app list", "all apps", "full list of apps", "apps")) assertEquals(q, "help_apps", find(q).first())
    }

    /** Written by someone who had not seen the word lists: the honest measure. */
    @Test
    fun searchesByAStranger() = stranger("settings-searches.tsv")

    @Test
    fun searchesByASecondStranger() = stranger("settings-searches-2.tsv")

    /** Written by a third one, about everything new in 3.2.5 and about how to do things. */
    @Test
    fun searchesByAThirdStranger() = stranger("settings-searches-3.tsv")

    /** And a fourth, after the words had been tuned on the third. */
    @Test
    fun searchesByAFourthStranger() = stranger("settings-searches-4.tsv")

    private fun stranger(file: String) {
        val lines = javaClass.classLoader!!.getResource(file)!!.readText().trim().lines().map { it.trim().split('\t') }
        val missed = lines.filter { (q, want) -> find(q).take(3).none { it in want.split('|') } }
        println("in the first 3, $file: ${lines.size - missed.size} of ${lines.size}; first: ${lines.count { (q, w) -> find(q).firstOrNull() in w.split('|') }}")
        println(missed.joinToString("\n") { "in the first 3, MISSED ${it[0]} (${it[1]}) -> ${find(it[0]).take(3)}" })
        assertTrue("too many misses: ${missed.size} of ${lines.size}", missed.size <= lines.size / 10)
    }

    @Test
    fun nonsenseFindsNothing() {
        for (q in listOf("xqzvk", "", "   ", "?!")) assertEquals(q, emptyList<String>(), find(q))
    }

    @Test
    fun resultsAppearWhileTyping() {
        for (part in listOf("wal", "wall", "wallp", "wallpap")) assertTrue(part, "setting_try_wallpaper" in find(part).take(3))
    }

    @Test
    fun yourOwnWordsLeadBack() {
        val e = entries.first { it.key == "setting_home_style" }
        assertTrue(find("zorblax").isEmpty())
        val words = SettingsMatch.toRemember("the zorblax home layout", e)
        assertEquals(setOf("zorblax"), words) // its own name and filler are not worth keeping
        e.yours = words
        assertEquals("setting_home_style", find("zorblax").first())
        assertEquals("setting_home_style", find("zorbl").first()) // still typing
        e.yours = emptySet()
    }
}
