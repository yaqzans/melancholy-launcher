package nickrout.lenslauncher.util

import android.content.Context
import android.content.SharedPreferences
import android.preference.PreferenceManager

/**
 * What you changed in the settings, newest last, so one step (or several) can be taken back: "undo" in the search or in the menu.
 * Kept in memory only, for as long as the launcher runs. Settings that change together (a ready-made look) are one step.
 */
object Changes {

    /** Saved value -> the setting's name on the page (its string resource), for everything a person can change there. */
    @JvmField
    val OF: Map<String, String> = mapOf(
        Settings.KEY_SHOW_CLOCK to "setting_show_clock", Settings.KEY_CLOCK_SUBTITLE to "setting_clock_subtitle", Settings.KEY_WEATHER to "setting_weather", Settings.KEY_SECOND_ZONE to "setting_second_zone",
        Settings.KEY_HOME_STYLE to "setting_home_style", Settings.KEY_FOCUS_ROW_SIZE to "setting_focus_row_size", Settings.KEY_FOCUS_ROW_COUNT to "setting_focus_row_count",
        Settings.KEY_FOCUS_ROW_MODE to "setting_focus_row_apps", Settings.KEY_FOCUS_ROW_APPS to "setting_focus_row_pick", Settings.KEY_ICON_STYLE to "setting_icon_style", Settings.KEY_LAST_ROW to "setting_last_row",
        Settings.KEY_FREE_MODE to "setting_free_mode", Settings.KEY_TRAY_LETTERS to "setting_tray_letters", Settings.KEY_LETTER_STYLE to "setting_letter_style", Settings.KEY_LETTER_COLOR to "setting_letter_color",
        Settings.KEY_LETTER_PLACE to "setting_letter_place", Settings.KEY_LETTER_SIZE to "setting_letter_size", Settings.KEY_USAGE_RINGS to "setting_usage_rings", Settings.KEY_HALO_SOURCE to "setting_halo_source",
        Settings.KEY_HALO_STYLE to "setting_halo_style", Settings.KEY_FAV_MARK to "setting_fav_mark", Settings.KEY_SHOW_NEW_APP_TAG to "setting_show_new_app_tag", Settings.KEY_SUGGESTIONS to "setting_suggestions",
        Settings.KEY_COOL_DOWN to "setting_cool_down", Settings.KEY_NOTIFICATION_DOTS to "setting_notification_dots", Settings.KEY_PEEK to "setting_peek", Settings.KEY_ICON_SIZE to "setting_fine_tune",
        Settings.KEY_DISTORTION_FACTOR to "setting_fine_tune", Settings.KEY_SCALE_FACTOR to "setting_fine_tune", Settings.KEY_ANIMATION_TIME to "setting_fine_tune", Settings.KEY_SHOW_NAME_APP_HOVER to "setting_show_name_app_hover",
        Settings.KEY_SHOW_TOUCH_SELECTION to "setting_show_touch_selection", Settings.KEY_VIBRATE_APP_HOVER to "setting_vibrate_app_hover", Settings.KEY_VIBRATE_APP_LAUNCH to "setting_vibrate_app_launch",
        Settings.KEY_HIGHLIGHT_COLOR to "setting_highlight_color", Settings.KEY_FLICK_CANCEL to "setting_flick_cancel", Settings.KEY_BOTTOM_LAYOUT to "setting_bottom_layout", Settings.KEY_JOYSTICK to "setting_joystick",
        Settings.KEY_JOYSTICK_STYLE to "setting_joystick_style", Settings.KEY_JOYSTICK_SPEED to "setting_joystick_speed", Settings.KEY_FLICK to "setting_flick", Settings.KEY_FLICK_APPS to "setting_flick_apps",
        Settings.KEY_TAP_LAST to "setting_tap_last", Settings.KEY_FAVOUR_USED to "setting_favour_used", Settings.KEY_MAGNET to "setting_magnet", Settings.KEY_MAGNET_STRENGTH to "setting_magnet_strength",
        Settings.KEY_CROSSHAIR to "setting_crosshair", Settings.KEY_GESTURE_PAD to "setting_gesture_pad", Settings.KEY_PAD_STYLE to "setting_pad_style", Settings.KEY_SPLIT_LINE to "setting_split_line",
        Settings.KEY_LEFT_HANDED to "setting_left_handed", Settings.KEY_PAD_HAPTICS to "setting_pad_haptics", Settings.KEY_FOCUS to "setting_focus", Settings.KEY_FOCUS_START to "setting_focus_from",
        Settings.KEY_FOCUS_END to "setting_focus_until", Settings.KEY_FOCUS_APPS to "setting_focus_apps", Settings.KEY_FOCUS_STRENGTH to "setting_focus_strength", Settings.KEY_FOCUS_BREAK_LEN to "setting_focus_break_len",
        Settings.KEY_FOCUS_BREAKS to "setting_focus_breaks", Settings.KEY_FOCUS_HIDE to "setting_focus_hide", Settings.KEY_DAILY_LIMITS to "limit_add", Settings.KEY_TODAY_CARD to "setting_today_card",
        Settings.KEY_CALENDAR_CARD to "setting_calendar_card", Settings.KEY_SEARCH_BOTTOM to "setting_search_bottom", Settings.KEY_AUTO_OPEN to "setting_auto_open", Settings.KEY_NEW_APPS to "setting_new_apps",
        Settings.KEY_RECENTS to "setting_recents", Settings.KEY_ICON_PACK_LABEL_NAME to "setting_icon_pack", Settings.KEY_NIGHT_MODE to "setting_night_mode", Settings.KEY_UPDATE_CHECK to "setting_updates",
        Settings.KEY_BACKGROUND to "setting_background", Settings.KEY_BACKGROUND_COLOR to "setting_background", Settings.KEY_SORT_TYPE to "setting_sort_apps",
    )

    // what a ready-made look keeps for itself: goes back together with the look
    private val WITH = setOf(Settings.KEY_OWN_LOOK, Settings.KEY_WORN_LOOK)

    // taking these back is loosening a barrier: during focus, or with a code, that is what the barrier is there to stop
    private val BARRIER = setOf(Settings.KEY_FOCUS, Settings.KEY_FOCUS_START, Settings.KEY_FOCUS_END, Settings.KEY_FOCUS_APPS, Settings.KEY_FOCUS_STRENGTH, Settings.KEY_FOCUS_BREAK_LEN,
        Settings.KEY_FOCUS_BREAKS, Settings.KEY_FOCUS_HIDE, Settings.KEY_DAILY_LIMITS)

    /** One step: when, and for each saved value what it was before (null = never set). */
    class Step(var at: Long, val was: LinkedHashMap<String, Any?>)

    /** The list itself, without Android, so it can be tested. */
    class Log {
        val steps = ArrayList<Step>()
        private var seen: Map<String, Any?>? = null

        /** Compare with the last look: the names of what is different now. A first look only remembers. */
        fun look(now: Map<String, Any?>, at: Long, startingUp: Boolean = false): Set<String> {
            val before = seen
            seen = HashMap(now)
            if (before == null) return emptySet()
            val changed = (OF.keys + WITH).filter { before[it] != now[it] && !(startingUp && before[it] == null) } // switches write their defaults once
            if (changed.none { it in OF }) return emptySet()
            val last = steps.lastOrNull()
            // taken back by hand or with an Undo elsewhere, however much later: there is nothing left of that step to undo
            if (last != null && last.was.keys == changed.toSet() && last.was.all { (k, v) -> now[k] == v }) { steps.remove(last); return changed.toSet() }
            // a slider being dragged, or many at once: one step
            if (last != null && (at - last.at < 300L || (at - last.at < 8_000L && last.was.keys == changed.toSet()))) {
                for (k in changed) if (k !in last.was) last.was[k] = before[k]
                last.at = at
                if (last.was.all { (k, v) -> now[k] == v }) steps.remove(last) // back where it was by itself
            } else {
                steps += Step(at, LinkedHashMap<String, Any?>().apply { for (k in changed) put(k, before[k]) })
                if (steps.size > 20) steps.removeAt(0)
            }
            return changed.toSet()
        }

        fun took(step: Step, now: Map<String, Any?>) { steps.remove(step); seen = HashMap(now) }
    }

    private val log = Log()
    private fun prefs(c: Context): SharedPreferences = PreferenceManager.getDefaultSharedPreferences(c.applicationContext)

    /** Look at what is saved now; anything different from the last look becomes a step. Returns the settings' names. */
    @JvmStatic
    @JvmOverloads
    fun look(c: Context, startingUp: Boolean = false): Set<String> = log.look(prefs(c).all, System.currentTimeMillis(), startingUp).mapNotNullTo(LinkedHashSet()) { OF[it] }

    private fun allowed(c: Context, s: Step): Boolean {
        val settings = Settings(c)
        return s.was.keys.none { it in BARRIER } || !(FocusHours.locked(settings) || FocusHours.limitsLocked(settings))
    }

    /** The step an undo would take back, or null. */
    @JvmStatic
    fun last(c: Context): Step? = log.steps.lastOrNull()?.takeIf { allowed(c, it) }

    /** The names of the settings in it, without doubles. */
    @JvmStatic
    fun names(s: Step): List<String> = s.was.keys.mapNotNull { OF[it] }.distinct()

    /** Take it back. Returns the saved values it touched. */
    @JvmStatic
    fun undo(c: Context, s: Step): Set<String> {
        val e = prefs(c).edit()
        for ((k, v) in s.was) when (v) {
            null -> e.remove(k); is Boolean -> e.putBoolean(k, v); is Int -> e.putInt(k, v); is Long -> e.putLong(k, v); is Float -> e.putFloat(k, v); is String -> e.putString(k, v)
        }
        e.apply()
        log.took(s, prefs(c).all)
        return s.was.keys
    }
}
