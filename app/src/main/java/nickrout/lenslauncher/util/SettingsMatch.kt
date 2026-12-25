package nickrout.lenslauncher.util

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/**
 * Settings search that takes your own words: "make icons bigger", "alphabet", "stop buzzing", "wallpapr". No model and
 * no network, only word matching in this order: the setting's own words, the everyday phrases listed for it in [SAID],
 * words that mean the same ([SAME]), and small typos of any of those. Words found in few settings weigh more. Pure, so
 * it is tested against the real settings.
 */
object SettingsMatch {

    /** One setting: its title, its explanation (with the choices in its list) and what people call it. */
    class Entry(val key: String, val title: String, val detail: String) {
        /** Words you typed before you picked this one: they lead here again. */
        @Volatile var yours: Set<String> = emptySet()
        internal val titleWords = words(title)
        internal val mainWord = (SAID[key] ?: HELP[key]?.said)?.substringBefore(' ')?.let { words(it).firstOrNull() }
        internal val saidWords = words(SAID[key] ?: HELP[key]?.said.orEmpty())
        internal val answers = key in HELP
        internal val detailWords = words(detail)
        internal val pairs = (titleWords.zipWithNext() + saidWords.zipWithNext()).toSet()
    }

    // words that say nothing about which setting is meant
    private val FILLER = ("a an the i im my me we you your it its is are am be was to of on in at for from with and or so that this " +
        "do does did dont doesnt can cant could would should will want need like get got have has how what where when why which " +
        "there here please make makes making change changing set setting settings option options turn turning let give go using " +
        "thing things stuff some any way able just only wanna gonna already see know whats every everything all after when app apps launcher phone more less not no").split(' ').toSet()

    private val STICK = "joystick joystik stick flick flicks flicking".split(' ').toSet()
    private val CHOOSING = "change choose pick select set add put edit replace swap which what other different own three 3".split(' ').toSet()

    // on the way to somewhere: with "settings" or "options" they say nothing more
    private val GETTING = "in into inside open opening enter access reach back again launcher melancholy home page screen menu".split(' ').toSet()

    // each line is one idea; a word finds the settings that use any other word on its line
    private val SAME = """
        letter alphabet abc marker initial az alphabetical index
        wallpaper background backdrop photo picture image gallery
        icon logo symbol pic
        dark night black theme mode light bright white day glare eye blinding
        joystick stick knob button thumbstick analog controller cursor
        magnifier lens zoom magnify bubble glass enlarge fisheye
        size big bigger little large larger small smaller tiny huge scale
        vibrate haptic buzz vibration tick shake rumble
        favourite pin star gold yellow loved
        ring circle halo outline border round
        suggestion suggest recommend predict smart learn guess habit routine pattern
        limit restrict cap timer allowance
        number count amount many
        pause rest break
        fade dim faint
        begin start from
        finish end until
        focus distraction concentrate study block doomscroll addict productivity
        clock time watch hour
        weather temperature forecast rain sunny degree
        notification badge alert unread message msg text
        left lefty hand southpaw
        backup export save transfer
        restore import recover
        speed fast quick slow sensitivity
        hide remove disappear invisible gone
        clear delete erase wipe forget fresh
        new newly fresh downloaded installed
        recent last history previous
        order sort arrange organise organize rearrange reorder
        move drag place put position wherever anywhere
        group folder box category
        colour color accent tint hue highlight colorful yellow blue red green purple pink orange
        search find look type keyboard
        widget panel card
        calendar event schedule meeting agenda appointment
        battery charge percent power
        alarm wake
        swipe gesture slide
        layout style look design appearance arrangement
        reset default original undo
        tutorial tour guide help intro explain
        home homescreen main
        open launch start
        cancel stop abort accident accidental mistake
        center middle align aligned
        monochrome grayscale greyscale grey gray bw colourless
        drawer list
    """.trimIndent().lines().map { it.trim().split(' ').map(::stem).toSet() }

    // how people ask for each setting when they do not know its name (string resource name to phrases)
    private val SAID = mapOf(
        "setting_flick" to "flick quick swipe throw joystick shortcut direction corner thumb favourite app instantly without looking up left fast launch gesture speed dial",
        "setting_flick_apps" to "flick choose pick select change set add which three 3 corner thumb joystick shortcut favourite phone direction up left between swipe quick joystick apps",
        "setting_looks" to "theme design preset template style skin whole home front page at once simple minimal quick start easy one tap pretty beautiful nice",
        "setting_speed" to "stats statistics how fast am i mistake wrong app opened accuracy measure time reach slow",
        "setting_show_clock" to "big hour time date top hide clock",
        "setting_home_style" to "layout design look tray editorial classic change how home looks big time left side",
        "setting_focus_row_size" to "bottom row dock icons bigger",
        "setting_focus_row_count" to "how many apps icons dock number bottom row line above bar",
        "setting_focus_row_apps" to "row of apps above bar wrong apps dock bottom row favourites shortcuts choose own",
        "setting_focus_row_pick" to "dock bottom row pick select custom shortcuts",
        "setting_icon_style" to "monochrome black white grey minimal icons colour",
        "setting_last_row" to "leftover align alignment centre middle bottom line of icons not full",
        "setting_clock_subtitle" to "battery percentage alarm next event second time zone below date",
        "setting_weather" to "temperature rain forecast",
        "setting_second_zone" to "world clock another country city abroad timezone",
        "setting_free_mode" to "folders groups custom order drag move apps own arrangement",
        "setting_free_arrange" to "folders groups move drag apps",
        "setting_tray_letters" to "alphabet abc letters between icons find by name",
        "setting_letter_style" to "alphabet font bold badge line",
        "setting_letter_color" to "alphabet colour",
        "setting_letter_place" to "alphabet position corner above below between line middle",
        "setting_letter_size" to "alphabet bigger smaller",
        "setting_usage_rings" to "white circles around icons most used apps",
        "setting_halo_source" to "screen time screentime most used counting",
        "setting_halo_style" to "white circle dots glow gap look",
        "setting_fav_mark" to "gold circle star pinned around favourite",
        "setting_show_new_app_tag" to "orange dot point under newly installed downloaded",
        "setting_suggestions" to "green glow recommend predict smart learn usage right app at right time green light predict next",
        "setting_permissions" to "allow grant revoke deny access privacy spy track safe trust calendar location notification accessibility usage",
        "setting_suggestions_learned" to "blacklist exclude leave out ignore apps most used teach skip pattern schedule habits forget delete learned data privacy place work home arrive car noticed unused apps never opened",
        "setting_cool_down" to "fade faded dim many times opening too much doomscrolling again and again addiction",
        "setting_notification_dots" to "new msg message whatsapp unread badge messages red orange dot",
        "setting_peek" to "preview message text notification content whatsapp without opening seen read receipt peek show what it says",
        "setting_clear_usage" to "delete history privacy forget erase data start fresh tracking",
        "setting_adjust_home" to "icon size zoom strength bigger icons magnify pinch",
        "setting_thumb_test" to "tapping wrong app keep missing calibrate best size for me test fit finger",
        "setting_fine_tune" to "icon size bigger smaller icons zoom animation speed exact numbers",
        "setting_show_name_app_hover" to "app names labels text title while zooming",
        "setting_show_touch_selection" to "finger circle where touching",
        "setting_vibrate_app_hover" to "buzz haptic moving over icons",
        "setting_vibrate_app_launch" to "buzz haptic opening",
        "setting_highlight_color" to "accent orange another theme colour change",
        "setting_flick_cancel" to "opens wrong app by accident mistake fast without opening abort",
        "setting_bottom_layout" to "split separate bottom controls one bar",
        "setting_joystick" to "round button bottom corner one hand reach thumb knob controller remove",
        "setting_joystick_style" to "knob design hide invisible look",
        "setting_joystick_speed" to "sensitivity faster slower cursor",
        "setting_tap_last" to "previous old earlier app before switch back recent tap joystick toggle alt tab return",
        "setting_favour_used" to "prefer between two icons gap lean assist aim smarter wrong app nearest most used more favour help",
        "setting_magnet" to "snap pull stick to nearest app aim assist",
        "setting_magnet_strength" to "snap pull aim assist stronger weaker",
        "setting_crosshair" to "aim cross plus target pointer middle dot",
        "setting_gesture_pad" to "swipe line bottom lock screen notifications shade widgets app drawer",
        "setting_pad_style" to "swipe line design hide invisible arrows box",
        "setting_split_line" to "divider separator between",
        "setting_left_handed" to "lefty other side swap switch sides mirror",
        "setting_pad_haptics" to "buzz vibration swiping",
        "setting_focus" to "block distracting apps schedule study work hours doomscroll",
        "setting_focus_from" to "start time of blocking begin when schedule",
        "setting_focus_until" to "end time of blocking finish stop when schedule",
        "setting_focus_apps" to "choose distracting blocked apps",
        "setting_focus_strength" to "strict harder lock block pause",
        "setting_focus_break_len" to "rest pause how long minutes during study",
        "setting_focus_breaks" to "rest pause how many",
        "setting_focus_hide" to "dont show distracting apps at all remove during",
        "setting_focus_code" to "password pin lock",
        "setting_today_card" to "screen time screentime summary today most used widget",
        "setting_calendar_card" to "see my events meetings month schedule agenda widget meetings schedule",
        "setting_search_bottom" to "search bar position low reach keyboard drawer",
        "setting_auto_open" to "automatically open only one result search drawer",
        "setting_new_apps" to "recently installed drawer top",
        "setting_recents" to "last used drawer top history",
        "setting_home_launcher" to "set main launcher home button opens old screen switch back other",
        "setting_icon_pack" to "custom icons theme",
        "setting_night_mode" to "dark mode light theme black white bright",
        "setting_updates" to "update upgrade newest latest version release github check download",
        "tour_again" to "tutorial help guide how to use learn intro introduction beginning first start walkthrough instructions manual explain welcome again replay",
        "setting_background" to "wallpaper solid plain colour",
        "setting_try_wallpaper" to "wallpaper picture gallery preview image",
        "setting_backup" to "export copy move new phone",
        "setting_restore" to "import load bring back old phone",
        "setting_sort_apps" to "most used first sort alphabetical order rearrange newest most used thumb colour",
        "apps_hide" to "front page remove app from screen without uninstall dont see hidden apps hide remove secret unhide show again",
    )

    /** Not settings but answers: how to do something, and the page of the tour that shows it moving. */
    class Help(@JvmField val page: Int, internal val said: String)

    @JvmField
    val HELP: Map<String, Help> = linkedMapOf(
        "help_apps" to Help(3, "app list drawer all programs menu every full installed where see find a z alphabet"),
        "help_widgets" to Help(3, "widget panel page cards today calendar add put clock left side screen"),
        "help_notifications" to Help(3, "swipe down top message notification shade pull bar status messages alerts quick settings curtain panel"),
        "help_lock" to Help(3, "sleep double tap lock turn off screen sleep power button switch black"),
        "help_open" to Help(0, "open start launch run app how works magnifier"),
        "help_cancel" to Help(0, "anything cancel stop abort nothing without opening accident mistake leave back out wrong let go escape let go without opening"),
        "help_favourite" to Help(7, "star favourite pin star gold save mark important keep top love add"),
        "help_uninstall" to Help(7, "game uninstall delete remove erase get rid of app"),
        "help_hand" to Help(1, "hand left right lefty other side switch flip mirror move joystick swap"),
        "help_settings" to Help(7, "settings menu options get here open where launcher again find"),
        "help_alarm" to Help(7, "alarm clock calendar date wake timer event open tap time"),
        "help_ask" to Help(3, "command commands tricks do it type ask timer sum calculate convert"),
        "help_magnifier" to Help(0, "adjust zoom size magnifier bigger smaller hold empty resize lens"),
    )

    /** Settings whose usual word is not in their name: the first word above counts nearly like the name. */
    private val MAIN = setOf("setting_looks", "setting_speed", "setting_favour_used", "help_lock", "help_favourite")

    private val ASKING = Regex("\\b(how|where|way to|show me)\\b|^(what|when|can i|cant|can't)\\b")

    // said almost entirely with words that mean nothing elsewhere ("where are all my apps", "how do i open options")
    private val ALL_APPS = Regex("\\b(all|every|other|full|more|rest|list) (of )?(my |the |your )?apps?\\b|\\bapps? ?(list|drawer|menu)\\b|\\bdrawer\\b|^(my |the )?apps?$")
    private val EVERY = "all every other full more rest list of app apps drawer menu find see show view only few installed whole entire where which".split(' ').toSet()
    private val SETTINGS = Regex("^(set+ings?|options?|preferences?|config\\w*|setup)$")

    /** Settings that open a list: its choices are searched too ("gold glow", "monochrome"). Title name to array name. */
    val CHOICES = mapOf(
        "setting_home_style" to "home_styles", "setting_icon_style" to "icon_styles", "setting_last_row" to "last_rows",
        "setting_clock_subtitle" to "clock_subtitles", "setting_weather" to "weather_modes", "setting_second_zone" to "second_zones",
        "setting_letter_style" to "letter_styles", "setting_letter_color" to "letter_colors", "setting_letter_place" to "letter_places",
        "setting_halo_source" to "halo_sources", "setting_halo_style" to "halo_styles", "setting_fav_mark" to "fav_marks",
        "setting_bottom_layout" to "bottom_layouts", "setting_joystick_style" to "joystick_styles", "setting_pad_style" to "pad_styles",
        "setting_joystick_speed" to "joystick_speeds", "setting_crosshair" to "crosshair_styles",
    )

    /** The names with phrases of their own, for finding which setting a title on the page is. */
    val KEYS: Set<String> get() = SAID.keys

    /**
     * What to change first when a setting is hidden because it would do nothing (SettingsRules), nearest first.
     * Letters are the exception: they can also be off because of the sort order, which is on the Apps tab.
     */
    val OPENS_WITH = mapOf(
        "setting_clock_subtitle" to listOf("setting_show_clock"), "setting_weather" to listOf("setting_show_clock"),
        "setting_second_zone" to listOf("setting_clock_subtitle", "setting_show_clock"),
        "setting_focus_row_size" to listOf("setting_home_style"), "setting_focus_row_count" to listOf("setting_home_style"),
        "setting_focus_row_apps" to listOf("setting_home_style"),
        "setting_focus_row_pick" to listOf("setting_focus_row_apps", "setting_home_style"),
        "setting_last_row" to listOf("setting_free_mode"), "setting_free_arrange" to listOf("setting_free_mode"),
        "setting_tray_letters" to listOf("setting_free_mode"),
        "setting_letter_style" to listOf("setting_tray_letters", "setting_free_mode"),
        "setting_letter_color" to listOf("setting_tray_letters", "setting_free_mode"),
        "setting_letter_place" to listOf("setting_tray_letters", "setting_free_mode"),
        "setting_letter_size" to listOf("setting_tray_letters", "setting_free_mode"),
        "setting_halo_source" to listOf("setting_usage_rings"), "setting_halo_style" to listOf("setting_usage_rings"),
        "setting_suggestions_learned" to listOf("setting_suggestions"),
        "setting_joystick_style" to listOf("setting_joystick"), "setting_joystick_speed" to listOf("setting_joystick"),
        "setting_peek" to listOf("setting_notification_dots"), "setting_flick" to listOf("setting_joystick"), "setting_flick_apps" to listOf("setting_flick", "setting_joystick"), "setting_tap_last" to listOf("setting_joystick"), "setting_favour_used" to listOf("setting_joystick"), "setting_magnet" to listOf("setting_joystick"), "setting_magnet_strength" to listOf("setting_magnet", "setting_joystick"),
        "setting_crosshair" to listOf("setting_joystick"),
        "setting_pad_style" to listOf("setting_gesture_pad"), "setting_pad_haptics" to listOf("setting_gesture_pad"),
        "setting_split_line" to listOf("setting_bottom_layout"), "setting_left_handed" to listOf("setting_joystick"),
        "setting_background" to listOf("setting_light_page_note"), "setting_try_wallpaper" to listOf("setting_light_page_note"),
        "setting_focus_from" to listOf("setting_focus"), "setting_focus_until" to listOf("setting_focus"),
        "setting_focus_apps" to listOf("setting_focus"), "setting_focus_strength" to listOf("setting_focus"),
        "setting_focus_breaks" to listOf("setting_focus"), "setting_focus_hide" to listOf("setting_focus"),
        "setting_focus_break_len" to listOf("setting_focus_breaks", "setting_focus"),
        "setting_focus_code" to listOf("setting_focus_strength", "setting_focus"),
    )

    /** Crude on purpose: "vibrating", "vibrates" and "vibration" should all meet at "vibrat". */
    internal fun stem(word: String): String {
        var w = word.replace("colour", "color").replace("favourite", "favorit").replace("favorite", "favorit").replace("centre", "center")
        if (w.length > 5) for (end in arrayOf("ations", "ation", "ing", "ings", "ers", "er", "ies", "ed", "es", "ly")) {
            if (w.endsWith(end) && w.length - end.length >= 3) { w = w.removeSuffix(end); break }
        }
        if (w.length > 3 && w.endsWith("s") && !w.endsWith("ss")) w = w.dropLast(1)
        if (w.length > 3 && w.last() == w[w.length - 2] && w.last() !in "aeiousl") w = w.dropLast(1) // "swipping", "dimm"
        if (w.length > 3 && (w.endsWith("e") || w.endsWith("y"))) w = w.dropLast(1)
        return w
    }

    /** Words that say nothing about what is wanted, so the results do not light them up. */
    fun isFiller(word: String) = word in FILLER

    internal fun words(text: String): List<String> =
        java.text.Normalizer.normalize(text.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{Mn}"), "").replace(Regex("\\ba( to |-| ?- ?)z\\b|\\ba ?b ?c\\b"), "alphabet").replace("'", "").replace("’", "").split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() && it !in FILLER }.map(::stem)

    private fun near(q: String, w: String): Double {
        if (q == w) return 1.0
        if (q.length >= 2 && w.startsWith(q)) return 0.6 + 0.3 * q.length / w.length // still typing
        if (w.length >= 5 && q.startsWith(w)) return 0.7 // an ending the stemmer does not know
        if (q.length >= 4 && w.length >= 4) {
            val allowed = if (min(q.length, w.length) >= 7) 2 else 1
            if (abs(q.length - w.length) <= allowed && q[0] == w[0]) {
                val e = edits(q, w)
                if (e <= allowed) return 0.75 - 0.15 * (e - 1)
            }
        }
        return 0.0
    }

    /** Letters added, missing, wrong or swapped with their neighbour. */
    internal fun edits(a: String, b: String): Int {
        val d = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) d[i][0] = i
        for (j in 0..b.length) d[0][j] = j
        for (i in 1..a.length) for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            d[i][j] = min(min(d[i - 1][j] + 1, d[i][j - 1] + 1), d[i - 1][j - 1] + cost)
            if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) d[i][j] = min(d[i][j], d[i - 2][j - 2] + 1)
        }
        return d[a.length][b.length]
    }

    private fun best(q: String, list: List<String>) = list.maxOfOrNull { near(q, it) } ?: 0.0

    // every word the settings know; a typed word none of them knows is read as the closest idea in SAME
    private fun ideas(q: String): Set<String> {
        val exact = SAME.filter { q in it }
        val lines = if (exact.isNotEmpty()) exact else SAME.filter { line -> q.length >= 3 && line.any { near(q, it) >= 0.6 } }
        return lines.flatten().toSet() - q
    }

    private fun wordScore(q: String, ideas: Set<String>, e: Entry): Double {
        var s = max(best(q, e.titleWords), max(best(q, e.saidWords) * 0.85, best(q, e.detailWords) * 0.45))
        if (e.key in MAIN && q == e.mainWord) s = max(s, 0.97)
        if (q in e.yours) s = max(s, 1.3) else if (q.length >= 3 && e.yours.any { it.startsWith(q) }) s = max(s, 0.8)
        for (i in ideas) {
            if (i in e.titleWords) s = max(s, 0.6) else if (i in e.saidWords) s = max(s, 0.5) else if (i in e.detailWords) s = max(s, 0.2)
        }
        return s
    }

    /** Only what every word of [query] points at: for a place where other things are being looked for too. [least] = how surely. */
    fun sure(entries: List<Entry>, query: String, max: Int, least: Double = 0.6): List<Entry> {
        val asked = words(query).distinct()
        if (asked.isEmpty() || asked.sumOf { it.length } < 3) return emptyList()
        return search(entries, query, 12).filter { e -> asked.all { wordScore(it, emptySet(), e) >= least } }.take(max)
    }

    /** The words of a search worth remembering for the setting picked: not filler, not already in its name. */
    fun toRemember(query: String, e: Entry): Set<String> = words(query).filter { it.length >= 3 && it !in e.titleWords }.toSet()

    /** The settings that fit [query], best first. Weak matches are left out when there are clearly better ones. */
    fun search(entries: List<Entry>, query: String, max: Int = 12): List<Entry> {
        var asked = words(query)
        // only filler so far ("make the..."): match it as typed rather than show nothing
        val raw = query.trim().lowercase()
        val typed = raw.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
        val meant = when {
            ALL_APPS.containsMatchIn(raw) && typed.all { it in EVERY || it in FILLER || it in GETTING } -> "help_apps"
            // "change joystick apps": everything but these two words is about choosing
            typed.any { it in STICK } && typed.any { it == "app" || it == "apps" } && typed.all { it in STICK || it == "app" || it == "apps" || it in FILLER || it in CHOOSING } -> "setting_flick_apps"
            typed.any { SETTINGS.matches(it) } && typed.all { SETTINGS.matches(it) || it in FILLER || it in GETTING } -> "help_settings"
            else -> null
        }
        if (asked.isEmpty()) asked = typed.map(::stem)
        // written together ("darkmode", "hidejoystick"): take it apart when both halves are words the settings use
        val known = entries.flatMapTo(HashSet()) { it.titleWords + it.saidWords + it.yours }.also { k -> SAME.forEach { k += it } }
        asked = asked.flatMap { q ->
            if (q in known || q.length < 6) listOf(q)
            else (3..q.length - 3).firstOrNull { stem(q.take(it)) in known && stem(q.drop(it)) in known }?.let { listOf(stem(q.take(it)), stem(q.drop(it))) } ?: listOf(q)
        }.distinct()
        if (asked.isEmpty()) return emptyList()
        val total = DoubleArray(entries.size)
        for (q in asked) {
            val ideas = ideas(q)
            val scores = DoubleArray(entries.size) { wordScore(q, ideas, entries[it]) }
            val found = scores.count { it > 0.3 }
            val rare = ln(1.0 + entries.size.toDouble() / max(1, found)) // a word that fits few settings says more
            for (i in scores.indices) total[i] += scores[i] * rare
        }
        if (meant != null) entries.indices.firstOrNull { entries[it].key == meant }?.let { total[it] = max(total[it], (total.maxOrNull() ?: 0.0)) + 1.5 }
        for (i in entries.indices) {
            val title = entries[i].title.lowercase()
            if (title == raw) total[i] = max(total[i], 1.0) * 4.0 // its exact name, even one made of filler words
            if (total[i] == 0.0) continue
            // two words side by side the way people say them ("screen time", "most used") mean more than either alone
            total[i] *= 1.0 + 0.25 * asked.zipWithNext().count { it in entries[i].pairs }
            if (entries[i].answers) total[i] *= if (ASKING.containsMatchIn(raw) || asked.all { it in entries[i].titleWords }) 1.15 else 0.8 // a question wants an answer, a word a setting
            if (title.startsWith(raw)) total[i] *= 1.5 else if (title.contains(raw)) total[i] *= 1.25
            // of two that match alike, the one with fewer other words in its name is the closer one
            total[i] *= 1.0 - 0.02 * min(5, max(0, entries[i].titleWords.size - asked.size))
        }
        val top = total.maxOrNull() ?: 0.0
        if (top <= 0.0) return emptyList()
        return entries.indices.filter { total[it] >= top * 0.5 }.sortedByDescending { total[it] }.take(max).map { entries[it] }
    }
}
